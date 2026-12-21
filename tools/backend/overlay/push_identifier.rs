
// src/applications/common/native/NativePushServiceApp.ts:48-60,130-155: find this device's SSE identifier in the
// user's push identifier list, or create it. Velin schedules no calendar alarms, so it keeps no identifier session key.
#[uniffi::export]
impl MailFacade {
    /// True when this call created the identifier.
    pub async fn velin_register_push(&self, identifier: String, display_name: String, language: String) -> Result<bool, ApiCallError> {
        if !velin_valid_push_input(&identifier, &display_name, &language) {
            return Err(ApiCallError::internal("Invalid push identifier".into()));
        }
        AssertUnwindSafe(async {
            let user = self.user_facade.get_user();
            let list = user.pushIdentifierList.as_ref().ok_or_else(|| ApiCallError::internal("Missing push identifier list".into()))?.list.clone();
            if self.crypto_entity_client.velin_push_identifier_exists(&list, &identifier).await? { return Ok(false) }
            let group = user.userGroup.group.clone();
            let owner_key = self.crypto_entity_client.velin_draft_owner_key(&group, None).await?;
            let aead = matches!(self.velin_service_encryption_scheme().await?, crate::user_facade::VelinEncryptionScheme::Aead);
            let now = crate::date::DateTime::from_system_time(std::time::SystemTime::now());
            self.crypto_entity_client.velin_setup_push_identifier(
                velin_push_identifier(list, group, identifier, display_name, language, now), owner_key, aead).await?;
            Ok(true)
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Push registration failed".into())))
    }
}

/// NativePushServiceApp.ts createPushIdentifierInstance: PushServiceType.SSE is 3 and AppType.Mail is 1.
fn velin_push_identifier(list: GeneratedId, group: GeneratedId, identifier: String, display_name: String, language: String,
    now: crate::date::DateTime) -> crate::entities::generated::sys::PushIdentifier {
    crate::entities::generated::sys::PushIdentifier {
        _id: Some(IdTupleGenerated::new(list, GeneratedId::min_id())), _permissions: GeneratedId::min_id(), _format: 0,
        _owner: group.clone(), _area: 0, pushServiceType: 3, identifier, language, _ownerGroup: Some(group),
        lastNotificationDate: None, disabled: false, _ownerEncSessionKey: None, displayName: display_name, lastUsageTime: now,
        _ownerKeyVersion: None, app: 1, _kdfNonce: None, _errors: Default::default(),
    }
}

/// WorkerFacade.ts generateSsePushIdentifier gives base64 of a 256-bit random key.
fn velin_valid_push_input(identifier: &str, display_name: &str, language: &str) -> bool {
    use base64::Engine;
    matches!(base64::prelude::BASE64_STANDARD.decode(identifier), Ok(bytes) if bytes.len() == 32) &&
        !display_name.is_empty() && display_name.len() <= 100 && !display_name.chars().any(char::is_control) &&
        !language.is_empty() && language.len() <= 16 && language.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
}

#[cfg(test)]
mod velin_push_tests {
    use super::*;

    const IDENTIFIER: &str = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";

    #[test]
    fn velin_push_identifier_matches_upstream_fields() {
        let list = GeneratedId("list".into());
        let group = GeneratedId("group".into());
        let now = crate::date::DateTime::from_millis(1_700_000_000_000);
        let pushed = velin_push_identifier(list.clone(), group.clone(), IDENTIFIER.into(), "Velin Android".into(), "en".into(), now);
        assert_eq!(pushed._id.as_ref().map(|id| &id.list_id), Some(&list));
        assert_eq!((pushed.pushServiceType, pushed.app, pushed._area, pushed.disabled), (3, 1, 0, false));
        assert_eq!((&pushed._owner, pushed._ownerGroup.as_ref()), (&group, Some(&group)));
        assert_eq!((pushed.identifier.as_str(), pushed.displayName.as_str(), pushed.language.as_str()), (IDENTIFIER, "Velin Android", "en"));
        assert_eq!(pushed.lastUsageTime.as_millis(), 1_700_000_000_000);
        assert!(pushed._ownerEncSessionKey.is_none() && pushed._kdfNonce.is_none() && pushed.lastNotificationDate.is_none());
    }

    #[test]
    fn velin_push_input_rejects_invalid_values() {
        assert!(velin_valid_push_input(IDENTIFIER, "Velin Android", "pt_BR"));
        assert!(!velin_valid_push_input("AAEC", "Velin Android", "en"));
        assert!(!velin_valid_push_input("not base64!", "Velin Android", "en"));
        assert!(!velin_valid_push_input(IDENTIFIER, "", "en"));
        assert!(!velin_valid_push_input(IDENTIFIER, "Velin\nAndroid", "en"));
        assert!(!velin_valid_push_input(IDENTIFIER, &"a".repeat(101), "en"));
        assert!(!velin_valid_push_input(IDENTIFIER, "Velin Android", ""));
        assert!(!velin_valid_push_input(IDENTIFIER, "Velin Android", "en;x"));
    }

    #[tokio::test]
    async fn velin_invalid_push_input_sends_nothing() {
        use crate::crypto_entity_client::MockCryptoEntityClient;
        use crate::services::service_executor::MockResolvingServiceExecutor;
        use crate::user_facade::MockUserFacade;
        let mut user = MockUserFacade::default();
        user.expect_get_user().never();
        let facade = MailFacade::new(Arc::new(MockCryptoEntityClient::default()), Arc::new(user), Arc::new(MockResolvingServiceExecutor::default()));
        assert!(facade.velin_register_push("AAEC".into(), "Velin Android".into(), "en".into()).await.is_err());
    }

    #[tokio::test]
    async fn velin_existing_push_identifier_is_not_created_again() {
        use crate::crypto_entity_client::MockCryptoEntityClient;
        use crate::entities::generated::sys::{PushIdentifierList, User};
        use crate::services::service_executor::MockResolvingServiceExecutor;
        use crate::user_facade::MockUserFacade;
        let mut user = crate::util::test_utils::create_test_entity::<User>();
        user.pushIdentifierList = Some(PushIdentifierList { _id: None, list: GeneratedId("list".into()) });
        let mut users = MockUserFacade::default();
        users.expect_get_user().return_const(Arc::new(user));
        let mut client = MockCryptoEntityClient::default();
        client.expect_velin_push_identifier_exists()
            .withf(|list, identifier| list.as_str() == "list" && identifier == IDENTIFIER)
            .return_once(|_, _| Ok(true));
        client.expect_velin_setup_push_identifier().never();
        let facade = MailFacade::new(Arc::new(client), Arc::new(users), Arc::new(MockResolvingServiceExecutor::default()));
        assert!(!facade.velin_register_push(IDENTIFIER.into(), "Velin Android".into(), "en".into()).await.unwrap());
    }
}

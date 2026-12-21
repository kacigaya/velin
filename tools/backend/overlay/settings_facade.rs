
/// InboxRule in TutanotaProperties.inboxRules.
#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct VelinInboxRule {
    pub id: String,
    pub rule_type: String,
    pub value: String,
    pub target_folder: IdTupleGenerated,
    pub exclude_from_spam_filter: bool,
}

/// The mail settings of the user: TutanotaProperties, the account type and the user's own enabled addresses.
#[derive(uniffi::Record, Clone)]
pub struct VelinMailSettings {
    pub signature_type: i64,
    pub custom_signature: String,
    pub default_sender: Option<String>,
    pub paid: bool,
    pub inbox_rules: Vec<VelinInboxRule>,
    pub own_addresses: Vec<String>,
    /// The user's primary address, the default sender while none is set (MailUtils.ts getDefaultSender).
    pub primary_address: Option<String>,
}

// AccountType.PAID in sys/Utils.ts; UserController.isPaidAccount.
const VELIN_ACCOUNT_PAID: i64 = 3;
// InboxRuleType 0..5 and EmailSignatureType 0..2 in tutanota/Utils.ts.
const VELIN_RULE_TYPES: [&str; 6] = ["0", "1", "2", "3", "4", "5"];

#[uniffi::export]
impl MailFacade {
    pub async fn velin_mail_settings(&self) -> Result<VelinMailSettings, ApiCallError> {
        AssertUnwindSafe(async {
            let user = self.user_facade.get_user();
            let properties = self.crypto_entity_client.velin_tutanota_properties(&user.userGroup.group).await?;
            let info = self.velin_own_info(&user).await?;
            Ok(VelinMailSettings {
                signature_type: properties.emailSignatureType,
                custom_signature: properties.customEmailSignature,
                default_sender: properties.defaultSender,
                paid: user.accountType == VELIN_ACCOUNT_PAID,
                inbox_rules: properties.inboxRules.into_iter().map(|rule| VelinInboxRule {
                    id: rule._id.map(|id| id.as_str().to_owned()).unwrap_or_default(), rule_type: rule.r#type,
                    value: rule.value, target_folder: rule.targetFolder,
                    exclude_from_spam_filter: rule.excludeFromSpamFilter.unwrap_or(false),
                }).collect(),
                own_addresses: get_enabled_mail_addresses_for_group_info(&info),
                primary_address: info.mailAddress,
            })
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Settings read failed".into())))
    }

    /// Signature.ts: type 0 default, 1 custom, 2 none. The HTML must be sanitized by the caller.
    pub async fn velin_set_signature(&self, signature_type: i64, custom_signature: String) -> Result<(), ApiCallError> {
        use crate::element_value::ElementValue;
        AssertUnwindSafe(async {
            if !(0..=2).contains(&signature_type) { return Err(ApiCallError::internal("Invalid signature".into())) }
            let user = self.user_facade.get_user();
            let properties = self.crypto_entity_client.velin_tutanota_properties(&user.userGroup.group).await?;
            let mut changes = Vec::new();
            if properties.customEmailSignature != custom_signature {
                changes.push(VelinSettingsChange::Value { attribute: "customEmailSignature", value: ElementValue::String(custom_signature) });
            }
            if properties.emailSignatureType != signature_type {
                changes.push(VelinSettingsChange::Value { attribute: "emailSignatureType", value: ElementValue::Number(signature_type) });
            }
            self.velin_patch_properties(properties, changes).await
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Signature update failed".into())))
    }

    /// The default sender must be an enabled address of the user's own mailbox (MailSettingsViewer.ts).
    pub async fn velin_set_default_sender(&self, address: String) -> Result<(), ApiCallError> {
        use crate::element_value::ElementValue;
        AssertUnwindSafe(async {
            let user = self.user_facade.get_user();
            if !self.velin_own_addresses(&user).await?.contains(&address) { return Err(ApiCallError::internal("Invalid sender".into())) }
            let properties = self.crypto_entity_client.velin_tutanota_properties(&user.userGroup.group).await?;
            if properties.defaultSender.as_deref() == Some(address.as_str()) { return Ok(()) }
            let change = VelinSettingsChange::Value { attribute: "defaultSender", value: ElementValue::String(address) };
            self.velin_patch_properties(properties, vec![change]).await
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Default sender update failed".into())))
    }

    /// AddInboxRuleDialog.ts:92-114. The caller cleans the value and checks the target folder. A rule to Spam is
    /// always excluded from the spam filter. Returns the new rule's ID.
    pub async fn velin_add_inbox_rule(&self, rule_type: String, value: String, target_folder: IdTupleGenerated,
        exclude_from_spam_filter: bool) -> Result<String, ApiCallError> {
        use crate::entities::generated::tutanota::InboxRule;
        AssertUnwindSafe(async {
            if !VELIN_RULE_TYPES.contains(&rule_type.as_str()) || value.is_empty() || value.len() > 1024 {
                return Err(ApiCallError::internal("Invalid inbox rule".into()));
            }
            let user = self.user_facade.get_user();
            let properties = self.crypto_entity_client.velin_tutanota_properties(&user.userGroup.group).await?;
            // MailUtils.ts getExistingRuleForType.
            if properties.inboxRules.iter().any(|rule| rule.r#type == rule_type && rule.value == value) {
                return Err(ApiCallError::internal("Inbox rule exists".into()));
            }
            let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
            let id = crate::velin_settings::aggregate_id(&random);
            let rule = InboxRule { _id: Some(crate::CustomId(id.clone())), r#type: rule_type, value,
                excludeFromSpamFilter: Some(exclude_from_spam_filter), targetFolder: target_folder, _errors: Default::default() };
            self.velin_patch_properties(properties, vec![VelinSettingsChange::AddRules(vec![rule])]).await?;
            Ok(id)
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Inbox rule update failed".into())))
    }

    /// Removes one rule. A rule that is already gone changes nothing.
    pub async fn velin_remove_inbox_rule(&self, id: String) -> Result<(), ApiCallError> {
        AssertUnwindSafe(async {
            let user = self.user_facade.get_user();
            let properties = self.crypto_entity_client.velin_tutanota_properties(&user.userGroup.group).await?;
            if !properties.inboxRules.iter().any(|rule| rule._id.as_ref().map(|r| r.as_str()) == Some(id.as_str())) { return Ok(()) }
            self.velin_patch_properties(properties, vec![VelinSettingsChange::Remove { association: "inboxRules", ids: vec![id] }]).await
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Inbox rule update failed".into())))
    }

    /// OwnMailAddressNameChanger.ts:19-30 for the user's own mailbox. An empty list first gets every enabled address
    /// with the legacy name, as MailboxModel.ts migrateFromOldSenderName does. Velin does not create MailboxProperties.
    pub async fn velin_set_sender_name(&self, address: String, name: String) -> Result<(), ApiCallError> {
        use crate::element_value::ElementValue;
        use crate::entities::generated::tutanota::{MailAddressProperties, MailboxProperties};
        AssertUnwindSafe(async {
            let user = self.user_facade.get_user();
            let info = self.velin_own_info(&user).await?;
            let own = get_enabled_mail_addresses_for_group_info(&info);
            if !own.contains(&address) || name.len() > 256 { return Err(ApiCallError::internal("Invalid sender".into())) }
            let group = self.velin_own_mail_group(&user).await?;
            let root: MailboxGroupRoot = self.crypto_entity_client.load(&group).await?;
            if root._id.as_ref() != Some(&group) { return Err(ApiCallError::internal("Invalid sender mailbox".into())) }
            let Some(properties_id) = root.mailboxProperties else { return Err(ApiCallError::internal("No mailbox properties".into())) };
            let properties: MailboxProperties = self.crypto_entity_client.load(&properties_id).await?;
            if properties._id.as_ref() != Some(&properties_id) || !properties._errors.is_empty()
                || properties.mailAddressProperties.iter().any(|p| !p._errors.is_empty()) {
                return Err(ApiCallError::internal("Sender decryption failed".into()));
            }
            let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
            let new = |mail_address: String, sender_name: String| MailAddressProperties {
                _id: Some(crate::CustomId(crate::velin_settings::aggregate_id(&random))), mailAddress: mail_address,
                senderName: sender_name, _errors: Default::default() };
            let change = match properties.mailAddressProperties.iter().find(|p| p.mailAddress == address) {
                Some(existing) if existing.senderName == name => return Ok(()),
                Some(existing) => VelinSettingsChange::NestedValue { association: "mailAddressProperties",
                    aggregate: existing._id.as_ref().map(|id| id.as_str().to_owned()).ok_or_else(|| ApiCallError::internal("Invalid sender".into()))?,
                    attribute: "senderName", value: ElementValue::String(name) },
                None if properties.mailAddressProperties.is_empty() => VelinSettingsChange::AddSenderNames(own.iter()
                    .map(|a| new(a.clone(), if *a == address { name.clone() } else { info.name.clone() })).collect()),
                None => VelinSettingsChange::AddSenderNames(vec![new(address, name)]),
            };
            let mut properties = properties;
            let aead = self.velin_service_encryption_scheme().await? == crate::user_facade::VelinEncryptionScheme::Aead;
            if aead && properties._kdfNonce.is_none() {
                properties._kdfNonce = Some(self.velin_element_kdf_nonce(&properties_id, 1195).await?);
            }
            self.crypto_entity_client.velin_patch_settings(properties, aead, vec![change]).await
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::internal("Sender name update failed".into())))
    }
}

use crate::velin_settings::VelinSettingsChange;

impl MailFacade {
    async fn velin_patch_properties(&self, properties: crate::entities::generated::tutanota::TutanotaProperties,
        changes: Vec<VelinSettingsChange>) -> Result<(), ApiCallError> {
        if changes.is_empty() { return Ok(()) }
        let mut properties = properties;
        let aead = self.velin_service_encryption_scheme().await? == crate::user_facade::VelinEncryptionScheme::Aead;
        if aead && properties._kdfNonce.is_none() {
            let id = properties._id.clone().ok_or_else(|| ApiCallError::internal("Invalid settings".into()))?;
            properties._kdfNonce = Some(self.velin_element_kdf_nonce(&id, 216).await?);
        }
        self.crypto_entity_client.velin_patch_settings(properties, aead, changes).await
    }

    // EntityRestClient.ts:887-910 for an element instance, whose ID has no list. The server keeps the first nonce.
    async fn velin_element_kdf_nonce(&self, id: &GeneratedId, type_id: i64) -> Result<Vec<u8>, ApiCallError> {
        use crate::entities::generated::sys::{InstanceKdfNonce, TypeInfo, UpdateKdfNoncePostIn};
        use crate::services::generated::sys::UpdateKdfNonceService;
        let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
        let input = UpdateKdfNoncePostIn { _format: 0, instanceKdfNonce: InstanceKdfNonce {
            _id: Some(velin_aggregate_id()), instanceList: None, instanceId: Some(id.clone()),
            kdfNonce: random.generate_random_array::<{ crate::velin_entity_patch::KDF_NONCE_LENGTH }>().to_vec(),
            instanceCustomId: None,
            typeInfo: TypeInfo { _id: Some(velin_aggregate_id()), application: "tutanota".into(), typeId: type_id },
        } };
        let nonce = self.service_executor.post::<UpdateKdfNonceService>(input, Default::default()).await?.kdfNonce;
        if nonce.len() != crate::velin_entity_patch::KDF_NONCE_LENGTH { return Err(ApiCallError::internal("Invalid KDF nonce".into())) }
        Ok(nonce)
    }

    /// The mail group whose addresses live in the user's own GroupInfo (velin_sender_info_id).
    async fn velin_own_mail_group(&self, user: &crate::entities::generated::sys::User) -> Result<GeneratedId, ApiCallError> {
        for membership in user.memberships.iter().filter(|m| m.group_type() == GroupType::Mail) {
            let group: Group = self.crypto_entity_client.load(&membership.group).await?;
            if group._id.as_ref() != Some(&membership.group) { return Err(ApiCallError::internal("Invalid sender group".into())) }
            if velin_sender_info_id(&group, user, membership) == Some(&user.userGroup.groupInfo) { return Ok(membership.group.clone()) }
        }
        Err(ApiCallError::internal("No own mailbox".into()))
    }

    async fn velin_own_addresses(&self, user: &crate::entities::generated::sys::User) -> Result<Vec<String>, ApiCallError> {
        Ok(get_enabled_mail_addresses_for_group_info(&self.velin_own_info(user).await?))
    }

    async fn velin_own_info(&self, user: &crate::entities::generated::sys::User) -> Result<GroupInfo, ApiCallError> {
        let info: GroupInfo = self.crypto_entity_client.load(&user.userGroup.groupInfo).await?;
        if info._id.as_ref() != Some(&user.userGroup.groupInfo) || !info._errors.is_empty() {
            return Err(ApiCallError::internal("Sender decryption failed".into()));
        }
        Ok(info)
    }
}

#[cfg(test)]
mod velin_settings_facade_tests {
    use super::*;
    use crate::entities::generated::sys::{GroupMembership, UpdateKdfNoncePostOut, User};
    use crate::entities::generated::tutanota::{InboxRule, MailboxProperties, TutanotaProperties};
    use crate::crypto_entity_client::MockCryptoEntityClient;
    use crate::services::generated::sys::UpdateKdfNonceService;
    use crate::services::service_executor::MockResolvingServiceExecutor;
    use crate::user_facade::{MockUserFacade, VelinEncryptionScheme};
    use crate::util::test_utils::create_test_entity;

    fn user(scheme: VelinEncryptionScheme) -> MockUserFacade {
        let mut user: User = create_test_entity();
        user._id = Some("user".to_owned().into());
        user.memberships = vec![GroupMembership { groupType: Some(GroupType::Mail as i64), ..create_test_entity() }];
        let mut users = MockUserFacade::default();
        users.expect_get_user().return_const(Arc::new(user));
        users.expect_velin_encryption_scheme().return_const(Some(scheme));
        users
    }

    fn properties(nonce: Option<Vec<u8>>) -> TutanotaProperties {
        TutanotaProperties { _id: Some("props".to_owned().into()), _kdfNonce: nonce, emailSignatureType: 0, customEmailSignature: "old".into(),
            inboxRules: vec![InboxRule { _id: Some(crate::CustomId("rule-a".into())), r#type: "0".into(), value: "a@example.com".into(),
                excludeFromSpamFilter: Some(false), targetFolder: IdTupleGenerated::new("l".to_owned().into(), "f".to_owned().into()),
                _errors: Default::default() }],
            ..create_test_entity() }
    }

    fn info(client: &mut MockCryptoEntityClient) {
        client.expect_load::<GroupInfo, IdTupleGenerated>().returning(|id| Ok(GroupInfo { _id: Some(id.clone()), name: "Legacy".into(),
            mailAddress: Some("primary@example.invalid".into()), mailAddressAliases: vec![crate::entities::generated::sys::MailAddressAlias {
                mailAddress: "alias@example.invalid".into(), enabled: true, ..create_test_entity() }], ..create_test_entity() }));
    }

    // EntityRestClient.ts:887-910 with an element ID: no list, the instance ID and TutanotaProperties' type ID.
    #[tokio::test]
    async fn velin_aead_settings_first_store_a_kdf_nonce_and_patch_only_changes() {
        let mut client = MockCryptoEntityClient::default();
        client.expect_velin_tutanota_properties().returning(|_| Ok(properties(None)));
        client.expect_velin_patch_settings::<TutanotaProperties>()
            .withf(|p, aead, changes| *aead && p._kdfNonce == Some(vec![7; 32]) && changes.len() == 1
                && matches!(&changes[0], VelinSettingsChange::Value { attribute: "customEmailSignature", .. }))
            .times(1).returning(|_, _, _| Ok(()));
        let mut executor = MockResolvingServiceExecutor::default();
        executor.expect_post::<UpdateKdfNonceService>()
            .withf(|input, _| {
                let nonce = &input.instanceKdfNonce;
                nonce.instanceList.is_none() && nonce.instanceId.as_ref().map(|id| id.as_str()) == Some("props")
                    && nonce.typeInfo.typeId == 216 && nonce.kdfNonce.len() == 32
            })
            .times(1).returning(|_, _| Ok(UpdateKdfNoncePostOut { _format: 0, kdfNonce: vec![7; 32] }));
        let facade = MailFacade::new(Arc::new(client), Arc::new(user(VelinEncryptionScheme::Aead)), Arc::new(executor));
        facade.velin_set_signature(0, "new".into()).await.unwrap();
    }

    #[tokio::test]
    async fn velin_inbox_rules_refuse_bad_input_and_duplicates_without_writes() {
        let mut client = MockCryptoEntityClient::default();
        client.expect_velin_tutanota_properties().returning(|_| Ok(properties(Some(vec![1; 32]))));
        client.expect_velin_patch_settings::<TutanotaProperties>()
            .withf(|_, aead, changes| !*aead && matches!(&changes[0], VelinSettingsChange::Remove { association: "inboxRules", ids } if ids == &vec!["rule-a".to_owned()]))
            .times(1).returning(|_, _, _| Ok(()));
        let facade = MailFacade::new(Arc::new(client), Arc::new(user(VelinEncryptionScheme::AesCbc)),
            Arc::new(MockResolvingServiceExecutor::default()));
        let target = IdTupleGenerated::new("l".to_owned().into(), "f".to_owned().into());
        assert!(facade.velin_add_inbox_rule("6".into(), "x".into(), target.clone(), false).await.is_err());
        assert!(facade.velin_add_inbox_rule("0".into(), "".into(), target.clone(), false).await.is_err());
        assert!(facade.velin_add_inbox_rule("0".into(), "a@example.com".into(), target, false).await.is_err());
        assert!(facade.velin_set_signature(3, String::new()).await.is_err());
        facade.velin_remove_inbox_rule("gone".into()).await.unwrap();
        facade.velin_remove_inbox_rule("rule-a".into()).await.unwrap();
    }

    // MailboxModel.ts migrateFromOldSenderName: an empty list gets every enabled address, the edited one renamed.
    #[tokio::test]
    async fn velin_first_sender_name_migrates_every_address() {
        let mut client = MockCryptoEntityClient::default();
        info(&mut client);
        client.expect_load::<Group, GeneratedId>().returning(|id| Ok(Group { _id: Some(id.clone()), user: Some("user".to_owned().into()), ..create_test_entity() }));
        client.expect_load::<MailboxGroupRoot, GeneratedId>().returning(|id| Ok(MailboxGroupRoot {
            _id: Some(id.clone()), mailboxProperties: Some("mp".to_owned().into()), ..create_test_entity() }));
        client.expect_load::<MailboxProperties, GeneratedId>().returning(|id| Ok(MailboxProperties {
            _id: Some(id.clone()), mailAddressProperties: vec![], ..create_test_entity() }));
        client.expect_velin_patch_settings::<MailboxProperties>()
            .withf(|_, _, changes| match &changes[0] {
                VelinSettingsChange::AddSenderNames(items) => items.iter().map(|i| (i.mailAddress.as_str(), i.senderName.as_str())).collect::<Vec<_>>()
                    == vec![("alias@example.invalid", "Legacy"), ("primary@example.invalid", "New")] && items.iter().all(|i| i._id.is_some()),
                _ => false,
            })
            .times(1).returning(|_, _, _| Ok(()));
        let facade = MailFacade::new(Arc::new(client), Arc::new(user(VelinEncryptionScheme::AesCbc)),
            Arc::new(MockResolvingServiceExecutor::default()));
        assert!(facade.velin_set_sender_name("shared@example.invalid".into(), "X".into()).await.is_err());
        facade.velin_set_sender_name("primary@example.invalid".into(), "New".into()).await.unwrap();
    }
}

#[cfg(test)]
mod velin_external_send_tests {
    use super::*;
    use crate::crypto_entity_client::{MockCryptoEntityClient, VelinExternalKeys};
    use crate::entities::generated::{sys::{ExternalUserReference, GroupMembership, PublicKeyGetIn, PublicKeyGetOut, User},
        tutanota::{ConversationEntry, ExternalUserData, InternalRecipientKeyData, MailAddress, MailDetails, Recipients, SendDraftData,
            SendDraftReturn, TutanotaFile}};
    use crate::services::{service_executor::MockResolvingServiceExecutor,
        generated::{sys::{IdentityKeyService, PublicKeyService}, tutanota::{ExternalUserService, SendDraftService}}};
    use crate::user_facade::MockUserFacade;
    use crate::util::test_utils::create_test_entity;
    use crate::velin_session_transfer::velin_session_transfer_tests::{TestRng, provider};
    use crypto_primitives::{key::GenericAesKey, randomizer_facade::RandomizerFacade, versioned::Versioned};
    use std::sync::Mutex;

    struct Trust;
    #[async_trait::async_trait]
    impl VelinIdentityTrustStore for Trust {
        async fn load(&self, _: String) -> Result<Option<VelinTrustedIdentity>, ApiCallError> { Ok(None) }
        async fn trust_on_first_use(&self, _: String, identity: VelinTrustedIdentity) -> Result<VelinTrustedIdentity, ApiCallError> { Ok(identity) }
    }
    const PASSWORD: &str = "correct horse battery staple";
    fn id(list: &str, name: &str) -> IdTupleGenerated { IdTupleGenerated::new(list.to_owned().into(), name.to_owned().into()) }
    fn hex(vector: &serde_json::Value, name: &str) -> Vec<u8> { const_hex::decode(vector[name].as_str().unwrap()).unwrap() }
    fn versioned(vector: &serde_json::Value, name: &str) -> crypto_primitives::versioned::VersionedAesKey {
        Versioned::new(GenericAesKey::from_bytes(&hex(vector, &format!("{name}Hex"))).unwrap(), vector[format!("{name}Version")].as_u64().unwrap())
    }
    fn wire<T: Entity + serde::Serialize>(data: T, ids: &RandomizerFacade) -> String {
        let models = provider(false);
        let parsed = crate::instance_mapper::InstanceMapper::new(models.clone()).serialize_entity(data).unwrap();
        let model = models.resolve_client_type_ref(&T::type_ref()).unwrap();
        let mapped = crate::velin_session_transfer::assign_ids(&models, model, &parsed, ids).unwrap();
        let raw = crate::json_serializer::JsonSerializer::new(models).serialize(&T::type_ref(), mapped).unwrap();
        String::from_utf8(crate::velin_session_transfer::wire_json(&raw).unwrap()).unwrap()
    }
    fn user(shared: bool) -> MockUserFacade {
        let mut user = MockUserFacade::default();
        let mut memberships = vec![GroupMembership { group: "group".to_owned().into(), groupType: Some(GroupType::Mail as i64), ..create_test_entity() }];
        if shared {
            memberships.push(GroupMembership { group: "shared".to_owned().into(), groupType: Some(GroupType::Mail as i64),
                groupInfo: id("info", "shared"), ..create_test_entity() });
        }
        user.expect_get_user().return_const(Arc::new(User { _id: Some("user".to_owned().into()), memberships,
            userGroup: GroupMembership { group: "user-group".to_owned().into(), groupInfo: id("info", "user"), ..create_test_entity() }, ..create_test_entity() }));
        user.expect_get_user_group_id().return_const(GeneratedId::from("user-group".to_owned()));
        user
    }
    /// A draft from self@tuta.com, or from the shared mailbox's shared@tuta.com, to the given addresses.
    fn client(confidential: bool, shared: bool, to: &[&str]) -> MockCryptoEntityClient {
        let mut client = MockCryptoEntityClient::default();
        let sender = if shared { "shared@tuta.com" } else { "self@tuta.com" };
        let mail = Mail { _id: Some(id("test-mail-list", "test-draft")), mailDetailsDraft: Some(id("details", "details")), confidential,
            method: 0, replyType: 0, _ownerGroup: Some((if shared { "shared" } else { "group" }).to_owned().into()),
            conversationEntry: id("conversation", "entry"), attachments: vec![id("file-list", "file")],
            sender: MailAddress { address: sender.into(), name: "Self Sender".into(), ..create_test_entity() }, ..create_test_entity() };
        client.expect_velin_draft_mail().return_once(move |_| Ok(mail));
        client.expect_load::<ConversationEntry, IdTupleGenerated>().returning(|id| Ok(ConversationEntry { _id: Some(id.clone()), ..create_test_entity() }));
        client.expect_load::<Group, GeneratedId>().returning(|id| Ok(Group { _id: Some(id.clone()),
            user: (id.as_str() == "group").then(|| "user".to_owned().into()), ..create_test_entity() }));
        client.expect_load::<GroupInfo, IdTupleGenerated>().returning(|id| Ok(GroupInfo { _id: Some(id.clone()),
            mailAddress: Some((if id.element_id.as_str() == "shared" { "shared@tuta.com" } else { "self@tuta.com" }).into()), ..create_test_entity() }));
        let to: Vec<_> = to.iter().map(|address| MailAddress { address: (*address).into(), ..create_test_entity() }).collect();
        client.expect_velin_draft_details().return_once(move |_| Ok(MailDetails {
            recipients: Recipients { toRecipients: to, ..create_test_entity() }, replyTos: vec![], ..create_test_entity() }));
        client
    }
    fn services(posts: usize) -> MockResolvingServiceExecutor {
        let mut services = MockResolvingServiceExecutor::default();
        services.expect_get::<PublicKeyService>().returning(|input: PublicKeyGetIn, _| if input.identifier.ends_with("@tuta.com") {
            Ok(PublicKeyGetOut { _format: 0, pubKeyVersion: 0, pubEccKey: None, pubKyberKey: None, signature: None,
                pubRsaKey: Some(crypto_primitives::compatibility_test_utils::get_compatibility_test_data().rsa_encryption_tests.remove(0).public_key) })
        } else { Err(ApiCallError::ServerResponseError { source: HttpError::NotFoundError }) });
        services.expect_get::<IdentityKeyService>().returning(|_, _| Err(ApiCallError::ServerResponseError { source: HttpError::NotFoundError }));
        if posts == 0 {
            services.expect_post::<ExternalUserService>().never();
            services.expect_post::<SendDraftService>().never();
        }
        services
    }
    fn options(password: Option<&str>, send_at_millis: Option<u64>, allow_undo: bool) -> VelinSendOptions {
        VelinSendOptions { passwords: password.map(|p| VelinExternalPassword { address: " Outside@Example.com ".into(), password: p.into() })
            .into_iter().collect(), send_at_millis, allow_undo }
    }
    fn facade(client: MockCryptoEntityClient, user: MockUserFacade, services: MockResolvingServiceExecutor) -> MailFacade {
        let facade = MailFacade::new(Arc::new(client), Arc::new(user), Arc::new(services));
        facade.velin_set_identity_trust_store(Arc::new(Trust));
        facade
    }

    #[tokio::test]
    async fn velin_external_send_vectors_match_release_mail_facade_wire_bytes() {
        let fixtures: serde_json::Value = serde_json::from_str(include_str!("velin_externals.json")).unwrap();
        for vector in fixtures["vectors"].as_array().unwrap() {
            let seed = vector["seed"].as_str().unwrap();
            let confidential = vector["confidential"].as_bool().unwrap();
            let mut client = client(confidential, false, &["friend@tuta.com", "outside@example.com"]);
            let (session, file) = (hex(vector, "sessionKeyHex"), hex(vector, "fileKeyHex"));
            client.expect_velin_send_plaintext_setting().return_once(|_| Ok(false));
            client.expect_velin_send_mail_key().return_once(move |_| Ok(GenericAesKey::from_bytes(&session).unwrap()));
            client.expect_velin_draft_file().returning(|id| Ok(TutanotaFile { _id: Some(id.clone()), ..create_test_entity() }));
            client.expect_velin_file_key().return_once(move |_| Ok(GenericAesKey::from_bytes(&file).unwrap()));
            client.expect_velin_send_recipient_key().returning(|_, _, _, address| Ok(InternalRecipientKeyData { _id: None,
                mailAddress: address, pubEncBucketKey: vec![11; 256], recipientKeyVersion: 0, senderKeyVersion: None, protocolVersion: 0 }));
            client.expect_velin_external_reference().returning(|_, _| Ok(None));
            let mail_key = versioned(vector, "mailGroupKey");
            client.expect_velin_draft_owner_key().returning(move |group, version| {
                assert_eq!((group.as_str(), version), ("group", None));
                Ok(mail_key.clone())
            });
            let mut user = user(false);
            user.expect_get_current_user_group_key().return_const(Some(versioned(vector, "userGroupKey")));
            let ids = Arc::new(RandomizerFacade::from_core(TestRng::new(&format!("{seed}-ids"), 0)));
            let posts = Arc::new(Mutex::new(Vec::new()));
            let mut services = services(1);
            let (ids_external, posts_external) = (ids.clone(), posts.clone());
            services.expect_post::<ExternalUserService>().returning(move |data: ExternalUserData, params| {
                assert!(params.velin_send);
                posts_external.lock().unwrap().push(("ExternalUserService", wire(data, &ids_external)));
                Ok(())
            });
            let (ids_send, posts_send) = (ids.clone(), posts.clone());
            services.expect_post::<SendDraftService>().times(1).returning(move |data: SendDraftData, _| {
                posts_send.lock().unwrap().push(("SendDraftService", wire(data, &ids_send)));
                Ok(SendDraftReturn { sendJob: Some(id("send-job-list", "send-job")), ..create_test_entity() })
            });
            let random = RandomizerFacade::from_core(TestRng::new(seed, 0));
            let send_at = vector["sendAtMillis"].as_str().map(|millis| millis.parse().unwrap());
            let receipt = facade(client, user, services).velin_send_draft_with(id("test-mail-list", "test-draft"),
                options(Some(vector["password"].as_str().unwrap()), send_at, vector["allowUndo"].as_bool().unwrap()), &random).await.unwrap();
            assert_eq!(receipt.send_job, Some(id("send-job-list", "send-job")));
            let expected: Vec<_> = vector["posts"].as_array().unwrap().iter()
                .map(|post| (post["service"].as_str().unwrap(), post["wireJson"].as_str().unwrap().to_owned())).collect();
            let actual: Vec<_> = posts.lock().unwrap().iter().map(|(service, json)| (*service, json.clone())).collect();
            assert_eq!(actual, expected, "{seed}");
        }
    }

    #[tokio::test]
    async fn velin_external_password_and_shared_sender_block_before_any_post() {
        for (shared, password, reason) in [(false, None, 2), (false, Some("   "), 2), (true, Some(PASSWORD), 3)] {
            let facade = facade(client(true, shared, &["outside@example.com"]), user(shared), services(0));
            let result = facade.velin_send_draft(id("test-mail-list", "test-draft"), options(password, None, false)).await;
            assert!(matches!(result, Err(ApiCallError::VelinSendBlocked { reason: actual, ref indices }) if actual == reason && indices == &vec![0]),
                "{shared} {password:?}");
        }
    }

    #[tokio::test]
    async fn velin_existing_external_user_gets_password_and_bucket_keys_only_they_open() {
        let user_key = Versioned::new(GenericAesKey::from_bytes(&[31; 32]).unwrap(), 2);
        let mail_key = Versioned::new(GenericAesKey::from_bytes(&[37; 32]).unwrap(), 5);
        let mut client = client(true, false, &["outside@example.com"]);
        client.expect_velin_send_plaintext_setting().return_once(|_| Ok(false));
        client.expect_velin_send_mail_key().return_once(|_| Ok(GenericAesKey::from_bytes(&[19; 32]).unwrap()));
        client.expect_velin_draft_file().returning(|id| Ok(TutanotaFile { _id: Some(id.clone()), ..create_test_entity() }));
        client.expect_velin_file_key().return_once(|_| Ok(GenericAesKey::from_bytes(&[23; 32]).unwrap()));
        client.expect_velin_external_reference().times(1).returning(|group, address| {
            assert_eq!((group.as_str(), address), ("user-group", "outside@example.com"));
            Ok(Some(ExternalUserReference { user: "external-user".to_owned().into(), userGroup: "external-group".to_owned().into(), ..create_test_entity() }))
        });
        let keys = VelinExternalKeys { user: user_key.clone(), mail: mail_key.clone() };
        client.expect_velin_external_keys().times(1).return_once(move |_, _| Ok(keys));
        let mut services = services(1);
        services.expect_post::<ExternalUserService>().never();
        services.expect_post::<SendDraftService>().times(1).return_once(move |data: SendDraftData, _| {
            let [recipient] = data.secureExternalRecipientKeyData.as_slice() else { panic!("one external recipient") };
            let salt: [u8; 16] = recipient.salt.clone().unwrap().try_into().unwrap();
            let (password_key, verifier) = velin_password_key(PASSWORD, salt);
            assert_eq!(recipient.passwordVerifier, verifier);
            assert_eq!(recipient.saltHash.as_deref(), Some(crate::crypto::sha256(&salt).as_slice()));
            assert_eq!((recipient.kdfVersion, recipient.ownerKeyVersion, recipient.userGroupKeyVersion), (1, 5, 2));
            assert_eq!(password_key.decrypt_aes_key(recipient.pwEncCommunicationKey.as_ref().unwrap()).unwrap().as_bytes(), user_key.object.as_bytes());
            assert!(GenericAesKey::from_bytes(&[1; 32]).unwrap().decrypt_aes_key(recipient.pwEncCommunicationKey.as_ref().unwrap()).is_err());
            let bucket = mail_key.object.decrypt_aes_key(&recipient.ownerEncBucketKey).unwrap();
            assert_eq!(bucket.decrypt_aes_key(data.bucketEncMailSessionKey.as_ref().unwrap()).unwrap().as_bytes(), &[19; 32]);
            assert!(data.mailSessionKey.is_none() && data.sessionEncEncryptionAuthStatus.is_none());
            assert_eq!(data.senderNameUnencrypted.as_deref(), Some("Self Sender"));
            assert!(data.attachmentKeyData[0].fileSessionKey.is_none());
            Ok(SendDraftReturn { sendJob: None, ..create_test_entity() })
        });
        let receipt = facade(client, user(false), services).velin_send_draft(id("test-mail-list", "test-draft"),
            options(Some(PASSWORD), None, false)).await.unwrap();
        assert!(receipt.send_job.is_none());
    }

    #[test]
    fn velin_external_group_keys_open_only_with_the_admin_key() {
        let admin = GenericAesKey::from_bytes(&[41; 32]).unwrap();
        let key = GenericAesKey::from_bytes(&[43; 32]).unwrap();
        let random = RandomizerFacade::from_core(TestRng::new("velin-open-group-key", 0));
        let group = Group { adminGroupEncGKey: Some(velin_wrap(&admin, &key, &random)), groupKeyVersion: 3, ..create_test_entity() };
        let opened = crate::crypto_entity_client::velin_open_group_key(&admin, &group).unwrap();
        assert_eq!((opened.object.as_bytes(), opened.version), (key.as_bytes(), 3));
        assert!(crate::crypto_entity_client::velin_open_group_key(&GenericAesKey::from_bytes(&[1; 32]).unwrap(), &group).is_err());
        assert!(crate::crypto_entity_client::velin_open_group_key(&admin, &Group { adminGroupEncGKey: None, ..group }).is_err());
    }

    #[tokio::test]
    async fn velin_cancel_send_deletes_the_send_job_or_the_schedule() {
        use crate::entities::generated::tutanota::SendDraftDeleteIn;
        for job in [None, Some(id("send-job-list", "send-job"))] {
            let mut services = MockResolvingServiceExecutor::default();
            let expected = job.clone();
            services.expect_delete::<SendDraftService>().times(1).return_once(move |data: SendDraftDeleteIn, _| {
                assert_eq!((data.mail, data.sendJob), (id("test-mail-list", "test-draft"), expected));
                Ok(())
            });
            let facade = MailFacade::new(Arc::new(MockCryptoEntityClient::default()), Arc::new(MockUserFacade::default()), Arc::new(services));
            facade.velin_cancel_send(id("test-mail-list", "test-draft"), job).await.unwrap();
        }
    }
}

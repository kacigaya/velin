/// MailFacade.ts:809 createSendDraftData: the nested parameters repeat every top-level field.
fn velin_send_data(parameters: crate::entities::generated::tutanota::SendDraftParameters, send_at: Option<crate::date::DateTime>,
    allow_undo: bool) -> crate::entities::generated::tutanota::SendDraftData {
    let p = parameters.clone();
    crate::entities::generated::tutanota::SendDraftData { _format: 0, language: p.language, mail: p.mail, mailSessionKey: p.mailSessionKey,
        bucketEncMailSessionKey: p.bucketEncMailSessionKey, senderNameUnencrypted: p.senderNameUnencrypted, plaintext: p.plaintext,
        calendarMethod: p.calendarMethod, sessionEncEncryptionAuthStatus: p.sessionEncEncryptionAuthStatus, sendAt: send_at, allowUndo: allow_undo,
        internalRecipientKeyData: p.internalRecipientKeyData, secureExternalRecipientKeyData: p.secureExternalRecipientKeyData,
        symEncInternalRecipientKeyData: p.symEncInternalRecipientKeyData, attachmentKeyData: p.attachmentKeyData, parameters: Some(parameters) }
}

enum VelinSendTarget { Internal(String, crate::entities::generated::sys::PublicKeyGetOut), External(String, zeroize::Zeroizing<String>) }

#[uniffi::export]
impl MailFacade {
    pub async fn velin_send_draft(&self, id: IdTupleGenerated, options: VelinSendOptions) -> Result<VelinSendReceipt, ApiCallError> {
        let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
        self.velin_send_draft_with(id, options, &random).await
    }
}

impl MailFacade {
    /// MailFacade.ts:747 sendDraft. Random draws follow the release order, so the vectors match byte for byte.
    async fn velin_send_draft_with(&self, id: IdTupleGenerated, options: VelinSendOptions,
        random: &crypto_primitives::randomizer_facade::RandomizerFacade) -> Result<VelinSendReceipt, ApiCallError> {
        use crate::entities::generated::tutanota::{AttachmentKeyData, ConversationEntry, SendDraftParameters};
        use crate::services::{generated::tutanota::SendDraftService, ExtraServiceParams};
        use crypto_primitives::aes::{Aes256Key, InitializationVector};
        AssertUnwindSafe(async {
            // Validate the authenticated persisted draft. Never trust composer type flags or cached public keys.
            let mail = self.crypto_entity_client.velin_draft_mail(&id).await?;
            if mail.sendAt.is_some() { return Err(ApiCallError::VelinSendUnsupported { reason: 1 }) }
            if mail.attachments.len() > 100 { return Err(ApiCallError::VelinSendUnsupported { reason: 3 }) }
            let conversation: ConversationEntry = self.crypto_entity_client.load(&mail.conversationEntry).await?;
            if conversation._id.as_ref() != Some(&mail.conversationEntry) { return Err(ApiCallError::VelinRecipientInvalidKey) }
            // Replies and forwards thread on the server. A new mail has no previous entry.
            let new_mail = conversation.conversationType == 0 && conversation.previous.is_none();
            if !(new_mail || matches!(conversation.conversationType, 1 | 2)) || mail.replyType != 0 {
                return Err(ApiCallError::VelinSendUnsupported { reason: 4 });
            }
            if mail.method != 0 { return Err(ApiCallError::VelinSendUnsupported { reason: 7 }) }
            let group = self.velin_draft_sender_group(&mail.sender.address).await?;
            if mail._ownerGroup.as_ref() != Some(&group) { return Err(ApiCallError::VelinRecipientInvalidKey) }
            let details = self.crypto_entity_client.velin_draft_details(&mail).await?;
            if !details.replyTos.is_empty() { return Err(ApiCallError::VelinSendUnsupported { reason: 8 }) }
            let recipients: Vec<_> = details.recipients.toRecipients.iter().chain(&details.recipients.ccRecipients)
                .chain(&details.recipients.bccRecipients).collect();
            if recipients.is_empty() || recipients.len() > 1000 { return Err(ApiCallError::VelinSendBlocked { reason: 0, indices: vec![] }) }
            let user = self.user_facade.get_user();
            let own_mail = user.memberships.iter().find(|m| m.group_type() == GroupType::Mail)
                .ok_or(ApiCallError::VelinRecipientInvalidKey)?;
            let shared = own_mail.group != group;
            let sender = if shared { &group } else { &user.userGroup.group };
            let passwords: Vec<(String, zeroize::Zeroizing<String>)> = options.passwords.into_iter()
                .map(|p| (p.address.trim().to_lowercase(), zeroize::Zeroizing::new(p.password))).collect();
            let mut targets = Vec::new();
            if mail.confidential {
                if self.velin_trust.read().map_err(|_| ApiCallError::VelinRecipientInvalidKey)?.is_none() {
                    return Err(ApiCallError::VelinSendUnsupported { reason: 5 });
                }
                let (mut missing, mut mismatched, mut no_password, mut from_shared) = (Vec::new(), Vec::new(), Vec::new(), Vec::new());
                for (index, recipient) in recipients.iter().enumerate() {
                    let address = recipient.address.trim().to_lowercase();
                    if address == crate::tutanota_constants::SYSTEM_GROUP_MAIL_ADDRESS {
                        missing.push(index as u32); continue;
                    }
                    let (key, state) = self.velin_load_recipient_key(&address).await?;
                    if state == 2 { mismatched.push(index as u32); }
                    match key {
                        Some(key) => targets.push(VelinSendTarget::Internal(address, key)),
                        None if velin_tuta_address(&address) => missing.push(index as u32),
                        // A shared mailbox must not send to secure external recipients, as upstream.
                        None if shared => from_shared.push(index as u32),
                        None => match passwords.iter().find(|(a, p)| *a == address && !p.trim().is_empty()) {
                            Some((_, password)) => targets.push(VelinSendTarget::External(address, password.clone())),
                            None => no_password.push(index as u32),
                        },
                    }
                }
                for (reason, indices) in [(0, missing), (1, mismatched), (2, no_password), (3, from_shared)] {
                    if !indices.is_empty() { return Err(ApiCallError::VelinSendBlocked { reason, indices }) }
                }
            }
            drop(passwords);
            let plaintext = self.crypto_entity_client.velin_send_plaintext_setting(&user.userGroup.group).await?;
            let session_key = self.crypto_entity_client.velin_send_mail_key(&mail).await?;
            let bucket = crypto_primitives::key::GenericAesKey::from(Aes256Key::generate(random));
            let mut parameters = SendDraftParameters { _id: None, language: "en".into(), mail: id, mailSessionKey: None,
                bucketEncMailSessionKey: None, senderNameUnencrypted: None, plaintext, calendarMethod: false,
                sessionEncEncryptionAuthStatus: None, internalRecipientKeyData: vec![], secureExternalRecipientKeyData: vec![],
                symEncInternalRecipientKeyData: vec![], attachmentKeyData: Vec::with_capacity(mail.attachments.len()) };
            for file_id in &mail.attachments {
                let file = self.crypto_entity_client.velin_draft_file(file_id).await?;
                if file._id.as_ref() != Some(file_id) || !file._errors.is_empty() { return Err(ApiCallError::VelinRecipientInvalidKey) }
                let key = self.crypto_entity_client.velin_file_key(file).await?;
                // Non-confidential mail gives the server the plain file and mail keys, as upstream.
                let (plain, wrapped) = if mail.confidential { (None, Some(bucket.encrypt_key(&key, InitializationVector::generate(random)))) }
                    else { (Some(key.as_bytes().to_vec()), None) };
                parameters.attachmentKeyData.push(AttachmentKeyData { _id: None, file: file_id.clone(), fileSessionKey: plain, bucketEncFileSessionKey: wrapped });
            }
            if mail.confidential {
                // Release KeyEncryption always uses CBC+HMAC for a 256-bit bucket key, including AEAD accounts.
                parameters.bucketEncMailSessionKey = Some(bucket.encrypt_key(&session_key, InitializationVector::generate(random)));
                if targets.iter().any(|t| matches!(t, VelinSendTarget::External(..))) {
                    parameters.senderNameUnencrypted = Some(mail.sender.name.clone());
                }
                for target in targets {
                    match target {
                        VelinSendTarget::Internal(address, key) => parameters.internalRecipientKeyData.push(
                            self.crypto_entity_client.velin_send_recipient_key(key, bucket.clone(), sender, address).await?),
                        VelinSendTarget::External(address, password) => parameters.secureExternalRecipientKeyData.push(
                            self.velin_secure_external_recipient(random, &bucket, address, &password, &group).await?),
                    }
                }
                // MailFacade.ts:1031 isTutaCryptMail.
                let tuta_crypt = parameters.secureExternalRecipientKeyData.is_empty() && !parameters.internalRecipientKeyData.is_empty()
                    && parameters.internalRecipientKeyData.iter().all(|key| key.protocolVersion == crate::tutanota_constants::CryptoProtocolVersion::TutaCrypt as i64);
                if tuta_crypt {
                    parameters.sessionEncEncryptionAuthStatus = Some(session_key.encrypt_data(b"4", InitializationVector::generate(random))
                        .map_err(|_| ApiCallError::VelinRecipientInvalidKey)?);
                }
            } else {
                parameters.mailSessionKey = Some(session_key.as_bytes().to_vec());
            }
            let send_at = options.send_at_millis.map(crate::date::DateTime::from_millis);
            let data = velin_send_data(parameters, send_at, options.allow_undo);
            // A failed response may follow a successful send. Never retry this request automatically.
            let sent = self.service_executor.post::<SendDraftService>(data, ExtraServiceParams { velin_send: true, ..Default::default() }).await?;
            Ok(VelinSendReceipt { send_job: sent.sendJob })
        }).catch_unwind().await.unwrap_or_else(|_| Err(ApiCallError::VelinRecipientInvalidKey))
    }
}


/// Password for confidential mail to one address without Tuta keys. Velin never stores it.
#[derive(uniffi::Record)]
pub struct VelinExternalPassword {
    pub address: String,
    pub password: String,
}

/// MailFacade.ts:747 `sendAt` and `allowUndo`.
#[derive(uniffi::Record)]
pub struct VelinSendOptions {
    pub passwords: Vec<VelinExternalPassword>,
    pub send_at_millis: Option<u64>,
    pub allow_undo: bool,
}

/// The server's send job while it holds the mail for undo.
#[derive(uniffi::Record)]
pub struct VelinSendReceipt {
    pub send_job: Option<IdTupleGenerated>,
}

/// KdfType.Argon2id, the release DEFAULT_KDF_TYPE (Constants.ts:17).
const VELIN_KDF_ARGON2ID: i64 = 1;

/// KeyEncryption.encryptKey: an AES-256 key wraps with CBC+HMAC and a fresh IV, a legacy AES-128 key with a fixed IV and
/// no random bytes (SymmetricCipherFacade.ts:220).
fn velin_wrap(key: &crypto_primitives::key::GenericAesKey, target: &crypto_primitives::key::GenericAesKey,
    random: &crypto_primitives::randomizer_facade::RandomizerFacade) -> Vec<u8> {
    use crypto_primitives::{aes::InitializationVector, key::GenericAesKey};
    let iv = match key {
        GenericAesKey::Aes128(_) => InitializationVector::from_bytes(&[0; 16]).expect("16 bytes"),
        GenericAesKey::Aes256(_) => InitializationVector::generate(random),
    };
    key.encrypt_key(target, iv)
}

use crate::crypto_entity_client::VelinExternalKeys;

/// MailFacade.ts:1132 createExternalUser. Random draws follow the release order, so the vectors match byte for byte.
fn velin_external_user_data(random: &crypto_primitives::randomizer_facade::RandomizerFacade,
    internal_user: &crypto_primitives::versioned::VersionedAesKey, internal_mail: &crypto_primitives::versioned::VersionedAesKey,
    address: &str, password_key: &crypto_primitives::key::GenericAesKey, verifier: Vec<u8>,
) -> Result<(crate::entities::generated::tutanota::ExternalUserData, VelinExternalKeys), ApiCallError> {
    use crate::entities::generated::tutanota::{CreateExternalUserGroupData, ExternalUserData};
    use crypto_primitives::{aead_facade::AeadSubKeys, aes::{Aes256Key, InitializationVector}, key::GenericAesKey, versioned::Versioned};
    let fresh = || GenericAesKey::from(Aes256Key::generate(random));
    let (user, mail) = (Versioned::new(fresh(), 0), Versioned::new(fresh(), 0));
    let (user_info, mail_info, properties, mailbox) = (fresh(), fresh(), fresh(), fresh());
    let entropy: zeroize::Zeroizing<[u8; 32]> = zeroize::Zeroizing::new(random.generate_random_array());
    let entropy = user.object.encrypt_data(entropy.as_slice(), InitializationVector::generate(random))
        .map_err(|_| ApiCallError::VelinRecipientInvalidKey)?;
    let version = |value: u64| i64::try_from(value).map_err(|_| ApiCallError::VelinRecipientInvalidKey);
    let user_group_data = CreateExternalUserGroupData { _id: None, mailAddress: address.to_owned(),
        internalUserEncUserGroupKey: velin_wrap(&internal_user.object, &user.object, random),
        externalPwEncUserGroupKey: Vec::new(), internalUserGroupKeyVersion: version(internal_user.version)? };
    let user_group_data = CreateExternalUserGroupData { externalPwEncUserGroupKey: velin_wrap(password_key, &user.object, random), ..user_group_data };
    let user_enc_user_info = velin_wrap(&user.object, &user_info, random);
    let user_enc_mail = velin_wrap(&user.object, &mail.object, random);
    let user_enc_properties = velin_wrap(&user.object, &properties, random);
    let mail_enc_mail_info = velin_wrap(&mail.object, &mail_info, random);
    let mail_enc_mailbox = velin_wrap(&mail.object, &mailbox, random);
    let internal_mail_enc_user_info = velin_wrap(&internal_mail.object, &user_info, random);
    let internal_mail_enc_mail_info = velin_wrap(&internal_mail.object, &mail_info, random);
    // The internal mail group owns both GroupInfo instances, so their instance keys derive from its key.
    let user_info_nonce: [u8; 32] = random.generate_random_array();
    let user_info_instance = AeadSubKeys::derive_instance_key(internal_mail, &user_info_nonce);
    let user_enc_user_info_instance = velin_wrap(&user.object, &GenericAesKey::from(user_info_instance.object), random);
    let mail_info_nonce: [u8; 32] = random.generate_random_array();
    let mail_info_instance = AeadSubKeys::derive_instance_key(internal_mail, &mail_info_nonce);
    let mail_enc_mail_info_instance = velin_wrap(&mail.object, &GenericAesKey::from(mail_info_instance.object), random);
    let data = ExternalUserData { _format: 0, verifier, userGroupData: user_group_data, kdfVersion: VELIN_KDF_ARGON2ID,
        externalUserEncEntropy: entropy, externalUserEncUserGroupInfoSessionKey: user_enc_user_info,
        externalUserEncMailGroupKey: user_enc_mail, externalUserEncTutanotaPropertiesSessionKey: user_enc_properties,
        externalMailEncMailGroupInfoSessionKey: mail_enc_mail_info, externalMailEncMailBoxSessionKey: mail_enc_mailbox,
        internalMailEncUserGroupInfoSessionKey: internal_mail_enc_user_info, internalMailEncMailGroupInfoSessionKey: internal_mail_enc_mail_info,
        internalMailGroupKeyVersion: version(internal_mail.version)?,
        externalMailEncMailGroupInfoInstanceKey: Some(mail_enc_mail_info_instance), externalMailGroupInfoInstanceKeyVersion: Some(version(mail_info_instance.version)?),
        externalUserEncUserGroupInfoInstanceKey: Some(user_enc_user_info_instance), externalUserGroupInfoInstanceKeyVersion: Some(version(user_info_instance.version)?),
        externalUserGroupInfoKdfNonce: Some(user_info_nonce.to_vec()), externalMailGroupInfoKdfNonce: Some(mail_info_nonce.to_vec()) };
    Ok((data, VelinExternalKeys { user, mail }))
}

/// MailFacade.ts:976 password key and verifier: Argon2id over a fresh 128-bit salt, then SHA-256 of the key.
fn velin_password_key(password: &str, salt: [u8; 16]) -> (crypto_primitives::key::GenericAesKey, Vec<u8>) {
    let key = crate::crypto::generate_key_from_passphrase(password, salt);
    let verifier = crate::crypto::sha256(key.as_bytes());
    (key.into(), verifier)
}

/// MailFacade.ts:984 SecureExternalRecipientKeyData. The bucket key is wrapped with the external mail group key; the
/// password key wraps the external user group key, so only the password opens the mail.
fn velin_secure_external_data(random: &crypto_primitives::randomizer_facade::RandomizerFacade, address: String,
    bucket: &crypto_primitives::key::GenericAesKey, salt: [u8; 16], password_key: &crypto_primitives::key::GenericAesKey,
    verifier: Vec<u8>, keys: &VelinExternalKeys,
) -> Result<crate::entities::generated::tutanota::SecureExternalRecipientKeyData, ApiCallError> {
    let version = |value: u64| i64::try_from(value).map_err(|_| ApiCallError::VelinRecipientInvalidKey);
    let owner_enc_bucket = velin_wrap(&keys.mail.object, bucket, random);
    Ok(crate::entities::generated::tutanota::SecureExternalRecipientKeyData { _id: None, mailAddress: address,
        kdfVersion: VELIN_KDF_ARGON2ID, ownerEncBucketKey: owner_enc_bucket, ownerKeyVersion: version(keys.mail.version)?,
        passwordVerifier: verifier, salt: Some(salt.to_vec()), saltHash: Some(crate::crypto::sha256(&salt)),
        pwEncCommunicationKey: Some(velin_wrap(password_key, &keys.user.object, random)),
        userGroupKeyVersion: version(keys.user.version)? })
}

impl MailFacade {
    /// MailFacade.ts:970 external branch and :1054 getExternalGroupKeys: reuse the external user of this address, or
    /// create it with ExternalUserService.
    async fn velin_secure_external_recipient(&self, random: &crypto_primitives::randomizer_facade::RandomizerFacade,
        bucket: &crypto_primitives::key::GenericAesKey, address: String, password: &str, mail_group: &GeneratedId,
    ) -> Result<crate::entities::generated::tutanota::SecureExternalRecipientKeyData, ApiCallError> {
        use crate::services::{generated::tutanota::ExternalUserService, ExtraServiceParams};
        let salt: [u8; 16] = random.generate_random_array();
        let (password_key, verifier) = velin_password_key(password, salt);
        let user_group = self.user_facade.get_user_group_id();
        let keys = match self.crypto_entity_client.velin_external_reference(&user_group, &address).await? {
            Some(reference) => self.crypto_entity_client.velin_external_keys(reference, user_group).await?,
            None => {
                let internal_user = self.user_facade.get_current_user_group_key().ok_or(ApiCallError::VelinRecipientInvalidKey)?;
                let internal_mail = self.crypto_entity_client.velin_draft_owner_key(mail_group, None).await?;
                let (data, keys) = velin_external_user_data(random, &internal_user, &internal_mail, &address, &password_key, verifier.clone())?;
                self.service_executor.post::<ExternalUserService>(data, ExtraServiceParams { velin_send: true, ..Default::default() }).await?;
                keys
            },
        };
        velin_secure_external_data(random, address, bucket, salt, &password_key, verifier, &keys)
    }
}

#[uniffi::export]
impl MailFacade {
    /// MailFacade.ts:820 unscheduleMail without a send job, :831 undoSendMail with one. The server then stops delivery
    /// and returns the mail to Drafts.
    pub async fn velin_cancel_send(&self, mail: IdTupleGenerated, send_job: Option<IdTupleGenerated>) -> Result<(), ApiCallError> {
        use crate::entities::generated::tutanota::SendDraftDeleteIn;
        use crate::services::{generated::tutanota::SendDraftService, ExtraServiceParams};
        self.service_executor.delete::<SendDraftService>(SendDraftDeleteIn { _format: 0, mail, sendJob: send_job },
            ExtraServiceParams::default()).await
    }
}

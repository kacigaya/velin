/// The current external user and mail group keys (KeyLoaderFacade.ts:247 ExternalGroupKeys).
#[derive(Clone)]
pub struct VelinExternalKeys {
    pub user: crypto_primitives::versioned::VersionedAesKey,
    pub mail: crypto_primitives::versioned::VersionedAesKey,
}

/// KeyLoaderFacade.ts:257: a group key wrapped with its admin group key, in the group's current version.
pub(crate) fn velin_open_group_key(admin_key: &GenericAesKey, group: &crate::entities::generated::sys::Group)
    -> Result<crypto_primitives::versioned::VersionedAesKey, ApiCallError> {
    let wrapped = group.adminGroupEncGKey.as_ref().ok_or(ApiCallError::VelinRecipientInvalidKey)?;
    let key = admin_key.decrypt_aes_key(wrapped).map_err(|_| ApiCallError::VelinRecipientInvalidKey)?;
    Ok(Versioned::new(key, u64::try_from(group.groupKeyVersion).map_err(|_| ApiCallError::VelinRecipientInvalidKey)?))
}

impl CryptoEntityClient {
    /// MailFacade.ts:1060: the ExternalUserReference of a cleaned address in the user's GroupRoot, None when absent.
    pub async fn velin_external_reference(&self, user_group: &GeneratedId, address: &str)
        -> Result<Option<crate::entities::generated::sys::ExternalUserReference>, ApiCallError> {
        use crate::entities::generated::sys::{ExternalUserReference, GroupRoot, RootInstance};
        let model = self.entity_client.resolve_server_type_ref(&GroupRoot::type_ref())?;
        let id = crate::id::id_tuple::IdTupleCustom { list_id: user_group.clone(), element_id: model.root_id.clone() };
        let root: RootInstance = self.load(&id).await?;
        if root._id.as_ref() != Some(&id) { return Err(ApiCallError::VelinRecipientInvalidKey) }
        let group_root: GroupRoot = self.load(&root.reference).await?;
        if group_root._id.as_ref() != Some(&root.reference) { return Err(ApiCallError::VelinRecipientInvalidKey) }
        let id = crate::id::id_tuple::IdTupleCustom { list_id: group_root.externalUserReferences,
            element_id: crate::CustomId::from_custom_string(address) };
        match self.load::<ExternalUserReference, _>(&id).await {
            Ok(reference) if reference._id.as_ref() == Some(&id) => Ok(Some(reference)),
            Ok(_) => Err(ApiCallError::VelinRecipientInvalidKey),
            Err(ApiCallError::ServerResponseError { source: crate::rest_error::HttpError::NotFoundError }) => Ok(None),
            Err(error) => Err(error),
        }
    }

    /// KeyLoaderFacade.ts:247 getCurrentExternalGroupKeys: the user group key opens the external user group key, which
    /// opens the external mail group key, each in the admin key version the group records.
    pub async fn velin_external_keys(&self, reference: crate::entities::generated::sys::ExternalUserReference, user_group: GeneratedId)
        -> Result<VelinExternalKeys, ApiCallError> {
        use crate::entities::generated::sys::{Group, User};
        let invalid = |_| ApiCallError::VelinRecipientInvalidKey;
        let version = |value: Option<i64>| u64::try_from(value.unwrap_or(0)).map_err(|_| ApiCallError::VelinRecipientInvalidKey);
        let user: User = self.load(&reference.user).await?;
        if user._id.as_ref() != Some(&reference.user) { return Err(ApiCallError::VelinRecipientInvalidKey) }
        let mail_group = user.memberships.iter().find(|m| m.groupType == Some(crate::groups::GroupType::Mail as i64))
            .ok_or(ApiCallError::VelinRecipientInvalidKey)?.group.clone();
        let external_user: Group = self.load(&reference.userGroup).await?;
        let external_mail: Group = self.load(&mail_group).await?;
        if external_user._id.as_ref() != Some(&reference.userGroup) || external_mail._id.as_ref() != Some(&mail_group) {
            return Err(ApiCallError::VelinRecipientInvalidKey);
        }
        let internal = self.key_loader_facade.load_sym_group_key(&user_group, version(external_user.adminGroupKeyVersion)?, None).await.map_err(invalid)?;
        let user_key = velin_open_group_key(&internal, &external_user)?;
        let required = self.key_loader_facade.load_sym_group_key(&reference.userGroup, version(external_mail.adminGroupKeyVersion)?,
            Some(user_key.clone())).await.map_err(invalid)?;
        let mail_key = velin_open_group_key(&required, &external_mail)?;
        Ok(VelinExternalKeys { user: user_key, mail: mail_key })
    }
}

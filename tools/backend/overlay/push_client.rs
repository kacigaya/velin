    /// NativePushServiceApp.ts:130-133 loads the user's push identifiers to find this device's identifier. Only the
    /// unencrypted identifier value is read, so identifiers of other devices are never decrypted.
    pub async fn velin_push_identifier_exists(&self, list: &GeneratedId, identifier: &str) -> Result<bool, ApiCallError> {
        use crate::element_value::ElementValue;
        let type_ref = crate::entities::generated::sys::PushIdentifier::type_ref();
        let attribute = self.entity_client.resolve_client_type_ref(&type_ref)?.get_attribute_id_by_attribute_name("identifier")?;
        Ok(self.entity_client.load_all(&type_ref, list, crate::ListLoadDirection::ASC).await?.iter()
            .any(|parsed| matches!(parsed.get(&attribute), Some(ElementValue::String(value)) if value == identifier)))
    }

    /// EntityRestClient.ts:445-485 and getSubKeyInfoOnSetup (725-749): CBC wraps a new session key with the owner's
    /// current group key; AEAD derives the instance key from that group key and a new KDF nonce.
    pub async fn velin_setup_push_identifier(&self, mut instance: crate::entities::generated::sys::PushIdentifier,
        owner_key: crypto_primitives::versioned::VersionedAesKey, aead: bool) -> Result<(), ApiCallError> {
        use base64::Engine;
        use crate::element_value::ElementValue;
        let invalid = || ApiCallError::internal("Invalid push identifier".into());
        let type_ref = crate::entities::generated::sys::PushIdentifier::type_ref();
        let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
        instance._ownerKeyVersion = Some(i64::try_from(owner_key.version).map_err(|_| invalid())?);
        let parsed = if aead {
            let kdf_nonce = random.generate_random_array::<{ crate::velin_entity_patch::KDF_NONCE_LENGTH }>().to_vec();
            instance._kdfNonce = Some(kdf_nonce.clone());
            let model = self.entity_client.resolve_client_type_ref(&type_ref)?;
            let attribute = model.get_attribute_id_by_attribute_name("displayName")?;
            let mut parsed = self.instance_mapper.serialize_entity(instance).map_err(|_| invalid())?;
            let key = crate::velin_entity_patch::VelinValueKey::Instance { group_key: owner_key, kdf_nonce };
            let encrypted = crate::velin_entity_patch::patch_value(model, &attribute, parsed.get(&attribute).ok_or_else(invalid)?, Some(&key), &random)?;
            parsed.insert(attribute, ElementValue::Bytes(base64::prelude::BASE64_STANDARD.decode(encrypted).map_err(|_| invalid())?));
            parsed
        } else {
            let session_key: GenericAesKey = crypto_primitives::aes::Aes256Key::generate(&random).into();
            instance._ownerEncSessionKey = Some(crate::velin_session_transfer::wrap_session_key(&owner_key.object, &session_key, &random));
            self.serialize_entity(instance, Some(session_key))?
        };
        self.entity_client.create_instance(&type_ref, parsed, &self.instance_mapper).await?;
        Ok(())
    }


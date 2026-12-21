    /// EntityRestClient.ts getSubKeyInfoOnUpdate: CBC uses the instance's session key, AEAD the owner's current group
    /// key and the instance's KDF nonce. An AEAD instance without a nonce is refused.
    pub async fn velin_update_key<Instance: Entity + Serialize>(&self, instance: Instance, aead: bool)
        -> Result<crate::velin_entity_patch::VelinValueKey, ApiCallError> {
        use crate::element_value::ElementValue;
        let invalid = || ApiCallError::internal("Invalid settings patch".into());
        let model = self.entity_client.resolve_client_type_ref(&Instance::type_ref())?;
        let parsed = self.instance_mapper.serialize_entity(instance).map_err(|_| invalid())?;
        if !aead { return Ok(crate::velin_entity_patch::VelinValueKey::Session(self.velin_session_key(&parsed, model).await?)) }
        let field = |name: &str| model.get_attribute_id_by_attribute_name(name).ok().and_then(|id| parsed.get(&id).cloned());
        let (Some(ElementValue::IdGeneratedId(group)), Some(ElementValue::Bytes(kdf_nonce))) = (field("_ownerGroup"), field("_kdfNonce"))
            else { return Err(invalid()) };
        let group_key = self.key_loader_facade.get_current_sym_group_key(&group).await
            .map_err(|_| ApiCallError::internal("Group key load failed".into()))?;
        Ok(crate::velin_entity_patch::VelinValueKey::Instance { group_key, kdf_nonce })
    }

    /// EntityRestClient.ts:690-720 for an element instance such as TutanotaProperties.
    pub async fn velin_patch_element(&self, type_ref: &crate::TypeRef, id: &GeneratedId,
        patch: crate::entities::generated::sys::PatchList) -> Result<(), ApiCallError> {
        self.entity_client.velin_patch_path(type_ref, id.as_str().to_owned(), patch).await
    }

    /// Nested values another client patched with the instance key. They are blanked for the session-key pass.
    async fn velin_nested_instance_values(&self, type_model: &TypeModel, entity: &mut crate::element_value::ParsedEntity)
        -> Result<Vec<(crate::velin_settings::VelinNestedValue, crate::element_value::ElementValue)>, ApiCallError> {
        use crate::element_value::ElementValue;
        use crate::velin_settings::{blank_nested_value, decrypt_at, nested_bytes, nested_instance_key_values, nested_value_model};
        let resolve = |r: &crate::TypeRef| self.entity_client.resolve_server_type_ref(r).ok();
        let found = nested_instance_key_values(&resolve, type_model, entity);
        if found.is_empty() { return Ok(vec![]) }
        let field = |name: &str| type_model.get_attribute_id_by_attribute_name(name).ok().and_then(|id| entity.get(&id).cloned());
        // Without an owner group or nonce the session-key pass fails the instance, as in the release.
        let (Some(ElementValue::IdGeneratedId(group)), Some(ElementValue::Bytes(kdf_nonce))) = (field("_ownerGroup"), field("_kdfNonce"))
            else { return Ok(vec![]) };
        let mut values = Vec::with_capacity(found.len());
        for nested in found {
            let (Some(value), Some(ciphertext)) = (nested_value_model(&resolve, type_model, &nested), nested_bytes(entity, &nested))
                else { continue };
            let key = self.key_loader_facade.load_sym_group_key(&group, nested.version, None).await
                .map_err(|_| ApiCallError::internal("Group key load failed".into()))?;
            // An altered value stays in place, so the session-key pass fails it closed.
            if let Ok(plain) = decrypt_at(type_model, &value, &nested.path, &ciphertext,
                &crypto_primitives::versioned::Versioned::new(key, nested.version), &kdf_nonce) {
                blank_nested_value(entity, &nested);
                values.push((nested, plain));
            }
        }
        Ok(values)
    }

    /// The release's TutanotaProperties of the user group: RootInstance, then the instance it names.
    pub async fn velin_tutanota_properties(&self, user_group: &GeneratedId)
        -> Result<crate::entities::generated::tutanota::TutanotaProperties, ApiCallError> {
        use crate::entities::generated::{sys::RootInstance, tutanota::TutanotaProperties};
        let invalid = || ApiCallError::internal("Settings decryption failed".into());
        let model = self.entity_client.resolve_server_type_ref(&TutanotaProperties::type_ref())?;
        let id = crate::id::id_tuple::IdTupleCustom { list_id: user_group.clone(), element_id: model.root_id.clone() };
        let root: RootInstance = self.load(&id).await?;
        if root._id.as_ref() != Some(&id) { return Err(invalid()) }
        let properties: TutanotaProperties = self.load(&root.reference).await?;
        if properties._id.as_ref() != Some(&root.reference) || !properties._errors.is_empty()
            || properties.inboxRules.iter().any(|rule| !rule._errors.is_empty()) {
            return Err(invalid());
        }
        Ok(properties)
    }

    /// PatchGenerator.ts and EntityRestClient.ts:690-720: the changes of one element instance as one PATCH.
    pub(crate) async fn velin_patch_settings<Instance: Entity + Serialize + Clone + 'static>(&self, instance: Instance, aead: bool,
        changes: Vec<crate::velin_settings::VelinSettingsChange>) -> Result<(), ApiCallError> {
        use crate::element_value::ElementValue;
        use crate::velin_settings::*;
        let invalid = || ApiCallError::internal("Invalid settings patch".into());
        if changes.is_empty() { return Ok(()) }
        let type_ref = Instance::type_ref();
        let model = self.entity_client.resolve_client_type_ref(&type_ref)?;
        let parsed = self.instance_mapper.serialize_entity(instance.clone()).map_err(|_| invalid())?;
        let Some(ElementValue::IdGeneratedId(id)) = parsed.get(&model.get_attribute_id_by_attribute_name("_id")?).cloned()
            else { return Err(invalid()) };
        let key = if needs_key(model, &changes)? { Some(self.velin_update_key(instance, aead).await?) } else { None };
        let random = crypto_primitives::randomizer_facade::RandomizerFacade::from_core(rand_core::OsRng);
        // The aggregation's attribute ID and its type.
        let aggregation = |name: &str| -> Result<(String, crate::TypeRef), ApiCallError> {
            let (id, association) = model.associations.iter().find(|(_, a)| a.name == name).ok_or_else(invalid)?;
            Ok((String::from(*id), crate::TypeRef::new(association.dependency.unwrap_or(model.app), association.ref_type_id)))
        };
        let mut patches = Vec::with_capacity(changes.len());
        for change in changes {
            let added = match change {
                VelinSettingsChange::Value { attribute, value } => {
                    patches.push(replace_value(model, &model.get_attribute_id_by_attribute_name(attribute)?, &value, key.as_ref(), &random)?);
                    continue;
                },
                VelinSettingsChange::NestedValue { association, aggregate, attribute, value } => {
                    let (association, child) = aggregation(association)?;
                    let child = self.entity_client.resolve_client_type_ref(&child)?;
                    let attribute = child.get_attribute_id_by_attribute_name(attribute)?;
                    patches.push(replace_nested_value(model, child, &association, &aggregate, &attribute, &value, key.as_ref().ok_or_else(invalid)?, &random)?);
                    continue;
                },
                VelinSettingsChange::Remove { association, ids } => {
                    let (association, _) = aggregation(association)?;
                    patches.push(remove_items(&association, &ids, &random)?);
                    continue;
                },
                VelinSettingsChange::AddRules(items) => ("inboxRules", items.into_iter()
                    .map(|item| self.instance_mapper.serialize_entity(item)).collect::<Result<Vec<_>, _>>().map_err(|_| invalid())?),
                VelinSettingsChange::AddSenderNames(items) => ("mailAddressProperties", items.into_iter()
                    .map(|item| self.instance_mapper.serialize_entity(item)).collect::<Result<Vec<_>, _>>().map_err(|_| invalid())?),
            };
            let (association, child) = aggregation(added.0)?;
            let child = self.entity_client.resolve_client_type_ref(&child)?;
            let key = key.as_ref().ok_or_else(invalid)?;
            let items = added.1.iter().map(|item| server_json(&encrypt_aggregate(model, child, &association, item, key, &random)?))
                .collect::<Result<Vec<_>, _>>()?;
            patches.push(add_items(&association, items, &random)?);
        }
        self.entity_client.velin_patch_path(&type_ref, id.as_str().to_owned(), patch_list(patches, &random)).await
    }


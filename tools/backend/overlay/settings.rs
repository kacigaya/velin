//! Mail settings in TutanotaProperties and MailboxProperties: the PATCH that EntityRestClient.ts:690-720 sends after
//! PatchGenerator.ts computes it, and the read of nested values that use the instance key (ValueDecryptor.ts).
use crate::element_value::{ElementValue, ParsedEntity};
use crate::entities::generated::sys::{Patch, PatchList};
use crate::metamodel::{AssociationType, ModelValue, TypeModel};
use crate::velin_entity_patch::VelinValueKey;
use crate::{ApiCallError, TypeRef};
use base64::prelude::BASE64_URL_SAFE_NO_PAD;
use base64::Engine;
use crypto_primitives::aead_facade::{AeadFacade, AeadSubKeys};
use crypto_primitives::aes::InitializationVector;
use crypto_primitives::randomizer_facade::RandomizerFacade;
use crypto_primitives::versioned::VersionedAesKey;
use std::sync::Arc;

/// PatchGenerator.ts PatchOperationType.
pub(crate) const PATCH_ADD_ITEM: i64 = 0;
pub(crate) const PATCH_REMOVE_ITEM: i64 = 1;
pub(crate) const PATCH_REPLACE: i64 = 2;
/// SymmetricCipherVersion.AeadWithInstanceKey, then a one-byte group key version.
const INSTANCE_KEY_CIPHER_VERSION: u8 = 2;

fn invalid() -> ApiCallError { ApiCallError::internal("Invalid settings patch".into()) }

/// EncryptionContextPath.ts: association ID, aggregate ID, then value ID.
pub(crate) fn nested_path(association: &str, aggregate: &str, attribute: &str) -> String {
    format!("{association}/{aggregate}/{attribute}")
}

// ValueAssociatedData.ts with CryptoTypes.ts AEAD_ATTRIBUTE_ON_UNAUTHENTICATED_INSTANCE_INSTANCE_KEY_DOMAIN.
fn associated_data(path: &str) -> Vec<u8> { format!("attributeEncIK\u{001f}{path}").into_bytes() }

fn sub_keys(root: &TypeModel, group_key: &VersionedAesKey, kdf_nonce: &[u8]) -> Result<AeadSubKeys, ApiCallError> {
    if kdf_nonce.len() != crate::velin_entity_patch::KDF_NONCE_LENGTH { return Err(invalid()) }
    Ok(AeadSubKeys::derive_sub_keys_aead_with_instance_key_from_group_key(group_key, kdf_nonce,
        &crate::velin_session_transfer::canonical_context(root, false)))
}

/// CryptoMapper.ts encryptValue with the update key of [root]: CBC uses the session key, AEAD the instance key, bound
/// to [path]. A top-level path is the value ID.
pub(crate) fn encrypt_at(root: &TypeModel, value: &ModelValue, path: &str, plain: &ElementValue, key: &VelinValueKey,
    random: &RandomizerFacade) -> Result<Vec<u8>, ApiCallError> {
    if !value.encrypted { return Err(invalid()) }
    let bytes = crate::velin_session_transfer::binary(&value.value_type, plain)?;
    match key {
        VelinValueKey::Session(key) => key.encrypt_data(&bytes, InitializationVector::generate(random)).map_err(|_| invalid()),
        VelinValueKey::Instance { group_key, kdf_nonce } => AeadFacade::new(random.clone())
            .encrypt(&sub_keys(root, group_key, kdf_nonce)?, bytes, &associated_data(path)).map_err(|_| invalid()),
    }
}

/// Decrypts one value that uses the instance key. A wrong key, path or altered value fails closed.
pub(crate) fn decrypt_at(root: &TypeModel, value: &ModelValue, path: &str, ciphertext: &[u8], group_key: &VersionedAesKey,
    kdf_nonce: &[u8]) -> Result<ElementValue, ApiCallError> {
    if !value.encrypted { return Err(invalid()) }
    let plain = AeadFacade::new(RandomizerFacade::from_core(rand_core::OsRng))
        .decrypt(&sub_keys(root, group_key, kdf_nonce)?, ciphertext, &associated_data(path)).map_err(|_| invalid())?;
    crate::entities::entity_facade::EntityFacadeImpl::parse_decrypted_value(value.value_type.clone(), plain)
}

fn value_model<'a>(model: &'a TypeModel, attribute: &str) -> Result<&'a ModelValue, ApiCallError> {
    model.values.iter().find(|(id, _)| String::from(**id) == attribute).map(|(_, value)| value).ok_or_else(invalid)
}

/// ModelMapper.ts gives a new aggregate a random four-byte custom ID.
pub(crate) fn aggregate_id(random: &RandomizerFacade) -> String {
    BASE64_URL_SAFE_NO_PAD.encode(random.generate_random_array::<4>())
}

pub(crate) fn patch(operation: i64, path: String, value: Option<String>, random: &RandomizerFacade) -> Patch {
    Patch { _id: Some(crate::CustomId(aggregate_id(random))), patchOperation: operation, attributePath: path, value }
}

pub(crate) fn patch_list(patches: Vec<Patch>, random: &RandomizerFacade) -> PatchList {
    PatchList { _id: Some(crate::CustomId(aggregate_id(random))), patches }
}

/// PatchGenerator.ts REPLACE of a top-level value. CryptoMapper.ts gives an encrypted value as standard base64 and a
/// plain value in its string form.
pub(crate) fn replace_value(root: &TypeModel, attribute: &str, plain: &ElementValue, key: Option<&VelinValueKey>,
    random: &RandomizerFacade) -> Result<Patch, ApiCallError> {
    let value = value_model(root, attribute)?;
    if value.is_final { return Err(invalid()) }
    let wire = if value.encrypted {
        Some(base64::prelude::BASE64_STANDARD.encode(encrypt_at(root, value, attribute, plain, key.ok_or_else(invalid)?, random)?))
    } else {
        match plain {
            ElementValue::Null => None,
            ElementValue::String(text) => Some(text.clone()),
            ElementValue::Number(number) => Some(number.to_string()),
            ElementValue::Bool(flag) => Some(if *flag { "1" } else { "0" }.to_owned()),
            _ => return Err(invalid()),
        }
    };
    Ok(patch(PATCH_REPLACE, attribute.to_owned(), wire, random))
}

/// PatchGenerator.ts REPLACE of one value in an existing aggregate.
pub(crate) fn replace_nested_value(root: &TypeModel, aggregate: &TypeModel, association: &str, aggregate_id: &str,
    attribute: &str, plain: &ElementValue, key: &VelinValueKey, random: &RandomizerFacade) -> Result<Patch, ApiCallError> {
    let value = value_model(aggregate, attribute)?;
    if value.is_final || !value.encrypted { return Err(invalid()) }
    let path = nested_path(association, aggregate_id, attribute);
    let ciphertext = encrypt_at(root, value, &path, plain, key, random)?;
    Ok(patch(PATCH_REPLACE, path, Some(base64::prelude::BASE64_STANDARD.encode(ciphertext)), random))
}

/// Encrypts every encrypted value of a new aggregate at its path, as CryptoMapper.ts encryptAggregateAssociation does.
/// The aggregate must already have its ID; nested aggregates are not supported.
pub(crate) fn encrypt_aggregate(root: &TypeModel, aggregate: &TypeModel, association: &str, item: &ParsedEntity,
    key: &VelinValueKey, random: &RandomizerFacade) -> Result<ParsedEntity, ApiCallError> {
    if aggregate.associations.values().any(|a| a.association_type == AssociationType::Aggregation) { return Err(invalid()) }
    let id_attribute = aggregate.get_attribute_id_by_attribute_name("_id")?;
    let Some(ElementValue::IdCustomId(id)) = item.get(&id_attribute) else { return Err(invalid()) };
    let mut output = item.clone();
    let mut values: Vec<_> = aggregate.values.iter().collect();
    values.sort_by_key(|(id, _)| **id);
    for (attribute, value) in values {
        if !value.encrypted { continue }
        let attribute = String::from(*attribute);
        let plain = item.get(&attribute).ok_or_else(invalid)?;
        let path = nested_path(association, id.as_str(), &attribute);
        output.insert(attribute, ElementValue::Bytes(encrypt_at(root, value, &path, plain, key, random)?));
    }
    Ok(output)
}

/// PatchGenerator.ts ADD_ITEM: the new aggregates as one JSON array of their server JSON.
pub(crate) fn add_items(association: &str, items: Vec<serde_json::Value>, random: &RandomizerFacade) -> Result<Patch, ApiCallError> {
    if items.is_empty() { return Err(invalid()) }
    Ok(patch(PATCH_ADD_ITEM, association.to_owned(), Some(serde_json::to_string(&items).map_err(|_| invalid())?), random))
}

/// PatchGenerator.ts REMOVE_ITEM: the IDs of the removed aggregates as a JSON array.
pub(crate) fn remove_items(association: &str, ids: &[String], random: &RandomizerFacade) -> Result<Patch, ApiCallError> {
    if ids.is_empty() { return Err(invalid()) }
    Ok(patch(PATCH_REMOVE_ITEM, association.to_owned(), Some(serde_json::to_string(ids).map_err(|_| invalid())?), random))
}

/// One nested value that uses the instance key: the (association, index) steps to its aggregate, its value ID, its
/// authenticated path and the group key version in the ciphertext.
#[derive(Clone, Debug, PartialEq)]
pub(crate) struct VelinNestedValue {
    pub steps: Vec<(String, usize)>,
    pub attribute: String,
    pub path: String,
    pub version: u64,
}

fn instance_key_version(ciphertext: &[u8]) -> Option<u64> {
    (ciphertext.len() > 3 && ciphertext[0] == INSTANCE_KEY_CIPHER_VERSION && ciphertext[1] == 0).then(|| u64::from(ciphertext[2]))
}

/// Values inside aggregates that another client patched with the instance key. Top-level values are handled by
/// velin_entity_patch.
pub(crate) fn nested_instance_key_values(resolve: &dyn Fn(&TypeRef) -> Option<Arc<TypeModel>>, model: &TypeModel,
    entity: &ParsedEntity) -> Vec<VelinNestedValue> {
    let mut found = Vec::new();
    walk(resolve, model, entity, &[], "", &mut found);
    found
}

fn walk(resolve: &dyn Fn(&TypeRef) -> Option<Arc<TypeModel>>, model: &TypeModel, entity: &ParsedEntity,
    steps: &[(String, usize)], prefix: &str, found: &mut Vec<VelinNestedValue>) {
    if !steps.is_empty() {
        for (attribute, value) in &model.values {
            if !value.encrypted { continue }
            let attribute = String::from(*attribute);
            if let Some(ElementValue::Bytes(bytes)) = entity.get(&attribute) {
                if let Some(version) = instance_key_version(bytes) {
                    found.push(VelinNestedValue { steps: steps.to_vec(), path: format!("{prefix}{attribute}"), attribute, version });
                }
            }
        }
    }
    for (association, model_association) in &model.associations {
        if model_association.association_type != AssociationType::Aggregation { continue }
        let Some(child) = resolve(&TypeRef::new(model_association.dependency.unwrap_or(model.app), model_association.ref_type_id))
            else { continue };
        let association = String::from(*association);
        let Some(ElementValue::Array(items)) = entity.get(&association) else { continue };
        let Ok(id_attribute) = child.get_attribute_id_by_attribute_name("_id") else { continue };
        for (index, item) in items.iter().enumerate() {
            let ElementValue::Dict(item) = item else { continue };
            let id = match item.get(&id_attribute) {
                Some(ElementValue::IdCustomId(id)) => id.as_str().to_owned(),
                Some(ElementValue::String(id)) => id.clone(),
                _ => continue,
            };
            let mut next = steps.to_vec();
            next.push((association.clone(), index));
            walk(resolve, &child, item, &next, &format!("{prefix}{association}/{id}/"), found);
        }
    }
}

fn aggregate_at<'a>(entity: &'a mut ParsedEntity, steps: &[(String, usize)]) -> Option<&'a mut ParsedEntity> {
    let mut current = entity;
    for (association, index) in steps {
        let Some(ElementValue::Array(items)) = current.get_mut(association) else { return None };
        let Some(ElementValue::Dict(item)) = items.get_mut(*index) else { return None };
        current = item;
    }
    Some(current)
}

/// The value model of a nested value, found by following its steps from [model].
pub(crate) fn nested_value_model(resolve: &dyn Fn(&TypeRef) -> Option<Arc<TypeModel>>, model: &TypeModel,
    nested: &VelinNestedValue) -> Option<ModelValue> {
    let mut current: Option<Arc<TypeModel>> = None;
    for (association, _) in &nested.steps {
        let parent = current.as_deref().unwrap_or(model);
        let (_, model_association) = parent.associations.iter().find(|(id, _)| String::from(**id) == *association)?;
        current = Some(resolve(&TypeRef::new(model_association.dependency.unwrap_or(parent.app), model_association.ref_type_id))?);
    }
    current?.values.iter().find(|(id, _)| String::from(**id) == nested.attribute).map(|(_, value)| value.clone())
}

pub(crate) fn nested_bytes<'a>(entity: &'a mut ParsedEntity, nested: &VelinNestedValue) -> Option<Vec<u8>> {
    match aggregate_at(entity, &nested.steps)?.get(&nested.attribute) {
        Some(ElementValue::Bytes(bytes)) => Some(bytes.clone()),
        _ => None,
    }
}

/// An empty string is the encrypted form of a default value, so the release's session-key pass skips the value.
pub(crate) fn blank_nested_value(entity: &mut ParsedEntity, nested: &VelinNestedValue) {
    if let Some(aggregate) = aggregate_at(entity, &nested.steps) {
        aggregate.insert(nested.attribute.clone(), ElementValue::String(String::new()));
    }
}

/// Puts the plaintext of the blanked values back after the session-key pass, which keeps the aggregate order.
pub(crate) fn apply_nested_values(entity: &mut ParsedEntity, values: Vec<(VelinNestedValue, ElementValue)>) {
    for (nested, value) in values {
        if let Some(aggregate) = aggregate_at(entity, &nested.steps) {
            aggregate.insert(nested.attribute, value);
        }
    }
}

/// One change to a settings instance, by attribute name. The client encrypts and sends them as one PATCH.
#[derive(Clone)]
pub(crate) enum VelinSettingsChange {
    Value { attribute: &'static str, value: ElementValue },
    NestedValue { association: &'static str, aggregate: String, attribute: &'static str, value: ElementValue },
    AddRules(Vec<crate::entities::generated::tutanota::InboxRule>),
    AddSenderNames(Vec<crate::entities::generated::tutanota::MailAddressProperties>),
    Remove { association: &'static str, ids: Vec<String> },
}

/// Whether a change needs the update key: an encrypted value or a new aggregate. A removal names IDs only.
pub(crate) fn needs_key(root: &TypeModel, changes: &[VelinSettingsChange]) -> Result<bool, ApiCallError> {
    for change in changes {
        match change {
            VelinSettingsChange::Value { attribute, .. } =>
                if value_model(root, &root.get_attribute_id_by_attribute_name(attribute)?)?.encrypted { return Ok(true) },
            VelinSettingsChange::Remove { .. } => {},
            _ => return Ok(true),
        }
    }
    Ok(false)
}

/// TypeMapper.ts server JSON of a flat aggregate: IDs and strings as they are, bytes as standard base64, numbers and
/// booleans as strings, associations as arrays.
pub(crate) fn server_json(entity: &ParsedEntity) -> Result<serde_json::Value, ApiCallError> {
    fn value(element: &ElementValue) -> Result<serde_json::Value, ApiCallError> {
        use serde_json::Value;
        Ok(match element {
            ElementValue::Null => Value::Null,
            ElementValue::String(text) => Value::String(text.clone()),
            ElementValue::Number(number) => Value::String(number.to_string()),
            ElementValue::Bool(flag) => Value::String(if *flag { "1" } else { "0" }.into()),
            ElementValue::Bytes(bytes) => Value::String(base64::prelude::BASE64_STANDARD.encode(bytes)),
            ElementValue::IdCustomId(id) => Value::String(id.as_str().to_owned()),
            ElementValue::IdGeneratedId(id) => Value::String(id.as_str().to_owned()),
            ElementValue::IdTupleGeneratedElementId(id) =>
                Value::Array(vec![Value::String(id.list_id.as_str().to_owned()), Value::String(id.element_id.as_str().to_owned())]),
            ElementValue::Array(items) => Value::Array(items.iter().map(value).collect::<Result<_, _>>()?),
            ElementValue::Date(_) | ElementValue::Dict(_) | ElementValue::IdTupleCustomElementId(_) => return Err(invalid()),
        })
    }
    let mut object = serde_json::Map::new();
    for (key, element) in entity {
        if key.parse::<u64>().is_err() { continue }
        object.insert(key.clone(), value(element)?);
    }
    Ok(serde_json::Value::Object(object))
}

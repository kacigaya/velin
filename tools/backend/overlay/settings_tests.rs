#[cfg(test)]
mod velin_settings_tests {
    use super::*;
    use crate::bindings::{file_client::MockFileClient, rest_client::MockRestClient};
    use crate::crypto::crypto_facade::ResolvedSessionKey;
    use crate::entities::entity_facade::{EntityFacade, EntityFacadeImpl};
    use crate::entities::Entity;
    use crate::instance_mapper::InstanceMapper;
    use crate::json_serializer::JsonSerializer;
    use crate::metamodel::AppName;
    use crate::type_model_provider::TypeModelProvider;
    use crypto_primitives::key::GenericAesKey;
    use crypto_primitives::versioned::Versioned;
    use rand_core::{CryptoRng, RngCore};

    // tools/backend/vectors/settings.ts: SHA-256(seed || big-endian u32 counter), from a byte offset.
    struct TestRng { seed: String, counter: u32, bytes: Vec<u8>, offset: usize }
    impl TestRng {
        fn at(seed: &str, offset: u64) -> RandomizerFacade {
            let mut rng = Self { seed: seed.into(), counter: 0, bytes: Vec::new(), offset: 0 };
            rng.fill_bytes(&mut vec![0; offset as usize]);
            RandomizerFacade::from_core(rng)
        }
    }
    impl CryptoRng for TestRng {}
    impl RngCore for TestRng {
        fn next_u32(&mut self) -> u32 { rand_core::impls::next_u32_via_fill(self) }
        fn next_u64(&mut self) -> u64 { rand_core::impls::next_u64_via_fill(self) }
        fn fill_bytes(&mut self, dest: &mut [u8]) {
            for byte in dest {
                if self.offset == self.bytes.len() {
                    let mut input = self.seed.as_bytes().to_vec();
                    input.extend(self.counter.to_be_bytes());
                    self.counter += 1;
                    self.bytes = crate::crypto::sha256(&input).to_vec();
                    self.offset = 0;
                }
                *byte = self.bytes[self.offset];
                self.offset += 1;
            }
        }
        fn try_fill_bytes(&mut self, dest: &mut [u8]) -> Result<(), rand_core::Error> { self.fill_bytes(dest); Ok(()) }
    }

    fn vectors() -> Vec<serde_json::Value> {
        serde_json::from_str::<serde_json::Value>(include_str!("velin_settings_vectors.json")).unwrap()["vectors"].as_array().unwrap().clone()
    }
    fn hex_key(value: &serde_json::Value) -> GenericAesKey {
        GenericAesKey::from_bytes(&const_hex::decode(value.as_str().unwrap()).unwrap()).unwrap()
    }
    fn models() -> Arc<TypeModelProvider> {
        Arc::new(TypeModelProvider::new_test(Arc::new(MockRestClient::default()), Arc::new(MockFileClient::default()), "https://example.invalid".into()))
    }
    fn type_ref(vector: &serde_json::Value) -> TypeRef {
        let id = if vector["change"].as_str().unwrap().ends_with("sender") { 1195u64 } else { 216 };
        TypeRef::new(AppName::Tutanota, id.into())
    }
    fn key(vector: &serde_json::Value) -> VelinValueKey {
        if vector["scheme"] == "aead" {
            VelinValueKey::Instance {
                group_key: Versioned::new(hex_key(&vector["currentGroupKeyHex"]), vector["currentGroupKeyVersion"].as_u64().unwrap()),
                kdf_nonce: const_hex::decode(vector["kdfNonceHex"].as_str().unwrap()).unwrap(),
            }
        } else { VelinValueKey::Session(hex_key(&vector["sessionKeyHex"])) }
    }
    fn body(vector: &serde_json::Value) -> serde_json::Value { serde_json::from_str(vector["body"].as_str().unwrap()).unwrap() }
    fn text(value: &str) -> ElementValue { ElementValue::String(value.into()) }
    fn offset(vector: &serde_json::Value, index: usize) -> u64 { vector["values"][index]["offset"].as_u64().unwrap() }
    fn seed(vector: &serde_json::Value) -> String { vector["seed"].as_str().unwrap().to_owned() }

    // The wire JSON of a patch list, without its random aggregate IDs.
    fn wire(models: &Arc<TypeModelProvider>, patches: Vec<Patch>) -> serde_json::Value {
        let random = RandomizerFacade::from_core(rand_core::OsRng);
        let raw = JsonSerializer::new(models.clone()).serialize(&PatchList::type_ref(),
            InstanceMapper::new(models.clone()).serialize_entity(patch_list(patches, &random)).unwrap()).unwrap();
        let mut wire = serde_json::to_value(raw).unwrap();
        wire.as_object_mut().unwrap().remove("2615");
        for patch in wire["2616"].as_array_mut().unwrap() { assert_eq!(patch.as_object_mut().unwrap().remove("2568").unwrap().as_str().unwrap().len(), 6) }
        wire
    }
    fn without_ids(mut body: serde_json::Value) -> serde_json::Value {
        body.as_object_mut().unwrap().remove("2615");
        for patch in body["2616"].as_array_mut().unwrap() { patch.as_object_mut().unwrap().remove("2568"); }
        body
    }

    fn rule_b(model: &TypeModel, models: &Arc<TypeModelProvider>) -> ParsedEntity {
        use crate::entities::generated::tutanota::InboxRule;
        let _ = model;
        InstanceMapper::new(models.clone()).serialize_entity(InboxRule { _id: Some(crate::CustomId("rule-b".into())), r#type: "4".into(),
            value: "/Rechnung λ/i".into(), excludeFromSpamFilter: Some(true),
            targetFolder: crate::IdTupleGenerated::new("test-folder-list".to_owned().into(), "test-custom".to_owned().into()),
            _errors: Default::default() }).unwrap()
    }
    fn sender_b(models: &Arc<TypeModelProvider>) -> ParsedEntity {
        use crate::entities::generated::tutanota::MailAddressProperties;
        InstanceMapper::new(models.clone()).serialize_entity(MailAddressProperties { _id: Some(crate::CustomId("name-b".into())),
            mailAddress: "primary@example.invalid".into(), senderName: "Primary λ".into(), _errors: Default::default() }).unwrap()
    }

    #[test]
    fn velin_settings_patches_match_upstream_wire_bytes() {
        let models = models();
        let vectors = vectors();
        assert_eq!(vectors.len(), 10);
        for vector in vectors {
            let model = models.resolve_client_type_ref(&type_ref(&vector)).unwrap();
            let key = key(&vector);
            let seed = seed(&vector);
            let none = RandomizerFacade::from_core(rand_core::OsRng);
            let patches = match vector["change"].as_str().unwrap() {
                "signature" => {
                    assert_eq!(model.get_attribute_id_by_attribute_name("customEmailSignature").unwrap(), "471");
                    assert!(replace_value(model, "471", &text("x"), None, &none).is_err(), "an encrypted value needs a key");
                    vec![replace_value(model, "469", &text("alias@example.invalid"), None, &none).unwrap(),
                        replace_value(model, "471", &text("<div>Grüße λ<br><b>Velin</b></div>"), Some(&key), &TestRng::at(&seed, offset(&vector, 0))).unwrap(),
                        replace_value(model, "472", &ElementValue::Number(1), None, &none).unwrap()]
                },
                "add-rule" => {
                    let rule = models.resolve_client_type_ref(&TypeRef::new(AppName::Tutanota, 573u64.into())).unwrap();
                    // Both values are encrypted in order, with no other random bytes between them.
                    let encrypted = encrypt_aggregate(model, rule, "578", &rule_b(model, &models), &key, &TestRng::at(&seed, offset(&vector, 0))).unwrap();
                    vec![add_items("578", vec![server_json(&encrypted).unwrap()], &none).unwrap()]
                },
                "remove-rule" => vec![remove_items("578", &["rule-a".to_owned()], &none).unwrap()],
                "rename-sender" => {
                    let names = models.resolve_client_type_ref(&TypeRef::new(AppName::Tutanota, 1263u64.into())).unwrap();
                    vec![replace_nested_value(model, names, "1267", "name-a", "1266", &text("New λ"), &key, &TestRng::at(&seed, offset(&vector, 0))).unwrap()]
                },
                "add-sender" => {
                    let names = models.resolve_client_type_ref(&TypeRef::new(AppName::Tutanota, 1263u64.into())).unwrap();
                    let encrypted = encrypt_aggregate(model, names, "1267", &sender_b(&models), &key, &TestRng::at(&seed, offset(&vector, 0))).unwrap();
                    vec![add_items("1267", vec![server_json(&encrypted).unwrap()], &none).unwrap()]
                },
                other => panic!("{other}"),
            };
            let expected = without_ids(body(&vector));
            let mut actual = wire(&models, patches);
            // An added aggregate is JSON inside the patch value; compare it as JSON.
            for (patch, upstream) in actual["2616"].as_array_mut().unwrap().iter_mut().zip(expected["2616"].as_array().unwrap()) {
                if patch["2569"] == "0" {
                    let ours: serde_json::Value = serde_json::from_str(patch["2571"].as_str().unwrap()).unwrap();
                    let theirs: serde_json::Value = serde_json::from_str(upstream["2571"].as_str().unwrap()).unwrap();
                    assert_eq!(ours, theirs, "{seed}");
                    patch["2571"] = upstream["2571"].clone();
                }
            }
            assert_eq!(actual, expected, "{seed}");
        }
    }

    fn read(vector: &serde_json::Value, models: &Arc<TypeModelProvider>, release_only: bool) -> Result<ParsedEntity, ApiCallError> {
        let type_ref = type_ref(vector);
        let model = models.resolve_server_type_ref(&type_ref).unwrap();
        let raw = serde_json::from_str(vector["patched"].as_str().unwrap()).unwrap();
        let mut parsed = JsonSerializer::new(models.clone()).parse(&type_ref, raw).unwrap();
        let group_key = |version: u64| if version == vector["currentGroupKeyVersion"].as_u64().unwrap() {
            hex_key(&vector["currentGroupKeyHex"]) } else { hex_key(&vector["historicalGroupKeyHex"]) };
        let nonce = vector["kdfNonceHex"].as_str().map(|n| const_hex::decode(n).unwrap());
        let mut top = vec![];
        let mut nested = vec![];
        if !release_only {
            let (found, _) = crate::velin_entity_patch::instance_key_values(&model, &parsed);
            for (attribute, version) in found {
                let Some(ElementValue::Bytes(bytes)) = parsed.get(&attribute) else { panic!() };
                top.push((attribute.clone(), crate::velin_entity_patch::decrypt_instance_value(&model, &attribute, bytes,
                    &Versioned::new(group_key(version), version), nonce.as_ref().unwrap()).unwrap()));
            }
            crate::velin_entity_patch::blank_instance_values(&mut parsed, &top);
            let resolve = |r: &TypeRef| models.resolve_server_type_ref(r);
            for value in nested_instance_key_values(&resolve, &model, &parsed) {
                let value_model = nested_value_model(&resolve, &model, &value).unwrap();
                let bytes = nested_bytes(&mut parsed, &value).unwrap();
                let plain = decrypt_at(&model, &value_model, &value.path, &bytes, &Versioned::new(group_key(value.version), value.version),
                    nonce.as_ref().unwrap())?;
                blank_nested_value(&mut parsed, &value);
                nested.push((value, plain));
            }
        }
        let facade = EntityFacadeImpl::new(models.clone(), RandomizerFacade::from_core(rand_core::OsRng));
        let mut decrypted = facade.decrypt_and_map(&model, parsed, ResolvedSessionKey { session_key: hex_key(&vector["sessionKeyHex"]),
            owner_enc_session_key: vec![], owner_key_version: 3, sender_identity_pub_key: None })?;
        crate::velin_entity_patch::apply_instance_values(&mut decrypted, top);
        apply_nested_values(&mut decrypted, nested);
        Ok(decrypted)
    }

    fn field<'a>(entity: &'a ParsedEntity, path: &[&str]) -> &'a ElementValue {
        let mut current = entity;
        for (index, key) in path.iter().enumerate() {
            let value = current.get(*key).unwrap();
            if index == path.len() - 1 { return value }
            let ElementValue::Dict(next) = value else { panic!("{key}") };
            current = next;
        }
        unreachable!()
    }
    fn aggregates(entity: &ParsedEntity, association: &str) -> Vec<ParsedEntity> {
        let Some(ElementValue::Array(items)) = entity.get(association) else { panic!() };
        items.iter().map(|item| match item { ElementValue::Dict(item) => item.clone(), _ => panic!() }).collect()
    }

    // The server applies each patch. The result mixes session-key and instance-key values, also inside aggregates.
    #[test]
    fn velin_patched_settings_read_back() {
        let models = models();
        for vector in vectors() {
            let seed = seed(&vector);
            let decrypted = read(&vector, &models, false).unwrap();
            assert!(!decrypted.contains_key("_errors"), "{seed}");
            let mixed = vector["scheme"] == "aead" && vector["change"] != "remove-rule";
            if mixed { assert!(read(&vector, &models, true).map_or(true, |d| d.contains_key("_errors")), "the release cannot read {seed}") }
            match vector["change"].as_str().unwrap() {
                "signature" => {
                    assert_eq!(field(&decrypted, &["471"]), &text("<div>Grüße λ<br><b>Velin</b></div>"));
                    assert_eq!(field(&decrypted, &["472"]), &ElementValue::Number(1));
                    assert_eq!(field(&decrypted, &["469"]), &text("alias@example.invalid"));
                },
                "add-rule" | "remove-rule" => {
                    let rules = aggregates(&decrypted, "578");
                    let expected: &[(&str, &str, &str)] = if vector["change"] == "add-rule" {
                        &[("rule-a", "0", "news@example.invalid"), ("rule-b", "4", "/Rechnung λ/i")] } else { &[] };
                    assert_eq!(rules.len(), expected.len(), "{seed}");
                    for (rule, (id, kind, value)) in rules.iter().zip(expected) {
                        assert_eq!(field(rule, &["574"]), &text(id));
                        assert_eq!(field(rule, &["575"]), &text(kind));
                        assert_eq!(field(rule, &["576"]), &text(value));
                    }
                },
                "rename-sender" | "add-sender" => {
                    let names = aggregates(&decrypted, "1267");
                    assert_eq!(field(&names[0], &["1266"]), &text(if vector["change"] == "rename-sender" { "New λ" } else { "Old λ" }));
                    if vector["change"] == "add-sender" {
                        assert_eq!(field(&names[1], &["1265"]), &text("primary@example.invalid"));
                        assert_eq!(field(&names[1], &["1266"]), &text("Primary λ"));
                    }
                },
                other => panic!("{other}"),
            }
        }
    }

    // A nested value is bound to its path, key and content.
    #[test]
    fn velin_nested_instance_values_fail_closed() {
        let models = models();
        let vector = vectors().into_iter().find(|v| v["scheme"] == "aead" && v["change"] == "rename-sender").unwrap();
        let VelinValueKey::Instance { group_key, kdf_nonce } = key(&vector) else { unreachable!() };
        let root = models.resolve_client_type_ref(&type_ref(&vector)).unwrap();
        let names = models.resolve_client_type_ref(&TypeRef::new(AppName::Tutanota, 1263u64.into())).unwrap();
        let value = names.values.iter().find(|(id, _)| String::from(**id) == "1266").unwrap().1;
        let body = body(&vector);
        let ciphertext = base64::prelude::BASE64_STANDARD.decode(body["2616"][0]["2571"].as_str().unwrap()).unwrap();
        assert_eq!(decrypt_at(root, value, "1267/name-a/1266", &ciphertext, &group_key, &kdf_nonce).unwrap(), text("New λ"));
        assert!(decrypt_at(root, value, "1267/name-b/1266", &ciphertext, &group_key, &kdf_nonce).is_err());
        let mut altered = ciphertext.clone();
        *altered.last_mut().unwrap() ^= 1;
        assert!(decrypt_at(root, value, "1267/name-a/1266", &altered, &group_key, &kdf_nonce).is_err());
        let mut nonce = kdf_nonce.clone();
        nonce[0] ^= 1;
        assert!(decrypt_at(root, value, "1267/name-a/1266", &ciphertext, &group_key, &nonce).is_err());
    }

    #[test]
    fn velin_settings_patch_helpers_reject_bad_input() {
        let models = models();
        let none = RandomizerFacade::from_core(rand_core::OsRng);
        let properties = models.resolve_client_type_ref(&TypeRef::new(AppName::Tutanota, 216u64.into())).unwrap();
        assert!(replace_value(properties, "218", &text("id"), None, &none).is_err(), "final values never change");
        assert!(remove_items("578", &[], &none).is_err());
        assert!(add_items("578", vec![], &none).is_err());
        assert!(needs_key(properties, &[VelinSettingsChange::Remove { association: "inboxRules", ids: vec!["a".into()] }]).unwrap() == false);
        assert!(needs_key(properties, &[VelinSettingsChange::Value { attribute: "emailSignatureType", value: ElementValue::Number(1) }]).unwrap() == false);
        assert!(needs_key(properties, &[VelinSettingsChange::Value { attribute: "customEmailSignature", value: text("x") }]).unwrap());
    }
}

"""Read and write mail settings: signatures, sender names and inbox rules."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) / 'tuta-sdk/rust/sdk/src'
overlay = Path(__file__).parent


def replace(path, old, new):
    text = path.read_text()
    assert text.count(old) == 1, f'Pinned source changed: {path.name}'
    path.write_text(text.replace(old, new))


(root / 'velin_settings.rs').write_text((overlay / 'settings.rs').read_text() + (overlay / 'settings_tests.rs').read_text())
(root / 'velin_settings_vectors.json').write_bytes((overlay.parent / 'vectors/settings.json').read_bytes())
replace(root / 'lib.rs', 'mod velin_entity_patch;', 'mod velin_entity_patch;\nmod velin_settings;')

path = root / 'entity_client.rs'
with path.open('a') as output:
    output.write((overlay / 'settings_rest.rs').read_text())
replace(path, '        pub async fn velin_patch(&self, type_ref: &TypeRef, id: &crate::IdTupleGenerated,', '''        pub async fn velin_patch_path(&self, type_ref: &TypeRef, path: String,
            patch: crate::entities::generated::sys::PatchList) -> Result<(), ApiCallError>;
        pub async fn velin_patch(&self, type_ref: &TypeRef, id: &crate::IdTupleGenerated,''')

path = root / 'crypto_entity_client.rs'
replace(path, '\tpub fn serialize_entity<', (overlay / 'settings_client.rs').read_text() + '\tpub fn serialize_entity<')
# patch_source.py reads top-level values that use the instance key. Values inside aggregates need the same.
replace(path, '\t\t\t\tcrate::velin_entity_patch::blank_instance_values(&mut parsed_entity, &velin_instance_values);\n',
        '\t\t\t\tcrate::velin_entity_patch::blank_instance_values(&mut parsed_entity, &velin_instance_values);\n'
        '\t\t\t\tlet velin_nested_values = self.velin_nested_instance_values(type_model, &mut parsed_entity).await?;\n')
replace(path, '\t\t\t\tcrate::velin_entity_patch::apply_instance_values(&mut decrypted_entity, velin_instance_values);\n',
        '\t\t\t\tcrate::velin_entity_patch::apply_instance_values(&mut decrypted_entity, velin_instance_values);\n'
        '\t\t\t\tcrate::velin_settings::apply_nested_values(&mut decrypted_entity, velin_nested_values);\n')

with (root / 'mail_facade.rs').open('a') as output:
    output.write((overlay / 'settings_facade.rs').read_text())

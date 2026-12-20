"""Add external, scheduled and undoable send to the exported pinned release."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) / 'tuta-sdk/rust/sdk/src'
overlay = Path(__file__).parent
client = (overlay / 'external_client.rs').read_text()
split = client.index('impl CryptoEntityClient {')
path = root / 'crypto_entity_client.rs'
text = path.read_text()
methods = client[split:].removeprefix('impl CryptoEntityClient {').rstrip().removesuffix('}')
assert text.count('\tpub fn serialize_entity<') == 1
path.write_text(text.replace('\tpub fn serialize_entity<', methods + '\n\tpub fn serialize_entity<') + '\n' + client[:split])
(root / 'velin_externals.json').write_bytes((overlay.parent / 'vectors/externals.json').read_bytes())
with (root / 'mail_facade.rs').open('a') as output:
    output.write((overlay / 'external_send.rs').read_text())
    output.write((overlay / 'external_tests.rs').read_text())

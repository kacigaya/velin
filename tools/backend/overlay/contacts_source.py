"""Apply the read-only contact list export to exported release source only."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) / 'tuta-sdk/rust/sdk/src'
overlay = Path(__file__).parent
path = root / 'crypto_entity_client.rs'
text = path.read_text()
needle = '\tpub fn serialize_entity<'
assert text.count(needle) == 1, 'Pinned source changed: crypto_entity_client.rs'
path.write_text(text.replace(needle, (overlay / 'contacts_client.rs').read_text() + needle))
with (root / 'mail_facade.rs').open('a') as output:
    output.write((overlay / 'contacts.rs').read_text())

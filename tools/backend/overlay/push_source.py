"""Find or create this device's SSE push identifier (NativePushServiceApp.ts register)."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) / 'tuta-sdk/rust/sdk/src'
overlay = Path(__file__).parent


def replace(path, old, new):
    text = path.read_text()
    assert text.count(old) == 1, f'Pinned source changed: {path.name}'
    path.write_text(text.replace(old, new))


replace(root / 'crypto_entity_client.rs', '\tpub async fn load_all<', (overlay / 'push_client.rs').read_text() + '\tpub async fn load_all<')
with (root / 'mail_facade.rs').open('a') as output:
    output.write((overlay / 'push_identifier.rs').read_text())

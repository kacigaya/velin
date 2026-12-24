#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
out="$root/core/sdk/build/native"
ref=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["commit"])' "$root/tools/backend/upstream.json")
tag=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["tag"])' "$root/tools/backend/upstream.json")
reference=${TUTA_REFERENCE:?Set TUTA_REFERENCE to a tutanota checkout that has the pinned release tag}
[[ $(git -C "$reference" rev-parse "$tag^{commit}") == "$ref" ]] || { echo 'Release tag does not match pin' >&2; exit 1; }
rm -rf "$out/source"
mkdir -p "$out/source"
# Export tracked source only. Never modify the reference checkout.
git -C "$reference" archive "$ref" | tar -x -C "$out/source"
python3 "$root/tools/backend/check-pin.py" "$out/source"
cat "$root/tools/backend/overlay/mail_read.rs" >> "$out/source/tuta-sdk/rust/sdk/src/mail_facade.rs"
cat "$root/tools/backend/overlay/mail_compose.rs" >> "$out/source/tuta-sdk/rust/sdk/src/mail_facade.rs"
python3 "$root/tools/backend/overlay/guard-crypto.py" "$out/source"
python3 "$root/tools/backend/overlay/read-source.py" "$out/source"
python3 "$root/tools/backend/overlay/compose-source.py" "$out/source"
python3 "$root/tools/backend/overlay/session-source.py" "$out/source"
python3 "$root/tools/backend/overlay/draft_source.py" "$out/source"
python3 "$root/tools/backend/overlay/recipient_source.py" "$out/source"
python3 "$root/tools/backend/overlay/sender_source.py" "$out/source"
python3 "$root/tools/backend/overlay/patch_source.py" "$out/source"
python3 "$root/tools/backend/overlay/attachment_source.py" "$out/source"
python3 "$root/tools/backend/overlay/contacts_source.py" "$out/source"
python3 "$root/tools/backend/overlay/external_source.py" "$out/source"
python3 "$root/tools/backend/overlay/push_source.py" "$out/source"
python3 "$root/tools/backend/overlay/settings_source.py" "$out/source"

# Native SDK build

Reference: production release `332e57461cdc4fe4a4ad9bdc8555f56df02931c0`.
See [RELEASE-PIN.md](RELEASE-PIN.md) and `tools/backend/upstream.json`. Never use master.
UniFFI: `13a1c559cb3708eeca40dcf95dc8b3ccccf3b88c`, from the reference Cargo workspace.

1. Use the existing Rust 1.97.1 toolchain and JDK 21.
2. Install `clang`, `lld`, `llvm-18`, `curl`, and `unzip` with apt.
3. Clone `https://github.com/tutao/tutanota` and fetch the pinned release tag.
4. Run `TUTA_REFERENCE=/path/to/tutanota tools/backend/build-sdk.sh` from the repository root.
5. Run `./gradlew :core:sdk:assembleDebug :core:sdk:testDebugUnitTest`.

The script runs `tools/backend/export-source.sh`, which checks the release tag against the pinned commit. That script exports tracked upstream source into `core/sdk/build/native/source` and applies the overlay. It never edits the reference checkout. `TUTA_REFERENCE` is required and must contain the pinned release tag. It downloads NDK r29 with curl. It checks the SHA-256 recorded in the pin (also matched to the published SHA-1 during the initial build), then records SHA-256 checksums of the output. All Rust packages use the pinned Cargo.lock.

Only the NDK sysroot and target runtime archives are extracted. ARM-native clang 18 and lld build Android API 26 libraries for arm64-v8a and x86_64. No Google x86 host executable runs. ELF load segments use 16 KiB alignment. A host library supports offline JVM tests of UniFFI calls. This host library is not packaged in the Android AAR.

Output is in `core/sdk/build/native/artifacts`. It includes JNI libraries, internal Kotlin bindings, license, tool versions, reference commit, and `SHA256SUMS`. Gradle verifies that manifest before building. Native binaries and bindings stay in ignored build output. A clean checkout must run the script first. Reproducible here means pinned inputs and repeatable commands; byte-identical output across host toolchain versions is not claimed.

The SDK adapter keeps generated records internal. JNA 5.18.0 is required by upstream UniFFI's Kotlin generator. Coroutines support its async callbacks. The transport and Argon2id adapter use upstream exports. Mail reads add the
Velin-owned overlay in `tools/backend/overlay`. The build applies it only to
the exported copy. Gradle checks overlay hashes against the built artifacts.
See [M3c mail reads](M3C-DETAILS.md) for key providers, download limits,
and counter transport behavior.

The pinned Rust dependency graph has known advisories. See `dependency-advisories.json` for exact packages, OSV IDs, aliases, severities when supplied, and fixed ranges. Release requires dependency remediation and a new compatibility check. The fixed reference is retained for this implementation task. A successful offline build does not prove those advisories harmless.

## CI cache

`.github/actions/setup-build/action.yml` caches `core/sdk/build/native/artifacts` when its `reuse-native-sdk` input is `"true"`. Only `ci.yml` sets it. `release.yml` always builds the SDK from source.

- The key covers the runner OS and architecture, Rust 1.97.1, the clang, lld, llvm and gcc package versions, and all files in `tools/backend`. If the build gets an input outside that list, add it to the key.
- The key has no `restore-keys`. A partial match could put an outdated native library in the APK.
- After an exact match, CI skips the clang and lld install, the NDK archive, and `build-sdk.sh`. It still fetches the pinned release and runs `export-source.sh`, because Gradle and `test-read-overlay.sh` read the exported source.
- Gradle checks the cached output against `UPSTREAM_COMMIT`, `SHA256SUMS`, and `OVERLAY-SHA256`, as it does after a build. These checks find outdated or damaged files. They do not prove who built the output, so releases do not use it.

## Read-path verification

1. Run `tools/backend/test-read-overlay.sh` after the native build or `export-source.sh`.
2. Run `./gradlew testDebugUnitTest :core:domain:test :core:html:test assembleDebug --console=plain`.
3. Use the live checks in [M3C-DETAILS.md](M3C-DETAILS.md). Offline tests do not establish server compatibility.

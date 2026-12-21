<!-- tools/readme-art.py makes the images in assets/readme/light/ and assets/readme/dark/. Run it after a change to their texts. -->

<div align="center">

<picture><source media="(prefers-color-scheme: dark) and (max-width: 640px)" srcset="assets/readme/dark/banner-m.svg"><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/banner.svg"><source media="(max-width: 640px)" srcset="assets/readme/light/banner-m.svg"><img src="assets/readme/light/banner.svg" alt="Velin: a native Android mail client for Tuta. End-to-end encrypted." width="100%"></picture>

<a href="https://github.com/kacigaya/velin/releases"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/btn-download.svg"><img src="assets/readme/light/btn-download.svg" alt="Download APK"></picture></a>
<a href="https://kacigaya.github.io/velin/"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/btn-website.svg"><img src="assets/readme/light/btn-website.svg" alt="Website"></picture></a>
<a href="ROADMAP.md"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/btn-roadmap.svg"><img src="assets/readme/light/btn-roadmap.svg" alt="Roadmap"></picture></a>

<picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/badge-analytics.svg"><img src="assets/readme/light/badge-analytics.svg" alt="No analytics"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/badge-e2ee.svg"><img src="assets/readme/light/badge-e2ee.svg" alt="End-to-end encryption"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/badge-m3e.svg"><img src="assets/readme/light/badge-m3e.svg" alt="Material 3 Expressive"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/badge-gpl.svg"><img src="assets/readme/light/badge-gpl.svg" alt="GPL-3.0-or-later"></picture>

</div>

<div align="center">
<a href="assets/demo.mp4"><img src="assets/demo.gif" alt="Velin demo: the inbox, a mail with remote images blocked, the composer, and two panes on a tablet" width="720"></a>
</div>

<h2 id="features"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-features.svg"><img src="assets/readme/light/h-features.svg" alt="Features"></picture></h2>

<picture><source media="(prefers-color-scheme: dark) and (max-width: 640px)" srcset="assets/readme/dark/features-m.svg"><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/features.svg"><source media="(max-width: 640px)" srcset="assets/readme/light/features-m.svg"><img src="assets/readme/light/features.svg" alt="Features: Tuta encryption, safe HTML mail, sorting, writing and replying, offline mail, and layouts for any screen" width="100%"></picture>

<details>
<summary><b>All features</b></summary>

- Sign in with your Tuta address and password. Codes from an authenticator app work for accounts with two-factor authentication.
- Velin stays signed in. It keeps the session keys in the Android Keystore, encrypted with AES-GCM.
- Folders, labels, and unread counters. Mail stays in date order, and unread mail stands out.
- Read mail: decrypted bodies, inline images, and the attachment list. Save an attachment to the device.
- Remote images and tracking pixels stay blocked until you allow them for that mail.
- Mark mail as read or unread. Archive, move, delete, and label it. Undo a move. Empty the trash.
- Report spam and phishing mail. Velin asks before it sends each report.
- Reply, reply all, and forward. The original mail then shows as answered.
- Write drafts. Velin saves a draft again after each change.
- Send confidential mail to other Tuta users. Check a recipient key by hand, and reject a key fingerprint.
- Attach files to a mail, and forward a mail with its original files.
- Saved mail stays on the device, encrypted with an Android Keystore key. Velin brings it up to date after a reconnect.
- Light and dark themes, with Material You colors on Android 12 and later.
- Layouts for phones, tablets, and foldables. Large screens show the mailbox and the mail side by side.

</details>

Velin is alpha software. Sending to addresses outside Tuta, notifications, search, mail settings and multiple accounts are new and not yet checked against a live account. See the [roadmap](ROADMAP.md) for what works now and what comes next.

> [!NOTE]
> Velin is an independent open-source project. It is not affiliated with, endorsed by, or connected to Tuta GmbH.

<h2 id="install"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-install.svg"><img src="assets/readme/light/h-install.svg" alt="Install"></picture></h2>

Download the APK from the [newest release](https://github.com/kacigaya/velin/releases). The file is named `velin-<tag>.apk`. It has native code for arm64 phones and tablets, and for x86_64 emulators, and it needs Android 8.0 or later.

1. Open the file. Allow installs from your browser or file manager if Android asks.
2. Open Velin, and sign in with your Tuta address and password.
3. Enter the code from your authenticator app if your account uses two-factor authentication.

To check a download, compare it with `SHA256SUMS` of the release, or run `apksigner verify --print-certs` on the APK and compare the certificate.

<h2 id="build"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-build.svg"><img src="assets/readme/light/h-build.svg" alt="Build from source"></picture></h2>

Requirements: JDK 21 and the Android SDK (compile SDK 37). Point `sdk.dir` in `local.properties` at your SDK, or set `ANDROID_HOME`. The shared UI library [kit](https://github.com/kacigaya/kit) is a Git submodule in `kit/`, built from source. Copy `local.properties` into `kit/` too, or set `ANDROID_HOME`. The native Tuta SDK must be built first, see [Native SDK build](docs/backend/NATIVE-BUILD.md).

```sh
git clone --recursive https://github.com/kacigaya/velin.git
cd velin
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest :core:domain:test :core:html:test
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. If you cloned without `--recursive`, run `git submodule update --init` first.

<details>
<summary><b>Technical specifications</b></summary>

- **Core platform**: Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.2, JDK 21. Compile SDK 37.2, target SDK 37, min SDK 26 (Android 8.0). CPU types: `arm64-v8a` and `x86_64`.
- **UI & design**: Jetpack Compose with `MaterialExpressiveTheme`, Navigation 3, and adaptive list-detail layouts from `androidx.compose.material3.adaptive`. Dynamic color on Android 12 and later, and a tonal palette from seed `#3D5A98` below that. The app uses the Allo typeface from kit.
- **Cryptography**: the Tuta Rust SDK, pinned to a published Tuta release, built as an AAR with UniFFI Kotlin bindings. It does the entity cryptography and the key derivation. Session credentials go to the Android Keystore.
- **Networking**: OkHttp against `https://app.tuta.com`, with the client version headers the server requires. A WebSocket event bus carries change events for sync.
- **Storage**: an encrypted offline store keyed by the Android Keystore. Velin replays missed events after a reconnect.
- **HTML mail**: jsoup in `:core:html`. It drops scripts, unsafe tags, and external CSS, and blocks remote images until you allow them.
- **No framework glue**: modules are wired by hand from `:app`. No DI framework, no analytics SDK, no crash reporter.

</details>

<details>
<summary><b>Project structure, CI, and release</b></summary>

| Module | Responsibility |
|---|---|
| [`app/`](app/) | Entry point, splash screen, navigation shell, wiring |
| [`core/designsystem/`](core/designsystem/) | Material 3 Expressive theme, color schemes, typography, icons |
| [`core/domain/`](core/domain/) | Domain models, repository contracts, use cases |
| [`core/data/`](core/data/) | Repositories, offline store, decryption pipeline, image consent |
| [`core/sdk/`](core/sdk/) | Pinned Rust SDK AAR and typed Kotlin adapters |
| [`core/network/`](core/network/) | HTTP transport, session headers, WebSocket event bus |
| [`core/notifications/`](core/notifications/) | SSE push connection, background jobs, mail notifications |
| [`core/html/`](core/html/) | Mail HTML sanitizer |
| [`feature/auth/`](feature/auth/) | Sign-in, two-factor codes, saved accounts |
| [`feature/mail/`](feature/mail/) | Mailbox, folder drawer, conversation, composer |

`feature` depends on `core:domain`. `core:data` implements it, and reaches `core:sdk`, `core:network`, and `core:html`. A UI module never touches a raw Tuta entity or a crypto primitive.

- CI: [ci.yml](.github/workflows/ci.yml) runs the tests, Android Lint, and the debug build on each push to `main` and on each pull request. It keeps `velin-debug-apk` for 14 days. That APK is debug-signed, so a later build can need a reinstall.
- Release: a `vX.Y.Z` tag must match `versionName` in [app/build.gradle.kts](app/build.gradle.kts). [CHANGELOG.md](CHANGELOG.md) must have a `## X.Y.Z` section for the tag. [release.yml](.github/workflows/release.yml) builds the signed APK from the `VELIN_KEYSTORE_BASE64`, `VELIN_KEYSTORE_PASSWORD`, `VELIN_KEY_ALIAS`, and `VELIN_KEY_PASSWORD` secrets. It verifies the signature, then publishes `velin-vX.Y.Z.apk` and `SHA256SUMS`. Notes come from `docs/releases/<tag>.md`. A tag with a hyphen becomes a pre-release. See [releasing.md](docs/releasing.md).
- Native SDK: [tools/backend/build-sdk.sh](tools/backend/build-sdk.sh) builds the Rust AAR from the pinned commit. See [NATIVE-BUILD.md](docs/backend/NATIVE-BUILD.md).
- Website: `site/` is a static Next.js export that links the newest release. [pages.yml](.github/workflows/pages.yml) deploys it to GitHub Pages.
- Docs: [architecture](docs/architecture.md), [roadmap](ROADMAP.md), [device testing](docs/device-testing.md), [backend research](docs/research/backend-feasibility.md).

</details>

<h2 id="privacy"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-privacy.svg"><img src="assets/readme/light/h-privacy.svg" alt="Privacy"></picture></h2>

Velin sends requests to your Tuta account server, and to GitHub for the update check, which you can turn off. It has no analytics, no crash reporting, and no third-party pings. Android backup and device transfer are off for the app data.

- Your mail, folders, labels, drafts, and settings stay on your device and on your Tuta account server. Nothing goes anywhere else.
- Saved mail sits in an encrypted store. The key is in the Android Keystore and does not leave the device.
- Remote images and tracking pixels stay blocked until you allow them for one mail.
- Velin keeps no copy of your password. It stores the session credentials it gets back, encrypted with a Keystore key.
- Spam and phishing reports go out only after you confirm them, and Velin says what each report sends.

| Service | Use | Data sent |
|---|---|---|
| [Tuta](https://app.tuta.com) (`app.tuta.com`) | Sign-in, mail, attachments, and live updates | Your address, the encrypted session and mail requests, and the IDs of the mail you open. Mail bodies and attachments travel encrypted as Tuta defines. |
| [GitHub](https://github.com/kacigaya/velin/releases) (`api.github.com`) | Update check once per app start after sign-in (24 hours after the last successful check), the Check button, and update downloads | The user agent `Velin/<version>`. No account data. |

<h2 id="faq"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-faq.svg"><img src="assets/readme/light/h-faq.svg" alt="FAQ"></picture></h2>

- **Is Velin free?** Yes. Open source under GNU GPL v3.0, with no ads, no analytics, and no account of its own.
- **Is it a Tuta product?** No. Velin is an independent client. Tuta GmbH does not endorse it or support it.
- **Do I need a Tuta account?** Yes. Velin signs in to your Tuta account and uses the same encryption.
- **Does it need Google Play services?** No. Dynamic color and the Keystore come from Android itself.
- **Can I send to addresses outside Tuta?** The code is in place, with or without a password, but it is not yet checked against a live account. The latest release cannot do it.
- **Are there new-mail notifications?** The code is in place and needs no Google Play services, but it is not yet checked against a live account. The latest release has none: mail updates when you open the app or return to it.
- **Which devices does the APK run on?** 64-bit ARM phones and tablets, and x86_64 emulators. There is no 32-bit build.
- **How do I verify a download?** Compare the APK with `SHA256SUMS` of the release, or run `apksigner verify --print-certs`.
- **Where do I report a bug?** Open an issue on [GitHub](https://github.com/kacigaya/velin/issues). Do not paste real mail content or account details.

<h2 id="credits"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/readme/dark/h-credits.svg"><img src="assets/readme/light/h-credits.svg" alt="Credits"></picture></h2>

The cryptography and the protocol models come from the [Tuta client](https://github.com/tutao/tutanota), built as the Rust SDK. Velin uses it unmodified and pins it to a published release.

Velin is licensed under the **GNU General Public License, version 3.0** ([LICENSE](LICENSE)). The app and the website bundle the Google Sans Flex typeface, unmodified, under the [SIL Open Font License 1.1](licenses/GoogleSansFlex-OFL.txt). The icons are Material Symbols, under the Apache License 2.0. The mail sanitizer is [jsoup](https://jsoup.org/), under the MIT License. The About screen lists every open-source component and its license.

The README images come from [tools/readme-art.py](tools/readme-art.py). They use the colors of the app and the outlines of its typeface.

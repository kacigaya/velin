# Velin agent notes

Velin is a native Android mail client for Tuta accounts.

## Toolchain

- JDK 21. The Gradle version comes from `gradle/wrapper/gradle-wrapper.properties`. AGP, Kotlin, and library versions come from `gradle/libs.versions.toml`.
- CI uses the Gradle 9.9.2 wrapper and Android SDK platform 37.2 (`compileSdk` 37, minor API level 2). CI installs `platforms;android-37.2` and `build-tools;36.0.0` in `.github/actions/setup-build/action.yml`.
- The native Tuta SDK needs Rust, clang, lld, and the pinned NDK. See [Native SDK build](docs/backend/NATIVE-BUILD.md).
- On the arm64 development host, the Android SDK is in `~/android-sdk`.
- `kit/` is a Git submodule (https://github.com/kacigaya/kit), included with `includeBuild` in `settings.gradle.kts`. Clone with `git clone --recursive https://github.com/kacigaya/velin.git`, or run `git submodule update --init` in an existing clone. kit builds with its own `local.properties`: copy the root one into `kit/`, or set `ANDROID_HOME`. kit must use the same AGP version as the app. To update kit, run `git submodule update --remote kit` and commit the new submodule commit.
- The website needs Node.js 24 or later, and npm with `site/package-lock.json`.

## Commands

From the repo root:

```sh
./gradlew testDebugUnitTest :core:domain:test :core:html:test lintDebug --console=plain
./gradlew :app:assembleDebug --console=plain
```

CI also runs the Rust overlay tests (`tools/backend/test-read-overlay.sh`) after the native SDK setup. CI reuses the cached native SDK output when no build input changed. Releases always build it from source. See [CI cache](docs/backend/NATIVE-BUILD.md#ci-cache).

The debug APK is in `app/build/outputs/apk/debug/`. Lint reports are in `<module>/build/reports/`.

## Layout

- `app/`: activity, navigation, and adaptive shell. `VelinApplication` implements `AppGraph` by hand.
- `core/designsystem/`: the Velin brand (`VelinBrand`), icons, and shared components. It exposes `app.kit:theme` to the feature modules.
- `core/domain/`: domain models and repository interfaces. Pure Kotlin.
- `core/data/`: repository implementations, offline store, and credential store.
- `core/network/`: HTTP transport and the event bus.
- `core/notifications/`: SSE push connection, background jobs, and mail notifications.
- `core/sdk/`: adapter for the native Tuta SDK AAR.
- `core/html/`: HTML mail sanitizer (jsoup).
- `feature/auth/`, `feature/mail/`: sign-in, and the mailbox, reader, and composer.
- `site/`: download website. `tools/`: repo scripts and the native SDK build. `docs/`: long-form documents.
- `kit/`: shared Compose UI submodule. `:core:designsystem` exposes `app.kit:theme`. `:app` and `:feature:mail` use `app.kit:ui`: status views, settings rows, About and license screens, links, and list dates.
- `assets/`: logo, demo video, and README art. `licenses/`: third-party license texts.

## Architecture

See [architecture](docs/architecture.md). Dependency direction: `feature → domain ← data → (sdk, network, html)`. Feature modules never depend on data modules. `:app` wires implementations to interfaces by hand, with no DI framework.

## Rules

### Typography

The app font is Allo. kit bundles it in `:theme` under the SIL Open Font License 1.1. `KitTheme` sets it for the whole Material type scale, with the roundness axis (`ROND`) at 50, the `KitBrand` default. The app theme is `KitTheme(VelinBrand)`. `VelinBrand.kt` in `core/designsystem` comes from kit's generator. Regenerate it instead of editing it:

```sh
uv run kit/tools/gen_color_schemes.py "#3D5A98" core/designsystem/src/main/kotlin/app/velin/core/designsystem/theme/VelinBrand.kt
```

The website uses `site/app/fonts/google-sans-flex.woff2`, under the SIL Open Font License 1.1. Keep `licenses/GoogleSansFlex-OFL.txt` with it.

### Open-source licenses

`app/src/main/kotlin/app/velin/navigation/OpenSourceLicenses.kt` lists every runtime dependency, the Tuta SDK with its Rust crates and native libraries, and the bundled fonts, icons, and data, grouped by license. Each license kind has one text in `app/src/main/res/raw/`. `license_velin.txt` is a copy of `LICENSE`.

- When a runtime dependency, the kit commit, the Tuta SDK pin, or a bundled font, icon set, or data file changes, update the list. Check `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` and the `cargo tree -e normal` output of `tuta-sdk` for the Android targets.
- Take each license from the dependency POM or the upstream LICENSE file. Never guess a license.
- `AboutScreenTest` fails if a license kind has no text or no entry.

### README art

The header images, buttons, badges, feature cards, and section headings of `README.md` are SVGs in `assets/readme/light/` and `assets/readme/dark/`. `tools/readme-art.py` writes them. It shapes the text with the app typeface, so an SVG image needs no font. Run it from the repo root after a change to the texts, the palette, or the font:

```sh
uv run tools/readme-art.py
```

- The palette is copied from `light` and `dark` in `VelinBrand.kt`. Copy it again when that file changes. The banner uses the launcher tile color `#2E4578` from `velin_brand.xml`.
- The features are in `FEATURES` of the script. Keep them in step with the features block of `site/app/config.ts`.
- A text that does not fit its box stops the script. Shorten the text or change the layout.
- `assets/demo.gif` (720x406, 10 fps, 96 colors, 20 px corners) comes from `assets/demo.mp4`. The corners are transparent, so they show the page background in light and dark. Make it again when the source changes:

  ```sh
  ffmpeg -i assets/demo.mp4 -filter_complex "\
  [0:v]fps=10,scale=720:-2:flags=lanczos,format=rgba,\
  geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='if(lte(hypot(X-clip(X,20,W-1-20),Y-clip(Y,20,H-1-20)),20),255,0)',\
  split[s0][s1];\
  [s0]palettegen=max_colors=96:stats_mode=diff:reserve_transparent=1[p];\
  [s1][p]paletteuse=dither=none:diff_mode=rectangle:alpha_threshold=128" \
    -loop 0 assets/demo.gif
  ```

  A reserved transparent index stops the encoder from reusing pixels between frames, so the file grows. Dithering at 192 colors makes it about 15 MB. `dither=none` at 96 colors gives about 6.3 MB. The `20` is the corner radius.

## Testing

Record the screenshots from the repo root:

```sh
./gradlew :feature:mail:testDebugUnitTest --tests '*MailScreenshotTest*' -Proborazzi.record=true
./gradlew :feature:auth:testDebugUnitTest --tests '*SignInScreenshotTest*' -Proborazzi.record=true
./gradlew :app:testDebugUnitTest --tests '*ShellScreenshotTest*' --tests '*SettingsScreenTest*' --tests '*AboutScreenTest*' -Proborazzi.record=true
```

The mail screenshots are in `feature/mail/build/outputs/roborazzi/`. The sign-in screenshots are in `feature/auth/build/outputs/roborazzi/`. The shell, Settings, About, and Licenses screenshots are in `app/build/outputs/roborazzi/`.

The Android 15 redroid test device is at `127.0.0.1:5555`. Set `QEMU_LD_PREFIX=~/android-sdk/x86_64-root` to run the SDK's x86-64 ADB. See [Device testing](docs/device-testing.md) for commands.

## Releases

Follow [Releasing Velin](docs/releasing.md). Wait for CI on `main` to pass before pushing the version tag.

- The tag must be `v<versionName>`, for example `v0.9.0-alpha.3`. The About "What's new" link opens the release of that tag. `CHANGELOG.md` must have a `## <tag without v>` section.
- `CERT_SHA256` in `release.yml` pins the signer certificate. The release fails if the APK has another signer.
- The Release workflow publishes the signed APK and `SHA256SUMS` to GitHub Releases. GitHub Pages rebuilds from that release.
- The in-app update check (kit `:update`, wired in `app/src/main/kotlin/app/velin/settings/UpdateStore.kt`) reads those releases. It expects the assets `velin-v<versionName>.apk` and `SHA256SUMS`. If `release.yml` renames them, change `UpdateSource` too.

## Website

The download site lives in `site/`. It is a Next.js static export, made from the `android-site` skill template.

- Template version: `site/.template-version`. To update the site, follow "Update a site" in the `android-site` skill. Do not edit `globals.css` or other template files per app.
- Content: `site/app/config.ts`. Colors: `site/app/tokens.css`. The 18 `--md-sys-color-*` values are copied from `light` and `dark` in `core/designsystem/src/main/kotlin/app/velin/core/designsystem/theme/VelinBrand.kt`. Copy them again when that file changes.
- Logo: `npm run build` and `npm run dev` copy `assets/logo.svg` to `site/public/logo.svg`. The build also makes `og.png` (1200x630) and `apple-touch-icon.png` from the config, the logo, and the screenshot.
- Phone screenshot: `site/public/screen.jpg` comes from `docs/screenshots/mailbox_light.png`. Make it again when the source changes, then set `screen.height` in `config.ts`:

  ```sh
  ffmpeg -i docs/screenshots/mailbox_light.png -vf "scale=564:-2:flags=lanczos" -q:v 4 site/public/screen.jpg
  ```

- Media: `site/public/demo.mp4` and `site/public/demo-poster.webp` come from `assets/demo.mp4` (1920x1080). Make them again when the source changes:

  ```sh
  ffmpeg -i assets/demo.mp4 -vf "scale=1280:-2:flags=lanczos" -c:v libx264 -crf 24 -preset slow -pix_fmt yuv420p \
    -c:a aac -b:a 96k -movflags +faststart site/public/demo.mp4
  ffmpeg -ss 5 -i assets/demo.mp4 -frames:v 1 -vf "scale=1280:-2" -c:v libwebp -quality 80 site/public/demo-poster.webp
  ```

  The poster is the inbox frame at 5 s.
- Download link: the build reads the newest non-draft release from the GitHub API. A single APK in the release counts as the universal APK. The build fails if the release has no APK.

Commands, from `site/`:

```sh
npm ci
npm test
GITHUB_TOKEN=$(gh auth token) PAGES_BASE_PATH=/velin npm run build
```

The output is in `site/out/`. The base path on GitHub Pages is `/velin`. The URL is `https://kacigaya.github.io/velin/`.

Deploy: `.github/workflows/pages.yml` runs on a push to `main` that changes `site/**`, `assets/logo.svg`, or the workflow file. It also runs when the `Release` workflow succeeds, when a release is published, edited, or deleted, and on a manual run. The `Release` trigger is required: `release.yml` publishes with `GITHUB_TOKEN`, and GitHub does not start other workflows from events that `GITHUB_TOKEN` makes. If you rename the `Release` workflow, change `workflows: [Release]` in `pages.yml`. On a release event, the `redeploy` job starts the workflow again on `main`, because the `github-pages` environment accepts only `main`. Do not remove it. A pull request that changes the site runs the tests and the build, without a deploy. Pages must use the "GitHub Actions" source.

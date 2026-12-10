# Contributing

Use the [issue tracker](https://github.com/kacigaya/velin/issues) for bugs and feature requests. Use [SECURITY.md](SECURITY.md) for security problems. Do not put mail content, mail addresses, passwords, session tokens, or signing keys in issues, logs, screenshots, or test fixtures.

## Set up

1. Install JDK 21 and the Android SDK platform that `compileSdk` names in the module build files.
2. Clone the repository.
3. Set `sdk.dir` in an untracked `local.properties` file, or set `ANDROID_HOME`.
4. Build the native Tuta SDK as [docs/backend/NATIVE-BUILD.md](docs/backend/NATIVE-BUILD.md) describes. A clean checkout cannot build the app without it.
5. Read [architecture](docs/architecture.md) and the [roadmap](ROADMAP.md).
6. Run `./gradlew :app:assembleDebug`.

Use the Gradle wrapper (`./gradlew`). `gradle/wrapper/gradle-wrapper.properties` sets the Gradle version. `gradle/libs.versions.toml` sets the AGP, Kotlin, and library versions.

## Make a change

1. Keep the change focused. Discuss large features and production dependencies in an issue first.
2. Keep feature modules dependent on `:core:domain`. Do not import `:core:data`, `:core:sdk`, or `:core:network` into a feature module.
3. Keep requests in the shared transport. Do not log mail content, addresses, URLs, or tokens.
4. Add focused tests for changed behavior. Use local fixtures, not a live Tuta account.
5. Add an entry under `## Unreleased` in [CHANGELOG.md](CHANGELOG.md) when behavior changes. Update the README and the docs too.
6. Use [Conventional Commits](https://www.conventionalcommits.org/) for commit messages, for example `fix(mail): keep rows during refresh`.

## Verify and submit

1. Run `./gradlew testDebugUnitTest :core:domain:test :core:html:test lintDebug :app:assembleDebug --console=plain`.
2. If you changed the UI, record the screenshots with the commands in [AGENTS.md](AGENTS.md#testing) and look at each changed image.
3. Open a pull request with the problem, the new behavior, and the checks you ran.
4. State each check that you could not run, and the reason.

Do not update a screenshot reference to hide a failure. Do not commit `local.properties`, signing keys, passwords, or unrelated changes.

Contributions use the project's [GPL-3.0 license](LICENSE). Keep the license notices for the bundled font in `licenses/`.

# GitHub builds and downloads

The Android APK workflow builds and runs unit tests on pushes to `main`, version
tags and manual runs from the Actions page. It signs the release APK with a
stable key, verifies the signature and publishes an artifact with its SHA-256
checksum. Artifacts are retained for 90 days; downloading them requires GitHub
login. Version tags additionally publish the APK on the Releases page, where
users can download it without logging in.

Configure these repository Actions secrets once:

- `DROIDPAD_KEYSTORE_BASE64`: base64-encoded keystore file.
- `DROIDPAD_KEYSTORE_PASSWORD`: keystore password.
- `DROIDPAD_KEY_ALIAS`: key alias.
- `DROIDPAD_KEY_PASSWORD`: private-key password.

Keep a backup of the signing key. Reuse it for every release so Android can
install updates without removing the app or its saved settings. Never commit
the keystore or passwords. This fork uses the same signing certificate as its
local device builds; upstream or other forks may use different certificates.

To release a version, increment `versionCode` and `versionName` in
`app/build.gradle.kts`, update `docs/RELEASE_NOTES.md`, and push the commit to
`main`. Then create and push a matching tag, such as `v1.1.3`. The workflow
checks that the tag matches the compiled APK's version and publishes only
after building, testing, signing and checksum verification succeed. Do not
reuse published tags; use a new version for subsequent releases.

Builds use JDK 17, the checked-in Gradle wrapper and Android SDK 36. No local
repository mirror configuration is required on the GitHub runner.

# Denar AI Android testing preview

Independent Android app; the existing Expo project is untouched. The root
AGPL-3.0 licence and upstream notices apply. Build in this folder with Gradle
8.11.1, JDK 17 and Android SDK 35: `gradle :app:testDebugUnitTest :app:assembleDebug`.
The personal repository's workflow tests, packages and verifies the APK.

## 0.2.0 preview
- Search and open encrypted conversations, view older versions, create chats and
  projects, and sync immutable versions to the same Drive appDataFolder as Desktop.
- Default read-only until the user enables uploads. Offline encrypted drafts and
  responses queue for retry; verified versions are never overwritten or deleted.
- Text chat, direct HTTPS OpenAI-compatible Responses or Chat Completions API,
  explicit provider/model/reasoning selection, bounded recent context and actual
  reported usage when available. No automatic paid retries or provider switching.
- Optional device-protected unlock; Android Keystore-encrypted provider settings.
  Recover a single APIKO key only from a matching authenticated Desktop vault;
  arbitrary providers or ambiguous keys require manual configuration.
- No plaintext chat or API keys synced. Cached opened chats and local queued
  records can be read offline. Unopened cloud chats need connectivity.
- Attachments, streaming, rich widgets, automatic model routing, push alerts,
  full memory sync and project rename/move/delete are not implemented. Real-device
  login, live API and round-trip sync validation are required before daily use.

## Permanent signing (one-time)
Run the reviewed `ci/setup-signing.ps1` on your own Windows PC, not a public
runner. It creates or reuses a local PKCS#12 signing key, with a random password.
It will use GitHub CLI only if signed into the personal account; otherwise it
guides manual creation of the three encrypted Actions secrets. Back up both the
PFX and password securely. Never put them in source code, chat or Actions variables.
The three secrets are DENAR_ANDROID_KEYSTORE_BASE64, DENAR_ANDROID_STORE_PASSWORD,
DENAR_ANDROID_SIGNING_SHA1. The build detects the alias and checks the fingerprint.

Register a new Android OAuth client in the existing **denar-ai** Google Cloud
project using package `ai.denar.mobile` and the script's public SHA-1 fingerprint.
The permanent Android OAuth registration is client
`515966703124-j24200gv63dn7sqs3h5omqssr1ie9p0m.apps.googleusercontent.com`
for `ai.denar.mobile` and public certificate SHA-1
`A7:AF:6E:85:B8:5E:DB:00:EF:CC:85:36:C4:69:93:61:67:E3:3A:67`.
Google Play Services selects the Android registration by package and signing
certificate; no OAuth client secret or literal client ID is needed in the app.
The release signing check pins this public certificate independently of the secrets.
Do not copy Desktop OAuth secrets to Android. Sign in with the same Google account
and existing encrypted sync passphrase; optional device protection remembers the
derived key, not the passphrase. Keep the previous OAuth client until migration
is complete. The original debug-signed preview requires a one-time uninstall before
installing the permanently signed APK; its cloud records remain safe.

Without secrets CI produces a test-only APK and will not publish it. With all
three secrets, the verified release pipeline publishes an immutable signed APK
and checksum. Never rotate the signing key casually.

The desktop-derived protocol fixtures contain only synthetic test data.

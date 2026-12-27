# Denar AI Android sync preview

Independent Android preview in the Denar AI Mobile fork. The current Expo
application stays untouched. Source is distributed under the root AGPL-3.0
licence; preserve the upstream notices. Build inside this folder with
Gradle 8.11.1, JDK 17 and Android SDK 35: `gradle :app:testDebugUnitTest :app:assembleDebug`.
The personal repository's Denar Android preview workflow also builds the APK and
publishes its SHA-256 and signing certificate.

## Google setup for the first device test

In the **existing Denar AI Google Cloud project**, register an Android OAuth
client with package `ai.denar.mobile` and the SHA-1 from the workflow's
SIGNING-CERTIFICATE.txt. The desktop client and Android client must be in
the same Google Cloud project; don't copy desktop OAuth secrets to Android.
Open the app, connect the same Google account, and enter the existing encrypted
sync passphrase. This preview uses the Drive appDataFolder only, not Firestore
for content, and does not write to Drive.

The preview reads v2 text records and v1 encrypted project/activity metadata.
It checks HMAC identities, AES-GCM tags, and the Drive body size and digest.
Downloaded ciphertext is cached in account-specific private no-backup storage;
tokens and the passphrase are not persisted. Only chats previously opened
online are available offline. Project names and memberships are read-only.
Older versions can be inspected separately. This preview does not yet send
messages, upload new chats, sync API keys, or support attachments.

An unsigned CI environment creates a temporary debug signing certificate,
which changes between clean runners. For stable installation updates and
Google OAuth, configure a user-owned signing keystore through CI secrets
DENAR_ANDROID_KEYSTORE_BASE64, DENAR_ANDROID_STORE_PASSWORD,
DENAR_ANDROID_KEY_ALIAS and DENAR_ANDROID_KEY_PASSWORD. Keep these outside the
repository and retain a secure backup. This preview is not production-signed.

The desktop-derived protocol fixture contains synthetic test data only.

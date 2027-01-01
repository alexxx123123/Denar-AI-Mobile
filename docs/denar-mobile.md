# Denar AI Mobile — Android preview 0.1.0

This is an independent AGPL-3.0 fork of [Cherry Studio App](https://github.com/CherryHQ/cherry-studio-app), retaining the upstream source, history and license notices. The Windows project is [Denar AI Desktop](https://github.com/alexxx123123/Denar-AI-Desktop). This preview is not a production-signed release.

## Usage
- Choose an existing AI service in onboarding or Settings → Model service. Use your own provider credentials; API requests may incur your provider's normal charges. No upstream account is needed.
- For access to the PC, open Windows Device connections, enable the pairing method you choose (LAN or your own relay), and create a QR invitation. On Android open Settings → Connect to Denar Desktop, then scan and confirm the requested scopes on both devices. The PC must be online and Denar running; never publish an unauthenticated AI endpoint to the internet.
- The fork retains upstream encrypted pairing, remote agents, provider import and explicit permission flows. Their interoperability with the current Denar Windows build requires a physical-device acceptance test.
- Ordinary chat, local mobile storage, attachments, voice, model settings and tools are inherited from the upstream app. Desktop Smart Auto, Google Drive chat/memory synchronization, Windows document generation, GPU lifecycle and API benchmark parity are **not yet ported**. Remote agent data is not a full chat-history sync. No silent cloud fallback or API spending is added.

## Android CI
The Denar Android preview workflow uses a GitHub-hosted Linux runner and a frozen lockfile and Android 17 API 37.0 compile SDK (required by Expo SDK 58; target SDK remains 36), tests provider and pairing contracts, and verifies the signed ARM64 APK plus SHA-256. No EAS account, Apple build, store credentials, or third-party release tokens are required by this workflow. Test signing is not production signing: do not distribute the preview as a trusted release or use the preview signing key for production. Upstream OTA, upstream account configuration and reporting are disabled; selected AI services and configured network tools still make their own network requests. Upstream diagnostic upload credentials are not embedded, and Denar has its own [privacy notice](../PRIVACY.md). General upstream integrations and their terms remain separate.

## Acceptance checklist
1. Install on an ARM64 Samsung phone; open offline; confirm Denar branding and no forced login.
2. Configure a mocked or existing provider, send a text/image chat, cancel streaming, restart and recover chat history.
3. Pair with the desktop on a private network, test reject/approve, import a provider without granting secrets by default, revoke the device, then verify it can no longer connect.
4. Run a remote agent, check progress/approval and native attachment delivery; confirm no app-level automatic paid fallback.
5. Verify local chat remains accessible when PC is unavailable. Do not claim shared chat history or full feature parity until implemented and verified.

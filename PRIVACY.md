# Denar AI Mobile — preview privacy and data handling

Denar AI Mobile is an independent AGPL-3.0 application. This notice describes the Denar Android preview, not the terms of third-party providers.

- Mobile chats, settings and credentials are handled by the local app. Keep your device and backups protected.
- When you select an external AI provider, the app sends the content necessary for that request to that provider; its terms, pricing, retention and security practices apply.
- Optional tools (including browser, web search, connected MCP servers, and requested device information) can communicate with their configured destinations and AI providers. Review permissions before enabling them.
- Pairing with Denar Desktop uses the chosen LAN or self-hosted relay and requires your approval. Remote data remains subject to the desktop's settings and permission scopes. The preview does not implement full desktop chat-history synchronization.
- The Denar preview disables upstream account configuration, OTA updates, reporting services and upstream diagnostics upload credential provisioning. Diagnostic files exported locally may contain sensitive information; review and redact them before sharing.
- Android preview packages are distributed as test-signed GitHub Actions artifacts, not production-signed store releases.

See [the mobile preview notes](docs/denar-mobile.md) and [Denar Desktop's privacy information](https://github.com/alexxx123123/Denar-AI-Desktop/blob/denar-dev/PRIVACY.md). For questions, use the Denar repository's issue tracker, without disclosing private information.

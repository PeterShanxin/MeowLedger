# Security and privacy · 安全与隐私

MeowLedger 0.2.4 is a prototype. No production support or response-time commitment has been established. Use synthetic data for evaluation. If you disclose a problem, include the revision, platform, expected behavior and a minimal synthetic reproduction.

## Reporting

Use a private security reporting channel only if the repository explicitly offers one. If no private channel is available, ask the maintainer for a private contact with a short, non-sensitive request. Never post a ledger, account identifier, receipt, launch link, signing key or detailed sensitive report to a public issue. Do not assume the repository has GitHub private vulnerability reporting enabled.

## What to protect

- Databases, notes, images and exports are plaintext. The app has no independent database encryption or secondary lock. Device storage protection and local account permissions matter. Image metadata may include location.
- Android uses app-private storage. Screenshots work on ordinary screens. The sheet that takes the device code and recovery key requests a secure window, so it stays out of screenshots and recent apps. The manifest disables backup. Rules exclude the app data domains from Android cloud backup and device transfer. Platform or vendor behavior may differ. User-selected export destinations can upload files independently. Keep a verified manual backup before any uninstall.
- The Web server binds only to `127.0.0.1`. Anyone with the current management link may control the ledger. The UI removes the fragment from the address bar and keeps the credential in session storage. Do not forward the port, share the terminal or publish the link. Stop the process to invalidate it.
- Only grant a local agent the MCP role it needs. Read access includes notes. The client may send data elsewhere. A proposal requires separate UI approval. Tool roles do not isolate another process with filesystem access under the same OS account.
- Open untrusted CSV as plain text. Spreadsheet programs may evaluate fields as formulas. A matching SHA-256 checksum cannot establish who created a backup. Check provenance and restore to an empty disposable book first.

## Developer builds

The build uses a fresh short-lived test key per invocation. The optional QA package exposes a provider that generates a simulated image for the disposable emulator. It is absent from the app package. Never install the QA package on a personal device. No production identity, key material, signing service or publishing workflow is included.

数据库和完整备份含有明文账目及原图。请使用私有目录，避免同步盘。不要把启动链接交给自动化助手。提交问题时仅提供虚构样本。若没有公开说明的私密报告渠道，请先联系维护者确认渠道。

## Optional private sync

Read [the local sync review](docs/SYNC.md). The worker sees timing, source, device authorization, message sizes and opaque ciphertext. The service must never receive the recovery key or private files. Enrollment is operator-only. Android can remember credentials in a Keystore-backed envelope. This does not authenticate the person opening the app. Desktop credentials live in the running JVM. Lock sync before leaving a device unattended. Do not change account-wide Cloudflare Access settings. Encrypted traffic does not encrypt the local database, backups, clipboard or a running process. Do not approve a real deployment without reviewing access, revocation, logging, quotas and recovery. The test loopback exception is excluded from the Android manifest shipped in this tree.

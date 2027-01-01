# Working on MeowLedger

Start with [README](../README.md), [architecture](ARCHITECTURE.md), [coding](CODING_STANDARDS.md), [writing](WRITING_GUIDE.md), [security](../SECURITY.md) and [tests](../CONTRIBUTING.md). These instructions apply to humans and automated contributors.

## Scope the change

1. Identify the user-visible behavior and the paths it affects. Inspect the working tree first. Preserve unrelated changes.
2. For transaction or backup changes, read [FORMAT](../FORMAT.md) and add a failing regression before changing shared code. Keep Android and desktop on the same rules.
3. For API changes, read [API](../API.md). Identify the reader, proposer and local approver. Never give an agent the Web management link.
4. Keep app behavior changes separate from formatting, generated output and release work. A local build does not authorize a remote push, publication, signing with a production identity or a new service.

## Work with disposable data

Use a fresh checkout, a temporary database and synthetic receipts. Never discover or open an existing user ledger for testing. Do not upload exported files, private directories, screenshots from a user device or startup URLs. Do not clear an installed app to make a test pass.

## Verify and hand off

Follow [CONTRIBUTING](../CONTRIBUTING.md) for prerequisites. Run `bash scripts/ci.sh` in a clean checkout. Exercise the changed user entry point. For visual changes, compare matching data, viewport, theme and font override. For performance changes, keep the baseline and report slow cases as well as improvements.

Inspect `git diff --check` and `git status --short`. Explain behavior, evidence, remaining risks and skipped checks. Keep secrets, generated binaries and temporary data outside the commit. Update this guide once if a shared rule changes. Keep the two root pointers identical.

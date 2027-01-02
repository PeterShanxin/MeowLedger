# Coding standards

Keep changes local to the affected layer. Use the Java platform, Android SDK and browser APIs already in the project. Explain new dependencies, including their size, source, license and offline behavior. Keep code readable in the surrounding style. Use UTF-8. Avoid reformatting unrelated files.

## Ledger invariants

- Put financial rules in `core/Ledger.java`. Target Java 8 language features for the shared core and Android. Desktop Java targets JDK 21.
- Parse decimal input once. Use exact integers in minor units and checked arithmetic. Use decimal strings across JSON and BigInt for Web amount arithmetic. Floating point is suitable for chart geometry only.
- Keep totals per currency. For a cross-currency transfer require the actual received amount. Check both sides. Test the sign, rounding boundary, negative balance, overflow and totals beyond 2^53 minor units.
- Preserve record order, stable IDs and reversal links. Reject conflicting IDs. Replayed identical records must have no effect. Never silently discard a receipt.
- Bind all SQL values. Apply the journal record, derived balance and capacity change in one transaction. Preview rolls back. A failed import must leave no partial effects. Test rollback after a valid first row and an invalid last row.
- Treat `paw/1` as a portable contract. For changes, document compatibility and recovery, and test both formats in an empty database.

## UI and interfaces

Keep JVM-only APIs out of Android. Keep blocking database and file work off the Android UI thread. Follow the activity lifecycle, ignore stale results and keep the quick-entry flow usable with the keyboard open.

Use theme roles and accessible names. Preserve visible currency, signs and decimal points. Keep amounts tabular and manual font choices independent. Exercise 320 dp layouts, large text, light and dark modes, long Chinese labels and Latin text. Include text or symbols for state in addition to color.

Treat imported names, notes, receipt bytes and agent suggestions as untrusted. Escape text for its output context. Keep the local Web management API separate from the restricted MCP tools. Never log the launch URL or the body of a real transaction.

## Generated resources and performance

Edit artwork in `tests/illustrate.py` and `tests/PocketArt.template`. Regenerate with `python3 tests/illustrate.py` and review both outputs. Keep the font subset, attribution and hash checks together. Do not commit full upstream fonts or toolchains.

For a data-path change, compare the same seeded ledger on both revisions. Report query counts, cold versus warmed runs, sample counts, median, P95 and any regressions. Separate rendering, storage and startup measurements. Keep raw test data synthetic.

## Maintenance baseline

Android Main has about 1,440 lines and each screen class under 500. Ledger has about 800, and the Web script about 1,000 including the generated illustration prelude. These are review aids, not pass/fail thresholds. When modifying a large method, give a cohesive new responsibility a small tested boundary. Avoid a broad rewrite in the same patch.

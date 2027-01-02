# Multi-currency ledger: protocol proposal and executable example

**Exploration only.** No application entry point, production database, sync vault, build or API changes in this branch. The example proves arithmetic and exposes the data-format compatibility boundary. It does not ship a daily updater or implement the Android/Web screens yet.

## Experience

- Leave each wallet's currency as its default. Tap the short currency code directly to the left of the amount to choose another currency; keep the same fast keypad, category and receipt flow.
- For a foreign-currency entry show the settlement amount in the selected wallet currency immediately below the amount. If an indicative rate is available, use it as an estimate, with its date. Tap the settlement amount to replace it with the actual bank/card amount. With no usable rate, enter the actual amount; never assume a 1:1 rate.
- Example (illustrative rates): a MYR 20.00 lunch on an SGD wallet is displayed as MYR 20.00; the indicative amount is SGD 6.00. The user enters the observed SGD 6.13 charge. The balance changes by SGD 6.13, not MYR 20 or the estimate. Receipt, category, date and original currency stay intact.
- Statistics defaults to a separately selected reporting currency, initially the user's current default. Tap the displayed currency to choose another supported currency; totals include all wallets. Wallet-level balances remain in the wallet currencies. Transfers are neither expense nor income; refunds reduce expense.
- A reported total uses actual wallet settlement amounts in the selected base when possible; other wallet currencies are expressed using the immutable reference quote selected for the transaction date. In MYR view, the same SGD 6.13 settlement is converted using its pinned reference, not silently substituted by the original MYR 20.00. Details still show both original and settlement amounts. Label a converted aggregate “≈” and make the quote date available on detail.
- If any amount lacks a quote, show a partial known subtotal plus unconverted amounts by currency and count (not a complete-looking zero or total). Same-currency entries never require a quote. Keep the user's original receipt and transaction accessible while offline.

## Public reference cache

Use the ECB [reference rates](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html) and [90-day XML archive](https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml). ECB publishes on working days and states that rates are for information, not actual market transactions. All eleven currencies already supported in the app are covered, including EUR as the base. A future backfill uses the [public historical archive](https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.xml) in bounded chunks.

- Fetch a fixed public resource at most once per day while foregrounded/willing, via HTTPS; never send a ledger ID, an amount, a transaction date, an account, a device code, or a secret. Check HTTP status, bounded content size, date coverage and complete supported rows before commit. Cache the last successful public data; do not require network to record a same-currency transaction. Back off on failure.
- Use the last complete publication on or before the transaction date; permit up to seven days of lookback for weekends/holidays. Past dates may be unresolved until the historical archive is imported. Never use a future or arbitrarily old reference rate.
- Snapshot identity: `ECB + publication day + canonical SHA-256 of sorted EUR-based decimal quotes`. Complete date snapshots are immutable. A conflicting official revision is not silently substituted: retain the first accepted snapshot and surface the conflict for an explicit revaluation operation (outside this feature).
- Reporting-day mapping is first-pinned per local transaction date, **not** re-looked-up at every chart refresh. A newly filled-in earlier publication does not alter a previously pinned reporting date. A date without a quote is unpinned and can be resolved later; this is labeled as resolving missing data, not changing an existing amount. Sync/export must preserve snapshots and selected mappings so two devices produce consistent results.
- Reference values are decimal strings, exact ratios for conversion; minor-unit amounts are signed integers in the existing two-decimal currencies. Calculate `amountMinor × targetPerEUR ÷ sourcePerEUR`, then round once to minor units (HALF_UP, including negative amounts for refunds). A foreign receipt reaching zero on estimated settlement requires a positive actual wallet entry instead. No IEEE floating point or rounded cross-rate in calculations. Checked overflow raises an error; aggregations use checked signed integer addition.

## Versioned data model (proposal before implementation)

The current `paw/1` stores 13 immutable row fields and uses the selected wallet currency implicitly. It cannot preserve separate original/settlement amounts or an FX snapshot for a reporting currency. **Simply adding optional JSON keys is unsafe:** the v1 sync receiver calls `Ledger.row`, which reads the old 13 keys and ignores unknown keys. The prototype confirms that hazard; v1 backup importer separately rejects unknown version or extra columns.

Propose a **`paw/2` format and new v2 encrypted sync envelope** as a single coherent boundary, rather than overload `note`, `link`, `dest`, or existing transfer fields, which would compromise other functionality. Exact field names can be reviewed before migration.

| Field / table | Purpose |
| --- | --- |
| Existing record `amount`, `account` | Amount in existing wallet currency; same behavior for balance projection, actual transfer legs and receipts |
| `originalCurrency`, `originalAmount` | Explicit immutable transaction currency and positive original minor amount; empty for nonmonetary events; old normal entries derive these from the wallet and amount |
| `settlementSource` | `same`, `actual` or `estimate`; actual ratio stored exactly as settlement / original; not a rounded string |
| `settlementQuoteRef` | If ECB estimate used, reference to the exact date snapshot; an optional reference may also be retained for actual charges, never overwriting the amount |
| `fx_snapshot` journal events / projection | Immutable complete canonical quotes for the supported currencies, keyed by digest; no per-record duplicate full-rate table |
| `fx_reporting_pin` journal events / projection | Transaction day to exact snapshot identifier, once pinned; conflict pauses rather than rewriting, missing until resolved |

For transfers retain current sent/received legs and currencies; optional actual-rate provenance is determined from those two amounts without consuming a separate expense. For a refund use the original expense link, preserve the original currency where provided, validate cumulative refunded wallet minor amounts against the remaining original settlement; use the **actual credited amount**; if a refund involves a changed exchange rate, do not pretend the ratio is fixed. Define an explicit gain/loss adjustment if refunds exceed the original settlement instead of bypassing existing refund bounds. Void projects the original settlement in reverse and must not erase quote provenance. Recurring bills and budgets continue to specify their own currency; no unexpected conversion of planned values.

Use a transactional schema upgrade with a pre-upgrade verified full backup and apply journal, snapshots, pins, capacity, balance and sync queue updates atomically. A v1 record restored into a v2 ledger derives original currency and amount without rewriting IDs/time/receipt. A pure v1 export remains possible only when all data are representable, otherwise give v2 by default and make any intentionally lossy **report CSV** a distinct labeled non-backup export.

### Downgrade and sync

- New client reads v1 and v2, old code cannot read v2 backup data. v2 JSON/CSV checksum covers all added canonical fields and metadata including snapshot/pin records with unambiguous deterministic order; no checksum over an old-field projection.
- Old binaries cannot be trusted to reject all unknown columns of an upgraded local SQLite database. Do not allow in-place desktop downgrade against that database: separate migration location and preserve a verified v1 backup, explicitly distinguish old data from new. Android normal package upgrades prevent downgrade; a forced reinstall or copied DB is not a supported recovery path.
- V2 sync uses versioned AAD/envelope (e.g. `MeowLedger/2/`) and a new vault generation/endpoint capability gate, not only optional fields in a v1 envelope. An older client fails authenticated decryption or is refused by the v2 endpoint before any row changes. Never send v2 data over an existing v1 channel. Existing v1 vault stays read-only/retained until user-controlled export, migration and recovery verification. Don't enable v2 sync by changing production relay settings during this task.
- Backup and sync tests must cover cross-version rejection before partial writes, identical ID replays, mixed old data import, conflicting snapshots, duplicate pins, lost acknowledgements, concurrent edits, restore/restart and reversal.

## Next implementation gates

1. Review v2 storage/envelope migration and desktop downgrade strategy. Then implement full transactional model, quote cache and history mapping; keep existing per-currency view and MCP shape backward compatible by adding an explicit reporting view/parameter rather than silently reinterpreting an old client's `currency`.
2. Run synthetic core, restore, CSV/JSON, kernel/SQLite and isolated relay migration tests. Check large-ledger query count and amortized report conversion (date/currency grouping only if rounding policy is preserved; never round after aggregation if per-row rounding is required). No raw ledger used.
3. Implement paired Android and local Web controls, verify exact wallet settlements, missing quote UX, report switching, narrow/large/dark layouts and actual screenshots. No live deployment, real ledger, signing or merge until the full feature is validated and approved.

## Reproduce the prototype

From repo root, with already installed existing pinned dependencies:

```sh
bash run.sh build
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' -d build/classes experiments/fx/*.java
java -cp 'build/classes:.tools/*' paw.FxPrototypeTest
```

Optional public source check, no credentials and no user data:

```sh
mkdir -p build/fx
curl --proto '=https' --max-time 20 --max-filesize 2000000 -fsS https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml -o build/fx/ecb-public.xml
java -cp 'build/classes:.tools/*' paw.FxPrototypeTest build/fx/ecb-public.xml
```

The reference parser rejects DTDs/external entities/duplicate or future dates/duplicate currencies/incomplete supported dates, uses bounded input, and accepts only the expected namespaced ECB archive. The archive is public and not committed. The experimental classes do not enter the production build or alter application behavior.

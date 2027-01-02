# Architecture · 架构

MeowLedger has two local entry points and a shared accounting model. Android and desktop use independent databases. A user can transfer records with a verified backup. An opt-in [private sync protocol](SYNC.md) replicates sealed records through a separate private Worker. It has no dependency on the loopback Web server.

```text
Android Activity → Ledger.call → Store → app-private SQLite
Browser → loopback HTTP → Local → Ledger.call → JDBC SQLite
stdio client → Mcp → restricted Ledger operations → same desktop SQLite file
```

## Data flow

1. `android/Main.java` or `web/app.js` collects decimal input, account IDs, category, date and optional receipt. The clients render amounts without changing the stored currency.
2. `core/Ledger.java` validates the operation and converts decimal input to integer hundredths. It defines the schema and the small `Ledger.Store` interface.
3. `android/Store.java` uses Android SQLite. `web/Local.java` uses SQLite JDBC. Each operation runs inside a transaction. An import preview deliberately rolls back.
4. The append-only journal in `records` contains transactions, accounts, budgets, rules and reversals. The `balances` and `capacity` projections are maintained with journal writes. The `pending` queue holds suggestions before approval.
5. Monthly reads use indexed date and link lookups. The query includes account balances and recurring payment status. A page contains at most 50 transactions. Aggregate totals use the selected month and currency. The recent-history view is limited to 100 records.

## Platforms

The Android app uses Java Views, an activity worker and system file pickers. `Main` owns navigation, theme roles, window insets and the sheet helper. One class draws each screen: `Home`, `Report`, `Wallets`, `Welcome`, `Settings`, and `Entry` for recording. `Look` holds the icons, press feedback and short transitions, which stop when the system turns animation off. Every sheet is a full-window dialog with its content at the bottom, so the keyboard and the system bars are handled in one place.

A new ledger opens on the welcome screen. A ledger with any wallet never does.  The package remains `org.meow.pocket.preview`. Its local ledger is `meow.db`. The manifest requests INTERNET for opt-in sync and forbids cleartext traffic. Auto schedules bounded checks off the UI thread. Sync serializes checks and manual requests. DeviceKey optionally seals Android session credentials. The shared Ledger lock covers short database steps only. Themes are stored in private preferences.

The desktop launcher starts JDK 21 with the pinned JARs. The browser uses native HTML, CSS and JavaScript. The local server binds to a random port on IPv4 loopback. It verifies the host, checks the origin when present and requires a per-process bearer credential for management API calls. Desktop appearance is a separate file next to the database. UI preferences do not travel with backups.

MCP runs as a separate local process. Read mode exposes monthly views and opens SQLite read-only. Propose mode queues income or expense suggestions. A user reviews each proposal in the local UI. See [API](../API.md) for the two commands.

## Boundaries

Receipts are stored in the journal and included in full CSV and JSON exports. The generic template is for importing records without attachments. Checksums detect corruption. Stored and exported data are plaintext. See [backup format](../FORMAT.md) and [security](../SECURITY.md).

插画路径由同一份生成器生成 Android Canvas 数据和 Web SVG 数据。妙绘字标与固定标题使用本地字体子集，其他文字由系统回退。主题切换不改变账务数据。

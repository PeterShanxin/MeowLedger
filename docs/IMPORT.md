# 导入旧账本 · Local imports

空账本点「导入账单」。已有数据时打开「更多 → 导入备份」。优先选旧应用的完整 ZIP，在预览里核对币种、时区、笔数和日期范围，再点「确认导入」。只有表格时可以直接选表格。不要解压后单独选 source.json。保留原件，先导出当前账本。导入会追加记录，提交后没有整批撤销。

Use **Import entries** on an empty ledger or **More → Import backup** later. Prefer the original ZIP over a table. Check currency, source time zone, dates and totals before confirming. Totals describe the entire file. “New” excludes undecided matches. Keep the originals and make a backup before merging. There is no batch undo after commit.

## 兼容范围

- 旧账本 ZIP 必须含根目录下的 source、category、b、fund、budget、l 六个 JSON 数组文件。按已使用的账本建账户，保留已用分类名，包括隐藏分类。收支来自缺省或空类型及整数 1。金额直接解析为分，保留 recordTime 毫秒、备注和本机来源标识。不会导入分类目录的显示顺序、未用分类、主题或创建及编辑历史。图片网址仅统计缺图记录数，不保存、不下载。非空 fund、budget、l 须单独同意跳过。
- 即使扩展名为 .csv，也按内容识别 OLE2 单表 BIFF8 XLS。支持值表中的文本日期、数值金额、共享字符串及普通文本。六列依次为「类别、分类、金额、时间、账户、备注」，首列是支出或收入。也可用相同表头的 UTF-8 CSV。日期表不含原始时刻，按来源时区当天起点存储，列表隐藏推算时间。完整 ZIP 按来源时区确定日期，时分沿用设备显示设置。
- 导入一次使用一种币种。默认使用当前账本显示币种和 Asia/Singapore，可修改。请按原币种分开导入。无汇率换算。表格日期可选 yyyy-MM-dd、dd/MM/yyyy、MM/dd/yyyy、yyyy/MM/dd。未知 UTF-8 逗号 CSV 可选列。至少选择日期、分类、金额。无类型列时负数为支出，正数为收入。类型可填支出、收入、expense、income。公式形状的备注按原文保存。请在电子表格中按文本打开导出的自由文本。
- 仅支持普通收支。请先从第三方文件剔除转账、拆分、退款、计划和非收支行。无法可靠识别所有语言的转账名称。表头必须精确匹配，英文忽略大小写。当前不支持 XLSX、多表工作簿、密码、公式单元格、日期序号、自动汇率、千位分隔符和小数逗号。可在可信软件中另存为 UTF-8 CSV 再匹配。
- 每批 1 至 10,000 笔，3 至 40 列。金额最多两位小数，分类 24、备注 300 个 UTF-16 单元。ZIP 和 XLS 文件最多 12 MiB，ZIP 解压合计最多 12 MiB，流水 10,000,000 字节，其他各 1,000,000 字节，CSV 6,000,000 字节。只读内存，不按成员名落盘。XLS 解析器只读取受限值表，最多 109 个 FAT 扇区、100,000 个共享字符串和 3,000,000 个单元格字符。不执行公式、宏、脚本或远程资源。现有 paw/1 与模板路径及账本容量限制仍适用。

## Named table profiles

These are narrow dialects verified against documentation, source or public examples. The fixtures are generated, not customer exports. The header constants live in core/ImportTable.java.

|Profile|Evidence and interpretation|
|---|---|
|Realbyte Money Manager|[Official bulk table](https://help.realbyteapps.com/hc/en-us/articles/360043536233-How-to-import-bulk-data-by-Excel-file). Nine-column English date/account/category/subcategory/note/amount/income-or-expense/tag/description table only. The subtype joins the category. Tag and description join the note. This is an interchange layout, not a database backup.|
|Monefy|[Official export help](https://www.monefy.com/help-center), [example header](https://money-talks.app/import/from-monefy/) and [community reader](https://github.com/JibbyJames/monefy-backup/blob/main/monefy_helper.py). Eight columns. Signed amount and first currency only. Converted columns are ignored.|
|Cashew|[Official CSV exporter](https://github.com/jameskokoska/Cashew/blob/9cfbe50c16d95429891d44faf5f2c77a3abdb93b/budget/lib/widgets/exportCSV.dart). Fifteen columns. Local timestamp, income boolean and ordinary null/empty type only. Title joins note, subcategory joins category. Appearance, budget and objective are omitted.|

## Identity and recovery

ZIP UUIDs produce stable mz_ IDs. The local migration_links table preserves source UUID, book and category references, timestamp, signature and zone. Imported wallets use ma_ IDs. Tables use mt_ or mc_ IDs derived from profile, wallet, currency, day, kind, amount in cents, exact category and note plus occurrence number. Cashew groups also include the full normalized instant, preserving sub-second precision across reordered and partial exports. Exact matches for earlier draft Cashew IDs are consumed once in the same imported wallet. Repeated identical rows retain their multiplicity. Replaying an unchanged source skips it. A changed known ZIP ID blocks the whole batch. A table with edited values can appear as a new record. Two independent ID-less exports from the same profile and wallet with identical content cannot be distinguished reliably. Inspect counts before confirming.

Only the six-column table with a blank wallet and the corresponding ZIP participate in cross-format matching. Currency, date, type, cents, category and exact note must agree. Candidates are consumed once, including repeated purchases. The app asks whether to match or keep both. A blank wallet cannot prove the original book. Use ZIP first for multiple books. Native entries never participate. Matching a ZIP after a table attaches source metadata and precise time for local display without rewriting the journal or reallocating existing wallets. Repeats, later exports and changes are computed inside a transaction. Validation failure rolls everything back. Files, settings and ledger counts are rechecked at commit.

The journal and imported IDs remain portable through paw/1 and normal sync. Local lineage and cross-format aliases are outside paw/1 and sync. A restored or second device may ask about overlaps again and may lack the supplementary clock time. Do the migration once on one device before syncing. The importer has no remote client. As with other writes, already-enabled sync may later process committed records. Keep sync off for private offline review.

## Optional mapping boundary

No AI service, credentials, automatic sharing or profile uploads are implemented. For an unknown table, the UI builds a local profile. A future assistant could receive user-approved sanitized headings and invented samples only. Treat its output as a proposed data object, never an expression or executable transform.

```json
{"dateFormat":"yyyy-MM-dd","mapping":{"day":0,"category":1,"amount":2,"kind":-1,"note":3,"account":-1,"currency":-1}}
```

Only the seven listed keys are allowed in mapping. Indices must be distinct in-range integers or -1 for unused optional fields. The first three fields are required. Validate with the same parser and require user preview. Add frequently seen layouts as fixtures and versioned profiles after verifying semantics. No external profile import is currently exposed.

## Offline verification

From an isolated source tree with JDK 21 run `bash setup.sh` before working offline. Then run both commands with trusted local paths. The CLI reads inputs and uses in-memory SQLite only. It prints counts or a failing stage and row, no notes, dates, amounts, paths or identifiers. It assumes SGD and Asia/Singapore. Use a private shell, keep paths and files local and avoid publishing logs with identifying inputs.

```bash
bash scripts/reconcile.sh "$ZIP" "$TABLE"
bash scripts/reconcile.sh "$TABLE" "$ZIP"
```

For a disposable Web demo use `bash scripts/import-demo.sh` and open the printed loopback link. Pick build/import/full.zip, then full.csv. A fresh private temporary ledger directory is printed for each run and remains after exit. Use synthetic records only.

For independent workbook checks install xlwt 1.3.0 and xlrd 2.0.2 in a separate test environment. They generate and read back the synthetic BIFF8 workbook. Neither ships in the app. After the normal CI prerequisites run:

```bash
bash run.sh build
python3 tests/import_fixtures.py --xls
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' -d build/classes tests/MigrationTest.java
java -Xmx256m -cp 'build/classes:.tools/*' paw.MigrationTest full
python3 tests/import_ui.py --xls
```

## Bulk write behavior

The Android dialog holds one validated parse until dismissal or submission. It verifies the file digest and parsing options before reusing it. Approval still recalculates account routing, existing IDs, matches, conflicts and the preview token against SQLite. A canceled or rejected preview adds no journal rows. Browser requests remain stateless. Closing or replacing a modal discards any late preview or error from that form.

Preview checks exact portable backup size, including new wallets and the reversal allowance, and checks each running wallet balance without writing to SQLite. When only one overlap decision fits, the other is disabled. The final transaction rechecks available space and balances.

Only ordinary imported income and expense records use batches of up to 64 bound rows. They use the ledger validators, checked running balances per wallet, and the existing backup byte calculation per record. New wallets use the ordinary path. The journal insert order and row-level sync trigger are preserved. Ledger data, lineage, capacity, balances and queue changes share one transaction. A failure even in the last batch rolls all changes back. See [preview signing](PREVIEW.md) before testing an APK.

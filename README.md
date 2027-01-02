# 妙记 · MeowLedger

**0.2.4 原型 · Local-first bookkeeping prototype**

[English](#english) · [导入旧账本](docs/IMPORT.md) · [数据格式](FORMAT.md) · [本机 API 与 MCP](API.md) · [安全说明](SECURITY.md) · [参与开发](CONTRIBUTING.md)

妙记是一款本地记账工具。Android 和桌面 Web 共用 Java 账务规则，各自使用独立的 SQLite 账本。界面以简体中文为主。运行时无需账号、订阅、银行授权或联网字体。[私人同步候选](docs/SYNC.md) 默认关闭，需管理员离线分发凭据，可选前台自动或手动核对。项目没有远程 MCP、银行连接、内置 AI 或第三方统计。

> 这是测试原型。请先使用虚构数据。数据库、图片和导出的 CSV / JSON 都是明文。不要把运行目录放进同步盘。不要公开启动链接、账本、截图或收据。

## 可以试什么

- Android 首次打开时，可跟随三页简短引导演示或跳过，最后选择新建或导入账本。点＋记收支，长按＋打开快捷操作；连续记录收支、分类、备注和单张图片。可对原支出退款，或通过追加撤销记录纠错。
- 管理多账户与多币种。账户详情可改名、转账，跨币转账需填写实际到账额。只支持两位小数，按币种分别汇总。
- 查看预算、每月待记账单、筛选结果、月度图表与资产。每月账单从明细页进入，由用户确认入账。
- 在「设置 → 外观」选择经典、妙绘或极简，切换深浅色和独立字体。Android 的设置在首页右上角。妙绘标题使用本地站酷快乐体子集，正文使用系统无衬线字体，金额保留等宽数字。自定义分类可选择图标与颜色；样式属于设备显示偏好，不改变账目。

## 从源码运行

以下命令面向 Linux x86-64。请先安装完整的 OpenJDK 21、Bash、Python 3、curl、sha256sum、zip 和 unzip。首次准备依赖需要联网。请在私有、可写的目录运行。

### 桌面 Web

```sh
bash setup.sh
bash run.sh build
bash run.sh
```

在同一台电脑的浏览器中打开终端打印的完整回环地址。链接包含本次进程的管理凭据。按 Ctrl+C 停止服务。默认数据文件为 `private/ledger.db`。可用 `PAW_DB` 指定其他本机路径。关闭浏览器不会停止服务。

### Android

先确认适用的 [Android SDK 条款](https://developer.android.com/studio/terms)。以下命令使用 API 35、Build Tools 35.0.0 和最低 API 26。

```sh
bash setup.sh android
bash android.sh
```

产物为 `build/MeowLedger-test.apk`，包名为 `org.meow.pocket.preview`。每次调用生成临时测试签名并在退出时清理。不同签名不能覆盖安装。请使用全新、可丢弃的模拟器。卸载会清除本机账本。仓库不提供原预览版私钥、生产签名或下载用 APK。

### 两分钟验收

1. 新建模拟 SGD 钱包，期初 100.00。记一笔 6.80 的餐饮费，点「保存并再记」，再记 2.30 的交通费。
2. 找到交通支出并退回 1.20。净支出应为 7.90，余额应为 92.10。
3. 新建期初为零的 MYR 钱包。转出 10.00 SGD，填入实际到账额 32.00 MYR。两账户应分别显示 82.10 SGD 和 32.00 MYR。
4. 主动导出备份，在另一空白测试账本恢复。核对逐币余额和图片，再次导入应新增零条。

完整 `paw/1` 备份含图片、备注及变更记录。通用导入模板 [tests/template.csv](tests/template.csv) 不含图片。单张图片上限 500 KiB，可能携带位置等元数据。预览版限制备份容量，详见 [数据格式](FORMAT.md)。不要将第三方导出直接当作兼容备份。

## English

MeowLedger is a local-first personal ledger prototype. Its native Android app and desktop Web app share Java accounting rules. Each keeps a separate SQLite database. The UI is primarily in Simplified Chinese.

On Android, first-time users can follow or skip a short animated guide, then create or import a book. Tap + to record expenses and income; hold + for shortcuts. Attach a receipt or refund an expense. Open a wallet to rename it or transfer funds. Enter the actual received amount for cross-currency transfers. Amounts use two decimal places. Reports keep currencies separate. Monthly bills are available from the ledger page and require confirmation. Category icons and colors are local display preferences, not financial data.

**Use synthetic data first.** Databases, receipts and exports contain plaintext. Keep them out of shared folders and public reports. The project provides manual backups and local stdio MCP tools. [Optional private sync](docs/SYNC.md) is a local experiment using a separate encrypted relay. It is off by default. Pairing offers foreground checks or manual sync. No Cloudflare resource or account is included. It has no hosted service, automatic sync, bank integration or built-in AI.

On Linux x86-64, install JDK 21, Bash, Python 3, curl, sha256sum, zip and unzip. For Web, run `bash setup.sh`, `bash run.sh build`, then `bash run.sh`. Open the printed link locally and keep it private. Stop the server with Ctrl+C. The default database is `private/ledger.db`.

For Android, review the SDK terms, run `bash setup.sh android`, then `bash android.sh`. Use the resulting test APK on a blank disposable emulator. Each build uses a new temporary signing identity. A new build cannot update a differently signed installation. Uninstalling deletes app data.

See the [architecture](docs/ARCHITECTURE.md), [test instructions](CONTRIBUTING.md), [privacy boundaries](SECURITY.md) and [third-party notices](THIRD_PARTY.md). Linux is the reference build environment. Windows and macOS have no verified support matrix.

## License / 许可

MeowLedger 的项目原创代码、文档与图形采用 **GNU AGPL 第 3 版，限该版本**（`AGPL-3.0-only`）。完整条款见 [LICENSE](LICENSE)。第三方材料保留各自许可，字体子集适用 [SIL OFL 1.1](android/assets/OFL.txt)。

Original MeowLedger code, documentation and artwork are licensed under the GNU Affero General Public License, version 3 only (SPDX `AGPL-3.0-only`). See [LICENSE](LICENSE) and [third-party notices](THIRD_PARTY.md). The program comes without warranty. If you modify and offer the program for users to interact with remotely, review section 13 of the license and provide the corresponding source as required.

# 私人加密同步 · 本地候选

本功能默认关闭。它适合一位管理员的两个受信任设备。本地桌面服务仍只监听 127.0.0.1，Android 不开 HTTP 端口。Android 点「设置 → 同步 → 启用同步」，网页版点「设置 → 私人同步 → 启用同步」，输入自己的服务地址、这台设备独有的设备码及恢复密钥，确认后开始。配对时可取消「自动同步」，之后也可以切换，始终保留「立即同步」。没有常驻后台服务、注册页面、自动发现、跨用户共享、远程 MCP 或托管网页。

本分支只做了离线及隔离模拟验证。不要使用真实账本。同步不能替代备份。先主动导出完整 JSON 或 CSV，在另一空白环境验证原图、金额、币种与记录数。导出及 SQLite 仍是明文。

## 只在本地试用

1. 按 README 构建桌面版本。另备 Node.js 22.15 以上版本，本地验证使用 Node.js 24。在仓库根目录运行以下命令。使用独立测试目录，确保 8787 端口空闲。
2. 在第一个终端准备测试凭据及模拟服务。只在新目录生成一次，命令不会打印密钥。

```sh
cd relay
npm ci --ignore-scripts --no-audit --no-fund
node private-kit.mjs
node local.mjs
```

3. 另开两个终端，分别从项目根目录运行以下两条命令中的一条。每个进程打开自己的管理链接。请使用不同浏览器配置或隔离窗口。

```sh
PAW_DB=private/one.db bash run.sh
PAW_DB=private/two.db bash run.sh
```

4. 只在模拟环境使用 `http://127.0.0.1:8787`。在受信任的本地编辑器查看 relay/private 下的文件。first 和 second 为各自设备码，recovery 为两台设备同用的随机恢复密钥。不要把明文凭据放入命令历史、网址、截图或日志。安卓候选应用禁止明文流量。完整系统测试另用只对 127.0.0.1 放行的隔离测试副本和 adb reverse。正式候选仅连接可信 HTTPS 主机。没有随包提供已部署的地址。
5. 先配对一端，等到待发送为零。另一端请用空账本。初次配对只允许空端拉取或已备份的非空端向空库发送。两个独立非空账本不能直接加入。手动一次最多处理 128 条，见到「本批完成」需继续。自动模式会分批继续。上次核对仅代表当时的服务端历史，其他离线设备可能仍有未提交的更改。
6. 用 Ctrl+C 停止模拟器进程和桌面服务。关闭同步会清除该进程的解锁状态，不会删除任何已存账目、撤销设备权限或删除服务端数据。保留原服务地址、库标识、游标及本机待发索引。关闭期间没有网络请求，重新配对会补发期间的新增账目。除非主动选择记住 Android 设备，Activity 结束或桌面进程退出后需要重新解锁。仅关闭网页不会结束本机 Java 进程。

## 自动核对和锁定

- 同步默认关闭。确认配对时，界面默认勾选前台自动同步。未勾选时仍执行本次配对和第一次核对。要立即停止后续自动请求，选「改为手动」。已发出的请求可能完成。手动操作可跨越前台切换。
- Android 只在 Activity 恢复期间安排自动请求，无服务或定时唤醒。Web 由本机管理页面通知 Java 进程。页面可见时每 18 秒刷新 50 秒有效期，状态面板打开时每 2.5 秒刷新。隐藏时主动暂停，页面异常退出后最多等到有效期结束。5 分钟没有交互时暂停到下次使用。请只开一个管理标签页，多个标签共用会话和可见性。页面关闭不会清空进程内的凭据。桌面未接入操作系统凭据库，请锁定设备或退出 Java 进程。
- 回到前台约 350 毫秒后核对。写入提交后等 1.5 秒，连续录入最长合并约 5 秒。每次最多 8 条，未完约 3.5 秒后继续。没有新写入时每 40 至 55 秒随机检查一次。在途请求、网络往返及退避可使实际时间更长。连接中断首次等待 8 至 12 秒，指数退避上限 15 分钟，限流至少等 60 秒。拒绝、冲突、校验错误、容量不足及未知错误暂停自动任务。先处理原因并人工重试。界面只显示本会话最近一次收到历史末端的本机时间，不证明其他设备已提交。冲突时请用「设置」里的完整导出功能保留每台设备的数据。
- 「记住本机」默认不选。Android 在系统 AndroidKeyStore 中生成不可导出的 AES-256 密钥，用 GCM 随机 IV 封装地址、设备码、恢复密钥及模式。应用私有偏好只存认证密文。打开应用可自动解锁同步，没有另加生物验证或硬件证明。只在本人控制并设屏幕锁的设备勾选。验证失败会放弃凭据，需手动重新配对。锁定、关闭会删除封装和密钥。锁定只影响同步，不遮挡明文账本，也不撤销远端设备权限。拒绝、冲突、完整性、容量和未知错误会清除保存的凭据，保留账本及待发送记录。不要依赖 Android 系统备份或设备迁移。
- 本地中继配置只监听回环地址。没有可直接部署的 Wrangler 配置、公共路由或线上服务。不要修改 Cloudflare 账号级 Access 设置，不要公开本机 Web。今后如另获批准，需使用独立的私有部署，禁用 workers.dev 和预览网址，限制指定路由，单独实测未授权拒绝、设备撤销、TLS、成本与日志。当前协议只带设备授权，未接入 Cloudflare Access。不要为适配它放宽账号策略。

## 授权、恢复和撤销

- 由唯一管理员在离线设备生成凭据。每库一个随机 256 位密钥。设备码使用独立的随机 256 位秘密。用安全的线下渠道分别交付，不要公开注册或把整份目录交给服务端。测试工具将文件集中写入私有目录，真实使用前需复核端侧密钥库和安全交接。不得自行使用短密码、个人信息或复用设备码。
- 模拟服务从 private/bindings 读取库标识 VAULT 和设备码摘要列表 DEVICES。只提供这两个摘要配置即可运行中继。目录中的 recovery、first、second 绝不属于服务端配置。文件使用 Node 随机源生成，设备码和恢复密钥均为 64 位小写十六进制。库标识是恢复字符串的 SHA-256，设备列表也只含各设备码字符串的 SHA-256。中继会在 HTTPS 请求头中接收当前设备的 Bearer 凭据，不能获取恢复密钥。
- 撤销时从 DEVICES 移除对应摘要，重新启动本地中继。下一次请求将被拒绝。用 `node private-kit.mjs device` 生成独立替换码。新文件名的 new- 后是待加入 DEVICES 的摘要，原文只交付新设备。使用逗号分隔摘要。重启后验证旧码失效。公开服务还需复核密钥托管、速率限制、来源和 TLS，未在此提供上线任务。
- 更换设备时，用空库、新设备码及原恢复密钥重放。旧设备丢失或被读取时，撤销不能抹除已有副本及密钥。应从受信任的完整备份创建新库、更换所有凭据，在新安装或另一私有数据库内恢复，再向空库发送。旧数据按管理员另行制定的保留与删除计划处理。丢失恢复密钥时，若仍有完整的本机明文账本，先备份再建新库。只有密文且没有密钥时无法找回。
- 出现冲突时停止发送。立即分别备份两端，保留各自原库和未发送记录。在空白副本中恢复服务端已接受的记录，按 ID、原始时间、备注、附件、退款及撤销引用核对差异。只导入无冲突的完整记录集，按实际情况通过原有退款、撤销或补记功能人工修正，保留两个原始备份。核对总额及附件后向新空库发送。不要卸载原设备以尝试修复。此版本没有自动解冻或逐条交互式合并。

## 协议与一致性

`core/Relay.java` 使用 JCA AES-256-GCM、随机 96 位 nonce、128 位标签。明文是包含全部 paw/1 字段的单条 JSON。AAD 包含协议版本、库标识、从 1 起的序号和前一密文包的摘要，起始摘要为库标识。包为 nonce 与密文及标签拼接后的无填充 Base64URL。后继摘要取包文本 SHA-256。每次重封装产生新 nonce。原记录标识和时间戳不会送到云端索引。

`relay/worker.mjs` 是独立于账本 HTTP 服务的 Worker 模块。只接受 POST /v1、JSON、有效设备凭据及与配置一致的库。无公开列举或注册。以 VAULT 选择唯一 SQLite Durable Object，JOURNAL 为绑定名。对象内 transactionSync 将检查前序、读取同一槽位或追加下一条、更新容量合成原子操作。旧游标只会收到该位置已有的包。重放相同密文不能新增记录。链不匹配时拒绝推进。单次 1,950,000 请求字节上限，单包 1,940,000 个 ASCII 字符。每库上限 100,000 条、40 MiB 编码包总量，任一先到即停。本机仍受 24 MiB 备份和单张 500 KiB 的限制。对象内每分钟最多 600 次已授权操作的内存计数会随对象重启重置。它无法限制在外层被拒绝的请求或保证零费用。

`core/Sync.java` 将设备会话与业务层分开。SQLite 触发器在同一事务记入 sync_queue，覆盖手动录入、完整导入和获批提议。新入库时按 rowid 建队。发送前先提交密文，网络在事务外。丢失确认后重发同一包。竞争失败先验证标签并解密对方记录，再调用原 Ledger.insert 验证与投影。收到的相同记录逐字段比较，包括 stamp、origin 和原图。插入、移除已处理队列项、推进游标和链头同事务提交。各自已有历史保留本地插入顺序，并发的独立记录可能在同日列表排序和导出摘要上不同。核对应按稳定 ID 逐字段比较。

钱包改名作为追加记录同步，原账户标识不变；含改名的增量要求各端升级到支持该记录的版本。

退款超额、撤销依赖、账户重名或同一账户并发改名、同月规则入账或并发同月预算冲突不会覆盖旧值。应用事务回滚，另一事务保存来包和暂停原因，游标不前进。本端未发内容留在本机。客户端把不含账务详情的暂停标记发给中继。其他端下次核对后同样停止发送。标记请求失败时需在冲突端再次同步。新空端可读取已接受前缀，最后仍显示暂停。故障或冲突之前已独立提交的记录不会回滚。

## 限制与验收

- 仅保证消息内容的机密性和完整性。中继能看到设备凭据、IP、大小、访问时间、顺序及暂停状态。可信设备可提交有效更改。管理员、被盗设备或不诚实中继可拒绝服务。已有检查点可检测回退和错误前序，全新设备无法独立证明服务端给出最新完整历史，未实现跨设备防分叉见证。用户输入的服务主机必须可信。密钥在运行时驻留内存，JVM 无法保证擦除所有副本。
- 逐条往返适合个人增量。大库初传和高延迟网络可能很慢。断网时可手动重试。尚无 R2、后台进程或付费服务。未评审生产日志、账单、数据驻留、恢复演练或删除政策。上线前需独立安全复核。
- 准备好 CONTRIBUTING 的 Linux 环境和 relay 依赖后，在项目根运行 `bash scripts/ci.sh` 和 `bash scripts/sync-test.sh`。后者在临时目录中生成测试凭据、运行本机 Miniflare、独立桌面 JVM、第三个恢复客户端和 Chromium，并检查故障与冲突。不要指向实际账本。原始截图在 build/sync 和 build/auto。
- 参考 [SQLite API](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/)、[Durable Objects 限制](https://developers.cloudflare.com/durable-objects/platform/limits/)、[定价](https://developers.cloudflare.com/durable-objects/platform/pricing/) 和 [Miniflare](https://developers.cloudflare.com/workers/testing/miniflare/get-started/)。部署前重新核对 Workers 与 Durable Objects 的账户共享额度及超额行为。

## Pilot availability and advanced setup

This build has no managed endpoint or account service. The local status sheet shows cloud sync as unavailable. For the private self-hosted pilot open Settings → Sync → Advanced · Self-hosted sync (设置 → 同步 → 高级 · 自建服务). Verify the endpoint, use one device code per device and keep the recovery key offline. Existing enrolled devices retain manual, automatic, lock and recovery actions.

For a future managed release, supply the trusted service as release configuration. Enrollment needs a separately reviewed identity flow, device consent, revocation and key recovery UX. Keep recovery secrets out of URLs, logs and the service. Neither this note nor the unavailable status creates a hosted account or initiates a connection.

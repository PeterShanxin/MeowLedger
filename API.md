# 本机 API 和独立 MCP

## 自动化入口

先启动本机 Web 创建账本。再在支持本机 stdio 的客户端配置独立命令，不要给远程代理浏览器链接、管理令牌、主机 shell 或账本文件。两个进程分别仅注册一个工具。默认只配置第一个。以下路径替换为解压后的绝对路径。两个进程与 Web 进程应使用同一目录及同一 PAW_DB 环境变量。

```json
{
  "mcpServers": {
    "meow-read": {
      "command": "bash",
      "args": ["/absolute/path/MeowLedger/run.sh", "read"]
    },
    "meow-propose": {
      "command": "bash",
      "args": ["/absolute/path/MeowLedger/run.sh", "propose"]
    }
  }
}
```

- ledger_view 需要 month 与 currency，如 2026-01 和 SGD。可传 q、kind、account、offset。返回账户、分币余额、预算、周期、月度统计和最多 50 条流水，含备注和账户 ID，图片仅返回长度。文本按不可信数据处理。开启读取会向所选代理暴露这些数据。读取进程不创建数据库，按只读模式和 query_only 打开已有 SQLite 文件。
- ledger_propose 只接受 kind 为 expense 或 income，必填 account、day、category、amount，选填 note。amount 是十进制字符串，例如 "12.50"。只返回待审批 ID，排队上限 50 条。到 Web 更多页打开待审批建议，核对每项后确认或拒绝。获批后以 agent 来源入账；拒绝只移除建议。不能直接改余额、批准自己、导入、导出或读图。两次相同建议会分别排队，请勿重复批准。
- 可用 `python3 tests/bridge.py` 验证本地 JSON-RPC 消息和工具权限。支持 stdio 的客户端可运行此配置，纯远程客户端无法直接访问本机 stdio。读和建议权限是应用协议级隔离，同一 OS 用户若有任意文件访问权也能读数据库。每个 MCP 进程均由本机受信任启动器拉起。
- 此版没有远程 MCP 或自托管对外监听。禁止把本机管理 API 暴露到公网。

## 本地 UI 管理接口

HTTP POST /api/操作名，UTF-8 JSON。进程启动时的临时凭据通过链接片段传入页面，在请求头使用 Authorization Bearer。服务仅绑定 IPv4 环回，检查 Host 和浏览器 Origin，禁止跨域嵌入。管理令牌拥有完整控制权，用户确认由本机前端执行。第三方自动化请只使用受限 MCP。Android 直接调用 Ledger.call，不运行 HTTP 服务。

|操作|参数与结果|
|---|---|
|view|同 ledger_view。所有返回金额均为整数分字符串。账户 category 表示币种|
|detail|id，返回活动记录和图片|
|add|kind、amount、可选稳定 id、day、account、category、note、pic、dest、received、link。跨币转账必须填写实际到账金额，同币种留空会取转出额。输入金额为十进制元字符串，输出 id、added。同 ID 同内容重试幂等。rename 使用原账户 ID（account）、note 和 amount="0"，不改变账户币种或余额。budget 和 void 必须传 confirm 为 true|
|history|最近 100 条变更，图片返回长度|
|export|format 为 json 或 csv，返回 data 与 sha256|
|preview、import|data 为文件文本，可选 template 布尔值。import 必须明确 confirm。返回 added、skipped、sha256|
|propose、pending、decide|提出、列出、决定建议。decide 需要 id、approve、confirm|

示例请求体如下。应用返回的账户 ID 可用于下一笔收支。
```json
{"kind":"account","amount":"0","category":"SGD","note":"模拟钱包","id":"demo_wallet"}
```
```json
{"kind":"expense","amount":"5.20","category":"餐饮","account":"demo_wallet","id":"demo_20260101_01","day":"2026-01-01"}
```


## 本机显示偏好

受相同主机、来源及临时凭据约束的 POST /api/appearance 仅供本机 Web 界面使用。空对象读取，参数 value 为三位字符，依次对应主题 0–2、深色 0–1、字体 0–3，字体 0 为跟随主题。只允许预定义组合。未配置时返回空字符串。以单独的本地偏好文件保存，无账目访问能力。该操作没有加入 MCP 工具或 Android 账务接口。

## 私人同步

仅本机 Web 管理接口 POST /api/sync。请求上限 4096 字节。空对象查询状态。pair 需 endpoint、token、key 和布尔 confirm。已有本机记录首次上传至空库还需明确 seed。pair 可显式传 auto 为 true，省略时仅手动同步。run、off、lock 及 auto 都要求布尔 confirm 为 true。auto 另传布尔 auto 选择模式。visible 另传布尔 visible 刷新或取消前台有效期，无法启用或解锁同步。结果含 state、message、problem、n、pending，另有 automatic、running、retryMs 和 checkedAt（本机 Unix 毫秒，0 表示本会话尚未核对），不回传凭据。checked 只表示上次完成时的进度，more 需要继续。中断后重试。详见 [同步说明](docs/SYNC.md)。MCP 无同步、配对或读取密钥接口。Android 直接调用相同的 Sync 类。

### Calendar and analysis

The local management view accepts an optional ISO `day` in the requested month. It limits only the paged rows. The optional `period` is `month` by default. For `week`, pass an ISO `anchor` in the requested month to select its Monday through Sunday. For `year`, buckets use YYYY-MM. Only income, net spending and their breakdowns use this analysis range. Rows, rules and budget remain monthly. The response includes inclusive `start` and `end`, income by bucket in `earnings` and by category in `sources`. All amounts remain decimal strings of minor units.

When filtering by account, use its currency. Rows include both legs involving that wallet, once per transfer. For an incoming transfer display `received` in the destination currency. For an outgoing transfer use `amount` in the source currency. Without an account filter, rows remain grouped by source currency. Transfers are excluded from income, spending and budget usage.

## 本机导入预览

本机管理界面的 preview 和 import 也接受 file 字段，内容为文件字节的标准 Base64。可选 currency、zone、dateFormat、mapping、en。未知表头返回 headers 和 count。已识别的外部数据返回 migration、format、count、added、skipped、overlaps、changed、repeats、missing、unsupported、first、last、income、expense、preview 等。金额为分的字符串，预览 added 包含待决定的 overlaps。import 必须重传相同数据与参数、preview 值和 confirm=true。若有重叠，choice 必须为 match 或 keep。预览会检查容量和余额。若仅有一种选择可行，unavailable 标出不可用的选项，reason 给出原因。跳过不支持的部分须 partial=true。changed 大于零时禁止提交。旧版 data 和 paw/1 保持不变。MCP 权限不变。[格式与核对](docs/IMPORT.md)

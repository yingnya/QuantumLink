> Pro v1.1.6：目录容量64份协议，真实不同包名应用分别成卡片；同包名不同显式 appName 的普通扫描将拒绝且保留原配置，明确更新才可更换。认证、传输和表单线协议与1.1.5不变。

# QuantumLink Pro v1.1.5 表单接入协议

> 最新 Android 工程见 [pro/android](pro/android/)，完整现行规格、测试及源码交接见 [CODEX_HANDOFF.md](pro/CODEX_HANDOFF.md)。Release: [v1.1.5](https://github.com/yingnya/QuantumLink/releases/tag/v1.1.5)。当前 `watch/` 是历史 0.3.0 示例，不是 Pro 1.1.5 的全功能表端；以下扩展须接入方实际实现，不能仅修改二维码声明。

## 当前兼容范围

- v1（默认 receive）、v2（appName 与 direction）、v3（receive 的可选 `features:["file"]`），`app` 是手表实际 bundleName，`appName` 是人类应用名，`name` 是表单名；`direction:receive` 表示手表接收/手机发送，`send` 表示手表发送/手机接收。
- 字段数1–15，s 字符串声明≤2048 UTF-16单位，i 整数、b 布尔、e 单选。普通 s 非空，`medical.card` 允许全键存在但未知值留空。手机号等业务规则由表单和接入方确定。手机最多保存5份协议，不是5个字段。
- `QL1:` 直接文本≤1024B；`QLP1:<group>:<index>:<count>:<payload>` 2–5张，payload 每片≤125 UTF-8B，完整描述≤625B（含 QL1）。group 是完整 QL1 文本 SHA-256 前16小写hex，index 从1开始；按 Unicode 码点切割。支持乱序/重复片及完整哈希验证；不要假定任何15字段描述都塞得进五张。
- 运行时消息与二维码是两个容量：默认整条序列化 JSON≤900 UTF-8B，接收端**声明并确实实现** `maxBytes:128–2048` 才能使用更大容量，按实际序列化完整字节而非字段声明上限求和。每片字符串≤128B不拆码点，最多 ceil(maxBytes/125) 片（900→8，1200→10，2048→17），外层序列化 frame≤900B。
- 手表使用实际已签 HAP。手机在本地读取真实签名证书的 P-256 未压缩公钥点，目标身份为 `app_Base64(65B public EC point)`，不是证书 SHA256。无需登录开发者 ID。保留已有逻辑手机 P2P 地址 `com.quantstrato.quantumlink` 和公开逻辑指纹（下文历史注册段），不可误将新 Android applicationId `com.quantstrato.linkpro` 用作表端逻辑目标。
- 手机系统蓝牙已配对、HiChain认证、加密框架、Ping/Pong、匹配 `ql_hello_ack` 应用后才允许业务。所有传输使用原 `ql_part` / `ql_part_ack`；id 正整数（JS 安全整数范围），片号从0开始、匹配 id/i 和布尔 ok。每片3秒，总3次发送，拒绝即停。最终 ACK 应按接收端业务意义确认；必须保存的表单应先持久化/读回，再返回最后一片 ok:true。底层、前序 ACK 均非持久化凭据。重复最终片仅回原结果，不重复写入。
- Pro 1.1.3+ 显式读取整表：已认证且空闲时发 `{"t":"ql_form_get","id":9876,"app":"com.example.watch","type":"note.record"}`。支持的表端读取当前已持久化记录（不写），用原 ql_part 分片返回同 id 的完整 `{"t":"note.record","id":9876,"data":{...}}`，也可 `ql_form_error` 同 id。错身份/类型/ID拒绝；手机完整验证后让用户确认是否填入编辑，不会自动保存或发回。旧表端20秒无回复提示不支持，保持原编辑。
- v3 文件能力与 qlf_ 系列、测速 qls_ 系列必须由对应应用实现。详细格式及存储失败、超时、断线策略见[第4–7节](pro/CODEX_HANDOFF.md)。保持手表对应同步页面常亮；不要盲目开启不支持的测速或提高旧表端上限。

---

## 以下为历史 QuantumLink 0.3.0 示例接入（旧代码/旧上限）

这些说明留作原 `watch/` 工程参考；其中 8字段/120 UTF16/900B 为旧示例约束，不能与新版 Pro 的弹性扩展混淆。原示例文件、保存确认、二维码和测试保留不改；真正业务持久化必须等存储成功才能返回最终 ACK。

# Quantum Link 表单接入 v2

## 注册手表应用

第三方 Lite Wearable 应用使用自己的 bundleName 和签名。把示例的 `common/QuantumLink.js`、`common/Receive.js` 和 `common/SessionCheck.js` 接到应用页面，并把 `pages/index/identity.js` 中的 Quantum Link 手机身份带入。手机逻辑 P2P 地址为 `com.quantstrato.quantumlink`，公开逻辑指纹为 `474E3FD39BA42702C94E725C8BEE3F0CDDB89B94ABC1A799875045511C6E79F2`。

随应用提供手机端所需的公开指纹。格式为 `实际 bundleName + "_" + Base64(65 字节未压缩 EC 公钥点)`。可执行 `tools/watch-fingerprint.py <bundleName> <应用签名公开证书>`。公钥来自签这个 HAP 的应用证书。重新签名后按实际证书重新计算。用户在 Quantum Link 内为该包名单独配置此值。表单二维码只声明目标包名，应用指纹由用户从开发者渠道取得。

手机复用 Quantum Reader 的 RFCOMM 和 HiChain 协商、Android Keystore 凭据存储、加密 P2P 帧和 Ping/Pong。收到匹配的应用层 `ql_hello_ack` 后开放提交。手表运行时按 Reader 的 WearEngine 版本分支选择接口。收发模块在蓝牙通道上处理 JSON；应用身份由配置的 P2P 路由、已认证通道和应用回执共同约束。

## 表单描述

在测试工程的 `protocols/` 中，添加类似以下的 UTF-8 JSON 文件。每个手表构建最多带 5 份表单，同一方向内的 `type` 唯一。每个文件描述一个方向。

```json
{"v":2,"app":"com.example.watch","appName":"运动记录","name":"训练记录","direction":"receive","type":"workout.log","fields":[["title","训练名称","s",40],["duration","分钟数","i",600],["done","已完成","b"]]}
```

- `appName` 是显示给用户的应用名称，长度为 1–30 个 UTF-16 单位。
- `direction` 使用 `receive` 表示手表接收、手机发送，使用 `send` 表示手表发送、手机接收。两个方向分别生成和扫描二维码，手机按包名关联。
- 旧版 v1 表单继续按手表接收协议导入。
- `app` 与 HAP 的 bundleName 一致，最多 100 字符。每个点分段以 ASCII 字母开头，后续可用字母、数字、下划线。
- `name` 为 1–30 个 UTF-16 单位。标签为 1–24 个 UTF-16 单位。
- `type` 最多 40 字符。由点连接的两段或更多小写标识符组成，首段只含字母和数字，每段以字母开头。
- `fields` 有 1–8 项，键为不重复的小写标识符，最多 24 字符。文本 `s` 要求非空，长度上限为 1–120 个 UTF-16 单位。整数 `i` 最小为 0，指定上限范围为 0–1,000,000。布尔 `b` 省略第四项。
- 使用测试工程时将 `watch/entry/src/main/config.json` 的 bundleName 和所有示例协议的 `app` 改成自己的包名，或删除不用的示例。执行 `python3 tools/generate-watch-qr.py` 更新 `common/Protocols.js`。表端按当前分片文本绑定原生 `<qrcode>` 的 `value`，运行时生成图片。 [华为 Lite Wearable qrcode 组件](https://developer.huawei.com/consumer/cn/doc/HarmonyOS-references/js-lite-components-basic-qrcode/)

单张码为 `QL1:<紧凑 JSON>`。超过 125 UTF-8 字节时，工具按 Unicode 码点拆成 2–5 张，每片正文最多 125 字节，再加 `QLP1:<group>:<index>:<count>:` 头。序号从 1 开始。组号是完整 `QL1:` 文本 SHA-256 的前 16 个小写十六进制字符，用于拼接和完整性检查。手机可乱序扫入和重复扫入同一张码。新组开始前需要完成或清空上一组。

测试工程提供备忘录接收、备忘录发送和待办三个配置模板。开发者复制或编辑 `protocols/*.json`，按自己的字段、标签、长度及消息类型配置，重新运行二维码生成脚本。手机端目前最多保存五份协议定义，每份二维码最多五片。备忘录示例的发送数据使用 `memo.share`，接收数据使用 `memo.create`。

## API 6 示例

手表启动通信后，可用 `common/Send.js` 发送单条数据。发送前先让用户在手机导入同包名的 `send` 方向二维码并完成连接。

```js
import Link from '../../common/QuantumLink.js';
import Send from '../../common/Send.js';

var sender = Send.create(Link.send, function (status) {
  // 在页面显示状态。
});
// 在 Link.start 的 onMessage 中调用 sender.receive(frame)。
// 用户选择发送已有备忘录时：
sender.start({t:'memo.share', id:Date.now(), data:{title:'标题', body:'正文'}});
// 页面退出时调用 sender.stop()。
```

参考 `pages/index/index.js`，长按已打开的备忘录并选择发送。示例在本地保存最近一条接收的备忘录。手机持久保存每个应用最近一次收到的消息。请让手表应用在读取自己的业务记录后调用发送接口。

## 应用消息

| 方向 | 消息 | 处理 |
| --- | --- | --- |
| 手机 → 手表 | `{"t":"ping","id":1001}` | 回 `{"t":"pong","id":1001}`，由通信模块处理。 |
| 手机 → 手表 | `{"t":"ql_hello","id":123,"v":1}` | 回 `{"t":"ql_hello_ack","id":123,"v":1,"app":"com.example.watch"}`。 |
| 手机 → 手表 | `{"t":"ql_part","id":456,"i":0,"n":2,"s":"…"}` | 分片从 0 编号，每片正文最多 128 UTF-8 字节，最多 8 片。 |
| 手表 → 手机 | `{"t":"ql_part_ack","id":456,"i":0,"ok":true}` | 携带匹配的消息编号和分片序号。最后一片通过完整 JSON 和字段校验后才能确认成功。 |

重组正文形如 `{"t":"workout.log","id":456,"data":{"title":"跑步","duration":30,"done":true}}`，整条正文最多 900 UTF-8 字节，编号是 JavaScript 安全范围内的正整数。单片等对应回执最多 3 秒，最多重发 2 次。重复片应返回相同结果。示例接收器对同一消息只触发一次显示。应用要保存数据时，可在最后一片的业务回执前完成自己的保存逻辑。

手机和手表两方向共用 `ql_part` 与 `ql_part_ack`，回复始终返回到消息发送方。接收方必须按已连接包名、消息类型和方向找到对应定义，再验证每个字段。手机保存成功后对最后一片回执 `ok:true`。未配置发送协议、字段错误或保存失败时回 `ok:false`。发送方应显示拒绝或超时结果，用户可重新扫描协议或重试。断开时停止当前传输；超时重试使用相同编号和分片，接收方在当前传输会话中去重。

传输移植采用 AGPL-3.0，沿用 Quantum Reader、HuaSideload 与 Gadgetbridge 源码中的协议出处。参见 [本项目许可证](LICENSE)。

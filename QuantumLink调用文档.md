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

## 完整接入顺序

1. 准备应用包名和应用签名证书，用 tools/watch-fingerprint.py 计算公开指纹。
2. 复制手表 common 目录中的 QuantumLink.js、SessionCheck.js、Receive.js 和 Send.js 到自己的 API 6 工程。
3. 在 protocols/ 分别定义接收和发送协议，运行 python3 tools/generate-watch-qr.py，手表按顺序展示每段二维码。
4. 在手机导入对应方向的二维码，设置公开指纹，选择已配对设备，等待应用连接成功。
5. 手机发送时，手表将 ql_part 交给 Receive.create 返回回执。手表发送时，调用 Send.create 的 start 并将回执交给 receive。完整调用和生命周期见 watch/entry/src/main/js/default/pages/index/index.js。
6. 单片最多重试两次。发送完成以匹配的最后一片业务回执为准。断开后重新连接并重新发起操作。

发送前应用须自行提供字段值并遵守描述中的类型和长度。当前手机端保存每个应用最近收到的一条消息。接收示例在内存中去重，跨进程或重新连接后的重复操作需业务应用按自己的持久化需求处理。

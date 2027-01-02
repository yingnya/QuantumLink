# QuantumLink Pro 2.0.2

修复 Android 11+ 部分设备点击 GitHub 或浏览器下载无响应的问题；失败时可手动复制链接。详见 [VERSION-2.0.2.md](VERSION-2.0.2.md)。

# QuantumLink Pro 2.0.1

自动连接当前选定应用上次成功的手表、一次明确陈旧凭据重连，扩展内可直接选择声明兼容的手表应用。正式应用身份与既有扩展数据保持隔离，未预装 QLDLC。详见 [VERSION-2.0.1.md](VERSION-2.0.1.md)。

# 当前 Android 测试版 1.1.5

请优先阅读 [CODEX_HANDOFF.md](CODEX_HANDOFF.md)（完整、最新的开发/编译/传输交接）。本源码 ZIP 仅 Android 工程，旧文档里 watch/、旧字段数及旧签名配置指导仅作历史记录；实际限制以新代码与交接为准。

# Android Pro 1.1.1 更新

支持15字段以内的弹性总消息预算、5张二维码、对端可选maxBytes声明（缺省900B，上限2048B），医疗急救卡13字段整表提交。应用按包名列表保存、独立指纹、上次协议及手动确认保存的本机草稿；不自动发送。详看 [VERSION-1.1.1.md](VERSION-1.1.1.md)。以下为原始旧版接入流程，新的接收端扩展限制请遵循本版文档。

# QuantumLink Pro

Quantum Link 是独立 Android 应用，配套测试端面向 Huawei WATCH GT3（Lite Wearable API 6）。手表显示表单二维码，手机扫码生成输入界面，填完后通过经典蓝牙 RFCOMM 发送。手表也可将一条备忘录发送给手机，接收方校验并确认后发送方显示结果。

## 双端测试

1. 安装 Android APK。用已有 Dot 流程构建并为测试设备签名 `watch/`，安装到手表。HAP 的 bundleName 是 `com.quantstrato.linkschemademo`，Android Pro APK 的应用 ID 是 `com.quantstrato.linkpro`，与普通版分开安装；为兼容既有手表协议，逻辑 P2P 地址仍为 `com.quantstrato.quantumlink`、公开逻辑指纹不变。
2. 手机与手表完成系统蓝牙配对。打开手表上的 Quantum Link。点击表单名切换备忘录、待办与备忘录发送协议，点击二维码或「下一张」翻页。
3. 手机点击「扫描协议二维码」，把当前表单的码全部扫入。也可以粘贴完整 `QL1:` 文本或逐张粘贴 `QLP1:` 文本。手机最多保存 64 份协议，每份表单最多占 5 张码。手表发送、接收协议分别扫码导入。重新扫描同一应用和消息类型可更新定义。
4. 在手机选择「设置手表应用指纹」，粘贴与你安装的 HAP 签名匹配的公开指纹。用开发者提供的值，或从 HAP 签名 Profile 所用的应用签名证书计算。手机按目标包名记住指纹。

   ```sh
   python3 tools/watch-fingerprint.py com.quantstrato.linkschemademo app-signing.cer
   ```

5. 点击「连接已配对的手表」并选择目标设备。手机版依次执行 Reader 的 LinkParams、HiChain 认证、Ping/Pong，然后确认表单应用响应。若表上出现正常配对确认，可按设备提示完成。显示「手表应用已就绪」后填写并发送，核对手机的「手表已确认收到」和手表分页显示的各字段。

重复连接可以使用 Quantum Link 自己保存的设备凭据。认证拒绝时，界面允许明确确认后清除该设备在 Quantum Link 内的凭据并重连。手表示例尝试异步保存最近一条接收的备忘录，打开后长按内容可选择发送到手机。示例不等待存储结果就返回最后一片成功回执，手机的“手表已确认收到”不能证明备忘录已经保存。需要保存保证的应用应按 [开发者接入指南](INTEGRATION.md) 调整接收流程。手机保存每个应用最近收到的一条数据。

## 源码构建

- Android 位于 `android/`，使用 JDK 17、Gradle 8.10.2、AGP 8.6.1 和 Android SDK 34。执行 `gradle -p android :app:assembleDebug`。
- 手表位于 `watch/`，使用 Lite Wearable API 6 和匹配 bundleName、设备的签名 Profile。见 [手表工程说明](watch/README.md)。
- 第三方手表应用按 [开发者接入指南](INTEGRATION.md) 制作二维码和接收表单。表单描述由二维码提供，接入新表单无需改手机源码。
- 宿主机验证在项目根目录执行 `tests/run.sh /path/to/org.json.jar`。需要 JDK、Node.js、Python 3、`qrencode` 与 `zbarimg`。测试包含二维码内容的实际编码和解码、Java 表单校验和分片、表端 JS 拼接及业务回执，以及 WearEngine / FeatureAbility 的模拟订阅。

## 文件与测速

手机端名称为 QuantumLink Pro，Pro 为名称，没有付费功能。请先在手表测试端切换到“文件接收”二维码并扫描全部分片，连接后在手机“数据传输”选择文件。建议文件不超过 400 KiB；超过时可继续。手表应用实际空间及连接状况决定能否完成。手表测试端将文件写入自己的私有目录，开发者可按接入指南处理完成回调。

在“设置”打开“连接后自动测速”，应用会在手表应用连接就绪后测速。文件预计时间依据当前连接的测速和文件大小粗略计算，不包含手表文件写入和回读。文件大小未知或测速未完成时不显示估算时间。

## DLC 框架测试版

应用页四格 DLC 入口和设置页可打开扩展中心。格式、工作流和扩展发布配置见 [DLC 开发接入](DLC开发接入.md)。

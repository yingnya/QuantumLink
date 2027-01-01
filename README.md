# QuantumLink

Quantum Link 是独立 Android 应用，配套测试端面向 Huawei WATCH GT3（Lite Wearable API 6）。手表显示表单二维码，手机扫码生成输入界面，填完后通过经典蓝牙 RFCOMM 发送。手表也可将一条备忘录发送给手机，接收方校验并确认后发送方显示结果。

## 双端测试

1. 安装 Android APK。用已有 Dot 流程构建并为测试设备签名 `watch/`，安装到手表。HAP 的 bundleName 是 `com.quantstrato.linkschemademo`，Android APK 的应用 ID 是 `com.quantstrato.quantumlink`。
2. 手机与手表完成系统蓝牙配对。打开手表上的 Quantum Link。点击表单名切换备忘录、待办与备忘录发送协议，点击二维码或「下一张」翻页。
3. 手机点击「扫描协议二维码」，把当前表单的码全部扫入。也可以粘贴完整 `QL1:` 文本或逐张粘贴 `QLP1:` 文本。手机最多保存 5 份表单，每份表单最多占 5 张码。手表发送、接收协议分别扫码导入。重新扫描同一应用和消息类型可更新定义。
4. 在手机选择「设置手表应用指纹」，粘贴与你安装的 HAP 签名匹配的公开指纹。用开发者提供的值，或从 HAP 签名 Profile 所用的应用签名证书计算。手机按目标包名记住指纹。

   ```sh
   python3 tools/watch-fingerprint.py com.quantstrato.linkschemademo app-signing.cer
   ```

5. 点击「连接已配对的手表」并选择目标设备。手机版依次执行 Reader 的 LinkParams、HiChain 认证、Ping/Pong，然后确认表单应用响应。若表上出现正常配对确认，可按设备提示完成。显示「手表应用已就绪」后填写并发送，核对手机的「手表已确认收到」和手表分页显示的各字段。

重复连接可以使用 Quantum Link 自己保存的设备凭据。认证拒绝时，界面允许明确确认后清除该设备在 Quantum Link 内的凭据并重连。手表示例保存最近一条接收的备忘录，打开后长按内容可选择发送到手机。手机保存每个应用最近收到的一条数据。

## 源码构建

- Android 位于 `android/`，使用 JDK 17、Gradle 8.10.2、AGP 8.6.1 和 Android SDK 34。执行 `gradle -p android :app:assembleDebug`。
- 手表位于 `watch/`，使用 Lite Wearable API 6 和匹配 bundleName、设备的签名 Profile。见 [手表工程说明](watch/README.md)。
- 第三方手表应用按 [开发者接入指南](INTEGRATION.md) 制作二维码和接收表单。表单描述由二维码提供，接入新表单无需改手机源码。
- 宿主机验证在项目根目录执行 `tests/run.sh /path/to/org.json.jar`。需要 JDK、Node.js、Python 3、`qrencode` 与 `zbarimg`。测试包含二维码内容的实际编码和解码、Java 表单校验和分片、表端 JS 拼接及业务回执，以及 WearEngine / FeatureAbility 的模拟订阅。

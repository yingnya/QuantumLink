# QuantumLink

![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue)
![Android: 7.0+](https://img.shields.io/badge/Android-7.0%2B-green)
![Lite Wearable: API 6](https://img.shields.io/badge/Lite%20Wearable-API%206-blue)

**QuantStrato（量子平流）开发的手机与轻鸿蒙手表通用表单通信工具。**

QuantumLink 让开发者在手表端定义表单、生成协议二维码，Android 端扫码后自动生成对应的输入界面，无需为每个手表应用单独开发一个手机客户端。数据经经典蓝牙 RFCOMM、认证与加密通道传输；支持手机向手表发送表单，以及手表主动向手机发送数据。

- [下载与版本发布](https://github.com/yingnya/QuantumLink/releases)
- [开发者接入指南](INTEGRATION.md)
- [手表端示例工程说明](watch/README.md)
- [第三方开源项目与许可证](THIRD_PARTY_NOTICES.md)
- [贡献者名单](CONTRIBUTORS.md)

## 适用设备及当前版本

- 手机：Android 7.0（API 24）及以上，需要可用的蓝牙与相应权限。
- 手表：Huawei Lite Wearable API 6，面向支持对应应用及通信接口的圆屏设备。WATCH GT3 已进行双端真机测试，其他型号须单独验证。
- 本仓库当前公开工程：Android 1.0.0、手表示例 0.3.0。开发中的其他测试版功能、表单容量与界面可能不同，请以对应版本源码及发布说明为准。

## 通信协议概览

1. 手表应用生成包含应用名称、包名、方向、消息类型、字段定义的表单二维码（`QL1` 或分片 `QLP1`）。
2. 手机扫描完整协议，将应用与独立签名公钥指纹关联并保存。
3. 手机连接已配对手表，经 LinkParams 与 HiChain 认证建立加密通信通道，完成 Ping/Pong 与应用层 `ql_hello` / `ql_hello_ack`。
4. 手机或手表发送 `ql_part`，接收端通过 `ql_part_ack` 逐片回执。收到完整消息后进行字段校验，业务保存成功才确认。
5. 发送与接收使用独立的方向定义，接入应用可自行定义表单字段与业务处理。

具体 JSON 格式、二维码编码、分片大小、回执、超时重试、开发者接入示例见 [表单接入及通信协议 v2](INTEGRATION.md)。请勿公开签名私钥、调试 Profile 或设备凭据。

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

## 开源许可证

本项目按 [GNU AGPL-3.0](LICENSE) 开源，包括本仓库的手机与手表示例工程。第三方依赖保留各自许可证和版权声明。

## 引用与致谢

蓝牙通信与认证实现复用了 [QuantumReader](https://github.com/yingnya/QuantumReader) 的相关代码（AGPL-3.0），并感谢 [HuaSideload](https://github.com/burak4arslan/huawei-watch-sideload-ios) 与 [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge)（均为 AGPL-3.0）提供的上游研究及开源实现。界面和扫码组件使用 Material Components、ZXing Android Embedded。

完整用途、参考版本和依赖许可证见 [第三方开源声明](THIRD_PARTY_NOTICES.md)。

## 贡献者

- [QuantStrato（@yingnya）](https://github.com/yingnya)：开发与维护。
- [GitHub 贡献者名单](https://github.com/yingnya/QuantumLink/graphs/contributors)
- [站外贡献者与上游致谢](CONTRIBUTORS.md)

欢迎提交 [Issue](https://github.com/yingnya/QuantumLink/issues) 和 [Pull Request](https://github.com/yingnya/QuantumLink/pulls)。

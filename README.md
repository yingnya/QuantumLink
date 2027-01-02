# QuantumLink

![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue)
![Android: 7.0+](https://img.shields.io/badge/Android-7.0%2B-green)
![Lite Wearable: API 6](https://img.shields.io/badge/Lite%20Wearable-API%206-blue)

**QuantStrato（量子平流）开发的手机与轻鸿蒙手表通用表单通信工具。**

## 最新正式发布：QuantumLink Pro 2.0（v2.0.2）

- **[下载 Android APK（v2.0.2）](https://github.com/yingnya/QuantumLink/releases/download/v2.0.2/QuantumLink-Pro-Android-v2.0.2.apk)**
- **[国内蓝奏云下载](https://wwavl.lanzn.com/ipkLw4lidabi)**（密码：`473u`，GitHub 访问较慢时可使用）
- [Release 发布说明与其他下载](https://github.com/yingnya/QuantumLink/releases/tag/v2.0.2)
- [下载对应完整源码 ZIP 与 Codex 交接文档](https://github.com/yingnya/QuantumLink/releases/download/v2.0.2/QuantumLink-Pro-2.0.2-official-source.zip)
- [当前 Android 源码](pro-v2/android/) · [详细接入及维护交接](pro-v2/CODEX_HANDOFF.md)

> [!IMPORTANT]
> 2.0 正式版新增 QLDLC 扩展框架、自动连接、明确失效凭据的单次自动重连，以及扩展内选择应用。默认不预装任何 DLC，按需下载或导入。2.0.2 修复 GitHub 和浏览器下载按钮无响应，并提供复制链接回退。

### 官方扩展
- **[国内蓝奏云 QLDLC 扩展下载专区](https://wwavl.lanzn.com/b00eherwxe)**（密码：`gozb`，后续 QLDLC 扩展也将在此汇总）
- **[下载量子备忘录 QLDLC 1.0.1](https://github.com/yingnya/QuantumLink/releases/download/dlc-quantstrato.memo-v1.0.1/quantstrato.memo-1.0.1.qldlc)**（需要 QuantumLink Pro 2.0.1+）
- [量子备忘录项目及使用说明](https://github.com/yingnya/QuantumMemo)
- [官方扩展目录](https://github.com/yingnya/QuantumLink/releases/tag/dlc-index) · [DLC 开发接入](pro-v2/DLC开发接入.md) · [DLC 布局规范](pro-v2/DLC布局规范.md) · [宿主 API](pro-v2/DLC宿主API.md)
- [旧版 1.1.6（非 DLC）](https://github.com/yingnya/QuantumLink/releases/tag/v1.1.6) 原源码保留于 `pro/`。

QuantumLink Pro 让手表开发者定义表单和生成协议二维码，Android 扫描后自动生成输入界面。应用可使用经典蓝牙 RFCOMM 认证与加密通道，双向收发数据；支持保存多个应用、独立身份和表单，按应用选择设备连接，不需要每个应用单独开发一个 Android 客户端。

> [!IMPORTANT]
> v1.1.6 修复应用列表同包名、不同应用名称时静默覆盖问题。不同真实包名的应用可独立保存；若两个手表测试应用使用同一个包名，不能同时安装，普通扫码不再更改原卡片或指纹。若确实更换应用，请从原卡片明确执行「更新应用 / 更新表单」并导入实际已安装的签名 HAP；若希望保留两个应用，请使用独立包名。最多保存64份协议，单表字段及二维码上限不变。

### 适用设备

- Android 7.0/API 24 及以上（目标 SDK 34），需要系统蓝牙及相应权限。安装包名 `com.quantstrato.linkpro`，与普通版不同。
- 手表为支持相应接口和应用的 Huawei Lite Wearable 圆屏设备，API6。开发者已反馈 WATCH GT3 真机测试 v1.1.5 完全成功（2.0.2 已完成主机测试及签名验证，本版真机复验待进行）；其他具体型号和系统版本仍需验证。
- 本次只发布 Android APK 和对应源码；不含已签个人 HAP、任何签名私钥或设备 Profile。

### Pro 功能

- 扫描协议二维码：支持 v1/v2/v3，动态表单最多15字段，最多5张分片二维码（每片125 UTF-8 B，合计625B描述预算）。
- 双向表单、实际 JSON 字节预算；旧接收端默认900B，明确声明并真实支持的接收端最多2048B。获取整表需对端实现 `ql_form_get`，旧版响应超时不会覆盖手机编辑内容。
- 应用卡片记录应用名、包名、独立身份及最近成功同步时间；手动保存草稿，切换应用不会自动发送。
- 从实际已签 HAP 本地解析应用包名和签名公钥，或手动配置有效指纹；**无需登录华为开发者账号**。
- 应用/表单更新先扫描与校验然后确认保存；旧配置及不同签名的凭据隔离。文件、测速需手表端支持相应能力。
- 竖屏扫码、GitHub 最新版本检查，不自动安装。设备图标为圆盘，设置为齿轮。

### 如何使用

1. 系统蓝牙配对，打开手表上的相应应用同步页面并保持常亮。
2. 扫描该应用的完整协议二维码；两个方向分别导入。手机最多保存64份协议（按包名归为独立卡片），每份可用五张二维码。
3. 设备页选择应用→配置当前应用身份：选择实际安装的已签 HAP 或手填对应公开指纹。通常可在手机内部存储的 `haps` 文件夹查找，找不到应检查腕连安装后自动删除安装包选项；若已删除，重新构建签名并安装同一个新 HAP，再导入。
4. 首次选择已配对手表，后续自动连接该应用上次成功连接的设备。明确旧凭据失效时仅清除本应用对应凭据并重试一次。认证通过并收到匹配 `ql_hello_ack` 后，才发送表单或请求读取现值。正常 PIN 根据手表提示确认；不要重置手表。
5. 用户可以在设置中开启自动测速；仅适配支持测速的应用，不支持可能拖慢连接速度。文件和读取整表等功能均为对端可选能力。

## 源码与接入

当前对应正式版本 Android 工程位于 **[pro-v2/android/](pro-v2/android/)**。旧 1.1.6 源码保留于 `pro/`。仓库根部原 `android/`（1.0.0）、`watch/`（0.3.0）、原测试和历史开发资料保留为旧示例。旧表端示例不是最新版 Pro 的完整配套实现，不自动获得15字段、2048B、整表读取、文件或测速能力；请按实际示例代码验证。

- [Pro 接入与协议说明](pro-v2/INTEGRATION.md)（含与旧表端的兼容限制）
- [Pro 详细源码、编译、协议及故障排查](pro-v2/CODEX_HANDOFF.md)
- [原手表示例工程](watch/README.md)
- [第三方开源说明](THIRD_PARTY_NOTICES.md) · [贡献者](CONTRIBUTORS.md)

Pro 构建：JDK17、Gradle8.10.2、AGP8.6.1、Android SDK34，`gradle -p pro-v2/android :app:assembleDebug`。已通过自动连接、凭据隔离、DLC 签名与布局等主机回归测试；真机测试仍需进行。签名安装包的 SHA-256：`fa8c2152089aac3b2cd16dae12eba575c5f8cab45b4a0b555af1d71797d04889`。源码 ZIP SHA-256：`7dd9c09a56627fceb358226c090b2a2dcc87cf7f29b00cc280e02f12eaa06441`。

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

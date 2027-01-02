# QuantumLink Pro 1.1.2（code 8）

Android 测试包 applicationId 保持 com.quantstrato.linkpro，原逻辑通信身份、签名与用户数据保留。

## 应用列表
- 单列大卡片：23sp 应用名称、14sp 实际包名、最近一次成功同步时间、指纹状态及打开传输入口。按卡片进入上次使用协议，既不要求重扫，也不会自动发送。
- 已存在 QL1 v2/v3 的 appName 是独立的应用名称，不是表单 name；保留原协议，重扫新版本的名称存于 appName:<bundle>。迁移旧目录优先独立名称，v1 无该字段时显示已有表单名或包名。医疗急救卡 14 字段、618 UTF-8 字节、五 QR 原样通过。
- 新的 lastSyncV1:<bundle>|<fingerprint> 记录真实成功时间（未同步时显示尚未同步）；只有最终表单确认 ACK、文件持久化成功回执、完整入站数据与时间原子本地提交才更新时间。连接、准备、扫码、部分 ACK、失败、取消、测速均不算；身份改变不会借用旧身份时间。
- 旧表单和指纹、草稿、按应用所选协议不变。协议管理移至传输页。
- 承接 1.1.1：15 字段上限；实际 5 QR/625B 描述容量；新接收端声明 maxBytes 至2048B、旧协议900B；原动态分片、重试、配对、加密与认证核心不改。仅在现有 Transfer 和 FileTransfer 成功分支增加回调，不改变数据包内容或状态机语义。

验证命令：bash tests/pro/run-host.sh /path/org.json.jar /path/zxing-core.jar 。含真实 618B 五张 454x454 QR、旧版兼容、标题迁移和确认时间的14项新增验证；原 1.1.1 53+58+11 项继续通过。另外原 Android schema/descriptor、入站消息、文件、测速与独立模拟会话检查通过。完整两端旧 tests/run.sh 需要原手表树；本 Android-only ZIP 不含 watch 树。真机 UI 视觉及跨设备蓝牙仍待用户测试。

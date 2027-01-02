# QuantumLink Pro 1.3.0-dlc-test.1

Android versionCode 15，安装包名 `com.quantstrato.linkpro`。底部 Dock 新增独立扩展入口。通用宿主支持声明式记录页面、增删改和搜索、JSON 导入导出、批量推拉、文件发送、冲突解决和按应用隔离的同步历史。

从「扩展 → 本地导入 .qldlc」选择独立发放的 `quantstrato.memo-1.0.0.qldlc`。测试目录和公钥已配置在这份 Android 源码中。手表工程见 `memo-watch/`，独立与现有 QuantumMemo 共存。签名和安装包由 Dot 构建。官方目录待发行方放置公钥和签名资产。

宿主测试覆盖签名与格式、二维码兼容、版本租约和回滚、记录冲突及模拟持久化收发。实体 GT3 蓝牙和文件系统、APK/HAP 安装以及真实 UI 仍需验收。

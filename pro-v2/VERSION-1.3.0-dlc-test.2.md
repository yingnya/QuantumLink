# 1.3.0-dlc-test.2 (Android 修复版)

- 包名 `com.quantstrato.linkpro`，versionCode 16；保持原签名及已有应用数据。
- 修复点击底部「扩展」发生递归闪退：Material 1.12 的选择回调在选中 ID 提交之前触发。原回调调用 openDlc()，再次调用 setSelectedItemId(5)，造成无限重入。新回调只负责显示对应页面，程序主动跳转由 openDlc() 的保护变量隔离，且只渲染一次具体 DLC。
- 旧表单/认证/蓝牙传输/文件/DLC 协议实现和测试包信任不变。手表示例源码与 test.1 相同；本次只修 Android。
- 新增 `tests/dlc/navigation_smoke.py`：提取实际导航方法和监听器，在 JVM 模拟 Material 真实回调顺序；旧版复现递归失败，新版测试首次点击、重复点击、其他底栏切换、设置入口、指定应用协议入口、扩展依赖及指纹保留、初始化失败的返回页。
- 现有 DLC 宿主 7 项测试与 Android 31 项 Gradle 构建通过。设备真机点击/蓝牙未验证。
- 测试源码不含签名私钥、Profile 或缓存，不自动发布 GitHub。

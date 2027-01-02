# QuantumLink Pro 2.0.2 / code22

- 修复顶部 GitHub 图标、设置页「GitHub 开源项目」、检查更新的「浏览器下载」三个入口点击无反馈。此前在 targetSdk34 应用中先 `resolveActivity()` 检查浏览器，Android 11+ 的应用可见性限制可能让该查询返回空，即使设备已安装浏览器；旧代码没有错误分支。三个入口统一使用直接 `ACTION_VIEW` + `CATEGORY_BROWSABLE`，交由 Android 选择可处理网页的默认应用或系统选择器，不再依赖包查询，也不新增广泛包查询权限。
- 仅允许本项目合法 HTTPS GitHub 地址；不接受恶意域名、用户信息、路径跳转或无效链接。没有网页处理器或启动被系统限制时，明确显示失败提示及手动「复制链接」按钮；不会自动下载安装 APK 或读取用户浏览器数据。
- Android versionName 2.0.2、code22，内部 DLC 宿主版本2.0.2。原签名、官方和测试 DLC 信任元数据逐字不变、蓝牙/认证/传输协议及已安装扩展数据不变，旧签名 QLDLC 及正式1.0.1兼容。
- Host 回归运行真正的共享启动方法（模拟 Android Intent），覆盖所有点击入口、正常调用、ActivityNotFoundException、安全限制、非法URL以及复制回退绑定。没有实际手机或系统浏览器真机验证，待用户安装确认。

# QuantumLink Pro 1.1.3 / code 9（Android 测试版）
包名 com.quantstrato.linkpro，保留原已验证逻辑通信身份和签名。

- 设置页检查官方 yingnya/QuantumLink releases/latest，启动后台检查、手动检查，24h/30s限频。仅识别当前官方仓库明确列出的 Pro APK，源代码发布、404 或没有匹配 APK 表示暂无下载；不自动安装，无遥测，不发布 GitHub。
- 已连接应用可在传输页点击「获取信息」。发经过认证的 ql_form_get {t,id,app,type}，手表逐片返回相同 id 的完整 {t:type,id,data}；接收严格验证当前 schema、ID、字段与字节上限，按原 ql_part_ack 验证确认。收到整个有效数据后显示确认，用户才能替换当前编辑值；不自动提交草稿或回写。旧手表未实现请求则20秒超时，原输入保留。支持 ql_form_error 说明失败。MedicalID 测试 1.0.65 的实际编译接收器生成 9 片完整 14 字段响应，经 Android Java 组装验证通过。发往手表仍使用原确认回执和分片协议。
- 传输页底部「更新应用 / 更新表单」：选择新已签名 HAP / 手动有效指纹 / 单纯表单沿用现身份；扫描完全部同份协议二维码并确认后，才一起提交新身份、表单目录、选中协议。错包名、重复协议、扫描未完成或取消不替换。签名身份相同则兼容字段保留，不截断非法字段；不同签名隔离旧草稿及认证凭据，不重置手表。保留其他应用和书签身份状态。
- 设备设置支持导入本地已签名 HAP，从实际外层签名证书和 Profile + 内层签名核对包名与 P-256 公钥，而非固定测试指纹；来自 QuantumReader 已验证 AGPL 代码，同样许可。无开发者账号 ID 强制。签名包必须与手表上实际安装文件相同；未签名、损坏或包名不符拒绝。
- 首次升级显示「使用前必读！！！」，内置存储根目录 /storage/emulated/0/haps（可以手建），检查腕连安装后自动删除安装包设置，若删除需重构建、重新签名并安装同一个新 HAP，再导入。设置中可重看。
- QR 扫描只用 PortraitScanActivity 竖屏，标准 ZXing 取景框和 UTF8；MVP 仍保留15字段、五二维码、625B 描述总量和原弹性消息上限。

验证：`bash tests/pro/run-host.sh /path/org.json.jar /path/zxing-core.jar` 136项原回归；`bash tests/pro/run-113.sh /path/org.json.jar /path/zxing-core.jar [/path/signed.hap /path/unsigned.hap]` 36项新逻辑或41项含真实签名 HAP 测试。实际测试签名文件仅用于本地验证，不随源码或 APK 公开。Android-only 源码无原手表源码树，未跑旧两端 tests/run.sh；已用真实 SDK 编译的 MedicalID 向量进行跨端验证。真机蓝牙、DocumentProvider 导入和竖屏取景需用户复验。

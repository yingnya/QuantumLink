# QuantumLink Pro Android · Codex 交接（1.1.6 / 2027-01-01）

## 0. 先读：版本与保留事项

当前源码就是 QuantumLink Pro **1.1.6，versionCode 14** 的完整 Android 工程。设备真实安装 applicationId 为 `com.quantstrato.linkpro`，Java namespace 为 `com.quantstrato.quantumlink`，应用名 QuantumLink Pro，minSdk 24（Android 7.0），targetSdk/compileSdk 34。Android Pro 与普通 QuantumLink 安装数据分离，**但既有 WearEngine 逻辑手机身份必须保留**（见下文 `PeerIdentity.java`），不能随 Android applicationId 自由改动。测试设备为 Huawei WATCH GT3、Lite Wearable API6 圆屏。其他设备尚需真实验证。

**用户约束：功能/UI 修改不能擅自改通信与认证。** 用户在 Reader 项目曾花一整晚排查传输，要求保留已经在真机成功的通信方案。同样对本工程，除用户明确批准的协议扩展（整表获取等）外，不改 RFCOMM、HiChain、AES、底层 TLV、帧/重传、身份路由、业务确认条件，不自动重置手表、不清其他应用凭据。不要以增加蓝牙传输速度为理由重写。对新需求尽量先读取现有实现与此文档，写小步回归，保持可退回的版本。

本 ZIP 为 **Android-only**（全部实际 Android 源码、资源、Gradle 配置、测试、接入文档）；没有 watch/ 树、签名文件、私钥、真实 HAP、个人表单内容、设备标识或密码。旧 README、INTEGRATION、中文调用文档是原开发历史，部分旧版上限或路径已过时；此交接、新版代码和 VERSION-*.md 优先。若需改 MedicalID 或其他表端应用，另向用户取得相应表端工程，绝不能把一个 Android 包误当成双端工程。示例字段和测试全为合成资料。

## 1. 版本历史与测试基线

| 版本 | code | 变化与基线 |
|---|---:|---|
| 1.1.0 | 6 | 用户原 Pro 源码；仅 Android applicationId 改为 linkpro，逻辑手机通信身份、namespace 与业务源码保持原样。原支持收发协议、表单、文件及测速。此版本还存在 8 字段/较小的消息上限。 |
| 1.1.1 | 7 | 用户要求通用弹性总容量，15 字段、5 QR/625B，按实际 JSON UTF-8 总量而非声明长度相加；可选 maxBytes，默认 900B，支持 2048B；多应用独立指纹、按应用保存上次协议及明确用户确认保存本机草稿；绑定不同签名隔离认证凭据。MedicalID 13 字段和后来 14 字段适配，均不硬编码字段数量。见 VERSION-1.1.1.md。 |
| 1.1.2 | 8 | 单列大应用卡片、独立 appName/包名/最近真实成功同步时间/身份徽标；仅在最终 ACK、文件保存应答或入站整体成功保存更新同步时间。旧 v1 回退名称。见 VERSION-1.1.2.md。 |
| 1.1.3 | 9 | 整表“获取信息”读回后确认填入编辑器，HAP 本地签名核验、手填指纹，更新应用/表单分阶段验证再一起提交；首启必读、GitHub 更新、竖屏扫码。用户反馈该版本基本完成、可用。见 VERSION-1.1.3.md。 |
| 1.1.4 | 10 | 设备页有应用时“选择应用”，无应用时“添加应用”；显示当前应用和身份状态、按应用配置身份，不自动连接和发送。发送按钮文字动态来自 QR 表单 name，取消 Android 硬编码“发送整张急救卡”。见 VERSION-1.1.4.md。 |
| 1.1.5 | 11 | 本次仅 UI：GitHub 开源项目文字左侧小图标、Dock 设备为圆表盘、设置为齿轮、应用启动图标里的手表改为圆表盘。设备连接和自动测速增加小字说明。版本更新为 1.1.5，**之前的代码行为未改变**。 |

前史：QuantumLink 0.1.2/1.0.0 与用户 GT3 真机完成收发测试；1.1.3 用户反馈“基本完成”。区别于本次 host 证据：1.1.1 的真实 13 字段 Java 生成消息（1067B/9片）和 14 字段消息（1106B/9片）曾由正式 SDK 编译后的 MedicalID JS 接收器验证，先持久化再确认；1.1.3 Java 读取了正式 SDK 编译的 MedicalID 1.0.65 实际返回的 14 字段/9片快照。旧 1.1.3 测过真实已签 HAP 1.0.63，实际公钥提取、手填、未签/损坏/错包拒绝。**这不是云端连接真实蓝牙手表或安装 APK 的证明**；新版 UI、Android 文档选择器、相机、跨设备蓝牙，以及手表实际存储可靠性仍请用户真机测试。

## 2. 建议工作流（用户的习惯）

1. 编码者先读现有源码，并与用户明确需求；尤其不要将 UI 微调升级成传输重写。每个有交互影响的改动，用实测基线构建新版本独立变更。
2. Android 目录 `android/` 使用 JDK17、Gradle 8.10.2、AGP8.6.1、Android SDK platform 34/build-tools 34.0.0。Gradle wrapper 未提供；正式 CLI 构建命令：
   ```sh
   export JAVA_HOME=/path/to/jdk17
   export ANDROID_HOME=/path/to/android-sdk
   export PATH="$JAVA_HOME/bin:$PATH"
   gradle -p android --no-daemon :app:assembleDebug
   ```
   产物 `android/app/build/outputs/apk/debug/app-debug.apk`。初次下载依赖后可加 `--offline`。若只有 Java runtime 而没有 javac，编译会报 JAVA_COMPILER 能力缺失，须使用完整 JDK17。无需改变应用源码。
3. **用户通常让 Codex 编码完成后，将完整源码 ZIP 发给 Dot 编译/签名，不在本地生成或分发测试成品。** Dot 已备份原授权 Android 签名，必须使用同一签名以覆盖安装、保留应用数据。不要再生成新 keystore，不能从已签 APK 还原私钥，也不要把任何签名资料写入 ZIP/仓库/聊天。签名后核对 APK 包名、versionName/code、minSdk、签名一致并用 apksigner verify、zipalign、ZIP CRC 检查。
4. 如果表端工程有变动，单独让 Dot 构建 API6 测试 HAP 并匹配设备签名/Profile。社区 .APP 是独立分发产物，不是把 HAP 改后缀，不在此 Android 包内。先用已验证的真机签名包。正式包名和用户测试包名不同是正常的；手机端读取当前实际 HAP，**不能固定为用户的 testprobe**。
5. 每次增加 versionName 与 versionCode，发布本文档、对应 APK 和源码，留旧版备份。用户未授权时不上传 GitHub；正式仓库 `https://github.com/yingnya/QuantumLink`。源码 LICENSE 为 AGPL-3.0，Protocol.java 保留上游 HuaSideload 5c85523f8079c710295bce79bc31d24c619067e5 归属（HuaweiProtocol.swift / HuaweiAuth.swift / HuaweiSession.swift / HuaweiFeatures.swift），Android/表端通信实现沿用 QuantumReader 已验证能力。后续公开派生版本须遵守上游许可，不能公开个人签名材料。该包只交接，不代表已发布最新 APK。

## 3. 源码地图（相对路径）

全部 Java 文件在 `android/app/src/main/java/com/quantstrato/quantumlink/`：

- **MainActivity.java**：Material 3 浅色 UI，顶部 toolbar、底部导航应用/设备/传输/设置；onCreate 构建四页。refreshAppCards/displayName/syncLabel 显示大卡片。openSavedApp 跳转传输页，chooseApp/addDeviceApp 为设备页应用选择/新增，selectForm/saveLibrary/preferredForm 按应用还原上次协议，setupPeer/chooseIdentity/manualIdentity/parseHap/identityChosen 为当前应用的身份配置。connectOrDisconnect/chooseDevice/startWatch/stopWatch 管理连接，WatchConnection 回调校验当前连接实例、AuthenticatedSession 负责应用握手及路由。renderFields/collectValues/formMessage/updateBudget/applyValues/draft 流程、fetchForm/offerSnapshot、beginUpdate/importUpdateCode/commitUpdate/cancelUpdate、GitHub 检查和重要教程均在此。UI 变更优先只动这些具体方法；不要牵连所有业务。
- **AppPresentation.java**：设备页“添加/选择应用”、当前应用文字、发送按钮文案纯函数，以实际 schema.name 生成“发送{name}到手表”，无 schema 回退“发送表单到手表”。用户特别问过此项：原版急救卡字样是硬编码，不是 QR 声明；已改为通用 UI。
- **Schema.java**：严格验证 v1/2/3 描述字段和输入类型、长度及完整 JSON 字节；含医疗卡少量明确的业务规则（空值、性别、血型），**不是固定字段数量**。新增表单一般无需改此类。
- **QrParts.java**：单 QR/多 QR 格式、片数及固定 payload 字节限制、同组去重、完整 SHA 校验。不要将 5 QR 和数据消息片数相混淆。
- **FormLibrary.java**：上限 5 个已保存协议（不是 5 个应用或 15 个字段之和），以 app + type + direction 去重，保存完整原始 QR。replacement 原子更新前构建独立临时目录，校验目标 bundle 及冲突。旧目录逐项解析，损坏单项不会隐藏其他条目。
- **AppState.java**：偏好键、按每个 app 的上次协议、名称回退、按 identity 隔离草稿及最近确认同步；compatible/partial/restore 用于表单升级保留可用字段。
- **HapIdentity.java**：从本地已签名 HAP 提取真正 signer 公钥和 bundle，核对内外签名证书/摘要/Profile/包名，读取限 48 MiB、ZIP条目有上限；手填格式及 P-256 曲线上点验证。来自 QuantumReader 已验证实现，不能改成读取 HAP 文件名、任意证书或固定开发者身份。
- **PeerIdentity.java**：实际目标 app/fingerprint，与兼容旧表端的公开逻辑手机地址/指纹。包含逻辑身份，不是用户 HUAWEI Developer ID，也不是 Android applicationId；不属于私钥。
- **DirectClient.java、Protocol.java**：受保护的底层 RFCOMM、链路探测、安全认证（正常 PIN 需用户确认）、加密的 TLV/P2P 帧、CRC/分片、Ping/Pong 与 Android Keystore token 加密存储。不要在 UI 改动中动这些文件。
- **SessionCheck.java**：通过已经认证的通道确认实际目标 app，核查 ql_hello_ack 的版本/id/app；握手通过才开放业务。
- **MessageParts.java、Transfer.java、Incoming.java、FormPull.java**：应用消息 UTF8 分片和有界重试、ACK匹配、完整重组与验证、只读请求和重放应答。不可因为“收到部分”就显示同步完成。
- **FileTransfer.java、SpeedCheck.java**：可选文件能力/自动测速，详细 wire 见第7节。1.1.5 只加解释，不改这些代码或默认测速设置。
- **PortraitScanActivity.java**：ZXing 的 CaptureActivity 子类，AndroidManifest 声明 portrait、非 exported，scanProtocol 使用它，orientation locked，UTF-8。不要回退为默认横屏。
- **GithubUpdate.java**：官方 GitHub release/latest 只读检查、稳定版本数字比较、精确资产名称/路径验证。

`android/app/src/main/AndroidManifest.xml`：原蓝牙权限分支、Internet（公开 GitHub 更新）、可选相机与蓝牙硬件、禁止 allowBackup、MainActivity 和 PortraitScanActivity。Android 12/API31+ 使用 BLUETOOTH_CONNECT 权限；系统已配对设备选择。不要更改必要权限或绕过系统配对。
`res/drawable/ic_round_watch.xml` 设备圆形表盘 vector；`ic_settings_gear.xml` 齿轮；`ic_quantumlink.xml` 启动图标手机+圆表盘；`ic_github.xml` 原 GitHub 小图标。Manifest 的 icon/roundIcon 都指向同一个 launcher vector。UI 使用主题 `res/values/themes.xml`（Material3 Light），图标不要使用重复的系统 manage/preferences。1.1.5 `helper()` 12sp 低对比辅文：连接时打开手表应用同步页面保持常亮；自动测速仅支持实现测速的应用，不支持可能拖慢连接。

## 4. 通用动态表单：QR 与消息长度是两件事

### 4.1 描述格式

手表开发者用自己的实际 bundle，schema 的 `app` 必须与已安装 HAP 同名。v1 缺省 receive 和独立应用名称（显示旧 `name`）；v2 增加 appName 和 direction；v3 增加 features（目前仅 ["file"]，须 receive）。格式示例：

```json
{"v":2,"app":"com.example.watch","appName":"记录工具","name":"今日记录","direction":"receive","type":"note.record","maxBytes":2048,"fields":[["title","标题","s",40],["body","正文","s",500],["done","完成","b"],["count","数量","i",100],["state","状态","e",["待办","已完成"]]]}
```

- `appName` 独立人类应用名，30 UTF16，`name` 是表单名（30 UTF16）；发送按钮从后者动态生成。
- `receive` 是**手表接收**/手机发送/可编辑输入；`send` 是**手表发送**/手机接收，需分别导入方向描述；不是手机视角方向。
- 最大 15 fields；key 小写字母开头、字母数字下划线，≤24且不重复；label 1–24 UTF16。包名≤100 ASCII 分段字母开头；type≤40小写点分段标识。字段 s 字符串限制 1–2048 UTF16单位，i 整数 min0、声明上限0–1,000,000；b 布尔无第四项；e 单选 1–12个不同选项 each≤24。普通字符串非空，medical.card 明确允许全字段键存在但值为空（不知道的不能乱填）；男/女及有效血型或留空的业务规则由 Schema 检验。
- 直接文本 `QL1:<紧凑 JSON>` 限 1024B；多 QR 实际合并后最大 625B（含 QL1 前缀）。当手表生成 QR 时建议正文每片 ≤125 UTF8 bytes，按 Unicode 码点安全切割。多片格式 `QLP1:<group>:<index>:<count>:<payload>`，group=完整 QL1 的 SHA-256 前16小写 hex；i 从1开始，2–5 张，整个分片行≤160B，payload≤125B。重扫相同片幂等，允许乱序，其他组拒绝拼进当前组；哈希正确且全部完成才导入。不要直接按汉字/JavaScript string.length 当 UTF8 字节。最大15字段不保证能塞入五张，取决于文本和选项长度；收到第六片或超125B即拒绝。
- 用户说“500 字的一份表单”和“8个字段各30字”都应可用；不要按字段声明上限求和或固定单字段60/120。实际完整 JSON 消息字节计数。旧 QR 没有 maxBytes 则**900B**；新接收端明确 opt-in `maxBytes` 为128–2048 对等实际能力。不能给旧表端擅自发2048B；其旧 parser 可能拒绝未知字段，提示升级。MedicalID 当前14字段用1200B。实测 625B/15 compact fields恰 5×125B QR；真实 MedicalID14 描述618B/5QR。

### 4.2 运行时消息

用户填写后构造 `{"t":"note.record","id":123,"data":{"title":"测试",...}}`。id 正数 ≤2^53−1，t 对应 schema.type，data 恰好为声明的字段集合及类型。按实际序列化 UTF8 字节预算（包含 JSON 键、引号、转义、标点、id）校验；UI 显示总字节预算。声明可容纳一份最多2048B的新消息，但对端必须支持。若超限拒绝，不静默截断。

MessageParts.split 按码点切成 128B 的内层字符串分片（边界可能空1–3 bytes），最多 ceil(maxBytes/125) 片：900→8，1200→10，2048→17。外层每个 JSON frame 序列化仍≤900B。协议：
```json
{"t":"ql_part","id":123,"i":0,"n":2,"s":"正文JSON的一部分"}
{"t":"ql_part_ack","id":123,"i":0,"ok":true}
```
片号 i 从0计，ACK 只接受当前 id/片号及布尔 ok。Transfer stop-and-wait，一片3秒，最多原片三次总发送（首次+2重传），错误 ok:false 立即停止，不重发整个提交。最后片确认才成功；重复最后片应同结果重发 ACK，不重复提交。Incoming 验证 count/id/片/全体字段/type/应用方向/实际总量，在成功持久化接收后返回最终 ok:true；不完整记录不能显示为保存完成；同一在途消息超过15秒清理接收状态。此是单消息去重，跨会话、新编号的同一个业务记录仍需接入端自身持久化幂等方案。

**重要：应用层 ACK 与底层 ACK 不同。** 手表如需存储，最后一片必须等整份数据校验、实际存储提交、必要时读回一致后才发送成功 ACK；不要在异步 storage.set 发起时提前回 ok:true。原接入示例有先回 ACK 后写的缺陷，不能泛化“已确认收到=已经落盘”到所有第三方应用。MedicalID 正式 SDK 编译接收器验证过持久化在最终回应之前。以业务真实承诺为准。若部分写入/超时，不得伪报整笔成功；断线重连先读实际记录，未知提交不能盲目重发或清空。失败重试仅在用户明确确认、本应用协议幂等约束下。

### 4.3 显式只读整表获取（1.1.3 起）

针对已认证、已选中 receive 协议、空闲（无表单发送/文件/测速）的当前应用，用户手动点击“获取信息”：
```json
{"t":"ql_form_get","id":9876,"app":"com.example.watch","type":"note.record"}
```
表端如果支持，从**当前已持久化**完整业务表单读取快照（不写、不改），按原消息 schema 产生 `{"t":"note.record","id":9876,"data":{...全部键...}}`，使用原 ql_part/ql_part_ack，id 必须与请求相同。可用 `{"t":"ql_form_error","id":9876,"reason":"busy"}`；MedicalID 还支持 read_failed/too_large。未经合法 ql_hello、错误 app/type、旧 id 不能返回数据。保持接收端声明的 maxBytes。旧应用不实现请求，20秒后提示可能不支持，保留当前编辑。FormPull 绑定到当前 AuthenticatedSession/request ID/schema，复用 Incoming 的专用 requested 模式而非把 receive 无条件当 send；错误/过期取消、错 type/id、重复最终片不会再次填入。仅在整表重组验证完成才弹确认“是否用手表当前数据填入”；拒绝默认保留已有输入，确认才 applyValues；没有自动上传或保存草稿。成功取得的快照记为本次同步，是否将数据填入编辑器是后续单独选择。普通手表主动推送依然按 send schema，匹配后本地保存最新记录，与主动只读不同。

实际合成测试：1.1.1 500汉字1545B/13片在2048内；8×30汉字821B/7片在2048内；8×500拒绝。MedicalID 14字段1106B/9片发送，表端持久化后读回实际14字段/9片，Android Java 逐片确认。对其他应用扩展 maxBytes 前先实现发送接收双方及内存/存储能力，不能因为手机接受就宣称手表一定兼容。

## 5. 身份与连接：不可混淆三种身份

- Android 安装 applicationId = `com.quantstrato.linkpro`（不同于普通版）；Java namespace = `com.quantstrato.quantumlink`。
- 表端用于兼容的**逻辑手机地址** `com.quantstrato.quantumlink`，及 `PeerIdentity.PHONE_FP` 公共逻辑指纹。该值沿用已成功通道的协议约定，并非需要每个用户自己登录的 Developer ID；不要随 Android APK package 或用户的 HAP 自动改动。
- 每个实际安装到手表的应用身份必须取相同签名 HAP：`实际 bundleName + "_" + Base64(65 字节未压缩 P-256 EC 公钥点)`（首字节04，余X/Y）。不是 CA/证书整个 SHA256，也不是签发者、不从任意公用测试包推断。手机通过 `HapIdentity.read(InputStream)` 本地解读外层签名块（HAP Sig Block 42/58）、CMS实际签名者、匹配Profile中证书与真实包名，校验归档摘要、内层/外层吻合；支持已经验证的 Lite Wearable 格式，不声称所有第三方签名格式必然兼容。未签、损坏、证书/包名不符拒绝，不覆写原有效设置。manual() 验证真实未压缩 P-256 点/包名；设置当前 app 时核对实际 bundle。没有强制 Huawei Developer ID。
- 首先系统蓝牙配对，然后 DirectClient 使用经典 RFCOMM（不是 BLE）建立通道，LinkParams 探测→HiChain认证（新会话正常 PIN 请求由用户确认）→Ping/Pong，然后 SessionCheck 发送 `{"t":"ql_hello","id":...,"v":1}`，只接受对应 `{"t":"ql_hello_ack","id":...,"v":1,"app":"<实际目标包名>"}`。认证与握手都成立后才显示“手表应用已就绪”并可业务传输。App切换断开旧目标，防止向错误应用发送。蓝牙已认证不等于业务应用已就绪。
- 设备页选应用、校验签名身份，再选系统已配对手表。无连接时可更改；连接中禁用切换/修改。不要默认连接、发消息、重置系统手表或清除其他应用数据。
- 配对 token 在 `pair` SharedPreferences，通过 Android Keystore 加密；键 `token_v2_<fingerprint>_<deviceAddress>`，不同签名/应用/设备分开。错误 groupErrorMsg/身份认证拒绝时原 UI 允许**用户确认**清当前本地 token 并重连（本 QuantumLink Pro 实现不是 QuantumReader 0.4.12 的自动一次重试；勿混用）。保留正常 PIN 流程。重试不重复强制配对，不清系统蓝牙、其他应用或数据。通道失败、连接超时与认证不符须分开诊断。
- 首用教程：`/storage/emulated/0/haps` 是手机内部存储根目录的 haps，可自行建文件夹，或位于 Downloads/其他导出目录。找不到文件时检查腕连安装后自动删除安装包；若删除，重新构建、签名并安装**同一新签名 HAP**到手表，再选择该文件导入手机。不要选择未签名 HAP、无关 app 或旧签名包；不需用户登录开发者账号，不需要重置手表。教程首次安装/1.1.3 升级时确认一次（importantGuide113），设置可重看。

## 6. 应用目录、数据状态、更新事务

- `forms` SharedPreferences: catalog（原始 QR列表）, selected（当前索引），`peer:<app>` 当前实际签名指纹，`lastForm:<app>` 当前选中 app/type/direction，`appName:<app>` 最新独立名称（旧描述回退），`lastSyncV1:<app>|<fingerprint>` 最近成功时间。用 AppState helper。不要把所有包名或指纹合并单一全局配置。
- 大应用卡片按包名合并多个方向/类型，同时展示名称、bundle、已确认最近同步时间/尚未同步、身份状态。点击进入上次使用协议，不自动发送。设备页独立“选择应用/添加应用”和当前身份，实际选择决定 AuthenticatedSession 的 peer。更改不同 app 时停止旧连接；不要仅改屏幕显示却仍向上个 app 发送。
- 草稿 `draftV2:<app>|<type>|<direction>:<fingerprint-or-unconfigured>`，只在用户明确“保存当前表单草稿（仅本机）”确认并通过验证后保存，取消/清当前草稿不动其他应用/身份；没有自动保存急救等敏感输入。更新时 `migrated:<draftKey>` 记录新版原 QR，只恢复通过新字段约束的兼容项（旧字段被删/类型变/长度超限绝不截断冒充有效值）；用户可重填新必需字段。身份变化不复用旧草稿/凭证。当前最新一次主动推送 `received:<app>` 保存于本机，现行不是按 signer 隔离的字段；未来如果改该处须明确迁移与数据隐私，不能擅自清除。草稿/received 本机偏好并非加密业务数据库；正规医疗敏感资料请谨慎保存、保护设备，不能假设此 MVP 有生产级隐私/医疗合规。
- `更新应用 / 更新表单` 先 stage 原 Entry 和 HAP/手填/沿用原已配置身份，不写入；独立 QrParts 临时缓冲，全部二维码拼接、Schema严格校验、bundle相同及协议冲突检查后提示明确确认。commitUpdate 一次 SharedPreferences.commit 提交新 catalog/选中身份/名称和兼容草稿；选中对象换了或取消、扫码不完整/坏码、错包名均不替换。不同签名不触碰旧 token 或其他应用；成功后断开旧连接，重连由用户触发。正常“导入协议二维码”仍可独立新增/重新扫描同 app/type/direction；若同时更新签名，使用新的分阶段入口。
- 最近同步时间只记录现有 ACK/最终保存回执/完整入站提交/有效整表获取；扫描、连接、测速、尝试、失败、超时、取消或部分 ACK 不计。注意这是当前 app + fingerprint 的记录，不是其他应用的成功。
- `1.1.4` 已修“发送整张急救卡”硬编码，仅当 schema.type 是医疗卡才保留正确的空值/血型/性别规则；通用界面与字段标题来自 QR。新增另一种业务无需改 Android，只提供适配描述和手表实现。

## 7. 文件与测速、更新检查

**文件**：v3 receive features=["file"]，已连接并导入声明后才能发送文件，避免与消息或测速并发。Android DocumentProvider 打开所选文件流（不需要广泛存储权限），建议≤400KiB；大小超出可由用户确认继续，受手表空间和链路约束。原 FileTransfer.stop-and-wait 192byte 二进制 chunk -> Base64.NO_WRAP，`qlf_start{id,name}`→`qlf_ready{id,ok}`，`qlf_data{id,i,s}`→`qlf_ack{id,i,ok}`，`qlf_end{id,bytes,hash}`→`qlf_done{id,ok}`；hash滚动31（无符号32bit），文件大小应核对。每帧等待10秒，最多3次；最后明确持久化应答才成功。无回复不是确定没有落盘，重试前核对。若需支持大文件/恢复/安全文件名，须接入端明确实现，不能假设当前协议有断点续传。

**测速**：autoSpeed 默认 false，用户可开启；应用握手成立时按原实现发20个 qls_data{id,i,s}，256字节ASCII；匹配 qls_ack{id,i,ok}，3秒等待/最多3次，不支持会耗时。估时仅测 payload goodput（链路，不含业务写入），不要当蓝牙理论带宽；文件预计时间是粗略估算。1.1.5 只加说明“不支持测速可能拖慢连接速度”，未增加能力握手/自动关闭/新超时逻辑。实际连接手表要打开该应用同步页、保持常亮；不通过手机强制控制表屏。

**GitHub**：GithubUpdate 只 GET `https://api.github.com/repos/yingnya/QuantumLink/releases/latest`（公开仓库，超时8秒，限制512KiB，禁止重定向，不上传用户或应用指纹，不要求账号 token）；版本三元稳定数字比较，拒绝草稿/预发布/非semver，精确匹配该仓库 release 的 Pro APK asset 名称（当前 `QuantumLink-Pro-Android-v<version>-linkpro.apk`，亦接受定义的两种替代命名）与 browser_download_url。404/源代码-only/没有 Pro APK 给“官方仓库暂无可下载的 QuantumLink Pro APK”；网络/JSON异常提示稍后重试。启动后台24h检查（成功/无发布结果缓存），手动30s限频，新版在手动检查后明确打开外部浏览器下载，不自动安装、不代发 release、不降级。设置页项目链接指向同官方 repo。权限 Internet 仅此公开查询，并非手表数据转发云端。

## 8. 测试和验收（命令从 ZIP 根目录执行）

JDK17，org.json 20240303、ZXing core 3.5.3 jar 为 Maven 官方依赖。
```sh
bash tests/pro/run-host.sh /path/json.jar /path/zxing-core.jar
bash tests/pro/run-113.sh /path/json.jar /path/zxing-core.jar
# 可选真实签名/未签 HAP 仅本地临时用于身份测试，不加入源码：
bash tests/pro/run-113.sh /path/json.jar /path/zxing-core.jar /path/signed.hap /path/unsigned.hap
bash tests/pro/run-114.sh /path/json.jar
python3 tests/pro/verify-ui-115.py
```
- run-host.sh: 53 MedicalCard checks +58 elastic checks +11 AppState checks +14 CardState checks =136，真实454×454 QR编解码/15字段边界/旧上限/ACK正确；实际14字段618B/5QR，raw data、最大片数分开。
- run-113.sh: 36项整表读取/错id错类型/完整9片/取消/重复最终ACK/兼容字段/更新事务/GitHub parser；提供两份真实HAP再包含5项身份测试，合计41。真实HAP不在源ZIP中。
- run-114.sh: 10项应用选择与根据实际 QR name 的按钮通用化，legacy/fallback及身份隔离。总182基础 host scenarios；已有真实HAP5项的早期证据不称本 ZIP 重跑。
- verify-ui-115.py: 1.1.5 的资源、XML、图标关联、文案和版本静态验证。实际官方 Gradle 编译、AndroidManifest、APK 签名、CRC、对齐检查另外进行。
- 原 tests/run.sh 需要缺失的 watch/ 示例工程、tools 等，不能直接运行整套双端；不应报告假“100%全端通过”。早期 Android 独立原 SchemaSmoke/DescriptorSmoke/IncomingSmoke/FileTransferSmoke/SpeedCheckSmoke 及模拟 session/P2P 字段已验证；本次没有重新构建真实手表端。tests/medical/medical-pull-watch-frames.json 是实际编译表端生成的合成返回向量（非真实个人资料）。
- 真机计划：覆盖安装同签 APK→确认旧应用、身份、数据都在→无任何应用/多个应用时设备页添加/选择正确→QR用竖屏→配置自己已安装版本HAP→首次新PIN→应用握手成功→一个整表发送并手表真实读回→点击获取信息，确认/取消分别验证不意外覆盖→停用测速与支持/不支持应用两场景→图标和两条小文字看实际效果。发送和获取必须核对当前 app，必须保持手表同步页。特别观察 UI 旧草稿是否正确复原。

## 9. 常见踩坑/不要重复走的弯路

1. **包名/签名**：用户的一个 testprobe APK/HAP 成功不代表别人同签。QuantumReader 公共0.4.9曾固定测试身份导致别人无法连接；本 Pro 1.1.3 已动态 HAP、独立指纹。不要再次把测试包名/指纹埋到手机源码。签名手机 APK 必须用此前同一 signer 才能覆盖；HAP 新签后手表安装和手机导入必须为同文件。只读公开公钥不是私钥。
2. **连接**：经典蓝牙 RFCOMM 成功但应用 ping/hello 失败也不算连接可用；系统配对和业务认证是不同层。groupErrorMsg 可能旧本地凭据，只清当前app+设备token，别恢复出厂/取消系统蓝牙。正常 PIN 仍需用户确认。真实表端页面必须保持同步页激活，否则手机请求可能超时。用户早期浏览器 Web Serial 实验未完成认证，不能替代已验证 Android 连接链路。
3. **容量**：5 QR 与业务分片不同。不要把 QR 总量和发送消息 UTF8 上限混用，也不要用字符数求字节数。实际输入500汉字与500ASCII不同；消息包含 JSON 开销和转义。大字段接收端主动声明 maxBytes，旧接收端900B；不能擅自提高旧协议。API6内存有限，勿将大数据全部放内存或无限重试。
4. **持久化**：Reader历史曾遇 terminal commit_timeout:-2、catalog_start_schedule:-2。减小分片虽有助传输但不能修复业务存储回调时序。成功经验是小块明确确认、整个业务数据读回核验后最终成功；同一最后片重传不可重复写入。断线不代表写入失败，重连先核查。QuantumLink 的分片128B是独立应用层协议；不要把 Reader 的256-byte r_data 或 r_done 直接移植到此链路。一场业务表单一次整表提交，不能拆成多个独立应用或半条急救卡。
5. **界面与数据**：用户要求卡片显示真实人类名称、实际包名和最近成功同步时间；点击卡片应进上次表单而不是每次重扫或自动提交。用户要求泛用模板，所有标题/按钮从协议 name/appName，不写死医疗例子。勾选清除/更新/身份改变前保护用户本机数据；不能因扫描失败清空旧配置。
6. **升级/发布**：每次只改明确用户需求，保留余下文件哈希，保存完整可重编源码与交接；GitHub release 无实际 APK 就不能称最新版可下载。不得上传已签个人测试HAP、私钥、Profile/UDID、用户资料或本地密钥文件。没有明确授权不要发布。本包仅 Android 源码和合成测试，真实设备由用户测试。

## 1.1.6 卡片目录数据保护修复

- 真实安装包名不同的应用按独立卡片保存，即使消息类型、方向一致；原来已支持。本次修复同包名、不同显式 appName 的二维码会覆盖卡片名称/同类型表单的问题。普通扫描发生名称冲突时先拒绝、保持目录、指纹、草稿不变。实际同一手表只能安装一个相同包名的应用；独立应用请构建不同包名。
- 确实更换应用时，从旧卡片「更新应用 / 更新表单」明确导入实际已安装的签名 HAP 或手填对应指纹，再扫码并确认。名称冲突时不能仅选旧指纹沿用。不会自动删除其他应用或其他协议。原有签名相同情况下兼容字段迁移规则仍保留，发送前核对内容。
- 协议目录容量从5份增至64份，每份仍最多15个字段、5张二维码；容量按协议而非卡片数。已有的偏好键、认证隔离和所有传输协议不变。无法解析的未来版本目录项不展示、不执行、保留原始字符串；稳定版不应因保存其他应用而删除未知的未来协议。
- 原稳定版193项 host/UI 回归 + 新增17项目录保护测试均通过。新测试：`bash tests/pro/run-116.sh /path/to/org.json.jar`。真实 Gradle 31项任务成功。APK v2/v3 原签名校验、对齐及CRC通过；本次修复尚需Android/GT3真机交互复验。
- 本源码仅基于公开稳定1.1.5。未混入任何独立实验分支的代码或资源。版本号1.1.6、versionCode14用于兼容此前可能安装过更高构建号的测试版。

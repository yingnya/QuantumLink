# QuantumLink DLC 框架测试版

QuantumLink Pro 1.2.0-dlc-test.2 的应用页使用四格 DLC 入口，设置页也可进入管理。扩展以两列卡片排列。扩展可提供图片或 emoji，用户可在管理菜单替换图标。已扫码的 DLC 应用仍显示在应用页。点击会查找对应扩展，缺失或版本不足时尝试检索并下载兼容包，首次安装或新增权限须确认。当前交付内容是 Android 宿主框架、打包工具和宿主测试。

测试版 `versionCode 13`，使用原 Android 包名及独立的测试版本标识。框架兼容版本为 1.2.0，引擎版本为 1.0.0。覆盖安装需沿用原签名。构建与安装验证由 Dot 完成。

## 扩展清单

`manifest.json` 指定唯一 `id`、`name`、`version`、`minHost`、`engine`、`dependencies`、`permissions`、`protocols`、`ui` 和 `workflow`。依赖项包含 `id` 和 `minVersion`。可选 `emoji` 或指向包内 PNG/WebP 的 `icon`。维护者可查看宿主测试创建的合成清单作为最小规格示例。

UI JSON 支持 `title` 和 `actions`。每个动作有 `label` 和 `run`，后者引用工作流 JSON 中的操作数组。批量同步动作加上 `protocol`，其值须出现在清单的协议数组。宿主负责渲染按钮、可选数据列表和预览。未知组合提示升级引擎。

| 操作 | 功能 | 权限 |
| --- | --- | --- |
| `["subscriptions"]` | 添加和删除用户配置的 HTTPS 数据源 | `cache` |
| `["https","xml","normalize","cache"]` | HTTPS 下载、解析 RSS/Atom 格式的 XML、规范化、缓存 | `https`、`cache` |
| `["https","json","normalize","cache"]` | HTTPS 下载、解析 JSON Feed、规范化、缓存 | `https`、`cache` |
| `["batch_sync"]` | 同步所选记录，业务协议从动作读取 | `watch_sync` |

HTTPS 由用户添加的地址触发。规范化字段为 `id`、`title`、`source`、`date`、`category`、`summary` 和 `body`。缓存按 DLC、应用包名和身份隔离。卸载保留配置和缓存。同步任务持有当前版本，任务结束后激活待更新版本。可从卡片菜单回滚。版本和引擎约束由清单声明。

## 发布和签名

`python3 tools/pack_qldlc.py SOURCE OUTPUT --key PRIVATE_PEM` 生成 ZIP 及官方索引条目，输出文件名为 `<id>-<version>.qldlc`。使用 ECDSA 和 SHA-256 签署确切的 ZIP 字节。私钥由发行方保管。宿主检查包大小、解压限制、条目路径、摘要、签名、兼容性和权限。

正式发行方配置 DER SubjectPublicKeyInfo 公钥至 Android 资源 `android/app/src/main/assets/dlc/official.pub`。扩展资产使用官方仓库标签 `dlc-<id>-v<version>`。将打包工具输出的 `packages` 合并到 `index.json`，然后生成签名：

```sh
openssl dgst -sha256 -sign /path/release.pem -out index.json.sig index.json
```

在指定 QuantumLink 仓库的 `dlc-index` Release 配置两个索引资产。宿主先验证索引签名，再核对确切包名、版本、路径和摘要。当前测试源码的官方公钥和发布资产等待发行方配置。GitHub APK 更新入口独立运行。

## 二维码和业务消息

v4 描述保留 v2/v3 原字段并添加 `dlc`。扩展依赖项仅包含 `id` 和 `minVersion`，适用原有五片上限。以下为测试用的通用描述。

```json
{"v":4,"app":"com.example.watch","appName":"记录","name":"记录同步","direction":"receive","type":"record.sync","fields":[["note","说明","s",20]],"dlc":[{"id":"example.records","minVersion":"1.0.0"}]}
```

依赖都启用时首项提供应用的专属页面。设备连接仍由设备页选择。v1–v3 继续打开原表单界面。

批量传输在已有认证会话中逐条进行。消息类型为 `qld_batch_begin`、`qld_batch_part`、`qld_batch_end` 和 `qld_batch_ack`。共同字段为正整数请求号 `id`、记录 ID `a`、修订号 `r`、动作声明的业务协议 `p` 以及片号 `i`。记录识别值为 32 位小写十六进制。开始帧使用 `i=-1`、分片数 `n`、校验值 `h`。成功回执可携带已暂存的下一片号 `next`，或已持久化标志 `done:true`。分片使用从 0 开始的索引，每片不超过 360 UTF-8 字节并 Base64 编码，`h` 为 UTF-16 滚动乘 31 的无符号校验和。结束帧使用 `i=-2`。接入方应在整条记录已提交后才回复末片成功。逐帧等待 5 秒，最多发送三次。重新连接后由目标应用返回已持久化的续传位置。每批最多 16 条。

框架交付范围为 Android，以上协议供第三方手表应用接入。二进制构建、实际连接和表端持久化需结合目标应用验收。

## 离线测试目录

可选地，Dot 构建测试版前可以用单独测试密钥运行打包工具的 `--bundled` 模式。将输出索引保存为 `test-index.json`，对其原始字节签名为 `test-index.json.sig`，把测试公钥以 DER 格式导出为 `test.pub`。三个文件与对应扩展包均放在 `android/app/src/main/assets/dlc/`。测试公钥只用于本机构建携带的测试目录，与官方远程信任路径分开。本次交付不附带测试扩展或测试密钥。

`python3 tools/prepare_test_catalog.py --key /path/test.pem --output android/app/src/main/assets/dlc /path/my-extension` 可一次生成测试目录、公钥、签名和包。可传入多份版本以便验证升级。宿主卡片默认选取兼容的最新版本，已安装版本可从菜单回滚。发布素材放入官方目录前，应排除测试资产。

## 手机上的本地导入

DLC 管理 → **本地导入 .qldlc**。系统文件选择器会显示 QLDLC 或可能承载 QLDLC 的二进制与 ZIP 类型。选中后，宿主按文件的显示名称严格检查 .qldlc 后缀，其他后缀在打开文件内容前即被拒绝。文件内容经可信目录的大小、摘要和签名验证后，才进入安装确认。

要测试完全离线的本地导入，生成测试目录时加上 `--packages-output`。这样公钥、签名和索引放在 Android 资源目录，.qldlc 文件另存到指定目录，可复制到测试手机再导入。

```sh
python3 tools/prepare_test_catalog.py --key /path/test.pem \
  --output android/app/src/main/assets/dlc \
  --packages-output /path/local-packages /path/my-extension
```

若验证官方包，可先在当前会话刷新可信官方目录，再选择与索引内容匹配的本地文件。

## 1.3 记录型扩展

通用记录 UI、文件操作、双向接口及冲突规则见 [DLC 宿主 API](DLC宿主API.md)。量子备忘录通过 [声明文件](dlc/memo/manifest.json) 和独立手表应用验收。使用 [测试版说明](VERSION-1.3.0-dlc-test.1.md) 中的签名测试包进行本地导入。

## 2.0.1 正式签名目录

官方 P-256 DER 公钥为 `android/app/src/main/assets/dlc/official.pub`，官方 `index.json`/`index.json.sig` 的可信副本在 `official-index.json`/`official-index.json.sig`。这只是本地导入所需签名元数据，不含安装包。用户主动选择 `.qldlc` 后才验证、确认安装。签名包以及中央索引分别在以下标签发布：
- `https://github.com/yingnya/QuantumLink/releases/download/dlc-quantstrato.memo-v1.0.1/quantstrato.memo-1.0.1.qldlc`
- `https://github.com/yingnya/QuantumLink/releases/download/dlc-index/index.json`
- `https://github.com/yingnya/QuantumLink/releases/download/dlc-index/index.json.sig`

QuantumMemo 的发布页可以链接中央原始包，或提供逐字相同的镜像。不得修改压缩包字节或更换签名。原测试公钥与签名测试目录仍用于验证既有测试1.0.0，独立于正式发行公钥。

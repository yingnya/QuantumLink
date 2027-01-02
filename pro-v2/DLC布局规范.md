# QuantumLink Pro DLC 声明式布局（layout v1）

原 .qldlc 签名、manifest、model、ui、workflow 格式保持兼容。旧 signed DLC 无 layout 时使用宿主的通用卡片、快捷操作、记录列表和编辑器，故旧 memo 1.0.0 也能获得美化。

在 ui.json 的 title/actions 之外可添加 layout 对象：
- v：固定数字 1。不识别的版本拒绝。
- subtitle（≤200 UTF-16 字符）、color（默认 rose）、icon（文字符号令牌）、emptyText（≤100）、detailTitle/editorTitle（≤60）。
- color 白名单：rose、blue、green、amber、neutral；icon 白名单：note、sync、folder、star、grid、info。
- sections：1–10 个分组，kind 为 card / actions / records / articles。每组 title ≤60、subtitle ≤200，color 与 icon 可覆盖默认令牌。
- card：展示说明与标题；actions：引用 ui.actions 已声明的 run ID，1–6 项/组；每个声明操作必须且只可出现一次，不可自定义任意函数。每个 action 仍要通过原工作流/权限/同步协议验证。
- records：仅当声明了 manifest.model，且必须出现恰好一次；articles：仅无记录模型时出现，最多一个数据分组。旧数据渲染机制保留。
- record 模型字段决定编辑器与详情内容。宿主用原生 Material 组件渲染，支持搜索、卡片预览、详情、字段编辑以及导入/导出等白名单工作流。拒绝不识别的字段、控件、样式和操作，不支持脚本、WebView、任意 Activity/Intent、DEX/JAR、绕过签名或任意网络执行。

参考示例：dlc/examples/memo-layout/manifest.json、ui.json、model.json、flow.json。它是完整的备忘录 layout v1 源码变体（版本 1.0.1），**未打包/签名**，开发者需使用已有可信 DLC 发行密钥完成签名并更新相应可信目录；不要新建或替换用户已信任的密钥以跳过签名。已有 `dlc/quantstrato.memo-1.0.0.qldlc` 与内置测试目录、签名、公钥字节保持一致。

layout 不改变 Watch P2P/文件传输协议，也不改变 DLC 包版本规定。新版宿主仍为 1.3.0 系列；测试版不会自动发布官方渠道。请运行 tests/dlc/run.sh 的全部回归。

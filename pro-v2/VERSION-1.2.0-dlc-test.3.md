# Quantum Link Pro 1.2.0-dlc-test.3

版本码 14。应用 ID 为 `com.quantstrato.linkpro`。适配量子备忘录 `com.quantstrato.memo` 的 `memo.read` 协议。导入该表单后，数据页顶部可输入四位 ID。留空时逐页读取并汇总目录，填入 ID 时读取对应标题和正文。

查询发 `ql_form_get`，扩展字段 `memo_id` 和 `cursor`。通用表单仍使用原字段和确认流程。备忘录的响应以现有分片及回执传输，整条 JSON 最多 2048 字节，目录响应使用标志 `list` 与下一页游标 `next`，0 表示结束。连接失败保留明确信息，可重新发起目录查询。

宿主 Java 协议测试可以直接处理来自手表编译页面的分片测试夹具。正式 Android 构建以及 GT 3 与手机的真机回读由 Dot 验证。

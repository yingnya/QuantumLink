# QuantumLink Pro 1.1.0 Android 构建

仅将 Android applicationId 改为 `com.quantstrato.linkpro`，原 namespace、版本 1.1.0/code6、逻辑 P2P 地址 `com.quantstrato.quantumlink` 和公开逻辑指纹保持不变，以符合原有手表应用接入规范。普通版本与 Pro 有独立数据和应用 ID。不需要修改手表应用身份；若手表已有自己定义的逻辑地址，需按接入文档核对。此源码包不含 watch/ 或 protocols/，完整双端宿主脚本无法从本包独立运行。

验证：原 SchemaSmoke、DescriptorSmoke、IncomingSmoke、FileTransferSmoke、SpeedCheckSmoke 均通过；真实 ZXing 454×454 QR 编解码四个样本与合成 SessionCheck/P2P 地址字段通过。原 watch/ 缺失，因此原 SessionSmoke 与 watch JS 相关测试无法直接逐项执行，真实 GT3 蓝牙、文件落盘尚待真机验证。

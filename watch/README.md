# Quantum Link 手表端 0.3.0

Lite Wearable API 6 工程，包名 `com.quantstrato.linkschemademo`，版本码 `1000005`。用 Dot 构建并为目标设备签名。调试 Profile 需对应此包名和测试设备，安装后将实际签名证书的公开指纹录入手机端。

测试端内置备忘录接收、备忘录发送和待办三个协议。首页点表单名称切换类型，点二维码或「下一张」翻分片。二维码由 Lite Wearable 原生组件按载荷实时生成。收到手机表单后，手表校验并按字段分页显示，可返回二维码页继续测试。最近一条备忘录存于手表，打开后长按正文进入菜单并选择发送到手机。

`entry/src/main/js/default/common/Protocols.js` 由交付源码根目录的 `tools/generate-watch-qr.py` 和 `protocols/` 生成。手机 P2P 身份位于 `pages/index/identity.js`。源码包内提供上手步骤及第三方接入说明。

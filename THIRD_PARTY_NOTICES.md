# 第三方开源项目与致谢

QuantumLink 由 QuantStrato 开发。仓库包含依据 AGPL-3.0 改编的通信实现；第三方项目保留其原有许可、版权声明及贡献者权益。

## 通信实现及研究来源

| 项目 | 用途 | 许可证 |
| --- | --- | --- |
| [QuantumReader](https://github.com/yingnya/QuantumReader) | 复用经典蓝牙 RFCOMM、HiChain 认证、加密 P2P 通信、凭据隔离及心跳框架；在其基础上实现表单协议 | [AGPL-3.0](https://github.com/yingnya/QuantumReader/blob/main/LICENSE) |
| [HuaSideload](https://github.com/burak4arslan/huawei-watch-sideload-ios) | 轻鸿蒙手表通信和开发研究；经 QuantumReader 的通信实现参考 | [AGPL-3.0](https://github.com/burak4arslan/huawei-watch-sideload-ios/blob/5c85523f8079c710295bce79bc31d24c619067e5/LICENSE) |
| [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) | 华为设备蓝牙通信与配对协议研究；经 QuantumReader 的通信实现参考 | [AGPL-3.0](https://github.com/Freeyourgadget/Gadgetbridge/blob/a0948ee1cbc2a870f91d313f8e37df5f524465f7/LICENSE) |

QuantumReader 所列的上游参考版本：[HuaSideload 5c85523](https://github.com/burak4arslan/huawei-watch-sideload-ios/tree/5c85523f8079c710295bce79bc31d24c619067e5)、[Gadgetbridge a0948ee](https://github.com/Freeyourgadget/Gadgetbridge/tree/a0948ee1cbc2a870f91d313f8e37df5f524465f7)。这些链接并不表示该项目由上游团队维护或获得华为官方授权。

## Android 直接依赖及扫码组件

| 项目 | 版本 / 用途 | 许可证 |
| --- | --- | --- |
| [Material Components for Android](https://github.com/material-components/material-components-android) | 1.12.0，界面组件 | Apache-2.0 |
| [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) | 4.3.0，二维码扫描 | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) | 二维码编解码核心（扫码库的依赖） | Apache-2.0 |

Apache-2.0 许可证全文见 [Apache Software Foundation](https://www.apache.org/licenses/LICENSE-2.0)。ZXing Android Embedded 原版权声明：Copyright (C) 2012–2022 ZXing authors, Journey Mobile。其他传递依赖以实际构建中的依赖及各自许可、版权声明为准。

## 本项目许可证

本仓库采用 [GNU Affero General Public License v3.0](LICENSE)。使用、修改、分发时请遵守对应许可证以及第三方组件的原有声明。感谢上述项目的所有作者和贡献者。

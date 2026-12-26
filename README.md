# 远程协助

<p align="center">
  <strong>Android 7.0+</strong> &nbsp;·&nbsp; <a href="docs/APP_UPDATES.md"><strong>v2.5.0</strong></a> &nbsp;·&nbsp; <a href="LICENSE">仅限非商业使用 · 二创须署名</a>
</p>
<p align="center">
  <a href="docs/使用指南.txt">双机上手</a>　/　<a href="DESIGN.md">实屏图册</a>　/　<a href="docs/GUIDE.md">开发手册</a>
</p>

**原作者 [爱吃橘子（LiangChengwei）](mailto:3209520851@qq.com)** · [软件许可证](LICENSE) · [隐私政策](PRIVACY.md) · [服务协议与反诈骗规则](TERMS.md)

> **请勿向陌生人提供配对码。** 遇到退款、取消扣费、要求转账或索要验证码的“客服”，立即拒绝共享。已经共享时，轻点红色「结束」。隐私申请与投诉请发邮件至 [3209520851@qq.com](mailto:3209520851@qq.com)，请勿在公开议题中提交个人信息。

## 「我该点哪里？」

家人找不到按钮时，你可以在对方的屏幕上画个圈，让家人自己点。需要你动手时，家人可以**只授权这一次**，也能随时收回权限。

两台 Android 手机安装同一个应用。已有用户在 **设置 → 应用更新** 中升级，原配对和视频偏好会保留。目前没有 iOS 客户端。

首次使用时，可以跟着四页图解选择身份、配对和共享。平时打开首页或设置里的「使用帮助」，按主题查看步骤，也可以重看新手引导。

| 选身份 | 找家人 | 确认共享 |
| :---: | :---: | :---: |
| [![选择帮助家人或请家人帮忙](docs/design/v230/roles-large.png)](docs/design/v230/roles-large.png) | [![大字模式下的家人首页](docs/design/v230/home-large.png)](docs/design/v230/home-large.png) | [![核对来电人、设备尾号和授权范围](docs/design/v230/incoming-large.png)](docs/design/v230/incoming-large.png) |

**两台手机的字号可以不同。** 右上角点「大字」，文字、图标和按钮一起放大。点「标准」就能切回，重开应用后仍保留各自的选择。

[首次连接与日常协助实屏图册 →](DESIGN.md)

## 第一次帮家人

| 步骤 | 需要帮助的手机 | 提供帮助的手机 |
| --- | --- | --- |
| 配对 | 选「请家人帮忙」，把六位码告诉信任的家人 | 选「帮助家人」，在 10 分钟内输入六位码 |
| 连接 | 开启「允许家人发起协助」，按提示设置通知和悬浮窗 | 核对家人名称，点「开始看屏指路」 |
| 共享 | 确认来电人，选「同意并共享屏幕」，再确认系统投屏 | 用画笔、圆圈、箭头或指示点讲解 |
| 停止 | 轻点右侧红色「结束」立即停止，拖动可挪开 | 点「结束」并确认 |

> [!IMPORTANT]
> 配对不会自动开启投屏。代操作还需要被协助方开启无障碍服务并在当次请求中明确同意。陌生人索要配对码时请拒绝。输入密码、验证码或打开支付页面前，请先结束共享。

## 同一块屏幕，两种用法

![短横屏收到请求时，先核对姓名和设备尾号，再决定是否共享](docs/design/v230/landscape.png)

短横屏把工具移到右侧。点左弯箭头只撤销最后一笔，点「清除」才会擦掉全部标记。

- **默认 WebRTC**　默认仅用加密中继，可另行同意直连探测。直连时对方可能看到你的网络地址。手动切换到 JPEG 兼容模式后，中转服务可读取画面。
- **自动画质**　根据网络和解码状况调整。高清档目标为长边最高 1920 像素、30 帧/秒，实际表现取决于设备和网络。[视频实现](docs/GUIDE.md#protocol)
- **本版验证**　37 项 JVM 测试通过。Android 14 模拟器完成正式包复测和应用内覆盖升级。双真机跨网表现和长辈独立操作仍待实测。[发布记录](docs/APP_UPDATES.md#v250-发布验证) · [真机验收表](docs/REAL_DEVICE_ACCEPTANCE.md)

## 本分支的画面优化（尚未发布 OTA）

[画面 A/B 对照、界面实屏与未测项](docs/VIDEO_PERFORMANCE_CANDIDATE.md) · [下一轮可直接复制的 pstack 优化提示词](docs/PSTACK_VIDEO_PROMPT.md)。上文的版本号与验证数据描述已发布正式版，不代表本分支已在家庭设备上实测。

## 开发与部署

客户端使用 Kotlin 和 Jetpack Compose，服务端使用 Python、aiohttp 和 SQLite。准备好 JDK 25、Android SDK 37 和项目自带的 Gradle Wrapper。在仓库根目录构建调试包并运行单元测试。

```sh
# macOS / Linux
bash gradlew :app:assembleDebug :app:testDebugUnitTest
```

```powershell
# Windows
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。自行签名的构建无法覆盖不同签名的正式包。自建服务还需要配置证书、公钥固定和更新源。

| 想了解 | 从这里开始 |
| --- | --- |
| 使用与排障 | [双机指南](docs/使用指南.txt) · [权限配置](docs/GUIDE.md#permissions) · [常见问题](docs/GUIDE.md#troubleshooting) |
| 客户端 | [架构与目录](docs/GUIDE.md#architecture) · [状态机](HANDOVER.md) · [构建与签名](docs/GUIDE.md#android-build) |
| 服务端 | [协议与通道](docs/PROTOCOL_V2.md) · [本地测试](docs/GUIDE.md#server-development) · [部署与回滚](docs/DEPLOYMENT.md) |
| 版本跟踪 | [历史版本 v2.2.0 源码](https://github.com/aichijuzi3209520851-lang/HelpMyMomUsephone/tree/v2.2.0) · [应用内发布记录](docs/APP_UPDATES.md) · [main 最新提交](https://github.com/aichijuzi3209520851-lang/HelpMyMomUsephone/commits/main/) |

## 作品许可与署名

Copyright © 2026 LiangChengwei（爱吃橘子）。自仓库首次发布[《远程协助》非商业使用与署名许可证 1.0](LICENSE) 起，原作者有权授权的原创部分按该许可提供。源码公开可查，**仅限非商业用途，禁止诈骗、监控和越权操作**。不得用于收费代装、商业客服、付费代操作、广告引流、转售或其他经营活动。

二次创作必须保留 **原作者：爱吃橘子** 以及项目来源和版权声明。提供修改版须说明修改方、修改日期、主要变化和非官方身份。界面版本须在「关于」或「法律声明」页易于查看。请遵循[完整许可及署名格式](LICENSE)，署名不授予商用权。

**历史版本的许可不变。** 已按 [GPL-3.0-only](docs/licenses/GPL-3.0-only.txt) 发布的副本（包括 v2.2.0、v2.3.0）仍适用原许可。新条款不追溯限制历史授权。第三方内容适用各自许可。请以实际取得的代码提交或发行包随附文件为准，不能仅凭版本号判断。

使用前请阅读[风险提示](DISCLAIMER.md)。升级后须打开应用确认协议才能恢复后台接收。可在「设置 → 隐私与协议」查看全文或撤回同意。软件许可证的适用时间以许可证第一条为准。

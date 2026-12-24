# 远程协助 v2.3.0 · 界面与操作

[双机使用指南](docs/使用指南.txt) · [发布验证](docs/APP_UPDATES.md) · [真机验收表](docs/REAL_DEVICE_ACCEPTANCE.md)

本页实屏取自 v2.3.0。当前 [v2.5.0](docs/APP_UPDATES.md#v250-发布验证) 的协助请求在 60 秒后失效。若已过期，请家人重新发起。

App 的「使用帮助」包含完整操作步骤，点「重看新手引导」可查看四页上手图解。

## 第一次连接

| 欢迎 | 谁需要帮忙 | 帮助方输入配对码 |
| :---: | :---: | :---: |
| ![欢迎](docs/design/v230/welcome-large.png) | ![选身份](docs/design/v230/roles-large.png) | ![配对](docs/design/v230/claim-large.png) |

请家人帮忙的一方[出示六位码](docs/design/v230/pair.png)，帮助方可以输入或粘贴。输满后自动配对，失败后可修改或重试。配对码只告诉信任的家人。

## 日常协助

| 帮助方 | 等家人联系 | 核对并决定是否共享 |
| :---: | :---: | :---: |
| ![帮助方](docs/design/v230/home-large.png) | ![接收方](docs/design/v230/receiver-large.png) | ![收到请求](docs/design/v230/incoming-large.png) |

- 首页的文字头像和在线圆点标识当前家人。只有对方已完成准备时，才能点「开始看屏指路」。
- 接收方平时可以开关「允许家人发起协助」。来电时先核对姓名、设备尾号和权限范围，再同意或拒绝。点「需要远程代操作？」可查看额外授权说明，取消后仍可选择只看屏。
- 竖屏把同意与拒绝上下排列，[短横屏](docs/design/v230/landscape.png)并排显示。说明可以滚动，两个决定按钮保持可见。[窄屏双倍字号](docs/design/v230/narrow.png)仍显示请求人和设备尾号。
- 顶部「标准 / 大字」高亮当前选择。大字与系统字号叠加，系统字号超过两倍时保留系统选择。主要页面触控高度至少 56 dp，大字模式至少 64 dp。短屏来电时，字号选择随说明滚动。
- [设置](docs/design/v230/settings.png)可更改本机名称、查看应用更新。服务器测试、视频通道及直连选项在「高级设置」内。

## 视觉资源

浅灰白背景、白色列表和青绿色主按钮共用 [主题](app/src/main/java/com/lcw/assist/ui/Theme.kt)。绿色表示已经就绪，琥珀色用于提醒和倒计时。欢迎页使用[双手机矢量插图](app/src/main/res/drawable/guide_phones.xml)。[桌面图标](docs/design/v230/ic_launcher.png)采用橙底白色握手标记，另有适配旧系统及通知栏的资源。图册为 Android 14 模拟器截图，姓名、配对码和来电均为测试数据。

<details>
<summary>历史版本 · 晴湾 v2.2.0</summary>


[11 组实屏对照](docs/design/glass/README.md) · [本地交互版](docs/design/glass/index.html) · [双机使用指南](docs/使用指南.txt) · [真机验收表](docs/REAL_DEVICE_ACCEPTANCE.md)

## 1. 画面与气氛

打开应用时，两只折燕从不同方向靠近。进入协助后，画面只保留对方的屏幕、会话状态和操作工具。标准和大字模式共用同一套视觉语言和功能，任何身份都可以按本机需要选择字号。

| 首次打开 | 选择身份 | 家人来电 |
|:--:|:--:|:--:|
| ![欢迎页](docs/design/glass/welcome.webp) | ![选择身份](docs/design/glass/roles.webp) | ![核对来电](docs/design/glass/incoming-large.webp) |

两幅原创图像分别生成。背景 水光 以右侧弧线和下方折射留出阅读空间。双燕 只在足够宽松的区域显示。两张 WebP 合计 189,204 字节，应用图标用独立的矢量折燕绘制。旧节庆素材保留在文档目录。

<details>
<summary>图像生成记录</summary>

**双燕 · 1536 × 1024**

> A single premium art-directed horizontal 3:2 illustration, an intimate quiet closeup of two hand-folded translucent glass origami swallows flying toward one another just above perfectly calm, luminous pale icy turquoise water. Two different sizes, larger vivid deep teal-blue folded bird on the upper right, smaller light seafoam bird folded in the same style to lower left. Their pointed beaks nearly meet. Distinctly angular and minimal folded wing shapes and long elegant split tails. Fine sunlit edge highlights inside polished glass, detailed refraction, subtle concentric water ripples reflecting both birds below, faint peach light from the left, delicate haze. Bright high key pale cyan sky behind, edges softly fall off to very pale mist blue. Subjects grouped within central 68% width 64% height. Original editorial studio art, modern minimal warm kinship, exquisite glass optics, full bleed no phone mockup, no letters, no UI, no text, no borders, no other objects.

**水光 · 862 × 1824**

> Portrait 9:19 phone background image only, very high key minimal macro art photograph of a broad curved transparent liquid glass wave and its delicate caustics on an ice-white and mist blue luminous ground. Top third mostly very pale light airy sky blue negative space. One large organic, fluid, translucent aqua glass sheet curls from just above halfway down the far RIGHT edge in a graceful diagonal arc through bottom left corner. Left side and central field very light, soft focus pearl white, reserved for legible dark UI. A few pristine glints, diffuse pale blue sunlit water reflections, a soft hint of warm apricot in the lower left, water-clear material with an exquisite glossy edge, shallow depth of field. Premium sophisticated optical realism, calm, extremely light, modern. No typography, no mockup, no UI, no border, no devices, no birds, no landscapes, no visual clutter or speckling.

</details>

## 2. 色彩与对比

| 用途 | 配色 | 对比度 |
|---|---|---|
| 正文与页面底色 | `#102F44` / `#EDF7FC` | 12.77∶1 |
| 说明文字与页面底色 | `#365368` / `#EDF7FC` | 7.44∶1 |
| 主按钮 | 白字，底色从 `#137F97` 过渡到 `#086883`、`#045571` | 最浅处 4.66∶1 |
| 已就绪 | `#045D45` / `#E1F6EF` | 7.01∶1 |
| 待处理 | `#81430E` / `#FFF1DD` | 6.88∶1 |
| 结束、解除配对 | 白字 / `#B32636` | 6.47∶1 |
| 看屏工具 | 白字 / `#263F55` | 10.91∶1 |

数值按表中 sRGB 色值计算。照片、透明度、屏幕亮度和环境光都会影响实机可读性。标注沿用双方约定的红色与黄色，颜色选择同时显示文字、勾和描边。联网状态同时提供图标或圆点和短句。

## 3. 字体和两种显示模式

沿用 Android 系统无衬线字体与中文回退字库。正文 16–17 sp，提示 14–15 sp，主按钮 19 sp，标题 20–31 sp。正文行高以字形大小为基准，数字配对码在六个等宽格子中居中。输入区域使用一个原生编辑语义节点，保留粘贴、退格和六位自动提交。

| 项目 | 标准 | 大字 |
|---|---|---|
| 字号 | 跟随系统 | 系统字号乘 1.2，最低 1.32 倍，应用内最多放到 2 倍。系统已选 2 倍或更大时保留原值 |
| 顶栏图标 / 触控区 | 24 / 48 dp | 30 / 56 dp |
| 主按钮最小高度 | 58 dp | 68 dp |
| 配对数字格最小高度 | 64 dp | 78 dp |
| 接收协助整行高度下限 | 68 dp | 80 dp |
| 悬浮结束按钮最小边长 | 50 dp | 62 dp |

入口位于欢迎页、角色页、配对页、首页右上角，以及「设置 → 显示模式」。顶部按键标明点按后将切换到的模式，读屏可获知当前模式。设置中的单选项以勾表示当前选择。偏好写入本机 `large_mode`，不会传给另一台手机。清空本机数据会将其重置。

## 4. 组件和交互状态

- **首页**先显示家人姓名、可用状态和主要操作。接收协助整行可点，关闭和打开都有文字或读屏状态。等待期间显示剩余时间，倒计时无需每秒朗读。
- **授权**先核对姓名和设备尾号，再看通道隐私提示。仅共享只允许看屏和标注，代操作需要额外选择。拒绝按钮独立固定，滚动阅读说明时仍可使用。投屏仍然需要 Android 系统确认。
- **看屏**使用 `#081727` 背景、`#122639` 工具栏。收起工具后仍能结束协助。撤销用左向回弯箭头，箭尖和弯线起点重合。无笔迹时禁用，有笔迹时只撤销最后一笔。清除全部用独立的垃圾桶图标。
- **停止**时，被帮助者轻点红色悬浮按钮可直接结束。上下拖动可以让开其他应用里的控件，旋转后回到右侧中点。接收开关和收回权限按钮按浮钮实测宽度留出空间。宽度不足时先去掉装饰铃铛，再将“接收协助”分为“接收”和“协助”两行，读屏仍识别为一个开关。帮助者点「结束」后会看到确认框。关闭或取消弹窗保持会话。
- **设置**分开展示显示模式、名称、连接检测、更新、视频、接收和诊断。从新版提示进入时优先展示更新。长说明、工具选项和家人列表可滚动。

| 画出一笔 | 撤销后 | 浮钮移开后 |
|:--:|:--:|:--:|
| ![有笔迹时撤销按钮可用](docs/design/glass/ink-large.webp) | ![撤销最后一笔后按钮变灰](docs/design/glass/undone-large.webp) | ![被帮助者向下拖动结束按钮后，屏幕共享和标注仍在](docs/design/glass/float-moved.webp) |

## 5. 尺寸与布局

页面左右常用 20 dp 留白，卡片内边距 12–18 dp，分组间距 12–20 dp。外卡片圆角 28 dp，操作按钮 22 dp，内层控件 14–18 dp。白色边缘高光与渐变填充构成玻璃表面，大字模式提高衬底不透明度。看屏区域不叠水纹或全屏模糊。

普通首页与设置限制在 620 dp 内。宽屏引导采用左右分栏。空间不足时，先减小装饰图，再让标题和模式选项换行。短横屏将画面工具移至右侧，为视频保留高度。视频视图在切换全屏时保持挂载。顶部和底部预留系统栏，配对输入和设置表单避开软键盘。

## 6. 动效

主按钮按下时用 100 毫秒缩至 97%，松开以弹簧恢复，触控区保持原尺寸。状态色过渡 220 毫秒，配对格边缘过渡 180 毫秒。进入后台后停止无意义的倒计时刷新。停止共享、撤销和拒绝都在点击时执行，动画不参与授权与超时判断。

## 7. 设计约束与复测方法

- 不依赖颜色区分操作权限，不将“已连接”写成“已共享”。不靠缩小系统字号来塞入长标签。
- 不在真实视频上覆盖插画、粒子或持续性折射效果。玻璃高光避开字形，深色工具始终与画面分区。
- 测试时交替使用 320、360、约 411 和 800 dp 宽度，以及 640 × 320 dp 横屏。按系统字号 1、1.5、2 倍检查模式切换、输入、键盘、拒绝、结束和工具弹层。工具栏组件还覆盖 320、360、600 dp 的 18 组宽度、字号和模式组合。
- `AssistanceFlowTest` 使用隔离家人和模拟会话检查逐页交互。`UiComponentsTest` 检查控件语义、尺寸和窄屏分行。API 26 及以上还取样检查 24 dp 和 30 dp 撤销图标的两翼、横线和回弯末端。`UpdateFlowTest` 检查下载、异常、重试及协助中的限制。模拟器实屏采用虚构家人，工具页底图为测试帧。
- 发布测试记录见[应用内更新](docs/APP_UPDATES.md)。实机的强光、厂商权限界面、TalkBack 连续操作和家人独立使用体验需按[双机验收表](docs/REAL_DEVICE_ACCEPTANCE.md)单独记录。

</details>

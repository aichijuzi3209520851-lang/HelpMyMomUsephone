# App 在线更新

当前发布版本 **v2.5.0 / versionCode 22**，2026-12-24。更新文件存放在既有服务器。

[返回首页](../README.md) · [实屏图册](../DESIGN.md) · [发布验证](#v250-发布验证) · [作品许可](../LICENSE)

本页记录的已发布 APK 沿用随包授权。仓库许可变更不改变旧版 APK 和对应源码的原有权利。下一次发布前应核对[隐私政策](../PRIVACY.md)和[服务协议](../TERMS.md)的审阅、生效与实际接入状态。

## 手机使用方法

1. v1.4.1 及更早版本没有更新功能，先手动覆盖安装一次 `assist-v2.5.0-release.apk`，不要卸载旧 App。
2. 两种身份都可打开「设置 → 应用更新」。同意协议后，打开 App 且没有协助时会自动检查版本；自动检查在同一进程内最多每 6 小时一次，重新启动进程后可再次检查。
3. 发现新版会显示版本和更新内容。点击「下载更新」开始下载，页面显示百分比，可以取消、重试。不会自动下载 APK，使用移动网络会产生流量。
4. 校验通过后点击「安装更新」。Android 8 及以上首次可能要求允许本应用「安装未知应用」，返回后进入系统安装确认。不同厂商系统可能还有额外确认。
5. 在系统界面确认更新，然后重新打开 App。安装沿用原包名和签名，保留角色、配对及设置；不会恢复旧投屏授权。

更新不是静默安装。拒绝权限、取消系统安装后可稍后再试；协助期间不弹更新提示，不能开始下载或安装。下载中发起协助不会触发自动安装，安装前再次检查会话状态。

下载任务属于应用进程，跨页面、旋转、短暂后台不重建下载。系统终止进程后，未完成下载从头重试，不承诺后台保活或断点续传；完整缓存会重新校验后复用。系统清理缓存后可重新下载。

## 实现与安全边界

- `App.kt` 提供同意与空闲条件，撤回同意时停止协助和更新任务。
- `AppUpdates.kt` 在检查、下载和安装时核对同意状态，安装前复核空闲状态。更新和协助共用 `net/PinnedHttp.kt` 的证书校验与连接池。
- `UpdateUi.kt`：设置卡片、新版提示、进度、错误重试和系统安装权限入口。
- `MainActivity.onStart()`：空闲时触发自动检查。
- `UpdateFileProvider`：不导出，仅临时授权系统读取 `cache/updates/`，不共享日志、偏好或其他应用文件。

更新入口固定为 `https://8.130.152.212:443/assist/updates/`。配对服务器的高级地址不会改变更新来源，不发送配对令牌。沿用内置 CA 和公钥固定，拒绝重定向，不回退明文 HTTP。

检查清单最长 64 KiB；APK 最大 128 MiB。连接超时 10 秒，版本检查总超时 15 秒，下载读取超时 20 秒、总超时 300 秒。失败有重试出口。

下载后及安装前都核对：实际长度、SHA-256、APK 包名 `com.lcw.assist`、清单与 APK 的版本名及 versionCode、一致的已安装签名。只能更新到更高 versionCode；不同签名的自编译 Debug 包不能接受正式更新。安装最终由 Android 系统验证和确认。

权限依据：[允许安装来源](https://developer.android.com/reference/android/content/pm/PackageManager#canRequestPackageInstalls())、[FileProvider](https://developer.android.com/reference/androidx/core/content/FileProvider)。

## 服务器布局与清单

```text
/opt/assist/updates/
├── latest.json
├── assist-v2.4.2-release.apk
└── assist-v2.5.0-release.apk
```

Nginx `location ^~ /assist/updates/` 直接读取该目录，关闭目录列表、发送 `Cache-Control: no-cache`。它优先于 `/assist` 中转反代，不需要 Python 接口、鉴权令牌或数据库迁移。目录 755、公开文件 644；禁止放置密钥、配置、数据库和测试画面。

`latest.json` 格式：

```json
{
  "versionCode": 22,
  "versionName": "2.5.0",
  "apk": "assist-v2.5.0-release.apk",
  "sha256": "27d608fc9417dcbabbe9052b61cc5034f7dd042801c422aa83ff50684e903cc5",
  "size": 31117866,
  "notes": "首次使用新增四页图解，带您选择身份、配对、共享和结束。首页及设置新增离线使用帮助，可查看各功能的操作步骤，也可重看引导。",
  "minSdk": 24
}
```

以上摘要和长度对应本次发布文件，重新构建后需要重新计算。`apk` 只能为同目录的 `.apk` 文件名，不接受绝对地址或路径。版本名长度 1–32，更新说明最多 4096 字符。下次发布同时提高 Gradle versionCode，并使清单与 APK 完全一致。

## 发布下一版

每次开发新版本后，完成构建、签名和测试，再发布到应用内更新渠道。不必运行重启中转的 `server/deploy.sh`。

1. 用原正式签名构建 Release，记录 `aapt dump badging`、`apksigner verify --print-certs`、文件长度及 SHA-256；不要在仓库或服务器更新目录放签名私钥。
2. 将 APK 和暂名为 `latest.json.pending` 的清单上传到本项目 staging。首次配置时备份现有 Nginx 站点；按仓库 `server/assist.conf` 添加更新路由，执行 `nginx -t` 成功后 reload。
3. 把 APK 安装到公开目录，文件名带版本。再次核对服务器文件摘要。已交付版本的 APK 不覆盖，修复使用更高 versionCode。
4. 保留上一份 `latest.json`，把新清单放到公开目录暂名 `latest.json.pending`，最后以同目录 `mv` 原子替换为 `latest.json`。先上传完整 APK，最后发布清单，避免用户下载到半文件。
5. 用内置证书校验 HTTPS 请求，检查清单及完整 APK 摘要；用旧版 App 走完整在线安装，并检查配对数据保留、服务健康和原有协助流程。
6. 按发布顺序保留最新和上一版两份正式 APK。公网校验和旧版更新验证成功后，确认清单、上一份回滚清单均未引用待删除文件，再按完整文件名清理更旧的 APK 和暂存副本。不清理签名、数据库和配置备份。

对外分发时，核对发布版本与[构建配置](../app/build.gradle.kts)一致，按本次发布所用源码及实际授权附上[对应许可证](../LICENSE)、作者署名和第三方声明。对历史 [GPL 第 3 版](licenses/GPL-3.0-only.txt) 发布物，继续按原许可提供对应源码和完整许可文本，不要用新许可覆盖已发布的归档。同步更新首页、实屏图册、使用指南和本页的实际验证记录。

PowerShell 生成清单的示例（先把变量改为本次构建的版本）：

```powershell
$apk = Get-Item ./assist-v2.5.0-release.apk
$manifest = [ordered]@{
    versionCode = 22
    versionName = '2.5.0'
    apk = $apk.Name
    sha256 = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    size = $apk.Length
    notes = '填写本次实际更新内容'
    minSdk = 24
}
[IO.File]::WriteAllText(
    (Join-Path (Get-Location) 'latest.json.pending'),
    ($manifest | ConvertTo-Json), [Text.UTF8Encoding]::new($false))
```

服务器本机验证示例：

```bash
curl --fail --cacert /etc/nginx/ssl/assist.crt \
  https://8.130.152.212/assist/updates/latest.json
curl --fail --cacert /etc/nginx/ssl/assist.crt \
  https://8.130.152.212/assist/updates/assist-v2.5.0-release.apk | sha256sum
curl --fail --cacert /etc/nginx/ssl/assist.crt \
  https://8.130.152.212/assist/health
```

浏览器不一定信任项目内置 CA，不能以浏览器证书提示推断 App 更新失败，也不能为此关闭 TLS 校验。

## 回滚与排障

- 清单或 APK 发布错误：恢复上一份清单，保留仍可能被下载的旧文件。已经安装高 versionCode 的手机不会因服务器回滚而降级；客户端修复用更高 versionCode 发布。
- 更新路径 404：核对 Nginx 路由已 reload、文件名与大小写、alias 末尾斜杠、目录/文件权限。中转健康正常不代表静态文件已发布。
- 下载失败：检查网络与磁盘，重试；不能通过修改配对服务器地址选择其他更新源。
- 大小、摘要、版本或签名不符：重新核对发布清单和实际 APK，保留失败证据，不允许跳过校验。
- 无法安装：结束协助，允许该来源安装，确认系统存储空间与厂商安装提示；取消后可重新点击安装。
- 如需撤销首次 Nginx 改动，恢复 `/opt/assist/backups/20261212-ota/assist.conf`，`nginx -t` 后 reload。无需恢复数据库、证书或重启中转。

## v2.5.0 发布验证

2026-12-24 10:09（北京时间）发布 v2.5.0（22），包名 `com.lcw.assist`，最低 API 24，目标 API 37。新增首次安装的四页图解，以及首页和设置中的离线帮助。以 v2.4.2 的正式发布源码为基础构建。

- 37 项 JVM 测试通过，Release Lint 为 0 错误、3 项原有警告。Android 14 模拟器使用正式签名包通过 61 项常规回归及 2 项公网服务器测试。8 项界面组件测试依赖 Debug 专用测试 Activity，已在 Debug 包上通过。常规回归中的投屏和代操作系统授权专项在本次发布中未重跑。
- 签名与上一版一致。公网完整下载和模拟器安装后的 APK 均与上方清单的 SHA-256 一致，大小为 31,117,866 字节。
- v2.4.2 经应用内下载和 Android 系统确认覆盖安装，保留测试身份、配对、设备名和视频偏好。新版仍可直接进入首页和使用帮助，手动检查显示「已是最新版本」。
- 上一版清单备份在 `/opt/assist/backups/ota-20261224-v250/latest.json`。验证后清理 v2.4.1；v2.4.2 与 v2.5.0 均返回 HTTP 200，v2.4.1 返回 404，中转健康检查通过。

## v2.4.2 发布验证

2026-12-24 09:35（北京时间）发布 v2.4.2（21），包名 `com.lcw.assist`，最低 API 24，目标 API 37。以 v2.4.1 的正式发布源码为基础[拆分家人设备管理和媒体协调](GUIDE.md#v242-职责拆分)。工作区的其他视频和界面改动未纳入本次构建。

- 37 项 JVM 测试通过。Android 14 模拟器常规回归 67 项通过，另经系统授权完成投屏旋转和代操作。正式签名包复测 12 项通过。WebRTC 通过直连、强制中继和系统投屏测试。双真机跨网验收尚未进行。
- 沿用原签名，签名证书 SHA-256 为 `083b376a5a1dd5d854a885910dd77a3d17d22e5207a0e045ce6740a6bec19eec`。公网完整下载和模拟器安装后的 APK 均与 v2.4.2 发布包的 SHA-256 `33c0907d5bc79a26f2485cdcb6a9c497f02a3438ef9cebde09b4da3fcdd58f05` 一致，大小为 31,108,190 字节。
- 从 v2.4.1 的应用内更新入口下载，由 Android 系统覆盖安装。升级保留测试身份、配对、设备名和视频偏好，投屏没有恢复。新版手动检查显示「已是最新版本」。
- 上一版清单备份在 `/opt/assist/backups/ota-20261224-v242/latest.json`。验证后清理 v2.4.0，公开目录保留 v2.4.1 和 v2.4.2。两份保留 APK 均返回 HTTP 200，v2.4.0 返回 404，中转健康检查正常。

## v2.4.1 发布验证

2026-12-23 发布 v2.4.1（20），包名 `com.lcw.assist`，最低 API 24，目标 API 37。以 v2.4.0 的发布源码为基础合入[会话、网络、界面和更新管理改动](GUIDE.md#architecture)。工作区另有视频、采集、工具栏等未发布改动，未随包交付。

- 37 项单元测试通过。Debug 和 Release 的 Lint 均为 0 错误、3 项原有警告，涉及电池优化豁免、冗余系统版本判断和 WebRTC 依赖版本声明。
- Android 14 模拟器常规回归 67 项通过。另经系统授权完成投屏旋转和代操作两项，正式包复测 12 项通过。详见[测试记录](GUIDE.md#v241-验证)。
- 使用原签名。公网完整下载和模拟器安装后的 APK 均与v2.4.1 发布包的 SHA-256 `c81a53bcf33a98b0dbd4abd3a813452936fbb88496d5acfeba897c16fb2355d1` 一致，下载大小为 31,098,818 字节。v2.4.0 应用内下载，经系统确认覆盖安装，保留测试身份、配对、设备名和视频偏好，未恢复投屏。新版手动检查显示「已是最新版本」。
- 上一版清单备份在 `/opt/assist/backups/ota-20261223-v241/latest.json`。验证后按文件名清理了 10 个旧版 APK 和对应暂存包。v2.4.0 和 v2.4.1 均返回 HTTP 200，v2.3.0 返回 404。中转健康检查正常，未重启中转。

## v2.4.0 发布验证

2026-12-18 发布正式版 v2.4.0（19）。首次打开须确认后才能恢复接收，WebRTC 初次确认默认仅中继。设置内可离线查看协议及撤回同意。

- 32 项单测通过，Release Lint 无错误、3 项警告。Android 14 模拟器正式包 7 项测试通过，另核对了拒绝、确认和撤回后的重启行为。未做双真机联测。
- 旧清单备份在 /opt/assist/backups/ota-20261218-v240/。公网 HTTPS 完整下载、清单、已安装 APK 摘要均相符，中转健康正常。
- 从 v2.3.0 应用内下载，经系统确认安装后先显示隐私页，同意后测试配对、身份、设备名与兼容模式偏好保留，未恢复投屏。

## v2.3.0 发布验证

2026-12-18 发布正式版 v2.3.0（versionCode 18）。[界面与操作图册](../DESIGN.md)包含两种身份、配对、来电和设置的模拟器截图。

- 使用原正式签名构建，包名 com.lcw.assist，minSdk 24，targetSdk 37。APK 共 31,070,912 字节，SHA-256 与上方清单一致。正式包沿用 v2.2.0 的视频、采集与批注逻辑，未纳入工作区独立开发中的相关修改。
- 32 项 JVM 测试通过，Debug 和 Release 的 lint 均无错误。Android 14 模拟器回归共 61 项，59 项通过，2 项需要额外授权的投屏旋转及代操作测试跳过。未进行双真机联测。
- Android 7.0 和 Android 14 模拟器分别通过 6 项正式包界面与图标检查。在 Android 14 另测 640 × 320 dp 横屏配合 1.5 倍系统字号、320 × 620 dp 窄屏配合 2 倍系统字号，来电时同意与拒绝均可见。
- 先备份 v2.2.0 清单至 /opt/assist/backups/ota-20261218-v230/latest.json，校验 APK 后原子替换清单。公网经内置 CA 验证，清单与本地一致，完整下载返回 HTTP 200，文件长度和 SHA-256 均相符。中转健康检查正常，未重启中转。
- Android 14 隔离模拟器使用 v2.2.0 正式包发现更新，经应用内下载、校验、系统确认后升级至 v2.3.0。安装后的 APK 摘要匹配。测试配对记录、角色、家人名称和视频偏好均保留，屏幕共享未启动。

## v2.2.0 发布验证

2026-12-17 发布「晴湾」。[v2.2.0 对应源码](https://github.com/aichijuzi3209520851-lang/HelpMyMomUsephone/tree/v2.2.0) · [GPL-3.0-only](licenses/GPL-3.0-only.txt)

包名 `com.lcw.assist`，versionCode 17，minSdk 24，targetSdk 37。沿用原正式签名，APK v2 验签通过。两张原创背景在正式包内与源文件逐字节一致。

| 文件或证书 | 大小 | SHA-256 |
| --- | ---: | --- |
| `assist-v2.2.0-release.apk` | 31,333,780 字节 | `81a17efca947075eda299e02a18632758654e6e9d245393dac0ecce965dbb6ba` |
| `latest.json` | 652 字节 | `308a149b8312bee8ffe2edd68718552d65fd862be65aa75269c32665e1d46909` |
| 证书 | — | `083b376a5a1dd5d854a885910dd77a3d17d22e5207a0e045ce6740a6bec19eec` |

**构建和测试**

- Debug、AndroidTest 和 Release 构建成功。32 项 JVM 单测通过。lintDebug 为 0 错误、7 警告，lintRelease 为 0 错误、3 警告。警告涉及电池优化权限、重复的版本判断和依赖管理。
- API 34 常规回归报告 59 项，其中 57 项在该轮执行，另两项需要系统授权，已分别运行通过。实际确认系统投屏后测试 10 次旋转、三档画质、上下拖动和轻点停止。另一次在模拟器上逐次授权后，通过滑动和点按打开时钟。结束后核对投屏和测试无障碍服务均已关闭。
- 800 × 1100 dp 平板、640 × 320 dp 横屏、320 × 620 dp 窄屏、360 × 760 dp 手机分别使用 1.15、1.5、1.5、2 倍系统字号，每组 15 项均通过。另在 320 dp 宽、2 倍字号下测试共享和结束浮钮。工具栏组件覆盖 18 种宽度、字号和显示模式组合，24 dp 与 30 dp 撤销箭头均检查了两翼、横线和回弯末端。
- 最低支持的 API 24 在 1.5 倍系统字号下用正式包通过 7 项界面流程，在 2 倍字号下用调试包通过 14 项流程和组件测试。像素取样使用 API 26 及以上的接口，API 24 通过笔迹、点击和截图检查撤销。
- 开发期间在 API 37 通过 WebRTC 直连、强制中继与同一模拟器两端的逐笔撤销测试，在 API 34 通过系统投屏的 WebRTC 三档切换。高清档以源屏幕实际长边为上限。API 34 有一轮因模拟器掉线中断，重跑通过。模拟数据和单机端点不能用于评估双真机的画质或延迟。

**发布与覆盖升级**

1. 备份 v2.1.0 清单至 `/opt/assist/backups/ota-20261217-v220/latest.json`，其 SHA-256 为 `40fda48ba25751b0a2249335cff9d26274d40571b93dcf7168f640753d01242f`。在服务器上通过 HTTPS 读回完整 APK，与上传文件逐字节比对。
2. 本机首次公网下载在 300 秒时超时。分段下载核对完整后，网络恢复，单连接重试成功。切换清单前后各完整下载一次，均为 HTTP 200，大小、摘要与上表一致。清单在同目录原子替换，公网清单与本地一致。发布前后健康检查通过，中转未重启。
3. API 34 的旧版正式包 v2.1.0（16）自动发现新版，应用内下载并校验，通过 Android 系统确认覆盖安装。系统报告 v2.2.0（17），已安装 APK 摘要与上表一致。帮助方身份、虚拟家人、设备标识、配对凭据、JPEG 偏好和仅中继选项均保留，无活动投屏。首次升级使用标准模式。切换为大字并重启后保留，设置可切回标准并显示「已是最新版本」。
4. 升级后的正式包通过 7 项界面流程，并单独复测标准模式下的标注。两种模式均核对了绘制后启用撤销、一次只发送对应笔迹的撤销消息、最后一笔撤销后禁用，以及打开工具面板、切换画质和全屏。

[设计和实屏对照](../DESIGN.md)记录界面细节。[双真机验收表](REAL_DEVICE_ACCEPTANCE.md)保留了真实跨网协助、厂商权限、强光环境、TalkBack 及家人独立使用的待测项。

## v2.1.0 发布验证

2026-12-16 发布。原正式签名证书 SHA-256 `083b376a5a1dd5d854a885910dd77a3d17d22e5207a0e045ce6740a6bec19eec`，包名 `com.lcw.assist`，versionCode 16，minSdk 24，targetSdk 37。APK 为 31,411,625 字节，SHA-256 为 `9d9f40e918b906d26fce8d0f408e44e9b7aa9794de83edd76f58206cd910199d`。JVM 单测 32 项通过，lintDebug 为 0 错误、10 警告，assembleRelease 通过。

在 API 37 只读模拟器中，8 项协助流程测试和强制加密中继测试通过。直连测试在同一模拟器中使用两个 WebRTC 端点，发送合成滚动文字，每档 5 秒。首次压力测试结束时原生信令线程崩溃一次，调整断开轨道、关闭连接和释放通道的顺序后，连续三轮完成。尚未确认崩溃根因。以下是每档结束时最近一次接收端统计，括号中为抖动缓冲时间。部分测试与构建同时运行。

| 接收尺寸 | 第一轮 | 第二轮 | 第三轮 |
| --- | --- | --- | --- |
| 432×768 | 21 fps（48 ms） | 20 fps（54 ms） | 15 fps（73 ms） |
| 720×1280 | 27 fps（27 ms） | 19 fps（50 ms） | 11 fps（84 ms） |
| 1080×1920 | 23 fps（3 ms） | 12 fps（23 ms） | 16 fps（21 ms） |

使用 VP8 手动切档，统计仅反映各次采样。未测真实双机投屏、跨网自动换档、长时间发热和触摸到显示的端到端延迟。接收端采用 [WebRTC 播放时延参数](https://webrtc.googlesource.com/src/+/refs/heads/main/video/rtp_video_stream_receiver2.cc)，后续升级依赖时应复核该实验配置。

服务器旧清单已备份到 `/opt/assist/backups/ota-20261216-v210/latest.json`。APK 通过公网完整比对后，同目录原子替换清单。公网清单 SHA-256 为 `40fda48ba25751b0a2249335cff9d26274d40571b93dcf7168f640753d01242f`，完整包 SHA-256 与本地一致，健康检查通过。中转未重启。模拟器正式 v2.0.5 自动提示新版，经 App 下载、校验、系统确认安装后，系统报告 v2.1.0（16）。重新打开后帮助方身份和测试家人 Test Phone 保留，视频通道已默认使用 WebRTC。

## v2.0.5 发布验证

2026-12-16 用原正式签名（证书 SHA-256 `083b376a…9eec`）构建。`aapt2 dump badging` 确认 versionCode 15 / versionName 2.0.5 / minSdk 24 / targetSdk 37；`apksigner verify --print-certs` 签名一致。APK 为 31,407,197 字节，SHA-256 `bfd9aa5067a9f8f9324c094a3705d9c296918358335662097f0cac7e52c23b88`。JVM 单测 29 项、`lintDebug` 0 error（新增 BatteryLife、ObsoleteSdkInt 警告）、`assembleRelease` 通过。

发布：scp 到 `/tmp` 核对摘要后 `sudo install -m 644` 到 `/opt/assist/updates/assist-v2.0.5-release.apk`；旧清单备份到 `/opt/assist/backups/ota-20261216-v205/latest.json`（SHA-256 `1ecd49cb262e2300ed9014c3749f6cf720171e6b100d63b9af4a803d0792d4d4`），新清单先写入 `latest.json.pending` 再同目录 `mv` 原子替换。服务器本机经公网 HTTPS 与 `/etc/nginx/ssl/assist.crt` 校验清单（SHA-256 `356b796e229fed201a13810931d7dcb78fedf51676c9f845e1258a8082b52bb2`）和完整 APK，`/assist/health` 返回 ok。更新目录保留 v1.5.0 至 v2.0.5 七份正式包。未运行 `server/deploy.sh`，中转服务与数据库未改动。

验证范围：本次只有 JVM 单测、lint 与 Release 构建；未连接真机或模拟器，未执行安装及 App 内下载→系统安装更新路径。双真机画面帧率、延迟、打开具体应用后的退出原因仍待复测；新排障文本会给出会话结束原因与上次进程退出原因。详见 [v2.0.5 修复记录](VIDEO_STABILITY_V2_0_5.md)。

## v2.0.4 发布验证

2026-12-16 用原正式签名（证书 SHA-256 `083b376a…9eec`）构建。`aapt2 dump badging` 确认 versionCode 14 / versionName 2.0.4 / minSdk 24 / targetSdk 37；`apksigner verify --print-certs` 签名一致。APK 为 31,400,569 字节，SHA-256 `f70342a861055049af2d74727b5b39c40eaa808d6b69d63dba63e3c8f8433dcd`。JVM 单测 29 项、`lintDebug` 0 error、`assembleRelease` 通过。

发布：scp 到 `/tmp` 核对摘要后 `sudo install -m 644` 到 `/opt/assist/updates/assist-v2.0.4-release.apk`；旧清单备份到 `/opt/assist/backups/ota-20261216-v204/latest.json`，新清单以 `latest.json.pending` 安装后同目录 `mv` 原子替换。服务器本机经公网 HTTPS 和 `/etc/nginx/ssl/assist.crt` 校验清单与完整 APK 摘要，`/assist/health` 正常。更新目录保留 v1.5.0、v2.0.0、v2.0.1、v2.0.2、v2.0.3、v2.0.4 六份正式包。未运行 `server/deploy.sh`，中转服务与数据库未改动。

验证范围：API 37 x86_64 模拟器 `UiComponentsTest` 5 项、`AssistanceFlowTest` 核心 8 项通过（含 `deviceNameIsSyncedThroughStateSync`）；正式 v2.0.4 Release APK 覆盖安装并冷启动成功。代操作无障碍专项在 API 37 模拟器未满足前置条件，未作为通过证据；双真机上的自定义名称同步和点击/滑动/返回/回桌面仍待复测。**本次未完整走 App 内下载→系统安装更新路径**；公网清单与 APK 摘要已核对。

## v2.0.3 发布验证

2026-12-16 用原正式签名（证书 SHA-256 `083b376a…9eec`）构建。`aapt2 dump badging` 确认 versionCode 13 / versionName 2.0.3 / minSdk 24 / targetSdk 37；`apksigner verify --print-certs` 签名一致。APK 为 31,397,953 字节，SHA-256 `ce9a710dadc543fcaf9747f936d0a348e65d180ce387aa8bf5f31696edd565d7`。JVM 单测 27 项、`lintDebug` 0 error、`assembleRelease` 均通过。

发布时先 scp 到 `/tmp` 核对摘要，再 `sudo install -m 644` 到 `/opt/assist/updates/assist-v2.0.3-release.apk`；旧清单备份到 `/opt/assist/backups/ota-20261216-v203/latest.json`，新清单安装为 `latest.json.pending` 后用同目录 `mv` 原子替换。服务器本机经公网 HTTPS 和 `/etc/nginx/ssl/assist.crt` 校验完整清单与新 APK 的 SHA-256，`/assist/health` 正常。更新目录保留 v1.5.0、v2.0.0、v2.0.1、v2.0.2、v2.0.3 五份正式包。未运行 `server/deploy.sh`，中转服务与数据库未改动。

验证范围：API 37 x86_64 模拟器通过 `UiComponentsTest` 5 项、`AssistanceFlowTest` 核心 7 项（含低延迟请求标记）、`RtcVideoTest#relayed`；`RtcVideoTest#direct` 清空应用数据后单独运行通过（合并运行时首次连接时序失败，未改断言）。正式 v2.0.3 Release APK 在清空数据的模拟器上安装并冷启动成功。**本次未在真机或模拟器内完整走 App 内下载→系统安装更新路径**；公网清单与 APK 摘要已核对，双真机流畅度仍待复测。

## v2.0.2 发布验证

2026-12-15 用原正式签名（证书 SHA-256 `083b376a…9eec`）构建，`aapt2 dump badging` 确认 versionCode 12 / versionName 2.0.2 / minSdk 24，`lintVitalRelease` 通过；58 项仪器化测试与 25 项 JVM 单测在最终代码上全绿。APK 为 31391749 字节，SHA-256 `0d168703aa917c82f2f772c0446eb504beb5bf8d8ff425c0ac788fd9fec68193`。

发布顺序与 v2.0.1 相同：scp 到 `/tmp/assist-ota` 核对摘要 → `sudo install -m 644` 安装 APK → 备份旧清单到 `/opt/assist/backups/ota-20261215-v202/latest.json` → 公网完整包摘要校验 → 上传 `latest.json.pending` 并同目录 `sudo mv -f` 原子替换。未运行 `deploy.sh`，中转服务与数据库未改动；`/assist/health` 正常，更新目录现有 v1.5.0 / v2.0.0 / v2.0.1 / v2.0.2 四份正式包。

在 API 34 隔离模拟器上，正式 v2.0.1 启动后自动发现 v2.0.2 并显示完整更新说明，进入设置页点击「下载更新」出现百分比进度。校验通过后点击「安装更新」，在系统界面允许本应用安装未知应用、确认更新，系统报告「App installed.」，`dumpsys package` 确认 versionCode 12 / versionName 2.0.2；重新打开后春节主题界面生效，引导状态与设置保留。

**本次链路注意**：从开发机经本地代理下载 31 MiB 完整包时出现 `SEC_E_DECRYPT_FAILURE` / `BAD_DECRYPT`，模拟器直接下载同样中断；改用 `--noproxy '*'` 直连后完整下载成功且摘要一致，服务器本机经公网地址下载也一致，说明清单与 APK 本身无误，干扰来自开发机代理链路。模拟器的最终安装验证走的是 App 自带的「完整缓存复用 + 重新校验」路径，未走完公网下载全程。直连实测约 117 KiB/s、耗时 267 秒，接近客户端 300 秒下载总超时；慢网络下可能触发「更新失败，请检查网络后重试」，点「重新下载」即可，必要时换网络。真实手机不经过开发机代理，不受该干扰。

## v2.0.1 发布验证

2026-12-14 用原正式签名（证书 SHA-256 `083b376a…9eec`）构建，`aapt dump badging` 确认 versionCode 11 / versionName 2.0.1 / minSdk 24。APK 先经 staging 核对摘要再安装到公开目录，公网完整包与本地构建的 31056278 字节及 SHA-256 一致，最后以同目录 `mv` 原子替换 `latest.json`；上一份清单备份在 `/opt/assist/backups/ota-20261214-v201/latest.json`。在 API 34 隔离模拟器上，正式 v2.0.0 通过公网清单发现 v2.0.1，完成下载与 APK 校验并显示「安装更新」。`/assist/health` 返回正常，更新目录保留 v1.5.0、v2.0.0、v2.0.1 三份正式包。未执行 `server/deploy.sh`，中转服务与数据库未改动。

## v2.0.0 发布验证

2026-12-13 在 API 34 隔离模拟器上，v1.5.0 通过公网更新清单发现新包，完成下载、签名校验和 Android 安装确认。系统安装器报告 `com.lcw.assist` 已升级到版本号 10。覆盖升级后测试身份、配对令牌、设备标识、家人名称和引导状态保留，未自动启动投屏。公网完整包与本地构建的长度和 SHA-256 一致。更新目录保留 v2.0.0 和 v1.5.0。

## 历史验证

API 37 模拟器通过现有服务器从正式 v1.4.2 在线升级到 v1.4.3，系统包管理器确认版本号 8，模拟配对身份、设备名、令牌和引导状态保留。双真机、长时间后台和跨网络性能仍待确认。

2026-12-13 复核通过 Debug 与 Release 构建、Release Lint、25 项 JVM 测试和 17 项隔离中转测试。首次模拟器回归因重装后缺少通知及悬浮窗权限中止。配置测试设备通知权限并在系统界面允许悬浮窗后，10 项更新和 29 项协助测试通过。另行通过系统界面确认全屏投屏，连续旋转 10 次、收帧、标注及结束清理测试通过。该项使用模拟中转，未验证双真机传输性能。

[双机使用指南](使用指南.txt) 包含首次安装后悬浮窗受限的处理方法。

package com.lcw.assist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Composable
internal fun HelpButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = touchSize)) {
        Text("使用帮助", fontSize = 16.sp, color = Ui.PrimaryDark)
    }
}

@Composable
internal fun HelpScreen(onBack: () -> Unit, onReplayGuide: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val topic = helpTopics.firstOrNull { it.id == selected }
    val back = { if (topic == null) onBack() else selected = null }
    BackHandler(onBack = back)

    val indexScroll = rememberScrollState()
    Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        AssistBar("使用帮助", onBack = back)
        val body = Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f)
        if (topic == null) {
            Column(body.verticalScroll(indexScroll).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AssistCard(padding = 14.dp) {
                    SettingRow(Glyph.Phone, "重看新手引导", "从选择身份到结束共享", tint = Ui.Primary, onClick = onReplayGuide)
                }
                AssistCard(padding = 14.dp) {
                    helpTopics.forEachIndexed { index, item ->
                        if (index > 0) HSplit()
                        SettingRow(item.icon, item.title, item.summary, onClick = { selected = item.id })
                    }
                }
            }
        } else key(topic.id) {
            Column(body.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(topic.title, fontSize = 26.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold,
                    color = Ui.TextPrimary, modifier = Modifier.semantics { heading() })
                topic.steps.forEachIndexed { index, (title, detail) ->
                    AssistCard(padding = 16.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${index + 1}. $title", fontSize = 18.sp, lineHeight = 1.28.em, fontWeight = FontWeight.SemiBold,
                                color = Ui.TextPrimary, modifier = Modifier.semantics { heading() })
                            Text(detail, fontSize = 16.sp, lineHeight = 1.48.em, color = Ui.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

private data class HelpTopic(
    val id: String,
    val icon: Glyph,
    val title: String,
    val summary: String,
    val steps: List<Pair<String, String>>,
)

private val helpTopics = listOf(
    HelpTopic("pair", Glyph.AssistLink, "第一次和家人配对", "选择身份、输入配对码", listOf(
        "两台手机选不同身份" to "两台手机都装好应用并联网。需要帮助的人选「请家人帮忙」，另一台选「帮助家人」。选错时，配对前可以按返回重新选择。",
        "把配对码告诉家人" to "在需要帮助的手机上查看 6 位数字。只把它告诉认识的家人。配对码过期后，点「重新获取配对码」。",
        "另一台输入配对码" to "在「家人的配对码」下输入这 6 位数字，输完会自动配对。配对成功后，首页会显示家人的设备名称。",
    )),
    HelpTopic("share", Glyph.Phone, "发起和接收看屏", "发请求、同意、暂停与结束", listOf(
        "需要帮助的手机先做好准备" to "按首页提示开启悬浮窗和通知，再开启接收请求。切换应用后也能从通知返回。关闭接收后，家人暂时无法呼叫您。",
        "帮助方发起请求" to "在首页选好家人，等对方在线后点「开始看屏指路」。如果请求超时，可重新发起。",
        "被协助方确认共享" to "先核对来电姓名和设备尾号。愿意共享时，点「同意并共享屏幕」，再在系统弹窗确认；不认识的人点「暂不接受」。",
        "暂停后继续，或结束本次协助" to "锁屏等情况会暂停共享。解锁后在首页点「继续共享」，重新确认系统授权。轻点屏幕右侧红色「结束」可立即停止共享，挡住按钮时可先上下拖动它。",
    )),
    HelpTopic("tools", Glyph.Phone, "画圈指路和调整画质", "画笔、指针、撤销、全屏与清晰度", listOf(
        "在共享画面上标注" to "帮助方在看屏页的标注模式下，用手指画圈或划线。在「更多工具」中选择画笔、箭头、颜色或指针。竖屏工具在底部，短横屏时在右侧。",
        "保留或清除标记" to "点「撤销」去掉最后一笔，点「清除」或「清除所有标记」去掉全部。想多留一会儿，打开「标记常驻」。",
        "切换全屏和画质" to "点「全屏查看」收起工具，点「显示工具」恢复。画质先用「自动」，看小字可试「高清」，画面卡时可试「均衡」或「流畅」。画质在「画质与工具」或「更多工具」里调整。",
    )),
    HelpTopic("control", Glyph.Shield, "允许或收回代操作", "每次授权、切到操作、收回权限", listOf(
        "需要时开启无障碍服务" to "在被协助方首页的「远程代操作（选开）」进入系统设置，开启「远程协助」服务。仅看屏和画圈时可以保持关闭。",
        "单独同意本次代操作" to "收到请求后点「需要远程代操作？」，再点「共享并允许本次代操作」并确认系统共享。帮助方点「切到操作」后可点按、滑动、返回或回桌面。",
        "随时收回" to "被协助方点「收回操作权限，继续看屏」可让对方只看屏。要停止全部共享，点红色「结束」。下一次代操作仍需要重新同意。",
    )),
    HelpTopic("family", Glyph.Person, "管理多位家人", "添加、切换、改名和解除配对", listOf(
        "添加或切换家人" to "首页点「添加家人」，照首次配对的步骤添加。帮助方点「我的家人」后，可选择这次想帮助的人。被协助方开启接收后，一次接受一位家人的请求。",
        "修改本机名称" to "在「设置 → 本机名称」填入家人容易辨认的名字，再点「保存名称」。家人在线时会看到更新后的名字。",
        "解除配对和更换身份" to "在「我的家人」里找到对应设备，点「解除配对」并确认。解除全部配对后可重新选择身份。重新添加需要新的配对码。",
    )),
    HelpTopic("display", Glyph.Person, "把文字和按钮放大", "标准和大字显示", listOf(
        "打开大字模式" to "在顶部点「大字」，也可从「设置 → 显示模式」切换。字号、图标和按钮会一起放大。",
        "切回标准模式" to "点顶部「标准」或设置里的「标准模式」。两台手机各自保存显示偏好。",
    )),
    HelpTopic("connection", Glyph.Server, "家人离线或画面卡", "接收设置、重连、连接方式与诊断", listOf(
        "请家人检查接收" to "让家人解锁手机、联网并打开应用，检查接收开关、通知和悬浮窗。连接断开时在设置点「重连」。后台容易中断时，可查看「设置 → 电池与后台」。",
        "先调画质，再检查连接方式" to "看屏时可先试「流畅」。设置的「高级设置」里可查看视频通道和连接方式。加密视频是默认通道。允许优先直连后，对方可能看到您的网络地址；切换 JPEG 兼容模式后，中转方也能看到共享画面。",
        "查看诊断" to "在「设置 → 高级设置」点「测试服务器连接」，或在「连接诊断」查看状态、导出运行日志。更换服务器前要解除配对；地址和证书须符合应用要求。",
    )),
    HelpTopic("update", Glyph.Check, "检查和安装更新", "下载、校验、确认安装", listOf(
        "找到更新入口" to "结束正在进行的协助后，打开「设置 → 应用更新」，点「检查更新」。发现新版后点「下载更新」。",
        "确认系统安装" to "下载校验完成后点「安装更新」。手机提示允许此来源安装时，确认当前应用来源可信再按提示操作。安装后重新打开应用，可在「应用更新」查看版本。",
    )),
    HelpTopic("privacy", Glyph.Shield, "共享安全与本机隐私", "拒绝陌生请求、撤回同意、清空数据", listOf(
        "只和认识的家人共享" to "拒绝陌生请求。对方要求退款、转账或索要验证码时，立即结束共享。输入密码或打开支付页面前，也请先结束。",
        "查看协议或撤回同意" to "进入「设置 → 隐私与协议」查看全文。撤回同意会停止协助和后台接收；再次使用前须重新同意。",
        "清空前先核对影响" to "在「设置 → 高级设置」可选择「清空本机数据」。确认后会清除本机配对和设置，需要重新设置并配对。",
    )),
)

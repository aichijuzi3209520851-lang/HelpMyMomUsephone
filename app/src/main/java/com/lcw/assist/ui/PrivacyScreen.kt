package com.lcw.assist.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcw.assist.App

@Composable
fun PrivacyScreen(onAccept: (() -> Unit)? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    var document by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val titles = mapOf("privacy" to "隐私政策", "terms" to "用户服务协议", "license" to "作品许可证")
    val back: () -> Unit = { if (document.isEmpty()) onClose() else document = "" }
    BackHandler { back() }
    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
            AssistBar(titles[document] ?: "隐私与协议",
                onBack = if (document.isNotEmpty() || onAccept == null) back else null)
            val overview = rememberScrollState()
            val scroll = if (document.isEmpty()) overview else rememberScrollState()
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (document.isNotEmpty()) {
                    val lines = remember(document) {
                        context.assets.open("$document.txt").bufferedReader().use { it.readLines() }
                    }
                    lines.filter { it.isNotBlank() }.forEach {
                        if (it.startsWith("#")) SectionTitle(it.trimStart('#', ' '))
                        else Text(it, fontSize = 17.sp, lineHeight = 27.sp, color = Ui.TextPrimary)
                    }
                    ActionButton("返回隐私与协议", back, Modifier.fillMaxWidth())
                } else {
                    SectionTitle("只和信任的家人共享")
                    AssistCard {
                        Text("配对和联络需要设备名称、配对标识和网络地址。同意后会联网检查更新，已开启的后台接收会恢复。", fontSize = 17.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("共享时家人能看到屏幕，兼容模式下中转方也能看到。代操作须另行同意。遇到退款、转账或索要验证码，请立即结束。", fontSize = 17.sp)
                    }
                    Text("仅限非商业使用，禁止诈骗和监控。二创须署名。原作者：爱吃橘子（LiangChengwei）", fontSize = 16.sp)
                    AssistCard {
                        titles.forEach { (id, title) ->
                            SettingRow(Glyph.Shield, title, onClick = { document = id })
                        }
                    }
                    if (onAccept != null) {
                        Text("请阅读隐私政策与用户服务协议。不同意可退出，之后可在设置中撤回。", fontSize = 16.sp)
                        ActionButton("同意并继续", onAccept, Modifier.fillMaxWidth())
                        ActionButton("不同意并退出", onClose, Modifier.fillMaxWidth(), outlined = true)
                    } else {
                        Text("隐私申请与投诉：3209520851@qq.com", fontSize = 16.sp)
                        ActionButton("撤回同意", { confirm = true }, Modifier.fillMaxWidth(), danger = true)
                    }
                }
            }
        }
    }
    if (confirm) AssistDialog("撤回同意？", "将停止协助、后台接收和更新检查并退出。配对记录仍保留。如需删除，请先在我的家人中解除配对。", "撤回并退出", {
        App.app.withdrawConsent()
        (context as Activity).finishAffinity()
    }, { confirm = false }, danger = true)
}

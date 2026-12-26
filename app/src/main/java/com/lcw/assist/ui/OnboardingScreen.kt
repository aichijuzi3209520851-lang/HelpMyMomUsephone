package com.lcw.assist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lcw.assist.R

@Composable
private fun WelcomeLayout(
    headline: String,
    onSettings: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        AssistBar("远程协助", onSettings = onSettings)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 540.dp && maxWidth > maxHeight
            val compact = maxHeight < 620.dp || LocalLargeMode.current
            @Composable
            fun intro() {
                val scale = LocalDensity.current.fontScale
                Spacer(Modifier.height(12.dp))
                Text(headline, fontSize = when {
                    scale > 1.7f -> 22.sp
                    else -> 26.sp
                }, lineHeight = 1.28.em, fontWeight = FontWeight.Bold,
                    style = TextStyle(lineBreak = LineBreak.Heading), color = Ui.TextPrimary, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }.padding(horizontal = 16.dp))
            }
            val body = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp)
            if (wide) {
                Row(Modifier.widthIn(max = 1040.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = if (maxHeight < 240.dp) 0.dp else 6.dp),
                    verticalAlignment = if (maxHeight < 380.dp) Alignment.Top else Alignment.CenterVertically) {
                    Column(Modifier.weight(0.46f), horizontalAlignment = Alignment.CenterHorizontally) { intro() }
                    Column(Modifier.weight(0.54f).padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, content = content)
                }
            } else {
                Column(Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    intro()
                    Spacer(Modifier.height(if (compact) 18.dp else 28.dp))
                    Column(body, horizontalAlignment = Alignment.CenterHorizontally, content = content)
                }
            }
        }
    }
}

@Composable
fun OnboardingScreen(replay: Boolean, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val page = guidePages[step]
    val back: (() -> Unit)? = when {
        step > 0 -> ({ step-- })
        replay -> onDone
        else -> null
    }
    BackHandler(enabled = back != null) { back?.invoke() }

    Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        AssistBar("新手引导", onBack = back)
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().weight(1f).padding(horizontal = 20.dp)) {
            key(step) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("第 ${step + 1} 步，共 ${guidePages.size} 步", color = Ui.PrimaryDark, fontSize = 15.sp)
                        // The text above expresses progress for screen readers; the segments are decorative.
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(guidePages.size) { index ->
                                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape)
                                    .background(if (index <= step) Ui.Primary else Ui.Border))
                            }
                        }
                    }
                    Text(page.title, color = Ui.TextPrimary, fontSize = 26.sp, lineHeight = 1.25.em,
                        fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    if (step == 0) {
                        val artworkWidth = if (LocalDensity.current.fontScale > 1.25f) 200.dp else 248.dp
                        Image(painterResource(R.drawable.guide_phones), null,
                            Modifier.align(Alignment.CenterHorizontally).widthIn(max = artworkWidth).fillMaxWidth().aspectRatio(2f))
                    }
                    AssistCard(padding = 16.dp) {
                        page.steps.forEachIndexed { index, item ->
                            if (index > 0) {
                                Spacer(Modifier.height(10.dp))
                                HSplit()
                                Spacer(Modifier.height(10.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                                GlyphBadge(item.icon, if (item.icon == Glyph.Cross) Ui.Red else Ui.Primary, box = 34.dp, icon = 20.dp)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ui.TextPrimary)
                                    Text(item.detail, fontSize = 16.sp, lineHeight = 1.42.em, color = Ui.TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
            val last = step == guidePages.lastIndex
            val label = when {
                !last -> "下一步"
                replay -> "返回帮助"
                else -> "开始设置"
            }
            if (!last) {
                TextButton(onClick = onDone,
                    modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = touchSize)) {
                    Text(if (replay) "退出引导" else "跳过引导", fontSize = 16.sp)
                }
            }
            ActionButton(label, { if (last) onDone() else step++ }, Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
    }
}

private data class GuideStep(val icon: Glyph, val label: String, val detail: String)
private data class GuidePage(val title: String, val steps: List<GuideStep>)

private val guidePages = listOf(
    GuidePage("两台手机，各选一个身份", listOf(
        GuideStep(Glyph.Phone, "请家人帮忙", "在需要帮助的手机上选这一项。"),
        GuideStep(Glyph.Person, "帮助家人", "在负责指路的手机上选这一项。"),
    )),
    GuidePage("用 6 位配对码连上家人", listOf(
        GuideStep(Glyph.Phone, "需要帮助的手机", "打开配对页，把屏幕上的 6 位数字告诉认识的家人。"),
        GuideStep(Glyph.AssistLink, "帮助家人的手机", "在「家人的配对码」下输入这 6 位数字，输完会自动配对。"),
    )),
    GuidePage("同意后，家人才能看屏", listOf(
        GuideStep(Glyph.Bell, "家人点「开始看屏指路」", "收到请求后，先核对姓名和设备尾号。"),
        GuideStep(Glyph.Shield, "您点「同意并共享屏幕」", "再确认手机弹出的共享提示。家人就能画圈指路。")
    )),
    GuidePage("随时可以结束共享", listOf(
        GuideStep(Glyph.Phone, "代操作需要另行同意", "只有您允许本次代操作，家人才能替您点按。也可以只收回操作权限。"),
        GuideStep(Glyph.Cross, "点红色「结束」", "打开支付页面或输入密码、验证码前，请先结束共享。首页和设置里都能打开「使用帮助」。"),
    )),
)

@Composable
fun RoleScreen(onPick: (String) -> Unit, onSettings: () -> Unit, onHelp: () -> Unit) {
    WelcomeLayout("请问您现在是？", onSettings) {
        RoleChoice("请家人帮忙", "请家人看屏指路", false) { onPick("helpee") }
        Spacer(Modifier.height(16.dp))
        RoleChoice("帮助家人", "给家人画圈指路", true) { onPick("controller") }
        Spacer(Modifier.height(10.dp))
        HelpButton(onHelp)
    }
}

@Composable
private fun RoleChoice(title: String, subtitle: String, help: Boolean, onClick: () -> Unit) {
    val large = LocalLargeMode.current
    val short = LocalWindowInfo.current.containerDpSize.height < 450.dp
    val size = if (large && !short) 64.dp else 54.dp
    val icon = if (large) 38.dp else 32.dp
    val accent = if (help) Ui.RoleHelpAccent else Ui.Primary
    val surface = if (help) Ui.RoleHelpSurface else Ui.RoleAskSurface
    val rim = if (help) Ui.RoleHelpRim else Ui.RoleAskRim
    BoxWithConstraints(Modifier.fillMaxWidth().panel(tint = surface, rim = rim).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = if (short) 12.dp else 18.dp, vertical = if (short) 6.dp else 18.dp)) {
        val stack = with(LocalDensity.current) { 22.sp.toDp() } * 5 + size + 48.dp > maxWidth
        @Composable
        fun badge() {
            Box(Modifier.size(size).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                if (help) ToolIcon(ToolKind.Pen, Color.White, Modifier.size(icon))
                else GlyphIcon(Glyph.Phone, Color.White, Modifier.size(icon))
            }
        }
        @Composable
        fun label(modifier: Modifier) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ui.TextPrimary,
                    lineHeight = 1.2.em)
                Text(subtitle, fontSize = 15.sp, color = Ui.TextSecondary, lineHeight = 1.24.em)
            }
        }
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val titleFits = with(LocalDensity.current) { 22.sp.toDp() } * title.length + size + 12.dp <= this@BoxWithConstraints.maxWidth
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                badge()
                if (titleFits) Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = Ui.TextPrimary, modifier = Modifier.weight(1f))
                else {
                    Spacer(Modifier.weight(1f))
                    GlyphIcon(Glyph.Chevron, accent, Modifier.size(24.dp))
                }
            }
            if (titleFits) Text(subtitle, fontSize = 15.sp, color = Ui.TextSecondary)
            else label(Modifier.fillMaxWidth())
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            badge()
            label(Modifier.weight(1f))
            GlyphIcon(Glyph.Chevron, accent, Modifier.size(if (large) 26.dp else 20.dp))
        }
    }
}

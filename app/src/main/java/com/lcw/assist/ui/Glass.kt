package com.lcw.assist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcw.assist.session.AssistLink

fun Modifier.panel(shape: Shape = Ui.CardShape, tint: Color = Ui.Card, rim: Color = Ui.Border): Modifier =
    clip(shape).background(tint).border(1.dp, rim, shape)

@Composable
fun ModeShortcut() {
    val large = LocalLargeMode.current
    Row(Modifier.clip(Ui.ChipShape).background(Ui.Border).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically) {
        listOf(false, true).forEach { big ->
            val selected = large == big
            Box(Modifier.widthIn(min = touchSize).heightIn(min = touchSize)
                .background(if (selected) Ui.Primary else Color.Transparent)
                .selectable(selected, role = Role.RadioButton) { AssistLink.prefs.setLargeMode(big) }
                .padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                Text(if (big) "大字" else "标准", color = if (selected) Color.White else Ui.TextPrimary,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ModeSelector() {
    val large = LocalLargeMode.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("显示模式")
        BoxWithConstraints(Modifier.fillMaxWidth().clip(Ui.ChipShape).background(Ui.PrimaryBg)
            .selectableGroup().padding(4.dp)) {
            val stack = with(LocalDensity.current) { 18.sp.toDp() } * 10 + 32.dp > maxWidth
            @Composable
            fun option(big: Boolean, modifier: Modifier) {
                val selected = large == big
                Row(modifier.clip(Ui.ChipShape).background(if (selected) Ui.Primary else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { AssistLink.prefs.setLargeMode(big) }
                    .heightIn(min = touchSize).padding(6.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (selected) GlyphIcon(Glyph.Check, Color.White, Modifier.size(if (large) 26.dp else 22.dp))
                    Text(if (big) "大字模式" else "标准模式", color = if (selected) Color.White else Ui.PrimaryDark,
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
            if (stack) Column { option(false, Modifier.fillMaxWidth()); option(true, Modifier.fillMaxWidth()) }
            else Row { option(false, Modifier.weight(1f)); option(true, Modifier.weight(1f)) }
        }
        Text("文字、图标和按钮一起调整。仅本机生效。", color = Ui.TextSecondary, fontSize = 15.sp)
    }
}

/** 顶部操作始终在同一位置，标题在极窄屏和超大系统字号下另起一行。 */
@Composable
fun AssistBar(title: String, onBack: (() -> Unit)? = null, onSettings: (() -> Unit)? = null,
    showMode: Boolean = true) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        val modeWidth = maxOf(touchSize, with(LocalDensity.current) { 15.sp.toDp() * 2 + 10.dp }) * 2
        val side = (if (onBack != null) touchSize else 0.dp) + (if (onSettings != null) touchSize else 0.dp) +
            (if (showMode) modeWidth else 0.dp) + 24.dp
        val wrap = maxWidth - side < with(LocalDensity.current) { 22.sp.toDp() } * title.length
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onBack != null) Box(Modifier.size(touchSize).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "返回" }, contentAlignment = Alignment.Center) {
                    ToolIcon(ToolKind.Back, Ui.TextPrimary, Modifier.size(if (LocalLargeMode.current) 30.dp else 24.dp))
                }
                if (wrap) Spacer(Modifier.weight(1f))
                else Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ui.TextPrimary,
                    modifier = Modifier.weight(1f).padding(start = if (onBack == null) 8.dp else 0.dp))
                if (showMode) ModeShortcut()
                if (onSettings != null) GlyphButton(Glyph.Settings, "设置", onSettings)
            }
            if (wrap) Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ui.TextPrimary,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp))
        }
    }
}

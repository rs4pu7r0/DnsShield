package com.dnsshield

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF0E1621)
val PanelBg = Color(0xFF172433)
val Accent = Color(0xFF2DD4BF)
val Ink = Color(0xFFE8EEF4)
val Muted = Color(0xFF8A9BB0)
val Danger = Color(0xFFFF6B6B)
val LineC = Color(0xFF243447)

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)
        .clip(RoundedCornerShape(20.dp)).background(PanelBg), content = content)
}

@Composable
fun Section(t: String) {
    Text(t, Modifier.padding(start = 28.dp, end = 28.dp, top = 22.dp, bottom = 8.dp),
        color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Note(t: String) {
    Text(t, Modifier.padding(horizontal = 28.dp, vertical = 12.dp), color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
fun Divider() {
    Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(LineC))
}

@Composable
fun Title(t: String) {
    Text(t, Modifier.padding(start = 28.dp, top = 22.dp, bottom = 6.dp), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 20.dp else 2.dp, label = "thumb")
    Box(Modifier.size(42.dp, 24.dp).clip(CircleShape).background(if (on) Accent else Color(0xFF3A4A5E))
        .clickable { onChange(!on) }) {
        Box(Modifier.offset(x = x, y = 2.dp).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun SwitchRow(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 16.sp)
            if (sub != null) Text(sub, color = Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(14.dp))
        Toggle(on, onChange)
    }
}

@Composable
fun Radio(on: Boolean) {
    Canvas(Modifier.size(20.dp)) {
        val c = if (on) Accent else Muted
        drawCircle(c, size.width / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()))
        if (on) drawCircle(Accent, size.width * .25f)
    }
}

@Composable
fun Btn(text: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape)
        .background(if (!enabled) Color(0xFF2B3A4C) else if (danger) Danger else Accent)
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 28.dp, vertical = 13.dp)) {
        Text(text, color = if (enabled) Bg else Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(PanelBg).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 12.sp)
    }
}

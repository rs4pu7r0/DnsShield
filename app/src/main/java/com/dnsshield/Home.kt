package com.dnsshield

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun ticker(ms: Long = 700): Int {
    var t by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(ms); t++ } }
    return t
}

@Composable
fun HomeScreen(toggle: () -> Unit) {
    val c = LocalContext.current
    ticker()
    var mode by remember { mutableStateOf(Store.str(c, "mode", "dns")) }
    val active = Ctl.active()
    val dnsOn = DnsVpnService.running
    val vpnOn = Wg.isUp
    val p = currentProvider(c)
    val cfg = Configs.selected(c)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("DnsShield", Modifier.fillMaxWidth().padding(start = 28.dp, top = 22.dp), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PanelBg).padding(4.dp)) {
            listOf("dns" to "DNS + Ad block", "vpn" to "WireGuard VPN").forEach { (id, label) ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (mode == id) Accent else PanelBg)
                    .clickable(enabled = !active) { mode = id; Store.put(c, "mode", id) }.padding(vertical = 11.dp),
                    Alignment.Center) {
                    Text(label, color = if (mode == id) Bg else Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
        val col = if (active) Accent else Muted
        Box(Modifier.size(190.dp).clip(CircleShape).background(PanelBg).border(5.dp, col, CircleShape)
            .clickable(onClick = toggle), Alignment.Center) {
            Canvas(Modifier.size(70.dp)) {
                val s = size.width
                val st = Stroke(s * .1f, cap = StrokeCap.Round)
                drawArc(col, -50f, 280f, false, Offset(s * .1f, s * .15f), Size(s * .8f, s * .8f), style = st)
                drawLine(col, Offset(s / 2, s * .05f), Offset(s / 2, s * .5f), s * .1f, StrokeCap.Round)
            }
        }
        Spacer(Modifier.height(24.dp))
        val status = when {
            mode == "dns" && dnsOn -> "Protected"
            mode == "vpn" && vpnOn -> "VPN connected"
            Wg.busy -> "Connecting…"
            active -> "Active"
            else -> "Tap to connect"
        }
        Text(status, color = if (active) Accent else Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        val detail = if (mode == "dns")
            "DNS: ${p.name}" + (if (Store.bool(c, "dns.doh") && p.doh != null) " (encrypted)" else "") +
                (if (Store.bool(c, "block.on", true)) " · ads blocked" else "")
        else cfg?.let { "${it.name} · ${it.endpoint}" } ?: "No config yet. Add one in the VPN tab."
        Text(detail, Modifier.padding(horizontal = 28.dp), color = Muted, fontSize = 14.sp)
        Wg.error?.let { if (mode == "vpn") Text(it, Modifier.padding(horizontal = 28.dp, vertical = 8.dp), color = Danger, fontSize = 13.sp) }
        Spacer(Modifier.height(28.dp))
        val total = Stats.total.get(); val blocked = Stats.blocked.get()
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Lookups", "$total", Modifier.weight(1f))
            Stat("Blocked", "$blocked", Modifier.weight(1f))
            Stat("Blocked %", if (total == 0) "0%" else "${blocked * 100 / total}%", Modifier.weight(1f))
        }
        if (mode == "vpn") Note("Counters only count lookups handled by DNS + Ad block mode.")
    }
}

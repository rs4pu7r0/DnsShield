package com.dnsshield

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bar = SystemBarStyle.dark(0)
        enableEdgeToEdge(bar, bar)
        thread { Blocklist.load(applicationContext) }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = PanelBg,
                onSurface = Ink, onBackground = Ink, surfaceVariant = PanelBg, onSurfaceVariant = Muted,
                outline = Muted, error = Danger)) {
                val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
                val toggle = rememberToggle()
                var tab by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> HomeScreen(toggle)
                            1 -> DnsScreen()
                            2 -> BlockScreen()
                            else -> VpnScreen(toggle)
                        }
                    }
                    Row(Modifier.fillMaxWidth().background(PanelBg)) {
                        listOf("Home", "DNS", "Block", "VPN").forEachIndexed { i, t ->
                            Box(Modifier.weight(1f).clickable { tab = i }.padding(vertical = 16.dp), Alignment.Center) {
                                Text(t, color = if (tab == i) Accent else Muted, fontSize = 14.sp,
                                    fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.dnsshield

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** Returns a function that connects or disconnects, asking for VPN permission first when needed. */
@Composable
fun rememberToggle(): () -> Unit {
    val c = LocalContext.current
    var pending by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK && pending) Ctl.startSelected(c)
        pending = false
    }
    return {
        if (Ctl.active()) Ctl.stopAll(c)
        else {
            val i = VpnService.prepare(c)
            if (i != null) { pending = true; launcher.launch(i) } else Ctl.startSelected(c)
        }
    }
}

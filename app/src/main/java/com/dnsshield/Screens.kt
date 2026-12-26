package com.dnsshield

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DnsScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableStateOf(Store.str(c, "dns.provider", "cloudflare")) }
    var doh by remember { mutableStateOf(Store.bool(c, "dns.doh")) }
    var custom by remember { mutableStateOf(Store.str(c, "dns.custom")) }
    var results by remember { mutableStateOf<Map<String, Bench>>(emptyMap()) }
    var running by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf("") }
    fun pick(id: String) { sel = id; Store.put(c, "dns.provider", id) }
    fun test() {
        if (running) return
        running = true; results = emptyMap()
        scope.launch {
            withContext(Dispatchers.IO) {
                for (p in providers) { now = p.name; results = results + (p.id to Dns.bench(p)) }
            }
            running = false; now = ""
        }
    }
    val best = results.entries.filter { it.value.ms != null }.minByOrNull { it.value.ms!! }
    val ordered = if (results.isEmpty()) providers
        else providers.sortedBy { results[it.id]?.ms ?: Int.MAX_VALUE }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Title("Fastest DNS")
        Note("Tests every provider from your own connection right now. The fastest DNS depends on your network and location, so the winner can differ from phone to phone.")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn(if (running) "Testing $now…" else "Test speed", enabled = !running) { test() }
            if (best != null) Btn("Use fastest (${providers.first { it.id == best.key }.name})", enabled = !running) { pick(best.key) }
        }
        Spacer(Modifier.height(14.dp))
        Panel {
            ordered.forEachIndexed { i, p ->
                val b = results[p.id]
                Row(Modifier.fillMaxWidth().clickable { pick(p.id) }.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Radio(sel == p.id); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Ink, fontSize = 16.sp)
                        Text(p.ips.joinToString("  "), color = Muted, fontSize = 12.sp)
                    }
                    when {
                        b == null -> if (running && now == p.name) Text("…", color = Muted)
                        b.ms == null -> Text("no reply", color = Danger, fontSize = 13.sp)
                        else -> Text("${b.ms} ms", color = if (p.id == best?.key) Accent else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (i != ordered.lastIndex) Divider()
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable { pick("custom") }.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Radio(sel == "custom"); Spacer(Modifier.width(16.dp))
                OutlinedTextField(custom, { custom = it.trim(); Store.put(c, "dns.custom", custom) },
                    Modifier.weight(1f), singleLine = true, label = { Text("Custom DNS (IPv4)") },
                    isError = custom.isNotEmpty() && !ipv4.matches(custom))
            }
        }
        Section("Options")
        Panel {
            SwitchRow("Encrypted DNS (DoH)", "Sends lookups over HTTPS so your network cannot read them. Slightly slower on the first lookup.", doh) {
                doh = it; Store.put(c, "dns.doh", it)
            }
        }
        Note("Lookups are also cached for 60 seconds, which makes repeat visits instant. Changes apply immediately, even while connected.")
    }
}

@Composable
fun BlockScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    ticker(1000)
    var on by remember { mutableStateOf(Store.bool(c, "block.on", true)) }
    var status by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf(Store.str(c, "block.url", Blocklist.URL_DEFAULT)) }
    var custom by remember { mutableStateOf(Store.list(c, "block.custom")) }
    var allow by remember { mutableStateOf(Store.list(c, "block.allow")) }
    var addBlock by remember { mutableStateOf("") }
    var addAllow by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (Blocklist.size == 0) withContext(Dispatchers.IO) { Blocklist.load(c) } }
    fun clean(s: String) = s.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Title("Ad blocker")
        Panel {
            SwitchRow("Block ads & trackers", "${Blocklist.size} domains in the list. Works in DNS + Ad block mode.", on) {
                on = it; Store.put(c, "block.on", it)
            }
        }
        Section("Blocklist")
        Panel {
            Column(Modifier.padding(18.dp)) {
                OutlinedTextField(url, { url = it.trim(); Store.put(c, "block.url", url) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Hosts file URL") })
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Btn(if (updating) "Updating…" else "Update blocklist", enabled = !updating) {
                        updating = true; status = ""
                        scope.launch {
                            status = withContext(Dispatchers.IO) { Blocklist.update(c, url) }
                            updating = false
                        }
                    }
                    Text(status, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        Section("Always block")
        Panel {
            custom.forEach { d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                    TextButton({ custom = custom - d; Store.putList(c, "block.custom", custom); scope.launch(Dispatchers.IO) { Blocklist.load(c) } }) { Text("Remove", color = Danger) }
                }
                Divider()
            }
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(addBlock, { addBlock = it }, Modifier.weight(1f), singleLine = true, label = { Text("example.com") })
                TextButton({
                    val d = clean(addBlock)
                    if (d.contains('.') && d !in custom) { custom = custom + d; Store.putList(c, "block.custom", custom); scope.launch(Dispatchers.IO) { Blocklist.load(c) } }
                    addBlock = ""
                }) { Text("Add", color = Accent) }
            }
        }
        Section("Never block (allow list)")
        Panel {
            allow.forEach { d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                    TextButton({ allow = allow - d; Store.putList(c, "block.allow", allow); scope.launch(Dispatchers.IO) { Blocklist.load(c) } }) { Text("Remove", color = Danger) }
                }
                Divider()
            }
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(addAllow, { addAllow = it }, Modifier.weight(1f), singleLine = true, label = { Text("example.com") })
                TextButton({
                    val d = clean(addAllow)
                    if (d.contains('.') && d !in allow) { allow = allow + d; Store.putList(c, "block.allow", allow); scope.launch(Dispatchers.IO) { Blocklist.load(c) } }
                    addAllow = ""
                }) { Text("Add", color = Accent) }
            }
        }
        Section("Recent lookups")
        val log = Stats.snapshot()
        Panel {
            if (log.isEmpty()) Text("Nothing yet. Connect in DNS + Ad block mode.", Modifier.padding(18.dp), color = Muted, fontSize = 14.sp)
            val f = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
            log.take(30).forEach {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(it.name, Modifier.weight(1f), color = if (it.blocked) Danger else Ink, fontSize = 13.sp, maxLines = 1)
                    Text(if (it.blocked) "blocked  " else "", color = Danger, fontSize = 12.sp)
                    Text(f.format(Date(it.time)), color = Muted, fontSize = 12.sp)
                }
            }
        }
        Note("Blocking works by answering ad domains with 0.0.0.0, so the ad never loads. It cannot block ads served from the same domain as the content, such as some YouTube ads.")
    }
}

private fun readConf(c: Context, uri: Uri): Cfg? {
    val text = c.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: return null
    var name = "VPN"
    c.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) { val i = it.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = it.getString(i) }
    }
    return Cfg(name.removeSuffix(".conf"), text)
}

@Composable
fun VpnScreen(toggle: () -> Unit) {
    val c = LocalContext.current
    ticker()
    var configs by remember { mutableStateOf(Configs.list(c)) }
    var sel by remember { mutableStateOf(Configs.selected(c)?.name ?: "") }
    var message by remember { mutableStateOf<String?>(null) }
    var paste by remember { mutableStateOf(false) }
    var pName by remember { mutableStateOf("") }
    var pText by remember { mutableStateOf("") }
    var adblock by remember { mutableStateOf(Store.bool(c, "wg.adblock")) }
    fun refresh() { configs = Configs.list(c); sel = Configs.selected(c)?.name ?: "" }
    fun addCfg(cfg: Cfg) {
        val err = Wg.validate(cfg.text)
        if (err != null) message = "Invalid config: $err" else { Configs.add(c, cfg); refresh(); message = null }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { val cfg = runCatching { readConf(c, uri) }.getOrNull(); if (cfg == null) message = "Could not read that file" else addCfg(cfg) }
    }
    val active = Ctl.active()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Title("WireGuard VPN")
        Note("Add a WireGuard config for each location you want, from any provider or your own server. Switch between them here, then connect.")
        Panel {
            if (configs.isEmpty()) Text("No servers yet.", Modifier.padding(18.dp), color = Muted, fontSize = 15.sp)
            configs.forEachIndexed { i, cfg ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !active) { sel = cfg.name; Store.put(c, "wg.sel", cfg.name) }
                    .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Radio(sel == cfg.name); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cfg.name, color = Ink, fontSize = 16.sp, maxLines = 1)
                        Text(cfg.endpoint, color = Muted, fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton({ Configs.remove(c, cfg.name); refresh() }, enabled = !active) { Text("Delete", color = Danger) }
                }
                if (i != configs.lastIndex) Divider()
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Import .conf") { picker.launch(arrayOf("*/*")) }
            Btn("Paste config") { pName = ""; pText = ""; paste = true }
        }
        message?.let { Text(it, Modifier.padding(horizontal = 28.dp, vertical = 10.dp), color = Danger, fontSize = 13.sp) }
        Section("Options")
        Panel {
            SwitchRow("Block ads inside the VPN", "Uses AdGuard DNS instead of the DNS in your config.", adblock) {
                adblock = it; Store.put(c, "wg.adblock", it)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val connect = Store.str(c, "mode", "dns") == "vpn"
            if (!connect) Btn("Switch to VPN mode") { Store.put(c, "mode", "vpn") }
            else Btn(if (Wg.isUp) "Disconnect" else if (Wg.busy) "Connecting…" else "Connect", enabled = !Wg.busy, danger = Wg.isUp) { toggle() }
            Text(if (Wg.isUp) "Connected" else Wg.error ?: "", color = if (Wg.isUp) Accent else Danger, fontSize = 13.sp)
        }
        Note("DnsShield does not sell or run VPN servers. Locations are the servers in the configs you add, such as a WireGuard plan from a VPN provider or your own VPS. Only one of DNS + Ad block and VPN can run at a time.")
    }
    if (paste) AlertDialog({ paste = false },
        title = { Text("Paste WireGuard config") },
        text = {
            Column {
                OutlinedTextField(pName, { pName = it }, singleLine = true, label = { Text("Name (e.g. Singapore)") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(pText, { pText = it }, Modifier.height(200.dp), label = { Text("[Interface] … [Peer] …") })
            }
        },
        dismissButton = { TextButton({ paste = false }) { Text("Cancel") } },
        confirmButton = { TextButton({
            if (pName.isNotBlank() && pText.isNotBlank()) { addCfg(Cfg(pName.trim(), pText.trim())); paste = false }
        }) { Text("Add") } })
}

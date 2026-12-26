package com.dnsshield

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.concurrent.thread

data class Cfg(val name: String, val text: String) {
    val endpoint: String get() =
        Regex("(?im)^\\s*Endpoint\\s*=\\s*(\\S+)").find(text)?.groupValues?.get(1) ?: "unknown endpoint"
}

object Configs {
    fun list(c: Context): List<Cfg> = try {
        val a = JSONArray(Store.str(c, "wg.configs", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Cfg(o.getString("name"), o.getString("text")) }
    } catch (e: Exception) { emptyList() }

    private fun save(c: Context, l: List<Cfg>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("name", it.name).put("text", it.text)) }
        Store.put(c, "wg.configs", a.toString())
    }

    fun add(c: Context, cfg: Cfg) {
        val l = list(c).filter { it.name != cfg.name } + cfg
        save(c, l); Store.put(c, "wg.sel", cfg.name)
    }

    fun remove(c: Context, name: String) {
        save(c, list(c).filter { it.name != name })
        if (Store.str(c, "wg.sel") == name) Store.put(c, "wg.sel", "")
    }

    fun selected(c: Context): Cfg? {
        val l = list(c)
        return l.firstOrNull { it.name == Store.str(c, "wg.sel") } ?: l.firstOrNull()
    }
}

object Wg : Tunnel {
    @Volatile var state: Tunnel.State = Tunnel.State.DOWN
    @Volatile var error: String? = null
    @Volatile var busy = false
    private var backend: GoBackend? = null

    override fun getName() = "dnsshield"
    override fun onStateChange(newState: Tunnel.State) { state = newState }

    val isUp get() = state == Tunnel.State.UP

    private fun backend(c: Context): GoBackend =
        backend ?: GoBackend(c.applicationContext).also { backend = it }

    fun validate(text: String): String? = try {
        Config.parse(ByteArrayInputStream(text.toByteArray())); null
    } catch (e: Exception) { e.message ?: e.javaClass.simpleName }

    /** Optionally swaps the DNS of the config for AdGuard DNS so ads are blocked inside the tunnel. */
    fun prepare(c: Context, text: String): String {
        if (!Store.bool(c, "wg.adblock")) return text
        val out = ArrayList<String>()
        for (l in text.lines()) {
            if (l.trim().startsWith("DNS", ignoreCase = true) && l.contains("=")) continue
            out.add(l)
            if (l.trim().equals("[Interface]", ignoreCase = true)) out.add("DNS = 94.140.14.14, 94.140.15.15")
        }
        return out.joinToString("\n")
    }

    fun up(c: Context, cfg: Cfg?) {
        if (cfg == null) { error = "Add a WireGuard config first"; return }
        busy = true; error = null
        thread {
            try {
                val parsed = Config.parse(ByteArrayInputStream(prepare(c, cfg.text).toByteArray()))
                backend(c).setState(this, Tunnel.State.UP, parsed)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                state = Tunnel.State.DOWN
            }
            busy = false
        }
    }

    fun down(c: Context) {
        if (state == Tunnel.State.DOWN && backend == null) return
        thread {
            runCatching { backend(c).setState(this, Tunnel.State.DOWN, null) }
            state = Tunnel.State.DOWN
        }
    }
}

object Ctl {
    fun active() = DnsVpnService.running || Wg.isUp || Wg.busy

    fun stopAll(c: Context) {
        DnsVpnService.stop(c)
        Wg.down(c)
    }

    fun startSelected(c: Context) {
        if (Store.str(c, "mode", "dns") == "vpn") {
            DnsVpnService.stop(c)
            Wg.up(c, Configs.selected(c))
        } else {
            Wg.down(c)
            DnsVpnService.start(c)
        }
    }
}

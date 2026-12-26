package com.dnsshield

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

data class Provider(val id: String, val name: String, val ips: List<String>, val doh: String?)

val providers = listOf(
    Provider("cloudflare", "Cloudflare", listOf("1.1.1.1", "1.0.0.1"), "https://cloudflare-dns.com/dns-query"),
    Provider("google", "Google", listOf("8.8.8.8", "8.8.4.4"), "https://dns.google/dns-query"),
    Provider("quad9", "Quad9", listOf("9.9.9.9", "149.112.112.112"), "https://dns.quad9.net/dns-query"),
    Provider("adguard", "AdGuard DNS", listOf("94.140.14.14", "94.140.15.15"), "https://dns.adguard-dns.com/dns-query"),
    Provider("opendns", "OpenDNS", listOf("208.67.222.222", "208.67.220.220"), "https://doh.opendns.com/dns-query"),
    Provider("mullvad", "Mullvad", listOf("194.242.2.2"), "https://dns.mullvad.net/dns-query"),
    Provider("cleanbrowsing", "CleanBrowsing", listOf("185.228.168.9", "185.228.169.9"), "https://doh.cleanbrowsing.org/doh/security-filter/"),
    Provider("controld", "Control D", listOf("76.76.2.0", "76.76.10.0"), "https://freedns.controld.com/p0"),
    Provider("dnssb", "DNS.SB", listOf("185.222.222.222", "45.11.45.11"), "https://doh.dns.sb/dns-query"),
)

val ipv4 = Regex("^((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)$")

fun currentProvider(c: Context): Provider {
    val id = Store.str(c, "dns.provider", "cloudflare")
    if (id == "custom") {
        val ip = Store.str(c, "dns.custom").trim()
        if (ipv4.matches(ip)) return Provider("custom", "Custom ($ip)", listOf(ip), null)
    }
    return providers.firstOrNull { it.id == id } ?: providers[0]
}

class Question(val name: String, val type: Int, val end: Int)
data class Bench(val ms: Int?, val ok: Int, val total: Int)

object Dns {
    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)

    fun buildQuery(name: String, type: Int = 1): ByteArray {
        val o = ByteArrayOutputStream()
        val id = Random.nextInt(0x10000)
        o.write(id shr 8); o.write(id and 255)
        o.write(0x01); o.write(0x00)
        o.write(0); o.write(1)
        repeat(6) { o.write(0) }
        name.split('.').forEach { o.write(it.length); o.write(it.toByteArray()) }
        o.write(0)
        o.write(type shr 8); o.write(type and 255)
        o.write(0); o.write(1)
        return o.toByteArray()
    }

    fun parseQuestion(q: ByteArray): Question? {
        if (q.size < 17 || u16(q, 4) != 1) return null
        var i = 12
        val sb = StringBuilder()
        while (true) {
            if (i >= q.size) return null
            val l = q[i].toInt() and 255
            if (l == 0) { i++; break }
            if ((l and 0xC0) != 0 || i + 1 + l > q.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(q, i + 1, l, Charsets.ISO_8859_1))
            i += 1 + l
        }
        if (i + 4 > q.size) return null
        return Question(sb.toString().lowercase(), u16(q, i), i + 4)
    }

    /** Answers A with 0.0.0.0 and AAAA with ::, anything else with an empty NOERROR. */
    fun blocked(q: ByteArray, qn: Question): ByteArray {
        val o = ByteArrayOutputStream()
        val answers = if (qn.type == 1 || qn.type == 28) 1 else 0
        o.write(q[0].toInt()); o.write(q[1].toInt())
        o.write(0x80 or (q[2].toInt() and 1)); o.write(0x80)
        o.write(0); o.write(1); o.write(0); o.write(answers); o.write(0); o.write(0); o.write(0); o.write(0)
        o.write(q, 12, qn.end - 12)
        if (answers == 1) {
            o.write(0xC0); o.write(0x0C)
            o.write(qn.type shr 8); o.write(qn.type and 255)
            o.write(0); o.write(1)
            o.write(0); o.write(0); o.write(0); o.write(60)
            val len = if (qn.type == 1) 4 else 16
            o.write(0); o.write(len)
            repeat(len) { o.write(0) }
        }
        return o.toByteArray()
    }

    fun withId(resp: ByteArray, q: ByteArray): ByteArray {
        val r = resp.copyOf(); r[0] = q[0]; r[1] = q[1]; return r
    }

    fun udp(ip: String, q: ByteArray, timeout: Int): ByteArray? = try {
        DatagramSocket().use { s ->
            s.soTimeout = timeout
            s.connect(InetSocketAddress(ip, 53))
            s.send(DatagramPacket(q, q.size))
            val buf = ByteArray(4096)
            val r = DatagramPacket(buf, buf.size)
            s.receive(r)
            if (r.length >= 12 && buf[0] == q[0] && buf[1] == q[1]) buf.copyOf(r.length) else null
        }
    } catch (e: Exception) { null }

    fun doh(url: String, q: ByteArray): ByteArray? = try {
        val con = URL(url).openConnection() as HttpURLConnection
        con.requestMethod = "POST"; con.doOutput = true
        con.connectTimeout = 3000; con.readTimeout = 4000
        con.setRequestProperty("Content-Type", "application/dns-message")
        con.setRequestProperty("Accept", "application/dns-message")
        con.outputStream.use { it.write(q) }
        if (con.responseCode == 200) con.inputStream.use { it.readBytes() } else null
    } catch (e: Exception) { null }

    private val benchDomains = listOf("google.com", "wikipedia.org", "amazon.com", "github.com", "cloudflare.com", "youtube.com")

    /** Median latency of repeated lookups of popular names (so it measures real day-to-day speed). */
    fun bench(p: Provider): Bench {
        val times = ArrayList<Int>()
        val total = benchDomains.size * 2
        repeat(2) {
            for (d in benchDomains) {
                val q = buildQuery(d)
                val t = System.nanoTime()
                if (udp(p.ips[0], q, 1500) != null) times.add(((System.nanoTime() - t) / 1_000_000).toInt())
            }
        }
        if (times.size < total / 2) return Bench(null, times.size, total)
        times.sort()
        return Bench(maxOf(1, times[times.size / 2]), times.size, total)
    }
}

class Resolver(private val c: Context) {
    private class Hit(val expires: Long, val resp: ByteArray)
    private val cache = ConcurrentHashMap<String, Hit>()

    fun resolve(q: ByteArray, qn: Question?): ByteArray? {
        val p = currentProvider(c)
        val useDoh = Store.bool(c, "dns.doh") && p.doh != null
        val key = qn?.let { "${p.id}:$useDoh:${it.name}:${it.type}" }
        val now = System.currentTimeMillis()
        if (key != null) {
            val h = cache[key]
            if (h != null) { if (h.expires > now) return Dns.withId(h.resp, q); cache.remove(key) }
        }
        var r: ByteArray? = null
        if (useDoh) r = Dns.doh(p.doh!!, q)
        if (r == null) for (ip in p.ips) { r = Dns.udp(ip, q, 2500); if (r != null) break }
        if (r == null && !useDoh && p.doh != null && Store.bool(c, "dns.fallback", true)) r = Dns.doh(p.doh, q)
        if (r != null && key != null) {
            val rcode = r[3].toInt() and 15
            if (rcode == 0 || rcode == 3) {
                if (cache.size > 3000) cache.clear()
                cache[key] = Hit(now + 60_000, r)
            }
        }
        return r
    }
}

class Entry(val name: String, val blocked: Boolean, val time: Long)

object Stats {
    val total = AtomicInteger()
    val blocked = AtomicInteger()
    private val recent = ArrayDeque<Entry>()
    fun log(name: String, wasBlocked: Boolean) {
        total.incrementAndGet()
        if (wasBlocked) blocked.incrementAndGet()
        synchronized(recent) {
            recent.addFirst(Entry(name, wasBlocked, System.currentTimeMillis()))
            if (recent.size > 60) recent.removeLast()
        }
    }
    fun snapshot(): List<Entry> = synchronized(recent) { recent.toList() }
    fun reset() { total.set(0); blocked.set(0); synchronized(recent) { recent.clear() } }
}

object Blocklist {
    const val URL_DEFAULT = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var allowed: Set<String> = emptySet()
    val size get() = blocked.size

    private fun parse(lines: Sequence<String>, out: MutableSet<String>) {
        for (raw in lines) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val parts = line.split(Regex("\\s+"))
            val d = when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1") -> parts[1]
                parts.size == 1 -> parts[0]
                else -> continue
            }.lowercase()
            if (d.indexOf('.') < 0) continue
            out.add(d)
        }
    }

    fun load(c: Context) {
        val set = HashSet<String>(200_000)
        runCatching { c.assets.open("blocklist.txt").bufferedReader().useLines { parse(it, set) } }
        val f = File(c.filesDir, "hosts.txt")
        if (f.exists()) runCatching { f.bufferedReader().useLines { parse(it, set) } }
        set.addAll(Store.list(c, "block.custom"))
        blocked = set
        allowed = Store.list(c, "block.allow").toHashSet()
    }

    fun update(c: Context, url: String): String = try {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000; con.readTimeout = 20000
        val tmp = File(c.filesDir, "hosts.tmp")
        con.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        if (tmp.length() < 1000) { tmp.delete(); "Downloaded file looks empty" }
        else {
            tmp.renameTo(File(c.filesDir, "hosts.txt"))
            load(c)
            "Updated: $size domains"
        }
    } catch (e: Exception) { "Update failed: ${e.message ?: e.javaClass.simpleName}" }

    fun isBlocked(name: String): Boolean {
        val a = allowed; val b = blocked
        var x = name
        while (true) {
            if (a.contains(x)) return false
            val i = x.indexOf('.'); if (i < 0) break
            x = x.substring(i + 1)
        }
        x = name
        while (true) {
            if (b.contains(x)) return true
            val i = x.indexOf('.'); if (i < 0) break
            x = x.substring(i + 1)
        }
        return false
    }
}

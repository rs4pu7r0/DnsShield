package com.dnsshield

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Local VPN that only captures DNS: the phone is told its DNS server is 10.111.222.2,
 * and only that address is routed here. Every other packet keeps using the normal network.
 */
class DnsVpnService : VpnService() {
    companion object {
        const val STOP = "com.dnsshield.STOP"
        @Volatile var running = false
        fun start(c: Context) { c.startForegroundService(Intent(c, DnsVpnService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, DnsVpnService::class.java)) }
    }

    private var tun: ParcelFileDescriptor? = null
    private val pool = Executors.newFixedThreadPool(12)
    private lateinit var resolver: Resolver

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { shutdown(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("vpn", "Protection status", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, DnsVpnService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "vpn")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("DnsShield is protecting you")
            .setContentText("DNS filtering is on")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)

        if (tun == null) {
            resolver = Resolver(applicationContext)
            if (Blocklist.size == 0) thread { Blocklist.load(applicationContext) }
            val fd = Builder()
                .setSession("DnsShield")
                .addAddress("10.111.222.1", 32)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32)
                .addDisallowedApplication(packageName)
                .setMtu(1400)
                .setBlocking(true)
                .establish() ?: run { stopSelf(); return START_NOT_STICKY }
            tun = fd
            running = true
            thread(name = "dns-loop") { loop(fd) }
        }
        return START_NOT_STICKY
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (running) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                handle(buf.copyOf(n), output)
            }
        } catch (e: IOException) { }
    }

    private fun handle(pkt: ByteArray, out: FileOutputStream) {
        if (pkt.size < 28 || (pkt[0].toInt() ushr 4) != 4) return
        val ihl = (pkt[0].toInt() and 15) * 4
        if ((pkt[9].toInt() and 255) != 17 || pkt.size < ihl + 8) return
        if (u16(pkt, ihl + 2) != 53) return
        val total = minOf(u16(pkt, 2), pkt.size)
        if (total <= ihl + 8) return
        val dns = pkt.copyOfRange(ihl + 8, total)
        pool.execute {
            try {
                val resp = answer(dns) ?: return@execute
                val reply = reply(pkt, ihl, resp)
                synchronized(out) { out.write(reply) }
            } catch (e: Exception) { }
        }
    }

    private fun answer(dns: ByteArray): ByteArray? {
        val q = Dns.parseQuestion(dns)
        if (q != null && Store.bool(this, "block.on", true) && Blocklist.isBlocked(q.name)) {
            Stats.log(q.name, true)
            return Dns.blocked(dns, q)
        }
        val r = resolver.resolve(dns, q)
        if (q != null) Stats.log(q.name, false)
        return r
    }

    private fun reply(req: ByteArray, ihl: Int, dns: ByteArray): ByteArray {
        val len = 28 + dns.size
        val o = ByteArray(len)
        o[0] = 0x45; o[2] = (len shr 8).toByte(); o[3] = len.toByte()
        o[6] = 0x40; o[8] = 64; o[9] = 17
        System.arraycopy(req, 16, o, 12, 4)
        System.arraycopy(req, 12, o, 16, 4)
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((o[i].toInt() and 255) shl 8) or (o[i + 1].toInt() and 255)
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        val ck = sum.inv() and 0xFFFF
        o[10] = (ck shr 8).toByte(); o[11] = ck.toByte()
        o[21] = 53
        System.arraycopy(req, ihl, o, 22, 2)
        val ul = 8 + dns.size
        o[24] = (ul shr 8).toByte(); o[25] = ul.toByte()
        System.arraycopy(dns, 0, o, 28, dns.size)
        return o
    }

    private fun shutdown() {
        running = false
        runCatching { tun?.close() }
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() { shutdown() }

    override fun onDestroy() {
        running = false
        runCatching { tun?.close() }
        tun = null
        pool.shutdownNow()
        super.onDestroy()
    }
}

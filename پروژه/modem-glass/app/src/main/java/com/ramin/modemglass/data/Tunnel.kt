package com.ramin.modemglass.data

import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/**
 * هدف اتصال «تونل و CLI».
 *
 * قاعده: آدرس هرگز ثابت نیست.
 *   ۱. اگر کاربر آدرسی وارد کرده باشد (مثلاً نام MagicDNS یا IP تونلی) همان.
 *   ۲. وگرنه همان دروازهٔ واقعیِ شبکه که [Gateway] پیدا کرده است.
 *
 * [tailnetLikely] هم می‌گوید آیا به نظر می‌رسد همین حالا روی یک تونل
 * (Tailscale/WireGuard/…) هستیم یا نه — فقط برای نمایش وضعیت، نه برای تصمیم.
 */
object Tunnel {

    /** وضعیت واقعی هدف: باز بودن پورت‌ها و تأخیر. */
    data class Probe(
        val host: String,
        val telnet: Boolean,
        val ssh: Boolean,
        val http: Boolean,
        val telnetMs: Long,
        val sshMs: Long,
        val tailnet: Boolean
    )

    fun host(): String {
        val manual = Prefs.tunnelHost
        return if (manual.isNotEmpty()) manual else Gateway.ipOrDefault()
    }

    fun sourceLabel(): String =
        if (Prefs.tunnelHost.isNotEmpty()) "آدرس دستی" else "دروازهٔ خودکار"

    fun isTailnetAddress(ip: String): Boolean {
        val p = ip.split('.')
        if (p.size != 4) return false
        val a = p[0].toIntOrNull() ?: return false
        val b = p[1].toIntOrNull() ?: return false
        return a == 100 && b in 64..127      // 100.64.0.0/10
    }

    /** رابط‌های تونل که همین حالا بالا هستند (نام + آدرس). */
    fun tunnelLinks(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .filter { n ->
                val name = n.name.lowercase()
                name.startsWith("tun") || name.startsWith("tap") || name.startsWith("wg") ||
                    name.contains("tailscale") || name.contains("wireguard")
            }
            .map { n ->
                val ip = n.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .joinToString(" · ") { it.hostAddress ?: "" }
                if (ip.isEmpty()) n.name else "${n.name} · $ip"
            }
    } catch (_: Throwable) {
        emptyList()
    }

    /** آدرس‌های CGNAT روی هر رابطی (نشانهٔ محکم‌تر بودن روی تلنت تیل‌اسکیل). */
    fun tailnetLikely(): Boolean = try {
        NetworkInterface.getNetworkInterfaces().toList().any { n ->
            n.isUp && (n.name.lowercase().contains("tailscale") ||
                n.inetAddresses.toList().filterIsInstance<Inet4Address>()
                    .any { isTailnetAddress(it.hostAddress ?: "") })
        }
    } catch (_: Throwable) {
        false
    }

    fun portOpen(host: String, port: Int, timeoutMs: Int = 900): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), timeoutMs)
            true
        }
    } catch (_: Throwable) {
        false
    }

    /** تأخیر TCP به میلی‌ثانیه، یا ‎-1‎ اگر جواب نداد. */
    fun latency(host: String, port: Int, timeoutMs: Int = 1500): Long = try {
        Socket().use { s ->
            val t0 = System.nanoTime()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            (System.nanoTime() - t0) / 1_000_000L
        }
    } catch (_: Throwable) {
        -1L
    }

    fun probe(host: String = host()): Probe {
        val telnet = Prefs.telnetPort
        val ssh = Prefs.sshPort
        val telnetMs = latency(host, telnet, 1200)
        val sshMs = latency(host, ssh, 1200)
        return Probe(
            host = host,
            telnet = telnetMs >= 0,
            ssh = sshMs >= 0,
            http = portOpen(host, 80, 900),
            telnetMs = telnetMs,
            sshMs = sshMs,
            tailnet = tailnetLikely()
        )
    }
}

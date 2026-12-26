package com.ramin.modemglass.data

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** اسکن شبکه محلی بدون نیاز به روت یا دسترسی مودم */
object NetScan {

    data class Net(val ip: String, val base: String, val gateway: String, val self: String)

    private val PROBE_PORTS = intArrayOf(80, 443, 22, 8080, 53, 8008, 5000, 62078, 445, 9100)

    fun currentNet(context: Context?): Net? {
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (nif in ifaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        val parts = host.split(".")
                        if (parts.size != 4) continue
                        val base = parts[0] + "." + parts[1] + "." + parts[2]
                        var gw = "$base.1"
                        try {
                            val wm = context?.applicationContext
                                ?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                            val dhcp = wm?.dhcpInfo
                            val g = dhcp?.gateway ?: 0
                            if (g != 0) {
                                gw = "${g and 0xFF}.${(g shr 8) and 0xFF}.${(g shr 16) and 0xFF}.${(g shr 24) and 0xFF}"
                            }
                        } catch (_: Throwable) {
                        }
                        return Net(host, base, gw, host)
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return null
    }

    /** جدول ARP دستگاه؛ IP به MAC */
    fun arpTable(): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            val f = File("/proc/net/arp")
            if (f.exists() && f.canRead()) {
                f.readLines().drop(1).forEach { line ->
                    val c = line.trim().split(Regex("\\s+"))
                    if (c.size >= 4) {
                        val ip = c[0]
                        val mac = c[3]
                        if (mac != "00:00:00:00:00:00" && ip.contains(".")) out[ip] = mac.uppercase()
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun reachable(ip: String, timeout: Int): Boolean {
        for (p in PROBE_PORTS) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(ip, p), timeout)
                    return true
                }
            } catch (_: Throwable) {
            }
        }
        return false
    }

    suspend fun sweep(
        net: Net,
        timeout: Int = 260,
        onProgress: (Float) -> Unit = {}
    ): List<Device> = withContext(Dispatchers.IO) {
        val alive = ArrayList<String>()
        val total = 254
        var done = 0
        coroutineScope {
            val chunks = (1..254).map { it }.chunked(16)
            val jobs = chunks.map { chunk ->
                async {
                    chunk.forEach { i ->
                        val ip = "${net.base}.$i"
                        if (ip != net.self && reachable(ip, timeout)) {
                            synchronized(alive) { alive.add(ip) }
                        }
                        synchronized(this@coroutineScope) {
                            done++
                            if (done % 8 == 0) onProgress(done.toFloat() / total.toFloat())
                        }
                    }
                }
            }
            jobs.awaitAll()
        }
        val arp = arpTable()
        onProgress(1f)
        val list = ArrayList<Device>()
        val seen = HashSet<String>()
        for (ip in alive.sortedBy { it.split(".").last().toIntOrNull() ?: 0 }) {
            val mac = arp[ip] ?: ""
            seen.add(ip)
            list.add(
                Device(
                    ip = ip,
                    mac = mac,
                    name = resolveName(ip),
                    vendor = Oui.vendorFor(mac),
                    online = true,
                    source = "scan"
                )
            )
        }
        // دستگاه‌هایی که فقط در ARP هستند
        for ((ip, mac) in arp) {
            if (seen.contains(ip)) continue
            if (!ip.startsWith(net.base + ".")) continue
            if (mac == "FF:FF:FF:FF:FF:FF") continue
            list.add(
                Device(
                    ip = ip,
                    mac = mac,
                    name = resolveName(ip),
                    vendor = Oui.vendorFor(mac),
                    online = true,
                    source = "arp"
                )
            )
        }
        if (list.isEmpty()) {
            // آخرین تلاش: خود مودم
            list.add(Device(net.gateway, arp[net.gateway] ?: "", "Modem", "D-Link", true, "arp"))
        }
        list.sortedBy { it.ip.split(".").last().toIntOrNull() ?: 0 }
    }

    private fun resolveName(ip: String): String = try {
        val a = InetAddress.getByName(ip)
        val h = a.canonicalHostName
        if (h == null || h == ip) "" else h.substringBefore(".").ifEmpty { "" }
    } catch (_: Throwable) {
        ""
    }
}

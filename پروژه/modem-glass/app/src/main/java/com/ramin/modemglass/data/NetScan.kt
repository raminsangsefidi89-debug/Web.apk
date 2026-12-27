package com.ramin.modemglass.data

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Local network discovery without root and without the modem's help. */
object NetScan {

    data class Net(val ip: String, val base: String, val gateway: String, val self: String)

    /** Ports people actually leave open on phones, TVs, printers and routers. */
    private val PROBE_PORTS = intArrayOf(80, 443, 8080, 22, 445, 62078, 9100, 53, 8008, 5000)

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
                            @Suppress("DEPRECATION")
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

    /** IP → MAC from the kernel table; empty on most modern Android builds. */
    fun arpTable(): Map<String, String> {
        val out = HashMap<String, String>()
        for (path in listOf("/proc/net/arp", "/sys/class/net/wlan0/arp_cache")) {
            try {
                val f = File(path)
                if (!f.exists() || !f.canRead()) continue
                f.readLines().drop(1).forEach { line ->
                    val c = line.trim().split(Regex("\\s+"))
                    if (c.size >= 4) {
                        val ip = c[0]
                        val mac = c[3]
                        if (mac.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")) &&
                            mac != "00:00:00:00:00:00" && ip.contains(".")
                        ) {
                            out[ip] = mac.uppercase()
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return out
    }

    /** MAC of the phone itself, so it can be shown and never duplicated. */
    fun selfIp(): String = try {
        NetworkInterface.getNetworkInterfaces()?.toList()?.asSequence()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.toList().asSequence() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull()?.hostAddress ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun selfMac(): String = try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        var mac = ""
        for (nif in ifaces) {
            if (!nif.isUp || nif.isLoopback) continue
            val bytes = nif.hardwareAddress ?: continue
            mac = bytes.joinToString(":") { "%02X".format(it) }
            break
        }
        mac
    } catch (_: Throwable) {
        ""
    }

    /** Single quick liveness check (three common ports, short timeouts). */
    fun alive(ip: String, timeout: Int = 120): Boolean {
        for (p in intArrayOf(80, 443, 53)) {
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

    private fun probe(ip: String, timeout: Int): Boolean {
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

    /**
     * Fast sweep of the /24 around this phone: one coroutine per address, 48 at a
     * time, short timeouts — the whole subnet is done in a couple of seconds and
     * nobody waits on a frozen screen.
     */
    suspend fun sweep(
        net: Net,
        timeout: Int = 110,
        concurrency: Int = 48,
        onProgress: (Float) -> Unit = {}
    ): List<Device> = withContext(Dispatchers.IO) {
        val gate = Semaphore(concurrency)
        val alive = java.util.Collections.synchronizedList(ArrayList<String>())
        var done = 0
        val total = 254
        coroutineScope {
            val jobs = (1..254).map { i ->
                async {
                    gate.withPermit {
                        val ip = "${net.base}.$i"
                        if (ip != net.self && probe(ip, timeout)) alive.add(ip)
                        val d = synchronized(this@coroutineScope) { done++; done }
                        if (d % 10 == 0) onProgress(d.toFloat() / total.toFloat())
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
        for ((ip, mac) in arp) {
            if (!ip.startsWith(net.base + ".") || seen.contains(ip)) continue
            if (mac == "FF:FF:FF:FF:FF:FF") continue
            list.add(
                Device(ip, mac, resolveName(ip), Oui.vendorFor(mac), true, "arp")
            )
        }
        // the modem is always worth showing, even when it hides its ports
        if (list.none { it.ip == net.gateway }) {
            val mac = arp[net.gateway] ?: ""
            list.add(Device(net.gateway, mac, "Modem", Oui.vendorFor(mac).ifEmpty { "Gateway" }, true, "gateway"))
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

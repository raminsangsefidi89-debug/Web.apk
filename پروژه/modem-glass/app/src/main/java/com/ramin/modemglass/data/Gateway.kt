package com.ramin.modemglass.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

/**
 * پیدا کردن «واقعی» دروازه‌ی شبکه (gateway) — نه یک آدرس حدسی.
 *
 * ترتیب کار:
 *   ۱. مسیر پیش‌فرض از ConnectivityManager (دقیق‌ترین منبع در اندروید)
 *   ۲. DNS سرور محلی همان لینک (معمولاً خودِ مودم)
 *   ۳. جدول DHCP وای‌فای (dhcpInfo.gateway)
 *   ۴. جدول مسیرهای هسته ‎/proc/net/route‎
 *   ۵. در آخر: تست چند آدرس رایج خصوصی با اتصال TCP
 *
 * هر مرحله در [steps] گزارش می‌شود تا رابط کاربری همان لحظه آن را با انیمیشن نشان دهد.
 */
object Gateway {

    data class Info(
        val ip: String,
        val url: String,
        val source: String,
        val http: Boolean,
        val https: Boolean,
        val reachable: Boolean
    )

    val steps = MutableStateFlow<List<String>>(emptyList())
    val resolved = MutableStateFlow<Info?>(null)

    @Volatile
    private var cachedInfo: Info? = null

    fun cached(): Info? = cachedInfo

    /** آخرین آدرس شناخته‌شده؛ فقط اگر هیچ‌وقت تشخیص داده نشده باشد از یک حدس استفاده می‌کند. */
    fun urlOrDefault(): String = cachedInfo?.url ?: NetScan.currentNet(null)?.let { "http://${it.gateway}" }
        ?: "http://192.168.1.1"

    fun ipOrDefault(): String = cachedInfo?.ip ?: NetScan.currentNet(null)?.gateway ?: "192.168.1.1"

    /** آدرس‌هایی که مودم‌ها تقریباً همیشه روی آن‌ها هستند. */
    private val FALLBACKS = listOf(
        "192.168.1.1", "192.168.0.1", "192.168.1.254", "192.168.100.1",
        "192.168.2.1", "10.0.0.1", "10.1.1.1", "192.168.8.1", "192.168.31.1"
    )

    suspend fun detect(context: Context, force: Boolean = false): Info = withContext(Dispatchers.IO) {
        if (!force) cachedInfo?.let { return@withContext it }
        val app = context.applicationContext
        val trail = ArrayList<String>()
        fun step(text: String) {
            trail.add(text)
            steps.value = trail.toList()
        }

        step("Reading the default route from Android…")
        var ip = ""
        var source = ""

        // ۱ — مسیر پیش‌فرض
        try {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            if (net != null) {
                val lp = cm.getLinkProperties(net)
                val g = lp?.routes
                    ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                    ?.gateway as? Inet4Address
                if (g != null && !g.isAnyLocalAddress) {
                    ip = g.hostAddress ?: ""
                    source = "default route"
                }
                if (ip.isEmpty() && lp != null) {
                    val dns = lp.dnsServers.firstOrNull {
                        it is Inet4Address && it.isSiteLocalAddress
                    } as? Inet4Address
                    if (dns != null) {
                        ip = dns.hostAddress ?: ""
                        source = "DHCP DNS server"
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // ۲ — DHCP وای‌فای
        if (ip.isEmpty()) {
            step("Asking Wi-Fi for its DHCP gateway…")
            try {
                val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val g = wm?.dhcpInfo?.gateway ?: 0
                if (g != 0) {
                    ip = "${g and 0xFF}.${(g shr 8) and 0xFF}.${(g shr 16) and 0xFF}.${(g shr 24) and 0xFF}"
                    source = "Wi-Fi DHCP"
                }
            } catch (_: Throwable) {
            }
        }

        // ۳ — جدول مسیرهای هسته
        if (ip.isEmpty()) {
            step("Reading the kernel routing table…")
            ip = kernelGateway()
            if (ip.isNotEmpty()) source = "kernel route table"
        }

        // ۴ — تست واقعی: اگر جواب نداد، آدرس‌های رایج را امتحان کن
        step("Testing $ip on ports 80 / 443 / 8080…")
        var http = false
        var https = false
        if (ip.isNotEmpty()) {
            https = portOpen(ip, 443)
            http = portOpen(ip, 80) || portOpen(ip, 8080)
        }
        if (ip.isEmpty() || (!http && !https)) {
            step("Probing the usual modem addresses…")
            for (candidate in candidates(ip)) {
                if (candidate.isEmpty()) continue
                val h = portOpen(candidate, 80)
                val s = portOpen(candidate, 443)
                if (h || s) {
                    ip = candidate
                    http = h
                    https = s
                    source = if (source.isEmpty()) "port probe" else "$source → probed"
                    break
                }
            }
        }

        val anyPort = http || https
        val scheme = if (!http && https) "https" else "http"
        if (ip.isEmpty()) ip = NetScan.currentNet(null)?.gateway ?: FALLBACKS.first()
        val info = Info(
            ip = ip,
            url = "$scheme://$ip",
            source = source.ifEmpty { "unknown" },
            http = http,
            https = https,
            reachable = anyPort
        )
        cachedInfo = info
        resolved.value = info
        step(if (anyPort) "Gateway found: $ip ($source)" else "Gateway $ip does not answer — tap to retry")
        info
    }

    private fun candidates(found: String): List<String> {
        val base = NetScan.currentNet(null)?.base
        val out = LinkedHashSet<String>()
        if (found.isNotEmpty()) out.add(found)
        if (base != null) {
            out.add("$base.1")
            out.add("$base.254")
        }
        out.addAll(FALLBACKS)
        return out.toList()
    }

    private fun portOpen(ip: String, port: Int, timeoutMs: Int = 800): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    } catch (_: Throwable) {
        false
    }

    /** آخرین خط پیش‌فرض جدول مسیر لینوکس (Gateway به صورت little-endian هگز است). */
    private fun kernelGateway(): String = try {
        val f = File("/proc/net/route")
        if (!f.canRead()) {
            ""
        } else {
            var out = ""
            f.forEachLine { line ->
                val p = line.trim().split(Regex("\\s+"))
                if (p.size > 3 && p[1] == "00000000" && p[2].length == 8) {
                    val hex = p[2]
                    val b = (0..3).map { i -> hex.substring(i * 2, i * 2 + 2).toInt(16) }
                    if (b.any { it != 0 }) out = "${b[3]}.${b[2]}.${b[1]}.${b[0]}"
                }
            }
            out
        }
    } catch (_: Throwable) {
        ""
    }
}

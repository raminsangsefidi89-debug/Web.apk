package com.ramin.modemglass.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

/** ورودی یک ابزار. */
data class ToolField(val hint: String, val value: String = "", val numeric: Boolean = false)

/** خروجی یک ابزار: ردیف‌های کلید/مقدار + یک یادداشت. */
data class ToolResult(
    val rows: List<Pair<String, String>> = emptyList(),
    val note: String = "",
    val ok: Boolean = true,
    val copy: String = ""
)

data class ToolCtx(val context: Context, val values: List<String>) {
    fun v(i: Int): String = values.getOrNull(i)?.trim().orEmpty()
}

/**
 * جعبه‌ابزار: هر ابزار واقعی است و روی همین گوشی/شبکه اجرا می‌شود — هیچ نتیجه‌ای
 * از پیش نوشته نشده. ورودی‌ها وقتی لازم باشند از کاربر گرفته می‌شوند.
 */
object Toolkit {

    val all: List<Tool> by lazy { build() }

    fun groups(): List<String> = all.map { it.group }.distinct()

    fun count(): Int = all.size

    // ---------------------------------------------------------------- helpers

    private fun ms(v: Long): String = if (v < 0) "بی‌پاسخ" else "$v ms"

    private fun yes(b: Boolean): String = if (b) "باز / فعال" else "بسته / غیرفعال"

    private fun pct(part: Long, whole: Long): String =
        if (whole <= 0) "0%" else String.format(Locale.US, "%.0f%%", part * 100.0 / whole)

    private fun human(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun tcp(host: String, port: Int, timeout: Int = 700): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), timeout)
            true
        }
    } catch (_: Throwable) {
        false
    }

    private fun ipNum(ip: String): Long {
        val parts = ip.split(".")
        if (parts.size != 4) return 0
        var n = 0L
        for (p in parts) n = n * 256 + (p.toIntOrNull() ?: 0)
        return n
    }

    private fun intToIp(n: Long): String {
        val a = (n shr 24) and 0xFF
        val b = (n shr 16) and 0xFF
        val c = (n shr 8) and 0xFF
        val d = n and 0xFF
        return "$a.$b.$c.$d"
    }

    private fun cidr(cidrText: String): Pair<String, Int>? {
        val ip = cidrText.substringBefore('/').trim()
        val bits = cidrText.substringAfter('/', "24").trim().toIntOrNull() ?: return null
        if (ip.split(".").size != 4 || bits !in 0..32) return null
        return ip to bits
    }

    private fun dnsMs(server: String, name: String, timeoutMs: Int = 1500): Long {
        val started = System.nanoTime()
        return try {
            val id = (Math.random() * 65000).toInt()
            val out = java.io.ByteArrayOutputStream()
            out.write((id shr 8) and 0xFF)
            out.write(id and 0xFF)
            out.write(0x01); out.write(0x00)                       // RD
            out.write(0x00); out.write(0x01)                       // QDCOUNT
            for (i in 0 until 6) out.write(0x00)
            for (part in name.split(".")) {
                if (part.isEmpty()) continue
                out.write(part.length)
                out.write(part.toByteArray(Charsets.US_ASCII))
            }
            out.write(0x00)
            out.write(0x00); out.write(0x01)                       // A
            out.write(0x00); out.write(0x01)                       // IN
            val data = out.toByteArray()
            DatagramSocket().use { sock ->
                sock.soTimeout = timeoutMs
                sock.send(DatagramPacket(data, data.size, InetAddress.getByName(server), 53))
                sock.receive(DatagramPacket(ByteArray(1024), 1024))
            }
            (System.nanoTime() - started) / 1_000_000
        } catch (_: Throwable) {
            -1
        }
    }

    private fun ssdp(timeoutMs: Int = 1200): Int {
        val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: upnp:rootdevice\r\n\r\n"
        return try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 200
                val bytes = msg.toByteArray()
                sock.send(
                    DatagramPacket(
                        bytes, bytes.size, InetAddress.getByName("239.255.255.250"), 1900
                    )
                )
                val until = System.currentTimeMillis() + timeoutMs
                val seen = HashSet<String>()
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < until) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        sock.receive(p)
                        val text = String(p.data, 0, p.length)
                        val loc = Regex("(?i)^(SERVER|ST|USN|LOCATION):.*$", RegexOption.MULTILINE)
                            .findAll(text).map { it.value }.joinToString("|")
                        seen.add(loc.ifEmpty { text.take(40) })
                    } catch (_: Throwable) {
                        // timeout slice: keep polling until the window closes
                    }
                }
                seen.size
            }
        } catch (_: Throwable) {
            0
        }
    }

    private fun ntpOffsetMs(server: String = "pool.ntp.org"): Long = try {
        DatagramSocket().use { sock ->
            sock.soTimeout = 1800
            val req = ByteArray(48)
            req[0] = 0x1B.toByte()
            val addr = InetAddress.getByName(server)
            val sentAt = System.currentTimeMillis()
            sock.send(DatagramPacket(req, req.size, addr, 123))
            val buf = ByteArray(48)
            sock.receive(DatagramPacket(buf, buf.size))
            var seconds = 0L
            for (i in 40..43) seconds = (seconds shl 8) or (buf[i].toLong() and 0xFF)
            var fraction = 0L
            for (i in 44..47) fraction = (fraction shl 8) or (buf[i].toLong() and 0xFF)
            val ntpMs = (seconds - 2208988800L) * 1000 + (fraction * 1000 / 4294967296L)
            val rtt = System.currentTimeMillis() - sentAt
            ntpMs + rtt / 2 - System.currentTimeMillis()
        }
    } catch (_: Throwable) {
        Long.MIN_VALUE
    }

    // ------------------------------------------------------------------ tools

    private fun build(): List<Tool> = listOf(

        // ------------------------------------------------------------- شبکه
        Tool("gateway", "شبکه", "تشخیص دروازهٔ شبکه",
            "مسیر پیش‌فرض، DHCP، جدول مسیرها و تست پورت — بدون آدرس حدسی") {
            val info = Gateway.detect(it.context, force = true)
            ToolResult(
                rows = listOf(
                    "آدرس" to info.ip,
                    "آدرس پنل" to info.url,
                    "منبع تشخیص" to info.source,
                    "پورت ۸۰" to yes(info.http),
                    "پورت ۴۴۳" to yes(info.https),
                    "پاسخ می‌دهد" to if (info.reachable) "بله" else "نه"
                ),
                note = "همین آدرس در تب «پنل» بارگذاری می‌شود.",
                copy = info.url
            )
        },
        Tool("gateway-ports", "شبکه", "پورت‌های باز دروازه",
            "۸۰، ۴۴۳، ۲۲، ۲۳، ۲۱، ۷۵۴۷ (TR-069)، ۱۹۰۰ و ۸۰۸۰") {
            val ip = Gateway.detect(it.context).ip
            val ports = listOf(80, 443, 8080, 22, 23, 21, 7547, 1900, 53, 8443)
            val rows = ArrayList<Pair<String, String>>()
            for (p in ports) rows.add("$p" to yes(tcp(ip, p, 500)))
            ToolResult(rows, note = "میزبان: $ip")
        },
        Tool("router-audit", "شبکه", "بازرسی امنیتی مودم",
            "تل‌نت، TR-069، UPnP، صفحهٔ ادمین و رمز پیش‌فرض") {
            val ip = Gateway.detect(it.context).ip
            val telnet = tcp(ip, 23, 600)
            val tr069 = tcp(ip, 7547, 600)
            val upnp = ssdp()
            val admin = tcp(ip, 80, 600) || tcp(ip, 443, 600)
            val defaultCreds = try {
                RouterApi.configure(Prefs.routerUrl)
                RouterApi.login() && Prefs.username == "admin" && Prefs.password == "admin"
            } catch (_: Throwable) {
                false
            }
            val rows = listOf(
                "تل‌نت (۲۳)" to if (telnet) "باز — خطرناک" else "بسته",
                "TR-069 (۷۵۴۷)" to if (tr069) "باز — مدیریت اپراتور" else "بسته",
                "UPnP (SSDP)" to if (upnp > 0) "$upnp سرویس پاسخ داد" else "پاسخی نداد",
                "صفحهٔ مدیریت" to if (admin) "در دسترس" else "در دسترس نیست",
                "رمز پیش‌فرض admin/admin" to if (defaultCreds) "بله — عوضش کن" else "نه / نامشخص"
            )
            ToolResult(rows, ok = !(telnet || defaultCreds || tr069),
                note = if (telnet || defaultCreds) "حداقل یک مورد نیاز به تغییر دارد." else "موردی بحرانی پیدا نشد.")
        },
        Tool("ping-gw", "شبکه", "پینگ دروازه",
            "چهار بستهٔ ICMP/پینگ به مودم") {
            val ip = Gateway.detect(it.context).ip
            val r = NetTools.ping(ip, 4)
            ToolResult(
                rows = listOf(
                    "میزبان" to ip,
                    "پاسخ" to "${r.received} از ${r.sent}",
                    "میانگین" to String.format(Locale.US, "%.1f ms", r.avgMs)
                ),
                ok = r.received > 0
            )
        },
        Tool("ping-net", "شبکه", "پینگ اینترنت",
            "۸.۸.۸.۸ با نرخ گم‌شدن بسته") {
            val r = NetTools.ping("8.8.8.8", 4)
            val loss = if (r.sent == 0) 100 else (r.sent - r.received) * 100 / r.sent
            ToolResult(
                rows = listOf(
                    "پاسخ" to "${r.received} از ${r.sent}",
                    "گم‌شدن بسته" to "$loss%",
                    "میانگین" to String.format(Locale.US, "%.1f ms", r.avgMs)
                ),
                ok = r.received > 0
            )
        },
        Tool("dns-lookup", "شبکه", "جست‌وجوی DNS", "دامنه را به آدرس تبدیل می‌کند",
            listOf(ToolField("دامنه", "dlink.com"))) {
            val host = it.v(0)
            val out = try {
                NetTools.dnsLookup(host)
            } catch (_: Throwable) {
                emptyList()
            }
            if (out.isEmpty()) ToolResult(note = "پاسخی نیامد", ok = false)
            else ToolResult(out.mapIndexed { i, a -> "آدرس ${i + 1}" to a }, copy = out.first())
        },
        Tool("dns-bench", "شبکه", "مقایسهٔ سرورهای DNS",
            "زمان پاسخ دروازه، Cloudflare، Google و Quad9") {
            val gw = Gateway.detect(it.context).ip
            val rows = listOf(
                "دروازه ($gw)" to ms(dnsMs(gw, "dlink.com")),
                "1.1.1.1" to ms(dnsMs("1.1.1.1", "dlink.com")),
                "8.8.8.8" to ms(dnsMs("8.8.8.8", "dlink.com")),
                "9.9.9.9" to ms(dnsMs("9.9.9.9", "dlink.com"))
            )
            ToolResult(rows, note = "کمترین زمان = بهترین سرور برای این شبکه.")
        },
        Tool("rdns", "شبکه", "DNS معکوس", "آدرس → نام میزبان",
            listOf(ToolField("آدرس IP", "8.8.8.8"))) {
            val ip = it.v(0)
            val name = try {
                InetAddress.getByName(ip).canonicalHostName
            } catch (_: Throwable) {
                ""
            }
            ToolResult(
                listOf("آدرس" to ip, "نام" to (name.ifEmpty { "بدون نام" })),
                ok = name.isNotEmpty() && name != ip,
                copy = name
            )
        },
        Tool("port-scan", "شبکه", "اسکن پورت یک میزبان", "پورت‌های رایج یک آدرس را تست می‌کند",
            listOf(ToolField("میزبان (IP یا نام)", ""))) {
            val host = it.v(0)
            if (host.isEmpty()) ToolResult(note = "آدرس لازم است", ok = false)
            else {
                val r = NetTools.portScan(host)
                ToolResult(
                    rows = listOf(
                        "میزبان" to host,
                        "تست‌شده" to "${r.tried} پورت",
                        "باز" to if (r.open.isEmpty()) "هیچ" else r.open.joinToString(", ")
                    ),
                    copy = r.open.joinToString(",")
                )
            }
        },
        Tool("http-headers", "شبکه", "سرآیندهای HTTP", "بنر سرور و وضعیت صفحهٔ ادمین",
            listOf(ToolField("میزبان یا URL", ""))) {
            val raw = it.v(0).ifEmpty { Gateway.detect(it.context).ip }
            val url = if (raw.startsWith("http")) raw else "http://$raw"
            try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                client.newCall(okhttp3.Request.Builder().url(url).get().build()).execute().use { resp ->
                    val rows = listOf(
                        "کد وضعیت" to "${resp.code}",
                        "سرور" to (resp.header("Server") ?: "—"),
                        "نوع محتوا" to (resp.header("Content-Type") ?: "—"),
                        "قدرت‌یابی" to (resp.header("X-Powered-By") ?: "—"),
                        "کوکی" to if (resp.header("Set-Cookie") != null) "تنظیم می‌شود" else "—"
                    )
                    ToolResult(rows, ok = resp.isSuccessful)
                }
            } catch (t: Throwable) {
                ToolResult(note = "اتصال برقرار نشد: ${t.message}", ok = false)
            }
        },
        Tool("tls", "شبکه", "بررسی HTTPS", "آیا پنل روی HTTPS هم جواب می‌دهد؟",
            listOf(ToolField("میزبان", ""))) {
            val host = it.v(0).ifEmpty { Gateway.detect(it.context).ip }
            ToolResult(
                listOf(
                    "میزبان" to host,
                    "۴۴۳" to yes(tcp(host, 443, 900)),
                    "۸۴۴۳" to yes(tcp(host, 8443, 900))
                )
            )
        },
        Tool("public-ip", "شبکه", "آدرس عمومی", "آی‌پی که اینترنت می‌بیند") {
            val ip = NetInfo.collect(it.context, withPublicIp = true).publicIp
            ToolResult(
                listOf("آدرس عمومی" to (ip?.takeIf { v -> v.isKnown() } ?: "در دسترس نیست")),
                ok = ip?.isKnown() == true,
                copy = ip.orEmpty()
            )
        },
        Tool("ipv6", "شبکه", "آدرس‌های IPv6", "همهٔ آدرس‌های IPv6 این گوشی") {
            val out = ArrayList<Pair<String, String>>()
            try {
                for (nif in java.net.NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (a in nif.inetAddresses) {
                        if (a is java.net.Inet6Address) {
                            out.add((a.hostAddress ?: "") to nif.name)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            if (out.isEmpty()) ToolResult(note = "IPv6 فعال نیست", ok = false)
            else ToolResult(out.take(6), copy = out.first().first)
        },
        Tool("wol", "شبکه", "بیدار کردن با شبکه (WoL)", "بستهٔ جادویی UDP به MAC",
            listOf(ToolField("MAC", "", numeric = false))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "MAC معتبر نیست (۱۷ کاراکتر: XX:XX:XX:XX:XX:XX)", ok = false)
            else {
                val bytes = ByteArray(6) { 0xFF.toByte() } + ByteArray(16) {
                    val i = it % 6
                    mac.split(":")[i].toInt(16).toByte()
                }
                val ok = try {
                    DatagramSocket().use { s ->
                        s.broadcast = true
                        s.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName("255.255.255.255"), 9))
                    }
                    true
                } catch (_: Throwable) {
                    false
                }
                ToolResult(listOf("MAC" to mac, "ارسال شد" to if (ok) "بله" else "نه"), ok = ok)
            }
        },
        Tool("arp", "شبکه", "جدول ARP", "MACهایی که هسته دیده است") {
            val table = NetScan.arpTable()
            if (table.isEmpty()) ToolResult(note = "هستهٔ اندروید جدول ARP را نمی‌دهد؛ از اسکن شبکه استفاده کن", ok = false)
            else ToolResult(table.map { (ip, mac) -> ip to mac }.sortedBy { ipNum(it.first) }.take(20))
        },
        Tool("dhcp-list", "شبکه", "کلاینت‌های DHCP مودم", "همان جدولی که خود مودم نشان می‌دهد") {
            val list = try {
                RouterApi.configure(Prefs.routerUrl)
                RouterApi.login()
                RouterApi.devices()
            } catch (_: Throwable) {
                emptyList()
            }
            if (list.isEmpty()) ToolResult(note = "جدول خوانده نشد — رمز پنل را بررسی کن", ok = false)
            else ToolResult(list.map { it.ip to (it.name.ifEmpty { it.mac }) }.take(20))
        },
        Tool("traffic", "شبکه", "مصرف داده", "کل دریافت/ارسال از زمان روشن شدن") {
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            ToolResult(
                listOf("دریافت" to human(if (rx < 0) 0 else rx), "ارسال" to human(if (tx < 0) 0 else tx)),
                note = if (rx < 0) "این دستگاه آمار ترافیک نمی‌دهد" else "از آخرین بوت"
            )
        },
        Tool("ntp", "شبکه", "اختلاف ساعت با اینترنت", "SNTP روی پورت ۱۲۳") {
            val off = ntpOffsetMs()
            if (off == Long.MIN_VALUE) ToolResult(note = "سرور زمان پاسخ نداد", ok = false)
            else ToolResult(
                listOf("اختلاف" to "$off ms", "وضعیت" to if (kotlin.math.abs(off) < 2000) "همگام" else "ساعت را تنظیم کن"),
                ok = kotlin.math.abs(off) < 60000
            )
        },
        Tool("captive", "شبکه", "اینترنت واقعی است؟", "درخواست ۲۰۴ گوگل") {
            val ok = try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                client.newCall(
                    okhttp3.Request.Builder().url("http://connectivitycheck.gstatic.com/generate_204").build()
                ).execute().use { it.code == 204 }
            } catch (_: Throwable) {
                false
            }
            ToolResult(
                listOf("نتیجه" to if (ok) "اینترنت وصل است" else "بدون اینترنت یا نیازمند ورود به پورتال"),
                ok = ok
            )
        },
        Tool("net-speed", "شبکه", "تست سرعت", "دانلود و آپلود واقعی با زمان‌سنجی") {
            val down = SpeedTest.download()
            val up = SpeedTest.upload()
            val ping = NetTools.ping("8.8.8.8", 2)
            ToolResult(
                listOf(
                    "دانلود" to String.format(Locale.US, "%.1f Mbps", down.first),
                    "آپلود" to String.format(Locale.US, "%.1f Mbps", up.first),
                    "پینگ" to String.format(Locale.US, "%.0f ms", ping.avgMs)
                ),
                note = down.second.ifEmpty { up.second },
                ok = down.first > 0
            )
        },

        // --------------------------------------------------------------- MAC
        Tool("mac-check", "MAC", "اعتبارسنجی MAC", "فقط ۱۷ کاراکتر استاندارد را قبول می‌کند",
            listOf(ToolField("MAC", ""))) {
            val raw = it.v(0)
            val mac = MacOcr.normalize(raw)
            if (mac == null) {
                ToolResult(
                    listOf("ورودی" to raw, "طول" to "${raw.length} کاراکتر", "نتیجه" to "معتبر نیست"),
                    note = "شکل درست: ‎XX:XX:XX:XX:XX:XX‎ — ۱۲ هگز و ۵ دونقطه.",
                    ok = false
                )
            } else {
                ToolResult(
                    listOf(
                        "استاندارد" to mac,
                        "طول" to "${MacOcr.LENGTH} کاراکتر",
                        "سازنده" to Oui.vendorFor(mac).ifEmpty { "نامشخص" }
                    ),
                    ok = true,
                    copy = mac
                )
            }
        },
        Tool("mac-formats", "MAC", "قالب‌های MAC", "کولون، خط تیره، سیسکو و ساده",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "MAC معتبر نیست", ok = false)
            else ToolResult(MacOcr.variants(mac), copy = mac)
        },
        Tool("mac-eui64", "MAC", "IPv6 از MAC", "آدرس link-local با EUI-64",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "MAC معتبر نیست", ok = false)
            else {
                val v6 = MacOcr.eui64(mac)
                ToolResult(listOf("MAC" to mac, "IPv6" to v6), copy = v6)
            }
        },
        Tool("mac-type", "MAC", "نوع MAC", "چندپخشی/یکپخشی و محلی/جهانی",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "MAC معتبر نیست", ok = false)
            else {
                val first = mac.substringBefore(':').toInt(16)
                ToolResult(
                    listOf(
                        "MAC" to mac,
                        "پخش" to if (first and 0x01 != 0) "چندپخشی" else "یک‌پخشی (تک دستگاه)",
                        "مدیریت" to if (first and 0x02 != 0) "محلی/نرم‌افزاری" else "جهانی (کارخانه)",
                        "سازنده" to Oui.vendorFor(mac).ifEmpty { "نامشخص" }
                    )
                )
            }
        },
        Tool("mac-vendor", "MAC", "سازنده از MAC", "جست‌وجو در جدول OUI آفلاین",
            listOf(ToolField("MAC یا پیشوند", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            val vendor = if (mac != null) Oui.vendorFor(mac) else {
                Oui.vendorFor(it.v(0).replace("-", ":").uppercase())
            }
            ToolResult(listOf("ورودی" to it.v(0), "سازنده" to vendor.ifEmpty { "در جدول آفلاین نیست" }), ok = vendor.isNotEmpty())
        },
        Tool("mac-random", "MAC", "ساخت MAC تصادفی", "یک آدرس معتبر (اختیاری محلی)") {
            val rnd = java.util.Random()
            val bytes = ByteArray(6) { rnd.nextInt(256).toByte() }
            bytes[0] = ((bytes[0].toInt() and 0xFC) or 0x02).toByte()   // unicast + locally administered
            val mac = bytes.joinToString(":") { "%02X".format(it) }
            ToolResult(listOf("MAC" to mac, "نوع" to "یک‌پخشی محلی"), copy = mac)
        },
        Tool("mac-from-text", "MAC", "استخراج MAC از متن", "هر متنی را بچسبان؛ فقط MAC معتبر می‌ماند",
            listOf(ToolField("متن", ""))) {
            val hits = MacOcr.scan(it.v(0))
            if (hits.isEmpty()) ToolResult(note = "MAC معتبری در متن نبود", ok = false)
            else ToolResult(hits.map { h -> h.mac to h.vendor.ifEmpty { "نامشخص" } }, copy = hits.first().mac)
        },

        // --------------------------------------------------------------- آی‌پی
        Tool("subnet", "آی‌پی", "ماشین‌حساب زیرشبکه", "شبکه، برادکست و بازهٔ میزبان‌ها",
            listOf(ToolField("مثلاً 192.168.1.10/24", ""))) {
            val parsed = cidr(it.v(0))
            if (parsed == null) {
                ToolResult(note = "قالب درست نیست: IP/عدد بین ۰ تا ۳۲", ok = false)
            } else {
            val ip = parsed.first
            val bits = parsed.second
            val mask = if (bits == 0) 0L else (0xFFFFFFFFL shl (32 - bits)) and 0xFFFFFFFFL
            val net = ipNum(ip) and mask
            val bcast = net or (mask.inv() and 0xFFFFFFFFL)
            val hosts = if (bits >= 31) 0L else (1L shl (32 - bits)) - 2
            ToolResult(
                listOf(
                    "شبکه" to intToIp(net),
                    "ماسک" to intToIp(mask),
                    "برادکست" to intToIp(bcast),
                    "میزبان‌ها" to "$hosts",
                    "بازه" to "${intToIp(net + 1)} تا ${intToIp(bcast - 1)}"
                ),
                copy = intToIp(net)
            )
            }
        },
        Tool("ip-int", "آی‌پی", "IP ↔ عدد", "تبدیل آدرس به عدد ۳۲بیتی و برعکس",
            listOf(ToolField("IP یا عدد", ""))) {
            val raw = it.v(0)
            val asNumber = raw.toLongOrNull()
            if (asNumber != null) {
                ToolResult(listOf("عدد" to "$asNumber", "آدرس" to intToIp(asNumber)), copy = intToIp(asNumber))
            } else if (raw.split(".").size == 4) {
                ToolResult(listOf("آدرس" to raw, "عدد" to "${ipNum(raw)}"), copy = "${ipNum(raw)}")
            } else {
                ToolResult(note = "یک IP یا یک عدد بده", ok = false)
            }
        },
        Tool("ip-class", "آی‌پی", "نوع آدرس", "خصوصی/عمومی، کلاس و multicast",
            listOf(ToolField("آدرس IP", ""))) {
            val ip = it.v(0)
            if (ip.split(".").size != 4) ToolResult(note = "آدرس معتبر نیست", ok = false)
            else {
                val n = ipNum(ip)
                val priv = (n >= ipNum("10.0.0.0") && n <= ipNum("10.255.255.255")) ||
                    (n >= ipNum("172.16.0.0") && n <= ipNum("172.31.255.255")) ||
                    (n >= ipNum("192.168.0.0") && n <= ipNum("192.168.255.255"))
                val loop = (n shr 24) == 127L
                val cls = when ((n shr 24).toInt()) {
                    in 0..127 -> "A"
                    in 128..191 -> "B"
                    in 192..223 -> "C"
                    in 224..239 -> "D (multicast)"
                    else -> "E (رزرو)"
                }
                ToolResult(
                    listOf(
                        "آدرس" to ip,
                        "کلاس" to cls,
                        "خصوصی" to if (priv) "بله" else "نه",
                        "لوپ‌بک" to if (loop) "بله" else "نه"
                    )
                )
            }
        },
        Tool("ipv6-ula", "آی‌پی", "ساخت IPv6 محلی", "پیشوند ULA تصادفی (fd00::/8)") {
            val rnd = java.util.Random()
            val groups = (0 until 4).map { "%04x".format(rnd.nextInt(65536)) }
            val v6 = "fd" + groups[0].take(2) + ":" + groups[0].drop(2) + ":" + groups[1] + ":" +
                groups[2] + ":" + groups[3] + "::1"
            ToolResult(listOf("پیشوند" to "fd${groups[0]}::/48", "نمونه" to v6), copy = v6)
        },
        Tool("split24", "آی‌پی", "شکستن شبکهٔ /۲۴", "چهار زیرشبکهٔ /۲۶",
            listOf(ToolField("مثلاً 192.168.1.0/24", ""))) {
            val parsed = cidr(it.v(0))
            if (parsed == null || parsed.second != 24) {
                ToolResult(note = "قالب درست: 192.168.1.0/24", ok = false)
            } else {
                val base = ipNum(parsed.first) and 0xFFFFFF00L
                val rows = (0 until 4).map { i ->
                    val start = base + i * 64
                    "زیرشبکه ${i + 1}" to "${intToIp(start)}/26 · ${intToIp(start + 1)}–${intToIp(start + 62)}"
                }
                ToolResult(rows)
            }
        },
        Tool("ports-ref", "آی‌پی", "جدول پورت‌های رایج", "مرجع سریع سرویس‌ها") {
            ToolResult(
                listOf(
                    "21" to "FTP", "22" to "SSH", "23" to "Telnet", "25" to "SMTP",
                    "53" to "DNS", "80" to "HTTP", "123" to "NTP", "443" to "HTTPS",
                    "1900" to "UPnP/SSDP", "7547" to "TR-069 (CWMP)", "8080" to "HTTP-Alt"
                )
            )
        },

        // ------------------------------------------------------------- امنیت
        Tool("wifi-strength", "امنیت", "قدرت رمز وای‌فای", "طول، تنوع و تخمین آنتروپی",
            listOf(ToolField("رمز وای‌فای", ""))) {
            val p = it.v(0)
            if (p.isEmpty()) ToolResult(note = "رمز را وارد کن", ok = false)
            else {
                val kinds = listOf(
                    p.any { ch -> ch.isLowerCase() },
                    p.any { ch -> ch.isUpperCase() },
                    p.any { ch -> ch.isDigit() },
                    p.any { ch -> !ch.isLetterOrDigit() }
                ).count { it }
                val pool = 26 + 26 + 10 + 33
                val bits = (p.length * (Math.log(pool.toDouble()) / Math.log(2.0))).toInt()
                val level = when {
                    p.length < 8 -> "خیلی ضعیف"
                    bits < 50 -> "ضعیف"
                    bits < 70 -> "متوسط"
                    else -> "قوی"
                }
                ToolResult(
                    listOf(
                        "طول" to "${p.length} کاراکتر",
                        "تنوع کاراکتر" to "$kinds از ۴",
                        "آنتروپی تقریبی" to "$bits بیت",
                        "ارزیابی" to level
                    ),
                    ok = bits >= 70
                )
            }
        },
        Tool("wpa-key", "امنیت", "ساخت کلید WPA", "۶۳ کاراکتر یا ۶۴ رقم هگز") {
            val chars = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val rnd = java.util.Random()
            val key = (0 until 63).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
            ToolResult(listOf("کلید" to key), note = "در تنظیمات بی‌سیم مودم قابل استفاده است.", copy = key)
        },
        Tool("hash", "امنیت", "هش متن", "SHA-256 و MD5",
            listOf(ToolField("متن", ""))) {
            val t = it.v(0)
            val sha = java.security.MessageDigest.getInstance("SHA-256")
                .digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            val md5 = java.security.MessageDigest.getInstance("MD5")
                .digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            ToolResult(listOf("SHA-256" to sha, "MD5" to md5), copy = sha)
        },
        Tool("b64", "امنیت", "Base64", "کد کردن یا برگرداندن",
            listOf(ToolField("متن", ""))) {
            val t = it.v(0)
            val decoded = try {
                String(android.util.Base64.decode(t, android.util.Base64.DEFAULT))
            } catch (_: Throwable) {
                ""
            }
            if (decoded.isNotEmpty() && decoded.all { ch -> ch.code in 32..126 || ch == '\n' }) {
                ToolResult(listOf("حالت" to "decode", "نتیجه" to decoded), copy = decoded)
            } else {
                val enc = android.util.Base64.encodeToString(t.toByteArray(), android.util.Base64.NO_WRAP)
                ToolResult(listOf("حالت" to "encode", "نتیجه" to enc), copy = enc)
            }
        },
        Tool("urlcode", "امنیت", "URL encode/decode", "برای آدرس‌های پنل",
            listOf(ToolField("متن یا آدرس", ""))) {
            val t = it.v(0)
            val enc = java.net.URLEncoder.encode(t, "UTF-8")
            val dec = try {
                java.net.URLDecoder.decode(t, "UTF-8")
            } catch (_: Throwable) {
                t
            }
            ToolResult(listOf("encode" to enc, "decode" to dec), copy = enc)
        },
        Tool("hextext", "امنیت", "متن ↔ هگز", "نمایش بایت‌به‌بایت",
            listOf(ToolField("متن", ""))) {
            val t = it.v(0)
            val hex = t.toByteArray().joinToString(" ") { "%02X".format(it) }
            val back = try {
                val clean = t.replace(" ", "").replace("0x", "")
                if (clean.length % 2 == 0 && clean.all { it.isLetterOrDigit() }) {
                    clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray().toString(Charsets.UTF_8)
                } else ""
            } catch (_: Throwable) {
                ""
            }
            ToolResult(listOf("هگز" to hex, "برگشت" to back.ifEmpty { "—" }), copy = hex)
        },

        // ------------------------------------------------------------ دستگاه
        Tool("device", "دستگاه", "مشخصات گوشی", "مدل، اندروید و معماری") {
            ToolResult(
                listOf(
                    "مدل" to "${Build.MANUFACTURER} ${Build.MODEL}",
                    "اندروید" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                    "معماری" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "—"),
                    "نام دستگاه" to Build.DEVICE
                ),
                copy = "${Build.MANUFACTURER} ${Build.MODEL}"
            )
        },
        Tool("battery", "دستگاه", "باتری و دما", "درصد و دمای فعلی") {
            val intent = it.context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val charging = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            ToolResult(
                listOf(
                    "شارژ" to "${level * 100 / if (scale == 0) 100 else scale}%",
                    "دما" to String.format(Locale.US, "%.1f °C", temp / 10.0),
                    "در حال شارژ" to if (charging) "بله" else "نه"
                )
            )
        },
        Tool("perms", "دستگاه", "مجوزهای اپ", "چه چیزی به این اپ اجازه داده شده") {
            val pm = it.context.packageManager
            val info = pm.getPackageInfo(it.context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            val rows = ArrayList<Pair<String, String>>()
            info.requestedPermissions?.forEachIndexed { i, p ->
                val granted = info.requestedPermissionsFlags?.getOrNull(i)?.and(1) == 1
                rows.add(p.substringAfterLast('.') to if (granted) "داده شده" else "داده نشده")
            }
            ToolResult(rows, note = "${rows.size} مجوز درخواست شده")
        },
        Tool("watch", "دستگاه", "وضعیت پایش شبکه", "سرویس پس‌زمینه و تعداد آنلاین") {
            ToolResult(
                listOf(
                    "سرویس" to if (WatchService.running) "در حال اجرا" else "خاموش",
                    "دستگاه آنلاین" to "${Repo.count()}",
                    "اعلان‌ها" to if (Prefs.notifications) "روشن" else "خاموش"
                ),
                ok = WatchService.running
            )
        },
        Tool("backup-stat", "دستگاه", "خلاصهٔ بکاپ‌ها", "تعداد و حجم فایل‌های بکاپ") {
            val list = Backups.list(it.context)
            ToolResult(
                listOf(
                    "تعداد" to "${list.size}",
                    "حجم" to human(Backups.totalSize(it.context)),
                    "آخرین" to (list.firstOrNull()?.name ?: "—")
                ),
                ok = list.isNotEmpty()
            )
        },
        Tool("export-csv", "دستگاه", "خروجی CSV دستگاه‌ها", "همهٔ دستگاه‌های آنلاین در یک فایل") {
            val devices = Repo.devices.value
            if (devices.isEmpty()) ToolResult(note = "فهرست خالی است — اول اسکن کن", ok = false)
            else {
                val csv = StringBuilder("ip,mac,name,vendor\n")
                for (d in devices) {
                    csv.append("${d.ip},${d.mac},\"${d.name}\",\"${d.vendor}\"\n")
                }
                val file = File(Backups.dir(it.context), "devices-${System.currentTimeMillis()}.csv")
                file.writeText(csv.toString())
                Backups.changed.value = System.currentTimeMillis()
                ToolResult(
                    listOf("فایل" to file.name, "تعداد" to "${devices.size}", "حجم" to human(file.length())),
                    note = "داخل پوشهٔ بکاپ اپ ذخیره شد."
                )
            }
        },
        Tool("notif-test", "دستگاه", "آزمایش اعلان", "یک اعلان واقعی می‌فرستد") {
            DeviceWatch.alert(it.context, "آزمایش DL2640", "اگر این را می‌بینی، اعلان‌ها کار می‌کنند.", id = 4321)
            ToolResult(listOf("وضعیت" to "اعلان ارسال شد"), ok = true)
        },
        Tool("time", "دستگاه", "زمان و تاریخ", "یونیکس، ISO و منطقهٔ زمانی") {
            val now = System.currentTimeMillis()
            val iso = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(java.util.Date(now))
            ToolResult(
                listOf(
                    "یونیکس" to "${now / 1000}",
                    "تاریخ" to iso,
                    "منطقه" to java.util.TimeZone.getDefault().id
                ),
                copy = iso
            )
        },
        Tool("uuid", "دستگاه", "ساخت UUID", "شناسهٔ یکتا برای هر کاری") {
            val id = java.util.UUID.randomUUID().toString()
            ToolResult(listOf("UUID" to id), copy = id)
        },

        // ------------------------------------------------ پنل و وای‌فای (تکمیلی)
        Tool("wan-status", "پنل مودم", "وضعیت خط و WAN", "نرخ‌ها، SNR و تضعیف از خود پنل") {
            val st = readStatus()
            ToolResult(
                listOf(
                    "WAN" to st.wanIp.ifEmpty { "—" },
                    "دانلود" to st.downRate.ifEmpty { "—" },
                    "آپلود" to st.upRate.ifEmpty { "—" },
                    "SNR" to st.snr.ifEmpty { "—" },
                    "تضعیف" to st.attenuation.ifEmpty { "—" },
                    "کلاینت LAN" to st.lanClients.ifEmpty { "—" }
                ),
                note = st.message,
                ok = st.reachable
            )
        },
        Tool("router-info", "پنل مودم", "شناسنامهٔ مودم", "مدل، فریم‌ور و آپ‌تایم") {
            val st = readStatus()
            ToolResult(
                listOf(
                    "مدل" to st.model.ifEmpty { "D-Link DSL-2640U" },
                    "فریم‌ور" to st.firmware.ifEmpty { "—" },
                    "آپ‌تایم" to st.uptime.ifEmpty { "—" },
                    "LAN" to st.lanIp.ifEmpty { "—" },
                    "SSID" to st.ssid.ifEmpty { Prefs.modemSsid.ifEmpty { "—" } }
                ),
                ok = st.reachable
            )
        },
        Tool("panel-actions", "پنل مودم", "کارهای کشف‌شده", "چند فرم واقعی روی پنل پیدا شد") {
            val list = PanelActions.actions
            ToolResult(
                listOf(
                    "تعداد اکشن" to "${list.size}",
                    "صفحه‌های خوانده‌شده" to "${PanelActions.scannedPages}",
                    "نمونه" to (list.take(3).joinToString(" · ") { it.label }.ifEmpty { "—" })
                ),
                note = PanelActions.lastError.orEmpty(),
                ok = list.isNotEmpty()
            )
        },
        Tool("wifi-info", "وای‌فای", "جزئیات وای‌فای", "SSID، سیگنال، کانال و امنیت") {
            val c = NetInfo.collect(it.context, withPublicIp = false)
            ToolResult(
                listOf(
                    "شبکه" to (c.ssid ?: "—"),
                    "سیگنال" to (c.signalText ?: "—"),
                    "نرخ لینک" to (c.linkText ?: "—"),
                    "فرکانس/کانال" to listOfNotNull(c.frequencyText, c.channelText).joinToString(" · ").ifEmpty { "—" },
                    "امنیت" to (c.security ?: "—"),
                    "BSSID" to (c.bssid ?: "—")
                )
            )
        },
        Tool("neighbors", "وای‌فای", "شبکه‌های اطراف", "تعداد شبکه‌های دیده‌شده و شلوغی کانال") {
            val wm = it.context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            val results = try {
                @Suppress("DEPRECATION")
                wm?.scanResults ?: emptyList()
            } catch (_: Throwable) {
                emptyList()
            }
            if (results.isEmpty()) {
                ToolResult(note = "برای دیدن شبکه‌های اطراف، مجوز موقعیت و روشن بودن وای‌فای لازم است", ok = false)
            } else {
                val channels = results.groupingBy { it.frequency }.eachCount().entries
                    .sortedByDescending { it.value }.take(3)
                    .map { (f, n) -> "$f MHz ×$n" }
                ToolResult(
                    listOf(
                        "تعداد" to "${results.size}",
                        "شلوغ‌ترین" to channels.joinToString(" · "),
                        "قوی‌ترین" to (results.maxByOrNull { it.level }?.SSID ?: "—")
                    )
                )
            }
        },
        Tool("jitter", "شبکه", "لرزش و پایداری", "پنج پینگ پشت‌سرهم: کمینه/میانگین/بیشینه") {
            val times = ArrayList<Double>()
            repeat(5) {
                val r = NetTools.ping("8.8.8.8", 1)
                if (r.received > 0) times.add(r.avgMs)
            }
            if (times.isEmpty()) ToolResult(note = "پاسخی نیامد", ok = false)
            else {
                val min = times.minOrNull() ?: 0.0
                val max = times.maxOrNull() ?: 0.0
                val avg = times.average()
                ToolResult(
                    listOf(
                        "کمینه" to String.format(Locale.US, "%.0f ms", min),
                        "میانگین" to String.format(Locale.US, "%.0f ms", avg),
                        "بیشینه" to String.format(Locale.US, "%.0f ms", max),
                        "لرزش" to String.format(Locale.US, "%.0f ms", max - min)
                    ),
                    ok = max - min < 120
                )
            }
        },
        Tool("hostname", "شبکه", "نام میزبان گوشی", "نام محلی و آدرس") {
            val ip = NetScan.selfIp()
            val name = try {
                InetAddress.getByName(ip).canonicalHostName
            } catch (_: Throwable) {
                ""
            }
            ToolResult(
                listOf(
                    "آدرس" to (ip.ifEmpty { "—" }),
                    "نام" to (name.ifEmpty { "بدون نام" }),
                    "MAC" to NetScan.selfMac().ifEmpty { "—" }
                ),
                copy = ip
            )
        },
        Tool("mac-history-cam", "MAC", "تاریخچهٔ اسکن دوربین", "همهٔ MACهایی که این نشست خوانده شد") {
            val entries = MacHistory.entries()
            if (entries.isEmpty()) ToolResult(note = "هنوز با دوربین چیزی خوانده نشده", ok = false)
            else ToolResult(entries.take(12).map { it.mac to (it.vendor.ifEmpty { "نامشخص" }) }, copy = entries.first().mac)
        },
        Tool("events", "دستگاه", "رویدادهای شبکه", "آخرین وصل/قطع‌ها") {
            val list = DeviceStore.events.value
            if (list.isEmpty()) ToolResult(note = "رویدادی ثبت نشده", ok = false)
            else ToolResult(
                list.take(12).map {
                    val whenText = android.text.format.DateFormat.format("HH:mm:ss", it.at).toString()
                    val what = when (it.kind) {
                        DeviceStore.Event.Kind.JOINED -> "وصل شد"
                        DeviceStore.Event.Kind.LEFT -> "قطع شد"
                        else -> "بار اول"
                    }
                    "$what · $whenText" to it.label.ifEmpty { it.ip }
                }
            )
        },
        Tool("link-details", "شبکه", "جزئیات لینک", "MTU، آی‌پی، ماسک و DNS") {
            val c = NetInfo.collect(it.context, withPublicIp = false)
            ToolResult(
                listOf(
                    "آی‌پی" to (c.ip ?: "—"),
                    "ماسک" to (c.netmask ?: "—"),
                    "دروازه" to (c.gateway ?: "—"),
                    "DNS ۱" to (c.dns1 ?: "—"),
                    "DNS ۲" to (c.dns2 ?: "—"),
                    "MTU" to (c.mtuText ?: "—"),
                    "DHCP" to (c.dhcpServer ?: "—")
                )
            )
        },
        Tool("panel-audit", "پنل مودم", "ممیزی تنظیمات مودم", "خودِ پنل را می‌خواند و می‌گوید چه چیزی را خاموش/روشن کن") {
            val r = PanelAudit.run()
            var bad = 0
            val rows = r.findings.map {
                if (it.bad) bad++
                it.label to (it.value + " — " + it.advice)
            }
            ToolResult(rows, note = r.note, ok = bad == 0, copy = r.findings.joinToString("\n") { "${it.label}: ${it.value}" })
        },
        Tool("panel-leases", "پنل مودم", "اجاره‌های DHCP پنل", "این‌که مودم چه چیزی را «مشتری» می‌داند") {
            val (rows, note) = PanelAudit.leases()
            ToolResult(rows, note = note + " · توجه: این جدول فقط نام می‌دهد، نه حضورداشتن", ok = rows.isNotEmpty())
        },
        Tool("scan-now", "دستگاه", "اسکن شبکه", "فهرست تازه‌ی دستگاه‌های آنلاین") {
            Repo.deepScan()
            val list = Repo.devices.value
            ToolResult(
                listOf("آنلاین" to "${list.count { it.online }}", "کل" to "${list.size}") +
                    list.take(8).map { it.ip to (it.name.ifEmpty { it.mac.ifEmpty { "بدون نام" } }) },
                ok = list.isNotEmpty()
            )
        }
    )

    /** وضعیت مودم از پنل، با یک بار تلاش برای ورود. */
    private suspend fun readStatus(): RouterStatus = withContext(Dispatchers.IO) {
        try {
            RouterApi.configure(Prefs.routerUrl)
            if (!RouterApi.login()) {
                val quick = RouterApi.status(false)
                if (quick.reachable) quick else RouterStatus(message = "پنل جواب نداد")
            } else {
                RouterApi.status(true)
            }
        } catch (t: Throwable) {
            RouterStatus(message = t.message ?: "خطا در خواندن پنل")
        }
    }
}

/** یک ابزار در جعبه‌ابزار. */
data class Tool(
    val id: String,
    val group: String,
    val title: String,
    val subtitle: String,
    val inputs: List<ToolField> = emptyList(),
    val run: suspend (ToolCtx) -> ToolResult
)

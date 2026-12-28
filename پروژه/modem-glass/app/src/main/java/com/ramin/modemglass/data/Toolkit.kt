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

data class ToolField(val hint: String, val value: String = "", val numeric: Boolean = false)

data class ToolResult(
    val rows: List<Pair<String, String>> = emptyList(),
    val note: String = "",
    val ok: Boolean = true,
    val copy: String = ""
)

data class ToolCtx(val context: Context, val values: List<String>) {
    fun v(i: Int): String = values.getOrNull(i)?.trim().orEmpty()
}

object Toolkit {

    val all: List<Tool> by lazy { build() }

    fun groups(): List<String> = all.map { it.group }.distinct()

    fun count(): Int = all.size

    // ---------------------------------------------------------------- helpers

    private fun ms(v: Long): String = if (v < 0) "No reply" else "$v ms"

    private fun yes(b: Boolean): String = if (b) "Open / active" else "Closed / inactive"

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

        Tool("gateway", "Network", "Gateway detection",
            "Default route, DHCP, kernel routes and a port probe — no guessed address") {
            val info = Gateway.detect(it.context, force = true)
            ToolResult(
                rows = listOf(
                    "Address" to info.ip,
                    "Panel address" to info.url,
                    "Detection source" to info.source,
                    "Port 80" to yes(info.http),
                    "Port 443" to yes(info.https),
                    "Answers" to if (info.reachable) "Yes" else "No"
                ),
                note = "This address is what the Panel tab loads.",
                copy = info.url
            )
        },
        Tool("gateway-ports", "Network", "Open gateway ports",
            "80, 443, 22, 23, 21, 7547 (TR-069), 1900 and 8080") {
            val ip = Gateway.detect(it.context).ip
            val ports = listOf(80, 443, 8080, 22, 23, 21, 7547, 1900, 53, 8443)
            val rows = ArrayList<Pair<String, String>>()
            for (p in ports) rows.add("$p" to yes(tcp(ip, p, 500)))
            ToolResult(rows, note = "Host: $ip")
        },
        Tool("router-audit", "Network", "Modem security check",
            "Telnet, TR-069, UPnP, admin page and default password") {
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
                "Telnet (23)" to if (telnet) "Open — risky" else "Closed",
                "TR-069 (7547)" to if (tr069) "Open — carrier management" else "Closed",
                "UPnP (SSDP)" to if (upnp > 0) "services answered" else "No answer",
                "Admin page" to if (admin) "Reachable" else "Not reachable",
                "Default admin/admin password" to if (defaultCreds) "Yes — change it" else "No / unknown"
            )
            ToolResult(rows, ok = !(telnet || defaultCreds || tr069),
                note = if (telnet || defaultCreds) "At least one item needs a change." else "Nothing critical found.")
        },
        Tool("ping-gw", "Network", "Gateway ping",
            "Four ICMP echo requests to the modem") {
            val ip = Gateway.detect(it.context).ip
            val r = NetTools.ping(ip, 4)
            ToolResult(
                rows = listOf(
                    "Host" to ip,
                    "Reply" to "of",
                    "Average" to String.format(Locale.US, "%.1f ms", r.avgMs)
                ),
                ok = r.received > 0
            )
        },
        Tool("ping-net", "Network", "Internet ping",
            "8.8.8.8 and packet loss") {
            val r = NetTools.ping("8.8.8.8", 4)
            val loss = if (r.sent == 0) 100 else (r.sent - r.received) * 100 / r.sent
            ToolResult(
                rows = listOf(
                    "Reply" to "of",
                    "Packet loss" to "$loss%",
                    "Average" to String.format(Locale.US, "%.1f ms", r.avgMs)
                ),
                ok = r.received > 0
            )
        },
        Tool("dns-lookup", "Network", "DNS lookup", "Resolves a domain to an address",
            listOf(ToolField("Domain", "dlink.com"))) {
            val host = it.v(0)
            val out = try {
                NetTools.dnsLookup(host)
            } catch (_: Throwable) {
                emptyList()
            }
            if (out.isEmpty()) ToolResult(note = "No response", ok = false)
            else ToolResult(out.mapIndexed { i, a -> "Address" to a }, copy = out.first())
        },
        Tool("dns-bench", "Network", "DNS server comparison",
            "Response time of gateway, Cloudflare, Google and Quad9") {
            val gw = Gateway.detect(it.context).ip
            val rows = listOf(
                "Gateway" to ms(dnsMs(gw, "dlink.com")),
                "1.1.1.1" to ms(dnsMs("1.1.1.1", "dlink.com")),
                "8.8.8.8" to ms(dnsMs("8.8.8.8", "dlink.com")),
                "9.9.9.9" to ms(dnsMs("9.9.9.9", "dlink.com"))
            )
            ToolResult(rows, note = "Lowest time wins for this network.")
        },
        Tool("rdns", "Network", "Reverse DNS", "Address to hostname",
            listOf(ToolField("IP address", "8.8.8.8"))) {
            val ip = it.v(0)
            val name = try {
                InetAddress.getByName(ip).canonicalHostName
            } catch (_: Throwable) {
                ""
            }
            ToolResult(
                listOf("Address" to ip, "Name" to (name.ifEmpty { "No name" })),
                ok = name.isNotEmpty() && name != ip,
                copy = name
            )
        },
        Tool("port-scan", "Network", "Port scan of one host", "Probes common ports of a single address",
            listOf(ToolField("Host (IP or name)", ""))) {
            val host = it.v(0)
            if (host.isEmpty()) ToolResult(note = "An address is required", ok = false)
            else {
                val r = NetTools.portScan(host)
                ToolResult(
                    rows = listOf(
                        "Host" to host,
                        "Probed" to "ports",
                        "open" to if (r.open.isEmpty()) "None" else r.open.joinToString(", ")
                    ),
                    copy = r.open.joinToString(",")
                )
            }
        },
        Tool("http-headers", "Network", "HTTP headers", "Server banner and admin page status",
            listOf(ToolField("Host or URL", ""))) {
            val raw = it.v(0).ifEmpty { Gateway.detect(it.context).ip }
            val url = if (raw.startsWith("http")) raw else "http://$raw"
            try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                client.newCall(okhttp3.Request.Builder().url(url).get().build()).execute().use { resp ->
                    val rows = listOf(
                        "Status code" to "${resp.code}",
                        "Server" to (resp.header("Server") ?: "—"),
                        "Content type" to (resp.header("Content-Type") ?: "—"),
                        "Powered by" to (resp.header("X-Powered-By") ?: "—"),
                        "Cookies" to if (resp.header("Set-Cookie") != null) "Set" else "—"
                    )
                    ToolResult(rows, ok = resp.isSuccessful)
                }
            } catch (t: Throwable) {
                ToolResult(note = "Could not connect: ${t.message}", ok = false)
            }
        },
        Tool("tls", "Network", "HTTPS check", "Does the panel answer on HTTPS too?",
            listOf(ToolField("Host", ""))) {
            val host = it.v(0).ifEmpty { Gateway.detect(it.context).ip }
            ToolResult(
                listOf(
                    "Host" to host,
                    "443" to yes(tcp(host, 443, 900)),
                    "8443" to yes(tcp(host, 8443, 900))
                )
            )
        },
        Tool("public-ip", "Network", "Public IP", "The IP the internet sees") {
            val ip = NetInfo.collect(it.context, withPublicIp = true).publicIp
            ToolResult(
                listOf("Public IP" to (ip?.takeIf { v -> v.isKnown() } ?: "Not reachable")),
                ok = ip?.isKnown() == true,
                copy = ip.orEmpty()
            )
        },
        Tool("ipv6", "Network", "IPv6 addresses", "Every IPv6 address on this phone") {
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
            if (out.isEmpty()) ToolResult(note = "IPv6 is not enabled", ok = false)
            else ToolResult(out.take(6), copy = out.first().first)
        },
        Tool("wol", "Network", "Wake on LAN (WoL)", "Magic UDP packet to a MAC",
            listOf(ToolField("MAC", "", numeric = false))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "MAC is not valid (17 characters: XX:XX:XX:XX:XX:XX)", ok = false)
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
                ToolResult(listOf("MAC" to mac, "Sent" to if (ok) "Yes" else "No"), ok = ok)
            }
        },
        Tool("arp", "Network", "ARP table", "MACs the kernel has seen") {
            val table = NetScan.arpTable()
            if (table.isEmpty()) ToolResult(note = "Android does not expose the ARP table; use the network scan instead", ok = false)
            else ToolResult(table.map { (ip, mac) -> ip to mac }.sortedBy { ipNum(it.first) }.take(20))
        },
        Tool("dhcp-list", "Network", "Modem DHCP clients", "The same table the modem itself shows") {
            val list = try {
                RouterApi.configure(Prefs.routerUrl)
                RouterApi.login()
                RouterApi.devices()
            } catch (_: Throwable) {
                emptyList()
            }
            if (list.isEmpty()) ToolResult(note = "Could not read the table — check the panel password", ok = false)
            else ToolResult(list.map { it.ip to (it.name.ifEmpty { it.mac }) }.take(20))
        },
        Tool("traffic", "Network", "Data usage", "Total received/sent since boot") {
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            ToolResult(
                listOf("Received" to human(if (rx < 0) 0 else rx), "Sent" to human(if (tx < 0) 0 else tx)),
                note = if (rx < 0) "This device reports no traffic counters" else "Since last boot"
            )
        },
        Tool("ntp", "Network", "Clock drift vs internet", "SNTP on port 123") {
            val off = ntpOffsetMs()
            if (off == Long.MIN_VALUE) ToolResult(note = "The time server did not answer", ok = false)
            else ToolResult(
                listOf("Offset" to "$off ms", "Status" to if (kotlin.math.abs(off) < 2000) "In sync" else "Set the clock"),
                ok = kotlin.math.abs(off) < 60000
            )
        },
        Tool("captive", "Network", "Is the internet really there?", "Google 204 request") {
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
                listOf("Result" to if (ok) "Internet is up" else "No internet, or a captive portal is in the way"),
                ok = ok
            )
        },
        Tool("net-speed", "Network", "Speed test", "Real download and upload with timing") {
            val down = SpeedTest.download()
            val up = SpeedTest.upload()
            val ping = NetTools.ping("8.8.8.8", 2)
            ToolResult(
                listOf(
                    "Download" to String.format(Locale.US, "%.1f Mbps", down.first),
                    "Upload" to String.format(Locale.US, "%.1f Mbps", up.first),
                    "Ping" to String.format(Locale.US, "%.0f ms", ping.avgMs)
                ),
                note = down.second.ifEmpty { up.second },
                ok = down.first > 0
            )
        },

        // --------------------------------------------------------------- MAC
        Tool("mac-check", "MAC", "MAC validation", "Accepts only the standard 17 characters",
            listOf(ToolField("MAC", ""))) {
            val raw = it.v(0)
            val mac = MacOcr.normalize(raw)
            if (mac == null) {
                ToolResult(
                    listOf("Input" to raw, "Length" to "characters", "Result" to "Not valid"),
                    note = "Correct form: XX:XX:XX:XX:XX:XX — 12 hex digits and 5 colons.",
                    ok = false
                )
            } else {
                ToolResult(
                    listOf(
                        "Standard" to mac,
                        "Length" to "characters",
                        "Vendor" to Oui.vendorFor(mac).ifEmpty { "Unknown" }
                    ),
                    ok = true,
                    copy = mac
                )
            }
        },
        Tool("mac-formats", "MAC", "MAC formats", "Colon, hyphen, Cisco and plain",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "Not a valid MAC", ok = false)
            else ToolResult(MacOcr.variants(mac), copy = mac)
        },
        Tool("mac-eui64", "MAC", "IPv6 from MAC", "Link-local address with EUI-64",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "Not a valid MAC", ok = false)
            else {
                val v6 = MacOcr.eui64(mac)
                ToolResult(listOf("MAC" to mac, "IPv6" to v6), copy = v6)
            }
        },
        Tool("mac-type", "MAC", "MAC type", "Multicast/unicast and local/global",
            listOf(ToolField("MAC", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            if (mac == null) ToolResult(note = "Not a valid MAC", ok = false)
            else {
                val first = mac.substringBefore(':').toInt(16)
                ToolResult(
                    listOf(
                        "MAC" to mac,
                        "Broadcast" to if (first and 0x01 != 0) "Multicast" else "Unicast (single device)",
                        "Administration" to if (first and 0x02 != 0) "Local / software" else "Global (factory)",
                        "Vendor" to Oui.vendorFor(mac).ifEmpty { "Unknown" }
                    )
                )
            }
        },
        Tool("mac-vendor", "MAC", "Vendor from MAC", "Offline OUI table lookup",
            listOf(ToolField("MAC or prefix", ""))) {
            val mac = MacOcr.normalize(it.v(0))
            val vendor = if (mac != null) Oui.vendorFor(mac) else {
                Oui.vendorFor(it.v(0).replace("-", ":").uppercase())
            }
            ToolResult(listOf("Input" to it.v(0), "Vendor" to vendor.ifEmpty { "Not in the offline table" }), ok = vendor.isNotEmpty())
        },
        Tool("mac-random", "MAC", "Random MAC generator", "A valid address (locally administered is fine)") {
            val rnd = java.util.Random()
            val bytes = ByteArray(6) { rnd.nextInt(256).toByte() }
            bytes[0] = ((bytes[0].toInt() and 0xFC) or 0x02).toByte()   // unicast + locally administered
            val mac = bytes.joinToString(":") { "%02X".format(it) }
            ToolResult(listOf("MAC" to mac, "Type" to "Unicast, local"), copy = mac)
        },
        Tool("mac-from-text", "MAC", "Extract MAC from text", "Paste any text; only valid MACs survive",
            listOf(ToolField("Text", ""))) {
            val hits = MacOcr.scan(it.v(0))
            if (hits.isEmpty()) ToolResult(note = "No valid MAC in that text", ok = false)
            else ToolResult(hits.map { h -> h.mac to h.vendor.ifEmpty { "Unknown" } }, copy = hits.first().mac)
        },

        Tool("subnet", "IP", "Subnet calculator", "Network, broadcast and usable hosts",
            listOf(ToolField("e.g. 192.168.1.10/24", ""))) {
            val parsed = cidr(it.v(0))
            if (parsed == null) {
                ToolResult(note = "Wrong format: use IP/number from 0 to 32", ok = false)
            } else {
            val ip = parsed.first
            val bits = parsed.second
            val mask = if (bits == 0) 0L else (0xFFFFFFFFL shl (32 - bits)) and 0xFFFFFFFFL
            val net = ipNum(ip) and mask
            val bcast = net or (mask.inv() and 0xFFFFFFFFL)
            val hosts = if (bits >= 31) 0L else (1L shl (32 - bits)) - 2
            ToolResult(
                listOf(
                    "Network" to intToIp(net),
                    "Mask" to intToIp(mask),
                    "Broadcast" to intToIp(bcast),
                    "Hosts" to "$hosts",
                    "Range" to "to"
                ),
                copy = intToIp(net)
            )
            }
        },
        Tool("ip-int", "IP", "IP to number", "Convert an address to its 32-bit number and back",
            listOf(ToolField("IP or number", ""))) {
            val raw = it.v(0)
            val asNumber = raw.toLongOrNull()
            if (asNumber != null) {
                ToolResult(listOf("Number" to "$asNumber", "Address" to intToIp(asNumber)), copy = intToIp(asNumber))
            } else if (raw.split(".").size == 4) {
                ToolResult(listOf("Address" to raw, "Number" to "${ipNum(raw)}"), copy = "${ipNum(raw)}")
            } else {
                ToolResult(note = "Give an IP or a number", ok = false)
            }
        },
        Tool("ip-class", "IP", "Address type", "Private/public, class and multicast",
            listOf(ToolField("IP address", ""))) {
            val ip = it.v(0)
            if (ip.split(".").size != 4) ToolResult(note = "Not a valid address", ok = false)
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
                    else -> "E (reserved)"
                }
                ToolResult(
                    listOf(
                        "Address" to ip,
                        "Class" to cls,
                        "Private" to if (priv) "Yes" else "No",
                        "Loopback" to if (loop) "Yes" else "No"
                    )
                )
            }
        },
        Tool("ipv6-ula", "IP", "Build a local IPv6", "Random ULA prefix (fd00::/8)") {
            val rnd = java.util.Random()
            val groups = (0 until 4).map { "%04x".format(rnd.nextInt(65536)) }
            val v6 = "fd" + groups[0].take(2) + ":" + groups[0].drop(2) + ":" + groups[1] + ":" +
                groups[2] + ":" + groups[3] + "::1"
            ToolResult(listOf("Prefix" to "fd${groups[0]}::/48", "Example" to v6), copy = v6)
        },
        Tool("split24", "IP", "Split a /24", "Four /26 subnets",
            listOf(ToolField("e.g. 192.168.1.0/24", ""))) {
            val parsed = cidr(it.v(0))
            if (parsed == null || parsed.second != 24) {
                ToolResult(note = "Correct form: 192.168.1.0/24", ok = false)
            } else {
                val base = ipNum(parsed.first) and 0xFFFFFF00L
                val rows = (0 until 4).map { i ->
                    val start = base + i * 64
                    "Subnet" to "${intToIp(start)}/26 · ${intToIp(start + 1)}–${intToIp(start + 62)}"
                }
                ToolResult(rows)
            }
        },
        Tool("ports-ref", "IP", "Common ports table", "Quick service reference") {
            ToolResult(
                listOf(
                    "21" to "FTP", "22" to "SSH", "23" to "Telnet", "25" to "SMTP",
                    "53" to "DNS", "80" to "HTTP", "123" to "NTP", "443" to "HTTPS",
                    "1900" to "UPnP/SSDP", "7547" to "TR-069 (CWMP)", "8080" to "HTTP-Alt"
                )
            )
        },

        Tool("wifi-strength", "Security", "Wi-Fi password strength", "Length, variety and an entropy estimate",
            listOf(ToolField("Wi-Fi password", ""))) {
            val p = it.v(0)
            if (p.isEmpty()) ToolResult(note = "Type the password", ok = false)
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
                    p.length < 8 -> "Very weak"
                    bits < 50 -> "Weak"
                    bits < 70 -> "Medium"
                    else -> "Strong"
                }
                ToolResult(
                    listOf(
                        "Length" to "characters",
                        "Character variety" to "of 4",
                        "Approximate entropy" to "bits",
                        "Verdict" to level
                    ),
                    ok = bits >= 70
                )
            }
        },
        Tool("wpa-key", "Security", "Build a WPA key", "63 characters or 64 hex digits") {
            val chars = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val rnd = java.util.Random()
            val key = (0 until 63).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
            ToolResult(listOf("Key" to key), note = "Usable in the modem wireless settings.", copy = key)
        },
        Tool("hash", "Security", "Hash text", "SHA-256 and MD5",
            listOf(ToolField("Text", ""))) {
            val t = it.v(0)
            val sha = java.security.MessageDigest.getInstance("SHA-256")
                .digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            val md5 = java.security.MessageDigest.getInstance("MD5")
                .digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            ToolResult(listOf("SHA-256" to sha, "MD5" to md5), copy = sha)
        },
        Tool("b64", "Security", "Base64", "Encode or decode",
            listOf(ToolField("Text", ""))) {
            val t = it.v(0)
            val decoded = try {
                String(android.util.Base64.decode(t, android.util.Base64.DEFAULT))
            } catch (_: Throwable) {
                ""
            }
            if (decoded.isNotEmpty() && decoded.all { ch -> ch.code in 32..126 || ch == '\n' }) {
                ToolResult(listOf("Mode" to "decode", "Result" to decoded), copy = decoded)
            } else {
                val enc = android.util.Base64.encodeToString(t.toByteArray(), android.util.Base64.NO_WRAP)
                ToolResult(listOf("Mode" to "encode", "Result" to enc), copy = enc)
            }
        },
        Tool("urlcode", "Security", "URL encode/decode", "Useful for panel addresses",
            listOf(ToolField("Text or address", ""))) {
            val t = it.v(0)
            val enc = java.net.URLEncoder.encode(t, "UTF-8")
            val dec = try {
                java.net.URLDecoder.decode(t, "UTF-8")
            } catch (_: Throwable) {
                t
            }
            ToolResult(listOf("encode" to enc, "decode" to dec), copy = enc)
        },
        Tool("hextext", "Security", "Text to hex and back", "Byte-by-byte view",
            listOf(ToolField("Text", ""))) {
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
            ToolResult(listOf("Hex" to hex, "Back" to back.ifEmpty { "—" }), copy = hex)
        },

        Tool("device", "Device", "Phone details", "Model, Android and architecture") {
            ToolResult(
                listOf(
                    "Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                    "Android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                    "Architecture" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "—"),
                    "Device name" to Build.DEVICE
                ),
                copy = "${Build.MANUFACTURER} ${Build.MODEL}"
            )
        },
        Tool("battery", "Device", "Battery and temperature", "Current level and temperature") {
            val intent = it.context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val charging = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            ToolResult(
                listOf(
                    "Charge" to "${level * 100 / if (scale == 0) 100 else scale}%",
                    "Temperature" to String.format(Locale.US, "%.1f °C", temp / 10.0),
                    "Charging" to if (charging) "Yes" else "No"
                )
            )
        },
        Tool("perms", "Device", "App permissions", "What this app has been granted") {
            val pm = it.context.packageManager
            val info = pm.getPackageInfo(it.context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            val rows = ArrayList<Pair<String, String>>()
            info.requestedPermissions?.forEachIndexed { i, p ->
                val granted = info.requestedPermissionsFlags?.getOrNull(i)?.and(1) == 1
                rows.add(p.substringAfterLast('.') to if (granted) "Granted" else "Not granted")
            }
            ToolResult(rows, note = "permissions requested")
        },
        Tool("watch", "Device", "Network watcher state", "Background service and online count") {
            ToolResult(
                listOf(
                    "Service" to if (WatchService.running) "Running" else "Disabled",
                    "Devices online" to "${Repo.count()}",
                    "Notifications" to if (Prefs.notifications) "Enabled" else "Disabled"
                ),
                ok = WatchService.running
            )
        },
        Tool("backup-stat", "Device", "Backup summary", "Count and total size of backup files") {
            val list = Backups.list(it.context)
            ToolResult(
                listOf(
                    "Count" to "${list.size}",
                    "Size" to human(Backups.totalSize(it.context)),
                    "Latest" to (list.firstOrNull()?.name ?: "—")
                ),
                ok = list.isNotEmpty()
            )
        },
        Tool("export-csv", "Device", "Devices CSV export", "Every online device in one file") {
            val devices = Repo.devices.value
            if (devices.isEmpty()) ToolResult(note = "List is empty — scan first", ok = false)
            else {
                val csv = StringBuilder("ip,mac,name,vendor\n")
                for (d in devices) {
                    csv.append("${d.ip},${d.mac},\"${d.name}\",\"${d.vendor}\"\n")
                }
                val file = File(Backups.dir(it.context), "devices-${System.currentTimeMillis()}.csv")
                file.writeText(csv.toString())
                Backups.changed.value = System.currentTimeMillis()
                ToolResult(
                    listOf("File" to file.name, "Count" to "${devices.size}", "Size" to human(file.length())),
                    note = "saved inside the app backup folder."
                )
            }
        },
        Tool("notif-test", "Device", "Notification test", "Sends one real notification") {
            DeviceWatch.alert(it.context, "DL2640 test", "If you see this, notifications work.", id = 4321)
            ToolResult(listOf("Status" to "Notification sent"), ok = true)
        },
        Tool("time", "Device", "Time and date", "Unix, ISO and time zone") {
            val now = System.currentTimeMillis()
            val iso = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(java.util.Date(now))
            ToolResult(
                listOf(
                    "Unix" to "${now / 1000}",
                    "Date" to iso,
                    "Zone" to java.util.TimeZone.getDefault().id
                ),
                copy = iso
            )
        },
        Tool("uuid", "Device", "UUID generator", "A unique identifier for each job") {
            val id = java.util.UUID.randomUUID().toString()
            ToolResult(listOf("UUID" to id), copy = id)
        },

        Tool("wan-status", "Modem panel", "Line and WAN status", "Rates, SNR and attenuation from the panel") {
            val st = readStatus()
            ToolResult(
                listOf(
                    "WAN" to st.wanIp.ifEmpty { "—" },
                    "Download" to st.downRate.ifEmpty { "—" },
                    "Upload" to st.upRate.ifEmpty { "—" },
                    "SNR" to st.snr.ifEmpty { "—" },
                    "Attenuation" to st.attenuation.ifEmpty { "—" },
                    "LAN clients" to st.lanClients.ifEmpty { "—" }
                ),
                note = st.message,
                ok = st.reachable
            )
        },
        Tool("router-info", "Modem panel", "Modem identity", "Model, firmware and uptime") {
            val st = readStatus()
            ToolResult(
                listOf(
                    "Model" to st.model.ifEmpty { "D-Link DSL-2640U" },
                    "Firmware" to st.firmware.ifEmpty { "—" },
                    "Uptime" to st.uptime.ifEmpty { "—" },
                    "LAN" to st.lanIp.ifEmpty { "—" },
                    "SSID" to st.ssid.ifEmpty { Prefs.modemSsid.ifEmpty { "—" } }
                ),
                ok = st.reachable
            )
        },
        Tool("panel-actions", "Modem panel", "Discovered actions", "How many real forms were found on the panel") {
            val list = PanelActions.actions
            ToolResult(
                listOf(
                    "Actions" to "${list.size}",
                    "Pages read" to "${PanelActions.scannedPages}",
                    "Example" to (list.take(3).joinToString(" · ") { it.label }.ifEmpty { "—" })
                ),
                note = PanelActions.lastError.orEmpty(),
                ok = list.isNotEmpty()
            )
        },
        Tool("wifi-info", "Wi-Fi", "Wi-Fi details", "SSID, signal, channel and security") {
            val c = NetInfo.collect(it.context, withPublicIp = false)
            ToolResult(
                listOf(
                    "Network" to (c.ssid ?: "—"),
                    "Signal" to (c.signalText ?: "—"),
                    "Link rate" to (c.linkText ?: "—"),
                    "Frequency/channel" to listOfNotNull(c.frequencyText, c.channelText).joinToString(" · ").ifEmpty { "—" },
                    "Security" to (c.security ?: "—"),
                    "BSSID" to (c.bssid ?: "—")
                )
            )
        },
        Tool("neighbors", "Wi-Fi", "Nearby networks", "Networks seen and channel congestion") {
            val wm = it.context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            val results = try {
                @Suppress("DEPRECATION")
                wm?.scanResults ?: emptyList()
            } catch (_: Throwable) {
                emptyList()
            }
            if (results.isEmpty()) {
                ToolResult(note = "Location permission and Wi-Fi must be on to see nearby networks", ok = false)
            } else {
                val channels = results.groupingBy { it.frequency }.eachCount().entries
                    .sortedByDescending { it.value }.take(3)
                    .map { (f, n) -> "$f MHz ×$n" }
                ToolResult(
                    listOf(
                        "Count" to "${results.size}",
                        "Most crowded" to channels.joinToString(" · "),
                        "Strongest" to (results.maxByOrNull { it.level }?.SSID ?: "—")
                    )
                )
            }
        },
        Tool("jitter", "Network", "Jitter and stability", "Five pings in a row: min/average/max") {
            val times = ArrayList<Double>()
            repeat(5) {
                val r = NetTools.ping("8.8.8.8", 1)
                if (r.received > 0) times.add(r.avgMs)
            }
            if (times.isEmpty()) ToolResult(note = "No response", ok = false)
            else {
                val min = times.minOrNull() ?: 0.0
                val max = times.maxOrNull() ?: 0.0
                val avg = times.average()
                ToolResult(
                    listOf(
                        "Min" to String.format(Locale.US, "%.0f ms", min),
                        "Average" to String.format(Locale.US, "%.0f ms", avg),
                        "Max" to String.format(Locale.US, "%.0f ms", max),
                        "Jitter" to String.format(Locale.US, "%.0f ms", max - min)
                    ),
                    ok = max - min < 120
                )
            }
        },
        Tool("hostname", "Network", "Phone hostname", "Local name and address") {
            val ip = NetScan.selfIp()
            val name = try {
                InetAddress.getByName(ip).canonicalHostName
            } catch (_: Throwable) {
                ""
            }
            ToolResult(
                listOf(
                    "Address" to (ip.ifEmpty { "—" }),
                    "Name" to (name.ifEmpty { "No name" }),
                    "MAC" to NetScan.selfMac().ifEmpty { "—" }
                ),
                copy = ip
            )
        },
        Tool("mac-history-cam", "MAC", "Camera scan history", "Every MAC read in this session") {
            val entries = MacHistory.entries()
            if (entries.isEmpty()) ToolResult(note = "Nothing scanned with the camera yet", ok = false)
            else ToolResult(entries.take(12).map { it.mac to (it.vendor.ifEmpty { "Unknown" }) }, copy = entries.first().mac)
        },
        Tool("events", "Device", "Network events", "Latest joins and departures") {
            val list = DeviceStore.events.value
            if (list.isEmpty()) ToolResult(note = "No events recorded", ok = false)
            else ToolResult(
                list.take(12).map {
                    val whenText = android.text.format.DateFormat.format("HH:mm:ss", it.at).toString()
                    val what = when (it.kind) {
                        DeviceStore.Event.Kind.JOINED -> "Joined"
                        DeviceStore.Event.Kind.LEFT -> "Left"
                        else -> "First seen"
                    }
                    "$what · $whenText" to it.label.ifEmpty { it.ip }
                }
            )
        },
        Tool("link-details", "Network", "Link details", "MTU, IP, mask and DNS") {
            val c = NetInfo.collect(it.context, withPublicIp = false)
            ToolResult(
                listOf(
                    "IP" to (c.ip ?: "—"),
                    "Mask" to (c.netmask ?: "—"),
                    "Gateway" to (c.gateway ?: "—"),
                    "DNS 1" to (c.dns1 ?: "—"),
                    "DNS 2" to (c.dns2 ?: "—"),
                    "MTU" to (c.mtuText ?: "—"),
                    "DHCP" to (c.dhcpServer ?: "—")
                )
            )
        },
        Tool("panel-audit", "Modem panel", "Modem settings audit", "Reads the panel itself and says what to turn off or on") {
            val r = PanelAudit.run()
            var bad = 0
            val rows = r.findings.map {
                if (it.bad) bad++
                it.label to (it.value + " — " + it.advice)
            }
            ToolResult(rows, note = r.note, ok = bad == 0, copy = r.findings.joinToString("\n") { "${it.label}: ${it.value}" })
        },
        Tool("panel-leases", "Modem panel", "Panel DHCP leases", "What the modem thinks of as a client") {
            val (rows, note) = PanelAudit.leases()
            ToolResult(rows, note = note + " · note: this table proves names, not presence", ok = rows.isNotEmpty())
        },
        Tool("scan-now", "Device", "Network scan", "A fresh list of online devices") {
            Repo.deepScan()
            val list = Repo.devices.value
            ToolResult(
                listOf("Online" to "${list.count { it.online }}", "Total" to "${list.size}") +
                    list.take(8).map { it.ip to (it.name.ifEmpty { it.mac.ifEmpty { "No name" } }) },
                ok = list.isNotEmpty()
            )
        }
    )

    private suspend fun readStatus(): RouterStatus = withContext(Dispatchers.IO) {
        try {
            RouterApi.configure(Prefs.routerUrl)
            if (!RouterApi.login()) {
                val quick = RouterApi.status(false)
                if (quick.reachable) quick else RouterStatus(message = "Panel did not answer")
            } else {
                RouterApi.status(true)
            }
        } catch (t: Throwable) {
            RouterStatus(message = t.message ?: "Could not read the panel")
        }
    }
}

data class Tool(
    val id: String,
    val group: String,
    val title: String,
    val subtitle: String,
    val inputs: List<ToolField> = emptyList(),
    val run: suspend (ToolCtx) -> ToolResult
)

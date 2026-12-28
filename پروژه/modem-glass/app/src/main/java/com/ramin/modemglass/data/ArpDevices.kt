package com.ramin.modemglass.data

import java.util.Locale

/**
 * Device list straight from the modem's own tables.
 *
 * The router keeps the truth in two places:
 *   • `arp show`     — IP ↔ MAC of everything currently on the bridge (br0)
 *   • `/etc/udhcpd.conf` + the lease file — the names it handed out
 *
 * So names are taken in this order: DHCP (static lease or lease file) → whatever the app
 * already learned on this phone (mDNS/NetBIOS) → OUI vendor → "Unknown device".
 * Every row says where its name came from, so a vendor guess is never sold as a hostname.
 */
object ArpDevices {

    data class Row(
        val ip: String,
        val mac: String,
        val name: String,
        val nameSource: String,
        val vendor: String
    )

    private val ipRe = Regex("""\b(\d{1,3}(?:\.\d{1,3}){3})\b""")
    private val macRe = Regex("""\b([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})\b""")

    @Volatile
    private var disabledUntil = 0L

    /** Cheap check before paying for a telnet handshake on every scan. */
    fun likelyReachable(host: String = Tunnel.host()): Boolean {
        if (System.currentTimeMillis() < disabledUntil) return false
        val open = Tunnel.portOpen(host, Prefs.telnetPort, 500)
        if (!open) disabledUntil = System.currentTimeMillis() + 60_000L
        return open
    }

    /** ARP rows + names, or an empty list when telnet is not usable. */
    fun fetch(host: String = Tunnel.host()): List<Row> {
        if (!likelyReachable(host)) return emptyList()
        val arpText = try {
            Cli.ensureOpen(host)
            Cli.run("arp show")
        } catch (t: Throwable) {
            disabledUntil = System.currentTimeMillis() + 60_000L
            return emptyList()
        }
        val arp = parseArp(arpText)
        if (arp.isEmpty()) return emptyList()

        val byMac = HashMap<String, String>()
        val byIp = HashMap<String, String>()
        for (candidate in listOf(
            "cat /etc/udhcpd.conf",
            "cat /var/udhcpd/udhcpd.leases",
            "cat /var/lib/misc/udhcpd.leases",
            "cat /var/run/udhcpd.leases"
        )) {
            val text = try {
                Cli.run(candidate)
            } catch (_: Throwable) {
                ""
            }
            if (text.isEmpty()) continue
            if (candidate.endsWith(".conf")) mergeStaticLeases(text, byMac, byIp)
            else mergeLeases(text, byMac, byIp)
        }

        return arp.map { (ip, mac) ->
            val dhcp = byMac[mac.uppercase(Locale.US)] ?: byIp[ip] ?: ""
            val learned = NameResolver.cached(ip, mac)
            val vendor = Oui.vendorFor(mac)
            when {
                dhcp.isNotEmpty() -> Row(ip, mac, dhcp, "DHCP name", vendor)
                learned.isNotEmpty() -> Row(ip, mac, learned, "mDNS/NetBIOS", vendor)
                vendor.isNotEmpty() -> Row(ip, mac, vendor, "Vendor (OUI)", vendor)
                else -> Row(ip, mac, "Unknown device", "Unknown", "")
            }
        }.sortedBy { ipNum(it.ip) }
    }

    /** `192.168.1.3  0x1  0x2  4A:BE:0B:6F:31:18  *  br0` */
    fun parseArp(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (line in text.lines()) {
            val mac = macRe.find(line)?.groupValues?.get(1) ?: continue
            val ip = ipRe.find(line)?.groupValues?.get(1) ?: continue
            if (ip == "0.0.0.0") continue
            out.add(ip to mac.uppercase(Locale.US))
        }
        return out.distinctBy { it.first }
    }

    /** udhcpd.conf: `static_lease <mac> <ip> [name]` */
    fun mergeStaticLeases(text: String, byMac: HashMap<String, String>, byIp: HashMap<String, String>) {
        for (line in text.lines()) {
            val t = line.trim()
            if (!t.startsWith("static_lease", true)) continue
            val parts = t.split(Regex("\\s+"))
            val mac = parts.getOrNull(1)?.uppercase(Locale.US) ?: continue
            val ip = parts.getOrNull(2) ?: continue
            val name = parts.drop(3).joinToString(" ").trim().trim('"')
            if (!macRe.matches(mac)) continue
            if (!ipRe.matches(ip)) continue
            if (name.isNotEmpty()) {
                byMac[mac] = name
                byIp[ip] = name
            }
        }
    }

    /**
     * Lease files differ per build, so parse tolerantly: any line that carries both an IP and
     * a MAC gives a mapping, and the first leftover word that is not a keyword is the name.
     */
    fun mergeLeases(text: String, byMac: HashMap<String, String>, byIp: HashMap<String, String>) {
        val keywords = setOf(
            "ether", "hostname", "uid", "starts", "ends", "binding", "lease", "cli", "hw",
            "type", "is-static", "client-hostname", "hardware", "ethernet", "static"
        )
        for (line in text.lines()) {
            val mac = macRe.find(line)?.groupValues?.get(1)?.uppercase(Locale.US) ?: continue
            val ip = ipRe.find(line)?.groupValues?.get(1) ?: continue
            val name = line.split(Regex("\\s+"))
                .map { it.trim('"', '\'', '{', '}', ';') }
                .firstOrNull { token ->
                    token.isNotEmpty() &&
                        token.lowercase(Locale.US) !in keywords &&
                        !macRe.matches(token) && !ipRe.matches(token) &&
                        token.any { it.isLetter() } && !token.all { it.isDigit() }
                } ?: ""
            if (name.isNotEmpty()) {
                byMac[mac] = name
                byIp[ip] = name
            }
        }
    }

    private fun ipNum(ip: String): Long {
        var n = 0L
        for (part in ip.split(".")) n = n * 256 + (part.toIntOrNull() ?: 0)
        return n
    }
}

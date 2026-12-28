package com.ramin.modemglass.data

object PanelAudit {

    data class Finding(
        val label: String,
        val value: String,
        val advice: String,
        val bad: Boolean = false
    )

    data class Report(
        val findings: List<Finding>,
        val pagesRead: Int,
        val pagesTried: Int,
        val note: String
    ) {
        val issues: Int get() = findings.count { it.bad }
    }

    // ------------------------------------------------------------------ candidates
    private val SERVICE_PAGES = listOf(
        "advanced" to "acl_srv", "tools" to "acl", "tools" to "acl_srv",
        "advanced" to "acl", "management" to "acl_srv", "tools" to "services",
        "maintenance" to "acl", "advanced" to "aclservices", "management" to "access_control",
        "advanced" to "services"
    )
    private val WIFI_SEC_PAGES = listOf(
        "wireless" to "security", "wireless" to "wlan_security", "wireless" to "wlsecurity",
        "wlan" to "security", "wireless" to "wpa", "wireless" to "security_config"
    )
    private val WIFI_ADV_PAGES = listOf(
        "wireless" to "advanced", "wireless" to "wladvanced", "wireless" to "wlan_advanced",
        "wl" to "advanced", "wireless" to "advanced_config"
    )
    private val LAN_PAGES = listOf(
        "setup" to "lan_config", "setup" to "lan", "lan" to "config", "advanced" to "lan"
    )
    private val TR069_PAGES = listOf(
        "management" to "tr069", "management" to "tr_069", "advanced" to "tr069",
        "management" to "mgmt_tr069", "management" to "cwmp"
    )
    private val TIME_PAGES = listOf(
        "management" to "time", "management" to "ntp", "advanced" to "time",
        "management" to "timesettings"
    )
    private val ACL_PAGES = listOf(
        "management" to "acl", "tools" to "acl_admin", "management" to "access_control"
    )

    private val SERVICES = listOf("TELNET", "SSH", "FTP", "TFTP", "SNMP", "HTTP", "ICMP")

    // ----------------------------------------------------------------------- run
    suspend fun run(): Report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val findings = ArrayList<Finding>()
        var read = 0
        val tried = SERVICE_PAGES.size + WIFI_SEC_PAGES.size + WIFI_ADV_PAGES.size +
            LAN_PAGES.size + TR069_PAGES.size + TIME_PAGES.size

        val loggedIn = try {
            RouterApi.status(false).let { it.reachable } && (RouterApi.login() || true)
        } catch (_: Throwable) {
            false
        }
        if (!loggedIn) {
            return@withContext Report(
                findings = listOf(
                    Finding(
                        "Modem panel", "No answer", "Connect to the modem Wi-Fi first, then fix the panel password in Settings", true
                    )
                ),
                pagesRead = 0,
                pagesTried = 0,
                note = "No page was read"
            )
        }

        val services = RouterApi.findPage(listOf("TELNET", "TFTP", "Access Control"), SERVICE_PAGES)
        if (services != null) {
            read++
            val lanOn = ArrayList<String>()
            val wanOn = ArrayList<String>()
            val unknown = ArrayList<String>()
            for (name in SERVICES) {
                val row = rowOf(services.html, name) ?: continue
                val states = checks(row)
                if (states.isEmpty()) {
                    unknown.add(name)
                    continue
                }
                if (states.getOrElse(0) { false }) lanOn.add(name)
                if (states.getOrElse(1) { false }) wanOn.add(name)
            }
            findings.add(
                Finding(
                    "Services open on WAN",
                    if (wanOn.isEmpty()) "None" else wanOn.joinToString(", "),
                    if (wanOn.isEmpty()) "OK" else "Turn them all off — the panel must never be reachable from the internet",
                    bad = wanOn.isNotEmpty()
                )
            )
            val riskyLan = lanOn.filter { it != "HTTP" }
            findings.add(
                Finding(
                    "Services open on LAN",
                    if (lanOn.isEmpty()) "None" else lanOn.joinToString(", "),
                    if (riskyLan.isEmpty()) "Only HTTP is open — exactly what the app needs"
                    else "Turn off everything except HTTP (" + riskyLan.joinToString(", ") + ")",
                    bad = riskyLan.isNotEmpty()
                )
            )
            if (lanOn.contains("HTTP")) {
                findings.add(
                    Finding("App access to the panel", "HTTP is open on LAN", "The Auto mode requirement is met")
                )
            } else {
                findings.add(
                    Finding(
                        "App access to the panel", "HTTP is closed on LAN",
                        "Turn HTTP (LAN) on, otherwise Auto mode cannot work", true
                    )
                )
            }
            if (unknown.isNotEmpty()) {
                findings.add(Finding("Unreadable rows", unknown.joinToString(", "), "Check manually"))
            }
        } else {
            findings.add(Finding("Access Control → Services", "Not found", "Open manually: Management -> Access Control"))
        }

        val sec = RouterApi.findPage(listOf("WPA", "WEP", "Network Authentication"), WIFI_SEC_PAGES)
        if (sec != null) {
            read++
            val selected = selectedTexts(sec.html)
            val auth = selected.firstOrNull { it.contains("WPA", true) || it.contains("WEP", true) }
            val enc = selected.firstOrNull { it.contains("TKIP", true) || it.contains("AES", true) }
            findings.add(
                Finding(
                    "Wi-Fi authentication",
                    auth ?: "Unreadable",
                    when {
                        auth == null -> "Check manually"
                        auth.contains("Mixed", true) -> "Change to WPA2-PSK (not Mixed)"
                        auth.contains("WPA2", true) -> "OK"
                        else -> "Change to WPA2-PSK"
                    },
                    bad = auth != null && !auth.contains("WPA2", true)
                )
            )
            findings.add(
                Finding(
                    "Wi-Fi encryption",
                    enc ?: "Unreadable",
                    when {
                        enc == null -> "Check manually"
                        enc.contains("TKIP", true) -> "Choose AES (TKIP caps the link at 54 Mbps)"
                        else -> "OK"
                    },
                    bad = enc != null && enc.contains("TKIP", true)
                )
            )
        } else {
            findings.add(Finding("Wireless → Security", "Not found", "Manually: Wireless -> Security"))
        }

        val adv = RouterApi.findPage(listOf("Channel", "Transmit Power", "Country"), WIFI_ADV_PAGES)
        if (adv != null) {
            read++
            val channel = Regex("(?i)name=[\"']?channel[\"']?[^>]*value=[\"']?(\\d{1,2})")
                .find(adv.html)?.groupValues?.get(1)
                ?: selectedTexts(adv.html).firstOrNull { it.matches(Regex("\\d{1,2}")) }
            val country = Regex("(?i)<option[^>]*selected[^>]*>([A-Za-z ]{4,})</option>")
                .findAll(adv.html).map { it.groupValues[1].trim() }
                .firstOrNull { it.length > 4 && it == it.uppercase() }
                ?: selectedTexts(adv.html).firstOrNull { it.length > 4 && it == it.uppercase() }
            findings.add(
                Finding(
                    "Wi-Fi channel",
                    channel ?: "Unreadable",
                    if (channel == "12" || channel == "13" || channel == "14")
                        "Channel 12/13 fails on many phones; use 1, 6 or 11"
                    else "Good",
                    bad = channel == "12" || channel == "13" || channel == "14"
                )
            )
            if (country != null) {
                findings.add(
                    Finding(
                        "Configured country",
                        country,
                        if (country.contains("UZBEK", true)) "Wrong country; select your own country" else "Verify it",
                        bad = country.contains("UZBEK", true)
                    )
                )
            }
        }

        val lan = RouterApi.findPage(listOf("DHCP Server", "Local Area Network"), LAN_PAGES)
        if (lan != null) {
            read++
            val upnp = checkedNear(lan.html, "UPnP")
            val igmp = checkedNear(lan.html, "IGMP")
            val lease = Regex("(?i)lease[^0-9]{0,40}(\\d{1,4})").find(lan.html)?.groupValues?.get(1)
            findings.add(
                Finding(
                    "UPnP",
                    when (upnp) { true -> "Enabled"; false -> "Disabled"; null -> "Unreadable" },
                    if (upnp == true) "Turn it off if you do not need it" else "Good",
                    bad = upnp == true
                )
            )
            findings.add(
                Finding(
                    "IGMP Snooping",
                    when (igmp) { true -> "Enabled"; false -> "Disabled"; null -> "Unreadable" },
                    if (igmp == false) "Turn it on (better multicast stability)" else "Good"
                )
            )
            if (lease != null) {
                val hours = lease.toIntOrNull() ?: 0
                findings.add(
                    Finding(
                        "DHCP lease time",
                        "hours",
                        if (hours >= 12) "Shorten it to 1-2 hours: departed devices leave the panel table sooner" else "Good",
                        bad = hours >= 12
                    )
                )
            }
        }

        val tr = RouterApi.findPage(listOf("TR-069", "TR069", "ACS"), TR069_PAGES)
        if (tr != null) {
            read++
            val enabled = radioEnabledNear(tr.html, "Enable")
            findings.add(
                Finding(
                    "TR-069 (remote management)",
                    when (enabled) { true -> "Enabled"; false -> "Disabled"; null -> "Unreadable" },
                    if (enabled == true) "Turn it off unless your ISP insists" else "Good",
                    bad = enabled == true
                )
            )
        }

        val time = RouterApi.findPage(listOf("time server", "Time Settings", "NTP"), TIME_PAGES)
        if (time != null) {
            read++
            val ntp = checkedNear(time.html, "Internet time")
                ?: checkedNear(time.html, "NTP")
                ?: checkedNear(time.html, "synchronize")
            findings.add(
                Finding(
                    "Time synchronisation",
                    when (ntp) { true -> "Enabled"; false -> "Disabled"; null -> "Unreadable" },
                    if (ntp == false) "Turn it on so log and notification times are correct" else "Good",
                    bad = ntp == false
                )
            )
        }

        try {
            val st = RouterApi.status(true)
            if (st.wanIp.isNotEmpty()) {
                val cgnat = st.wanIp.startsWith("100.") && st.wanIp.split(".").getOrNull(1)
                    ?.toIntOrNull()?.let { it in 64..127 } == true
                findings.add(
                    Finding(
                        "WAN IP",
                        st.wanIp + if (cgnat) " (CGNAT)" else "",
                        if (cgnat) "The carrier gave you no public address; port forwarding and DMZ are useless from outside"
                        else "It is public"
                    )
                )
            }
            if (st.lanClients.isNotEmpty()) {
                findings.add(Finding("Panel clients", st.lanClients, "Only to cross-check names, never as proof of presence"))
            }
        } catch (_: Throwable) {
        }

        Report(
            findings = findings,
            pagesRead = read,
            pagesTried = tried,
            note = if (read == 0) "No page was read — this firmware names the form differently"
            else "pages read from the panel"
        )
    }

    // ------------------------------------------------------------------ leases tool
    private val LEASE_PAGES = listOf(
        "stats" to "dhcpclients", "status" to "dhcpclients", "stats" to "dhcp_lease",
        "status" to "dhcp_clients", "setup" to "dhcp_lease"
    )

    suspend fun leases(): Pair<List<Pair<String, String>>, String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val hit = RouterApi.findPage(listOf("Expires", "Lease", "Hostname"), LEASE_PAGES)
                ?: return@withContext emptyList<Pair<String, String>>() to "Lease page not found"
            val rows = Regex("(?is)<tr[^>]*>(.*?)</tr>").findAll(hit.html).map { it.groupValues[1] }
            val out = ArrayList<Pair<String, String>>()
            for (r in rows) {
                val cells = Regex("(?is)<td[^>]*>(.*?)</td>").findAll(r)
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }.toList()
                if (cells.size < 3) continue
                val mac = cells.firstOrNull { it.matches(Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}")) }
                if (mac == null) continue
                val ip = cells.firstOrNull { it.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) } ?: ""
                val host = cells.firstOrNull { it.isNotEmpty() && it != mac && it != ip } ?: "—"
                val expires = cells.lastOrNull { it.contains("hour", true) || it.contains("Expired", true) } ?: ""
                out.add("$host · $ip" to (mac.uppercase() + if (expires.isNotEmpty()) " · $expires" else ""))
            }
            out to (if (out.isEmpty()) "No table on this page" else "leases in the panel table")
        }

    // -------------------------------------------------------------------- helpers

    private fun rowOf(html: String, label: String): String? {
        var idx = html.indexOf(label, ignoreCase = true)
        while (idx >= 0) {
            val start = html.lastIndexOf("<tr", idx)
            val end = html.indexOf("</tr>", idx)
            if (start in 0 until idx && end > idx) return html.substring(start, end)
            idx = html.indexOf(label, idx + label.length, ignoreCase = true)
        }
        return null
    }

    private fun checks(row: String): List<Boolean> =
        Regex("(?is)<input[^>]*>").findAll(row)
            .filter { it.value.contains("checkbox", true) || !it.value.contains("type=", true) }
            .map { it.value.contains("checked", true) }
            .toList()

    private fun selectedTexts(html: String): List<String> =
        Regex("(?is)<option[^>]*selected[^>]*>(.*?)</option>").findAll(html)
            .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }
            .filter { it.isNotEmpty() }
            .toList()

    private fun checkedNear(html: String, label: String): Boolean? {
        val idx = html.indexOf(label, ignoreCase = true)
        if (idx < 0) return null
        val tail = html.substring(idx, minOf(html.length, idx + 900))
        val input = Regex("(?is)<input[^>]*>").find(tail) ?: return null
        return input.value.contains("checked", true)
    }

    private fun radioEnabledNear(html: String, label: String): Boolean? {
        val idx = html.indexOf(label, ignoreCase = true)
        if (idx < 0) return null
        val tail = html.substring(idx, minOf(html.length, idx + 1200))
        val inputs = Regex("(?is)<input[^>]*>").findAll(tail)
            .filter { it.value.contains("radio", true) }
            .map { it.value.contains("checked", true) }
            .toList()
        if (inputs.isEmpty()) return null
        return inputs.getOrNull(1) ?: inputs.first()
    }
}

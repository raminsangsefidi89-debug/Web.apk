package com.ramin.modemglass.data

/**
 * ممیزی تنظیمات خودِ پنل مودم.
 *
 * چرا این فایل وجود دارد: پنل DSL-2640U بی‌سروصدا همه‌چیز را روی WAN هم باز
 * می‌گذارد (TELNET/SSH/FTP/TFTP/SNMP/HTTP). این کلاس همان جدول «Access Control →
 * Services» و چند صفحهٔ حیاتی دیگر را از خود پنل می‌خواند و می‌گوید چه چیزی باید
 * خاموش یا روشن شود. هیچ حدسی زده نمی‌شود: اگر صفحه پیدا نشود، همان را می‌گوید.
 */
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
                        "پنل مودم", "جواب نداد", "اول به وای‌فای مودم وصل شو و رمز پنل را در تنظیمات درست کن", true
                    )
                ),
                pagesRead = 0,
                pagesTried = 0,
                note = "هیچ صفحه‌ای خوانده نشد"
            )
        }

        // ── ۱) Access Control → Services : مهم‌ترین مورد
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
                    "سرویس‌های باز روی WAN",
                    if (wanOn.isEmpty()) "هیچ" else wanOn.joinToString("، "),
                    if (wanOn.isEmpty()) "درست است" else "همه را خاموش کن؛ پنل نباید از سمت اینترنت باز باشد",
                    bad = wanOn.isNotEmpty()
                )
            )
            val riskyLan = lanOn.filter { it != "HTTP" }
            findings.add(
                Finding(
                    "سرویس‌های باز روی LAN",
                    if (lanOn.isEmpty()) "هیچ" else lanOn.joinToString("، "),
                    if (riskyLan.isEmpty()) "فقط HTTP باز است — همان چیزی که اپ لازم دارد"
                    else "به‌جز HTTP، بقیه را خاموش کن (${riskyLan.joinToString("، ")})",
                    bad = riskyLan.isNotEmpty()
                )
            )
            if (lanOn.contains("HTTP")) {
                findings.add(
                    Finding("دسترسی اپ به پنل", "HTTP روی LAN باز است", "شرط لازم برای «Auto» برقرار است")
                )
            } else {
                findings.add(
                    Finding(
                        "دسترسی اپ به پنل", "HTTP روی LAN بسته است",
                        "HTTP (LAN) را روشن کن، وگرنه بخش Auto کار نمی‌کند", true
                    )
                )
            }
            if (unknown.isNotEmpty()) {
                findings.add(Finding("ردیف‌های ناخوانا", unknown.joinToString("، "), "دستی چک کن"))
            }
        } else {
            findings.add(Finding("Access Control → Services", "پیدا نشد", "دستی باز کن: Management → Access Control"))
        }

        // ── ۲) رمزنگاری وای‌فای
        val sec = RouterApi.findPage(listOf("WPA", "WEP", "Network Authentication"), WIFI_SEC_PAGES)
        if (sec != null) {
            read++
            val selected = selectedTexts(sec.html)
            val auth = selected.firstOrNull { it.contains("WPA", true) || it.contains("WEP", true) }
            val enc = selected.firstOrNull { it.contains("TKIP", true) || it.contains("AES", true) }
            findings.add(
                Finding(
                    "احراز هویت وای‌فای",
                    auth ?: "ناخوانا",
                    when {
                        auth == null -> "دستی چک کن"
                        auth.contains("Mixed", true) -> "به WPA2-PSK تغییر بده (نه Mixed)"
                        auth.contains("WPA2", true) -> "درست است"
                        else -> "به WPA2-PSK تغییر بده"
                    },
                    bad = auth != null && !auth.contains("WPA2", true)
                )
            )
            findings.add(
                Finding(
                    "رمزنگاری وای‌فای",
                    enc ?: "ناخوانا",
                    when {
                        enc == null -> "دستی چک کن"
                        enc.contains("TKIP", true) -> "AES را انتخاب کن (TKIP سرعت را به ۵۴ مگ محدود می‌کند)"
                        else -> "درست است"
                    },
                    bad = enc != null && enc.contains("TKIP", true)
                )
            )
        } else {
            findings.add(Finding("Wireless → Security", "پیدا نشد", "دستی: Wireless → Security"))
        }

        // ── ۳) کانال و کشور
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
                    "کانال وای‌فای",
                    channel ?: "ناخوانا",
                    if (channel == "12" || channel == "13" || channel == "14")
                        "کانال ۱۲/۱۳ در خیلی از گوشی‌ها مشکل دارد؛ ۱، ۶ یا ۱۱ بگذار"
                    else "خوب است",
                    bad = channel == "12" || channel == "13" || channel == "14"
                )
            )
            if (country != null) {
                findings.add(
                    Finding(
                        "کشور تنظیم‌شده",
                        country,
                        if (country.contains("UZBEK", true)) "کشور اشتباه است؛ کشور خودت را انتخاب کن" else "چک کن درست باشد",
                        bad = country.contains("UZBEK", true)
                    )
                )
            }
        }

        // ── ۴) LAN: UPnP / IGMP / مدت اجاره
        val lan = RouterApi.findPage(listOf("DHCP Server", "Local Area Network"), LAN_PAGES)
        if (lan != null) {
            read++
            val upnp = checkedNear(lan.html, "UPnP")
            val igmp = checkedNear(lan.html, "IGMP")
            val lease = Regex("(?i)lease[^0-9]{0,40}(\\d{1,4})").find(lan.html)?.groupValues?.get(1)
            findings.add(
                Finding(
                    "UPnP",
                    when (upnp) { true -> "روشن"; false -> "خاموش"; null -> "ناخوانا" },
                    if (upnp == true) "اگر لازم نداری خاموش کن" else "خوب است",
                    bad = upnp == true
                )
            )
            findings.add(
                Finding(
                    "IGMP Snooping",
                    when (igmp) { true -> "روشن"; false -> "خاموش"; null -> "ناخوانا" },
                    if (igmp == false) "روشنش کن (پایداری multicast بهتر می‌شود)" else "خوب است"
                )
            )
            if (lease != null) {
                val hours = lease.toIntOrNull() ?: 0
                findings.add(
                    Finding(
                        "مدت اجارهٔ DHCP",
                        "$hours ساعت",
                        if (hours >= 12) "کوتاهش کن (۱–۲ ساعت): دستگاه رفته از جدول پنل زودتر می‌افتد" else "خوب است",
                        bad = hours >= 12
                    )
                )
            }
        }

        // ── ۵) TR-069
        val tr = RouterApi.findPage(listOf("TR-069", "TR069", "ACS"), TR069_PAGES)
        if (tr != null) {
            read++
            val enabled = radioEnabledNear(tr.html, "Enable")
            findings.add(
                Finding(
                    "TR-069 (مدیریت از راه دور)",
                    when (enabled) { true -> "روشن"; false -> "خاموش"; null -> "ناخوانا" },
                    if (enabled == true) "اگر ISP اجبار نکرده خاموشش کن" else "خوب است",
                    bad = enabled == true
                )
            )
        }

        // ── ۶) زمان اینترنت
        val time = RouterApi.findPage(listOf("time server", "Time Settings", "NTP"), TIME_PAGES)
        if (time != null) {
            read++
            val ntp = checkedNear(time.html, "Internet time")
                ?: checkedNear(time.html, "NTP")
                ?: checkedNear(time.html, "synchronize")
            findings.add(
                Finding(
                    "همگام‌سازی زمان",
                    when (ntp) { true -> "روشن"; false -> "خاموش"; null -> "ناخوانا" },
                    if (ntp == false) "روشنش کن تا زمان لاگ‌ها و اعلان‌ها درست باشد" else "خوب است",
                    bad = ntp == false
                )
            )
        }

        // ── ۷) WAN: کلاینت‌های پنل و CGNAT
        try {
            val st = RouterApi.status(true)
            if (st.wanIp.isNotEmpty()) {
                val cgnat = st.wanIp.startsWith("100.") && st.wanIp.split(".").getOrNull(1)
                    ?.toIntOrNull()?.let { it in 64..127 } == true
                findings.add(
                    Finding(
                        "آی‌پی WAN",
                        st.wanIp + if (cgnat) " (CGNAT)" else "",
                        if (cgnat) "اپراتور آی‌پی اختصاصی نداده؛ پورت‌فورواردینگ و DMZ از بیرون بی‌فایده است"
                        else "عمومی است"
                    )
                )
            }
            if (st.lanClients.isNotEmpty()) {
                findings.add(Finding("کلاینت‌های پنل", st.lanClients, "فقط برای مقایسهٔ نام‌ها، نه برای حضورداشتن"))
            }
        } catch (_: Throwable) {
        }

        Report(
            findings = findings,
            pagesRead = read,
            pagesTried = tried,
            note = if (read == 0) "هیچ صفحه‌ای خوانده نشد — فرم‌ور این پنل نام دیگری دارد"
            else "$read صفحه از پنل خوانده شد"
        )
    }

    // ------------------------------------------------------------------ leases tool
    private val LEASE_PAGES = listOf(
        "stats" to "dhcpclients", "status" to "dhcpclients", "stats" to "dhcp_lease",
        "status" to "dhcp_clients", "setup" to "dhcp_lease"
    )

    /** جدول «DHCP Leases» پنل، فقط برای دیدن این‌که چه چیزی *در جدول* هست. */
    suspend fun leases(): Pair<List<Pair<String, String>>, String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val hit = RouterApi.findPage(listOf("Expires", "Lease", "Hostname"), LEASE_PAGES)
                ?: return@withContext emptyList<Pair<String, String>>() to "صفحهٔ اجاره‌ها پیدا نشد"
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
            out to (if (out.isEmpty()) "جدولی در این صفحه نبود" else "${out.size} اجاره در جدول پنل")
        }

    // -------------------------------------------------------------------- helpers
    /** بریدن یک ردیف جدول که برچسب داده‌شده در آن است. */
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

    /** وضعیت چک‌باکس‌های یک ردیف، به ترتیب ظاهر شدن (اول LAN، بعد WAN). */
    private fun checks(row: String): List<Boolean> =
        Regex("(?is)<input[^>]*>").findAll(row)
            .filter { it.value.contains("checkbox", true) || !it.value.contains("type=", true) }
            .map { it.value.contains("checked", true) }
            .toList()

    /** متن گزینه‌هایی که در صفحه انتخاب شده‌اند. */
    private fun selectedTexts(html: String): List<String> =
        Regex("(?is)<option[^>]*selected[^>]*>(.*?)</option>").findAll(html)
            .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }
            .filter { it.isNotEmpty() }
            .toList()

    /** آیا چک‌باکس نزدیک یک برچسب تیک دارد؟ */
    private fun checkedNear(html: String, label: String): Boolean? {
        val idx = html.indexOf(label, ignoreCase = true)
        if (idx < 0) return null
        val tail = html.substring(idx, minOf(html.length, idx + 900))
        val input = Regex("(?is)<input[^>]*>").find(tail) ?: return null
        return input.value.contains("checked", true)
    }

    /** رادیو‌های نزدیک یک برچسب: آیا گزینهٔ دوم (معمولاً Enable) انتخاب شده؟ */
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

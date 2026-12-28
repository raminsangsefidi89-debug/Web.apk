package com.ramin.modemglass.data

import java.util.Locale

/** یک دکمهٔ فرمان: چند املای ممکن برای دستور، و میزان خطر. */
data class CliAction(
    val id: String,
    val label: String,
    val group: String,
    val candidates: List<String>,
    val danger: Int = 0,          // ۰ بی‌خطر · ۱ تأیید · ۲ تأیید دوگانه
    val hint: String = ""
)

/**
 * CLI مودم، بدون فرض‌های خوش‌بینانه.
 *
 * فریمور `RU_2.05` یک CLI اختصاصی دارد، نه bash؛ و دستورهایش از نسخه‌ای به
 * نسخهٔ دیگر عوض می‌شوند. پس هر دکمه چند «املا» دارد: اول دستورهایی که قبلاً
 * برای همین دکمه جواب داده‌اند (در [Prefs] ذخیره می‌شوند)، بعد فهرست نامزدها.
 * خروجی هر تلاش خام و بدون دست‌کاری در کنسول می‌آید؛ اگر هیچ‌کدام جواب نداد،
 * همین را صادقانه نشان می‌دهیم و شل آزاد در دسترس است.
 */
object Cli {

    enum class Proto { TELNET, SSH }

    data class Outcome(val command: String, val output: String)

    private var telnet: TelnetClient? = null
    private var ssh: SshClient? = null

    var proto: Proto? = null
        private set

    val isOpen: Boolean
        get() = telnet?.connected == true || ssh?.connected == true

    val transcript: String
        get() = telnet?.log?.toString() ?: ssh?.log?.toString() ?: ""

    // ------------------------------------------------------------- catalog

    val actions: List<CliAction> = listOf(
        // اول از همه: بفهمیم همین فریمور چه دستورهایی دارد
        CliAction("help", "فهرست دستورها (help)", "عیب‌یابی", listOf(
            "help", "?", "menu", "list"
        ), hint = "اول این را بزن؛ دکمه‌های بعدی از خروجی همین یاد می‌گیرند"),

        // خواندنی — بی‌خطر
        CliAction("line", "آمار خط DSL", "خط و اتصال",
            listOf("adsl info", "adsl show", "adsl status", "show adsl", "adsl"),
            hint = "SNR، تضعیف، خطاها، نرخ سینک"),
        CliAction("sync", "وضعیت سینک", "خط و اتصال",
            listOf("adsl stat", "adsl status", "adsl show", "show dsl"),
            hint = "حالت ADSL و شمارندهٔ قطعی"),
        CliAction("uptime", "Uptime و Sysinfo", "خط و اتصال",
            listOf("system info", "sysinfo", "uptime", "system uptime"),

            hint = "چند وقت است روشن است"),
        CliAction("log", "لاگ سیستم", "عیب‌یابی",
            listOf("log show", "system log", "syslog show", "log"),
            hint = "علت واقعی قطعی‌ها"),
        CliAction("arp", "جدول ARP", "عیب‌یابی",
            listOf("arp -a", "arp show", "arp"),
            hint = "چه کسی همین حالا روی شبکه است"),
        CliAction("dhcp", "اجاره‌های DHCP", "عیب‌یابی",
            listOf("dhcp show", "dhcp leases", "lan dhcp show", "dhcp"),
            hint = "همان جدولی که در پنل هست"),
        CliAction("ping", "ping از مودم", "عیب‌یابی",
            listOf("ping 5.200.200.200", "ping 8.8.8.8", "ping 100.111.0.1"),
            hint = "سمت ISP را می‌سنجد، نه Wi-Fi گوشی"),
        CliAction("trace", "traceroute", "عیب‌یابی",
            listOf("traceroute 8.8.8.8", "traceroute 5.200.200.200"),
            hint = "مسیر تا اینترنت"),
        CliAction("dns", "تست DNS", "عیب‌یابی",
            listOf("nslookup google.com", "dns test", "ping google.com"),
            hint = "5.200.200.200 جواب می‌دهد یا نه"),

        // کنترلی — با یک تأیید
        CliAction("pppoe", "وصل مجدد PPPoE", "کنترل", listOf(
            "wan reconnect", "ppp reconnect", "wan restart", "wan up", "wan connect"
        ), danger = 1, hint = "بدون ری‌بوت؛ IP زودتر عوض می‌شود"),
        CliAction("resync", "Resync خط", "کنترل", listOf(
            "adsl resync", "dsl resync", "adsl restart", "adsl connect"
        ), danger = 1, hint = "دوباره سینک شدن خط"),
        CliAction("save", "ذخیرهٔ تنظیمات", "کنترل", listOf(
            "system save", "config save", "system config save", "save"
        ), danger = 1, hint = "تنظیمات در فلش بنشیند"),
        CliAction("wifi_off", "خاموش کردن Wi-Fi", "کنترل", listOf(
            "wlan disable", "wlan radio off", "wifi off", "wl down"
        ), danger = 1, hint = "روشن فقط با LAN"),
        CliAction("wifi_on", "روشن کردن Wi-Fi", "کنترل", listOf(
            "wlan enable", "wlan radio on", "wifi on", "wl up"
        ), danger = 1),

        // خطرناک — دو تأیید
        CliAction("reboot", "ری‌استارت مودم", "خطرناک", listOf(
            "system reboot", "reboot", "restart"
        ), danger = 2, hint = "اتصال چند دقیقه قطع می‌شود"),
        CliAction("factory", "ریست کارخانه", "خطرناک", listOf(
            "system factory", "factory reset", "restore default", "system restore"
        ), danger = 2, hint = "همهٔ تنظیمات پاک می‌شود")
    )

    fun groups(): List<String> = actions.map { it.group }.distinct()

    fun byGroup(group: String): List<CliAction> = actions.filter { it.group == group }

    // ------------------------------------------------------------- session

    @Synchronized
    fun connect(host: String = Tunnel.host()): Proto {
        disconnect()
        val order = when (Prefs.cliProto.lowercase(Locale.US)) {
            "telnet" -> listOf(Proto.TELNET)
            "ssh" -> listOf(Proto.SSH)
            else -> listOf(Proto.TELNET, Proto.SSH)
        }
        var problem = ""
        for (p in order) {
            try {
                when (p) {
                    Proto.TELNET -> {
                        val c = TelnetClient(host, Prefs.telnetPort, Prefs.username, Prefs.password)
                        c.connect()
                        telnet = c
                        proto = p
                        return p
                    }
                    Proto.SSH -> {
                        val c = SshClient(host, Prefs.sshPort, Prefs.username, Prefs.password)
                        c.connect()
                        ssh = c
                        proto = p
                        return p
                    }
                }
            } catch (t: Throwable) {
                problem = t.message ?: t.javaClass.simpleName
            }
        }
        throw IllegalStateException(
            "روی $host نه تلنت (${Prefs.telnetPort}) جواب داد نه SSH (${Prefs.sshPort})" +
                if (problem.isEmpty()) "" else " — $problem"
        )
    }

    @Synchronized
    fun ensureOpen(host: String = Tunnel.host()): Proto = if (isOpen) proto ?: Proto.TELNET else connect(host)

    @Synchronized
    fun run(command: String): String {
        telnet?.let { return it.run(command) }
        ssh?.let { return it.run(command) }
        throw IllegalStateException("جلسه باز نیست")
    }

    @Synchronized
    fun disconnect() {
        try {
            telnet?.close()
        } catch (_: Throwable) {
        }
        try {
            ssh?.close()
        } catch (_: Throwable) {
        }
        telnet = null
        ssh = null
        proto = null
    }

    // ------------------------------------------------------------- learning

    /**
     * یک دکمه را اجرا می‌کند: اول املای یادگرفته‌شده، بعد نامزدها به ترتیب،
     * و اولین خروجی «معنادار» را نگه می‌دارد. آنچه واقعاً کار کرد ذخیره می‌شود.
     */
    fun runAction(action: CliAction, host: String = Tunnel.host()): Outcome {
        ensureOpen(host)
        val saved = Prefs.cliBinding(action.id)
        if (saved.isNotEmpty()) {
            val out = try {
                run(saved)
            } catch (_: Throwable) {
                ""
            }
            if (score(out) > 0) return Outcome(saved, out)
        }
        var bestCommand = ""
        var bestOutput = ""
        var bestScore = -1
        for (candidate in action.candidates) {
            val out = run(candidate)
            val s = score(out)
            if (s > bestScore) {
                bestScore = s
                bestCommand = candidate
                bestOutput = out
                if (s >= 3) break
            }
        }
        if (bestCommand.isNotEmpty() && bestScore > 0) Prefs.setCliBinding(action.id, bestCommand)
        return Outcome(bestCommand, bestOutput)
    }

    /** ۰ = هیچ/خطای واضح · ۱ = چیزی آمد ولی کوتاه · ۳ = خروجی واقعی */
    private fun score(out: String): Int {
        val text = out.trim()
        if (text.isEmpty()) return 0
        val low = text.lowercase(Locale.US)
        val failure = listOf(
            "invalid", "unknown command", "unrecognized", "syntax error",
            "not found", "no such", "bad command", "illegal", "% error", "usage:"
        )
        if (failure.any { low.contains(it) }) return 0
        return if (text.length > 24) 3 else 1
    }
}

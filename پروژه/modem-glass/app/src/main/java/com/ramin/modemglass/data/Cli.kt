package com.ramin.modemglass.data

import java.util.Locale

/** One CLI button: several possible spellings, plus how dangerous it is. */
data class CliAction(
    val id: String,
    val label: String,
    val group: String,
    val candidates: List<String>,
    val danger: Int = 0,          // 0 safe · 1 needs confirmation · 2 needs two confirmations
    val hint: String = ""
)

/**
 * The modem answers on telnet as **BCM96338 ADSL Router** — a Broadcom CLI, not a D-Link
 * shell. Everything here comes from the 40 commands its own `help` printed:
 *
 * `adsl atm brctl cat ddns df dumpcfg echo ifconfig kill arp defaultgateway dhcpserver
 *  dns lan passwd ppp remoteaccess restoredefault route save swversion wan ping ps pwd
 *  macaddr dumpcfg2 clearpsi siproxd sntp sysinfo tftp wlctl logout reboot help ?`
 *
 * Nothing is invented. Where a command takes sub-commands we do not know yet, the bare
 * command is run first: the router prints its own usage text, and that text is offered as
 * tappable chips. Whatever really worked is remembered per button.
 */
object Cli {

    enum class Proto { TELNET, SSH }

    data class Outcome(val command: String, val output: String)

    const val GROUP_LINE = "Line & sync"
    const val GROUP_DIAG = "Diagnostics"
    const val GROUP_CONTROL = "Control"
    const val GROUP_DANGER = "Danger zone"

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
        // ---- line & sync -------------------------------------------------
        CliAction("adsl_stats", "DSL line stats", GROUP_LINE,
            listOf("adsl stats", "adsl ntr", "adsl performance", "adsl"),
            hint = "SNR, attenuation, errors, sync rate"),
        CliAction("adsl_conn", "DSL connection state", GROUP_LINE,
            listOf("adsl connection", "adsl stats", "adsl"),
            hint = "Up/down, current mode"),
        CliAction("sysinfo", "Sysinfo / uptime", GROUP_LINE,
            listOf("sysinfo"),
            hint = "Uptime, RAM, load average"),
        CliAction("swversion", "Firmware version", GROUP_LINE,
            listOf("swversion", "cat /proc/version"),
            hint = "Build and software revision"),

        // ---- diagnostics -------------------------------------------------
        CliAction("arp", "ARP table", GROUP_DIAG,
            listOf("arp show", "arp"),
            hint = "Every device the modem currently sees"),
        CliAction("dhcp_conf", "DHCP config & names", GROUP_DIAG,
            listOf("cat /etc/udhcpd.conf", "cat /var/udhcpd.conf"),
            hint = "Pool, static leases and hostnames"),
        CliAction("leases", "DHCP leases file", GROUP_DIAG,
            listOf("cat /var/udhcpd/udhcpd.leases", "cat /var/lib/misc/udhcpd.leases",
                "cat /var/run/udhcpd.leases", "cat /etc/udhcpd.leases"),
            hint = "Which name the modem handed out"),
        CliAction("ifconfig", "Interfaces", GROUP_DIAG,
            listOf("ifconfig", "ifconfig br0"),
            hint = "br0, ppp0, wl0 addresses"),
        CliAction("route", "Routing table", GROUP_DIAG,
            listOf("route", "route -n", "defaultgateway"),
            hint = "Default gateway the modem knows"),
        CliAction("ping", "Ping from the modem", GROUP_DIAG,
            listOf("ping 5.200.200.200", "ping 8.8.8.8"),
            hint = "Tests the ISP side, not your Wi-Fi"),
        CliAction("ps", "Processes", GROUP_DIAG,
            listOf("ps"),
            hint = "Shows which DHCP server really runs"),
        CliAction("df", "Flash usage", GROUP_DIAG,
            listOf("df"),
            hint = "Free space on the router"),
        CliAction("messages", "System messages", GROUP_DIAG,
            listOf("cat /var/log/messages", "cat /tmp/messages", "cat /var/adm/messages"),
            hint = "Raw log — there is no `log` command on this build"),
        CliAction("wlctl_status", "Wi-Fi status", GROUP_DIAG,
            listOf("wlctl status", "wlctl bss_info", "wlctl"),
            hint = "Radio state, SSID, channel"),
        CliAction("wlctl_clients", "Wi-Fi clients", GROUP_DIAG,
            listOf("wlctl scan", "wlctl bss_info", "wlctl clients"),
            hint = "What the radio sees"),
        CliAction("macaddr", "Modem MAC addresses", GROUP_DIAG,
            listOf("macaddr", "cat /proc/mac_addr"),
            hint = "LAN/WAN/Wi-Fi hardware addresses"),
        CliAction("brctl", "Bridge members", GROUP_DIAG,
            listOf("brctl show", "brctl"),
            hint = "Which ports are in br0"),

        // ---- control -----------------------------------------------------
        CliAction("save", "Save config to flash", GROUP_CONTROL,
            listOf("save"), danger = 1,
            hint = "Make changes survive a reboot"),
        CliAction("adsl_start", "Restart DSL sync", GROUP_CONTROL,
            listOf("adsl start", "adsl stop"), danger = 1,
            hint = "Re-trains the line; a few seconds offline"),
        CliAction("ppp_status", "PPP / WAN usage", GROUP_CONTROL,
            listOf("ppp", "wan"),
            hint = "Shows the real sub-commands of ppp and wan"),
        CliAction("wlctl_on", "Wi-Fi radio on", GROUP_CONTROL,
            listOf("wlctl radio on", "wlctl up", "wlctl radio 1"), danger = 1,
            hint = "Safe to run — it turns Wi-Fi back on"),
        CliAction("sntp", "Sync clock (SNTP)", GROUP_CONTROL,
            listOf("sntp", "sntp -p"), danger = 1,
            hint = "Correct time in logs"),

        // ---- danger ------------------------------------------------------
        CliAction("wlctl_off", "Wi-Fi radio off", GROUP_DANGER,
            listOf("wlctl radio off", "wlctl down", "wlctl radio 0"), danger = 2,
            hint = "Kills your own Wi-Fi link — Ethernet cable needed to undo"),
        CliAction("reboot", "Reboot modem", GROUP_DANGER,
            listOf("reboot"), danger = 2,
            hint = "Connection drops for a few minutes"),
        CliAction("restoredefault", "Factory reset", GROUP_DANGER,
            listOf("restoredefault"), danger = 2,
            hint = "Erases every setting"),
        CliAction("radio_test", "Wi-Fi radio off → on test", GROUP_DANGER,
            listOf("wlctl radio off", "wlctl radio on"), danger = 2,
            hint = "Turns the radio off, then back on immediately. This may drop your own link"),
        CliAction("clearpsi", "Clear persistent config", GROUP_DANGER,
            listOf("clearpsi"), danger = 2,
            hint = "Wipes saved config on this Broadcom CLI")
    )

    /** Read-only command discovery, in the order it runs. */
    val discovery: List<String> = listOf(
        "help",
        "swversion",
        "sysinfo",
        "ps",
        "df",
        "adsl",
        "wan",
        "ppp",
        "dhcpserver",
        "lan",
        "atm",
        "sntp",
        "wlctl",
        "macaddr",
        "defaultgateway",
        "brctl show",
        "ifconfig",
        "route",
        "arp show",
        "cat /etc/udhcpd.conf",
        "cat /var/udhcpd/udhcpd.leases",
        "cat /var/lib/misc/udhcpd.leases",
        "cat /var/log/messages",
        "cat /proc/leds",
        "cat /proc/led",
        "cat /proc/bcm963xx/leds",
        "wlctl led"
    )

    fun groups(): List<String> = listOf(GROUP_LINE, GROUP_DIAG, GROUP_CONTROL, GROUP_DANGER)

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
            "No answer on $host — telnet ${Prefs.telnetPort} and SSH ${Prefs.sshPort} are both closed" +
                if (problem.isEmpty()) "" else " ($problem)"
        )
    }

    @Synchronized
    fun ensureOpen(host: String = Tunnel.host()): Proto =
        if (isOpen) proto ?: Proto.TELNET else connect(host)

    @Synchronized
    fun run(command: String): String {
        telnet?.let { return it.run(command) }
        ssh?.let { return it.run(command) }
        throw IllegalStateException("Session is not open")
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
     * Runs a button: the spelling we already learned first, then the candidates in order,
     * keeping the first one whose output looks like a real answer. That spelling is stored.
     */
    fun runAction(action: CliAction, host: String = Tunnel.host()): Outcome {
        if (action.id == "radio_test") return radioTest(host)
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

    /**
     * The honest maximum: switch the radio off, switch it straight back on, and report exactly
     * what the router printed for both. If the first command kills our own session we say so
     * instead of pretending the radio came back.
     */
    fun radioTest(host: String = Tunnel.host()): Outcome {
        ensureOpen(host)
        val off = try {
            run("wlctl radio off")
        } catch (t: Throwable) {
            return Outcome("wlctl radio off", "[error] " + (t.message ?: "no answer"))
        }
        try {
            Thread.sleep(2500)
        } catch (_: Throwable) {
        }
        val on = try {
            if (!isOpen) connect(host)
            run("wlctl radio on")
        } catch (t: Throwable) {
            "[error] " + (t.message ?: "could not restore the radio — switch it on from the panel")
        }
        return Outcome(
            "wlctl radio off → on",
            "off:\n" + off.trim() + "\n\non (restored):\n" + on.trim()
        )
    }

    /** 0 = nothing or a clear failure · 1 = something short came back · 3 = real output */
    private fun score(out: String): Int {
        val text = out.trim()
        if (text.isEmpty()) return 0
        val low = text.lowercase(Locale.US)
        val failure = listOf(
            "invalid", "unknown command", "unrecognized", "syntax error", "not found",
            "no such", "bad command", "illegal", "% error", "usage:", "can't", "cannot"
        )
        if (failure.any { low.contains(it) }) return 0
        return if (text.length > 24) 3 else 1
    }
}

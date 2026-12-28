package com.ramin.modemglass.screens

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Backups
import com.ramin.modemglass.data.NetScan
import com.ramin.modemglass.data.NetTools
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.SpeedTest
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.animateIn
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.pageHeader
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.qr
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.icon

class ToolsScreen(context: Context) : Screen(context) {

    private lateinit var downValue: TextView
    private lateinit var upValue: TextView
    private lateinit var pingValue: TextView
    private lateinit var speedProgress: ProgressLineView
    private lateinit var speedNote: TextView
    private lateinit var lastMacLabel: TextView
    private lateinit var backupLabel: TextView

    init {
        build()
    }

    private fun build() {
        content.addView(pageHeader("Tools", "Toolbox, MAC scan, panel actions and backup"))
        content.addView(vspace(16))

        content.addView(sectionHeader("Toolbox · ${com.ramin.modemglass.data.Toolkit.count()} tools"))
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_tools,
            title = "Full toolbox",
            subtitle = "Network, MAC, IP, security, devices and the panel — all real, all here",
            accent = Palette.ACCENT
        ) { context.startActivity(Intent(context, ToolboxActivity::class.java)) })
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_router,
            title = "Panel control without a browser",
            subtitle = "The same real modem form requests + backup from the panel",
            accent = Palette.AMBER
        ) { context.startActivity(Intent(context, ActionsActivity::class.java)) })
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_ping,
            title = "Tunnel and CLI",
            subtitle = "Talk to the modem over telnet/SSH — through a tunnel too, without opening the panel",
            accent = Palette.GREEN
        ) { context.startActivity(Intent(context, TunnelActivity::class.java)) })
        content.addView(vspace(16))

        content.addView(sectionHeader("Speed test"))
        content.addView(vspace(9))
        content.addView(speedCard())
        content.addView(vspace(16))

        content.addView(sectionHeader("Live connection"))
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_wifi,
            title = "Connection details",
            subtitle = "Wi-Fi, VPN, radio, network and DHCP lease — no dashes",
            accent = Palette.GREEN
        ) { context.startActivity(Intent(context, ConnectionActivity::class.java)) })
        content.addView(vspace(16))

        content.addView(sectionHeader("Modem actions without the browser"))
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_power,
            title = "Auto panel actions",
            subtitle = "Reboot, Wi-Fi, WPS, DHCP and every real form found on the panel",
            accent = Palette.AMBER
        ) { context.startActivity(Intent(context, ActionsActivity::class.java)) })
        content.addView(vspace(9))
        content.addView(actionLink(
            icon = R.drawable.ic_lock,
            title = "Credentials & security",
            subtitle = "Encrypted login, auto-fill and app lock",
            accent = Palette.ACCENT_2
        ) { context.startActivity(Intent(context, SettingsActivity::class.java)) })
        content.addView(vspace(16))

        content.addView(sectionHeader("Scan a MAC from a screen"))
        content.addView(vspace(9))
        content.addView(scannerCard())
        content.addView(vspace(16))

        content.addView(sectionHeader("Backup & restore"))
        content.addView(vspace(9))
        content.addView(backupCard())
        content.addView(vspace(16))

        content.addView(sectionHeader("Wi-Fi sharing"))
        content.addView(vspace(9))
        content.addView(wifiCard())
        content.addView(vspace(16))

        content.addView(sectionHeader("Diagnostics"))
        content.addView(vspace(9))
        content.addView(diagCard())
        content.addView(vspace(20))

        content.children().forEachIndexed { i, v -> v.animateIn(delay = 45L * i.coerceAtMost(7), offsetDp = 12f) }
    }

    private fun speedCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.ACCENT)
        val metrics = row {
            fun metric(title: String, accent: Int): TextView {
                addView(column {
                    addView(label(title, 10.5f, Palette.INK2))
                    addView(vspace(6))
                    val v = label("—", 20f, accent, medium = true)
                    addView(v)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                return (getChildAt(childCount - 1) as LinearLayout).getChildAt(2) as TextView
            }
            downValue = metric("Download", Palette.ACCENT)
            upValue = metric("Upload", Palette.GREEN)
            pingValue = metric("Ping", Palette.AMBER)
        }
        card.addView(metrics)
        card.addView(vspace(12))
        speedProgress = progressLine(0f, Palette.ACCENT)
        card.addView(speedProgress)
        card.addView(vspace(12))
        card.addView(fullButton("Run speed test", R.drawable.ic_speed) { runSpeedTest() })
        card.addView(vspace(8))
        speedNote = label("Measures download and upload against live endpoints.", 10.5f, Palette.INK2)
        card.addView(speedNote)
        return card
    }

    private fun scannerCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.GREEN)
        card.addView(row {
            addView(iconCircle(R.drawable.ic_scan, 38f, Palette.GREEN, Palette.GREEN))
            addView(hspace(12))
            addView(column {
                addView(label("Camera → MAC → clipboard", 13f, Palette.INK, medium = true))
                addView(vspace(4))
                lastMacLabel = label(
                    Prefs.lastMac.ifEmpty { "Point the camera at any MAC address on a screen." },
                    11f, Palette.INK2
                )
                addView(lastMacLabel)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(12))
        card.addView(fullButton("Open camera scanner", R.drawable.ic_scan) {
            context.startActivity(Intent(context, ScannerActivity::class.java))
        })
        return card
    }

    private fun backupCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.ACCENT_2)
        val list = Backups.list(context)
        backupLabel = label(
            if (list.isEmpty()) "No backup yet. Settings can be saved and restored."
            else "${list.size} backups · ${list.first().prettySize} latest · ${list.first().prettyDate}",
            11f, Palette.INK2
        )
        card.addView(row {
            addView(iconCircle(R.drawable.ic_share, 38f, Palette.ACCENT_2, Palette.ACCENT_2))
            addView(hspace(12))
            addView(column {
                addView(label("Real backups, up to 20 MB each", 13f, Palette.INK, medium = true))
                addView(vspace(4))
                addView(backupLabel)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(12))
        card.addView(fullButton("Manage backups", R.drawable.ic_share) {
            context.startActivity(Intent(context, BackupActivity::class.java))
        })
        return card
    }

    private fun wifiCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.AMBER)
        card.addView(label("Share your Wi-Fi without typing", 13f, Palette.INK, medium = true))
        card.addView(vspace(4))
        card.addView(label(
            "Reads the key of the network this phone is on (root), or uses the password you save — then draws a real scannable code.",
            11f, Palette.INK2
        ))
        card.addView(vspace(12))
        card.addView(fullButton("Open Wi-Fi QR & password", R.drawable.ic_qr) {
            context.startActivity(Intent(context, WifiQrActivity::class.java))
        })
        return card
    }

    private fun diagCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.ACCENT)
        val host = textInput("Host or IP", Prefs.routerUrl.removePrefix("http://"))
        card.addView(host)
        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("Ping", R.drawable.ic_ping, accent = false) {
                runPing(host.text.toString().ifEmpty { "192.168.1.1" })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("DNS", R.drawable.ic_globe, accent = false) {
                runDns(host.text.toString().ifEmpty { "example.com" })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Ports", R.drawable.ic_tools, accent = false) {
                runPorts(host.text.toString().ifEmpty { "192.168.1.1" })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(10))
        card.addView(label("Ping, DNS resolution and a quick port check on the LAN.", 10.5f, Palette.INK2))
        return card
    }

    private fun actionLink(icon: Int, title: String, subtitle: String, accent: Int, onClick: () -> Unit): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 14f, accent = accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(icon, 38f, accent, accent))
        card.addView(hspace(12))
        card.addView(column {
            addView(label(title, 13f, Palette.INK, medium = true))
            addView(vspace(4))
            addView(label(subtitle, 10.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chevron = ImageView(context)
        chevron.setImageResource(R.drawable.ic_chevron)
        chevron.setColorFilter(Palette.INK3)
        card.addView(chevron, LinearLayout.LayoutParams(dp(16f), dp(16f)))
        card.tapFx()
        card.setOnClickOnce { onClick() }
        return card
    }

    private fun runSpeedTest() {
        launchJob {
            downValue.text = "…"
            upValue.text = "…"
            pingValue.text = "…"
            speedNote.text = "Testing download…"
            speedProgress.setProgress(0.08f)
            val (down, dErr) = SpeedTest.download { p -> speedProgress.setProgress((p * 0.6f).toFloat()) }
            downValue.text = if (dErr.isEmpty()) "%.1f Mbps".format(down) else "—"
            speedNote.text = if (dErr.isEmpty()) "Testing upload…" else dErr
            speedProgress.setProgress(0.7f)
            val (up, uErr) = SpeedTest.upload { p -> speedProgress.setProgress((0.6f + p * 0.3f).toFloat()) }
            upValue.text = if (uErr.isEmpty()) "%.1f Mbps".format(up) else "—"
            val ping = NetTools.ping("1.1.1.1", 3)
            pingValue.text = "%.0f ms".format(ping.avgMs)
            speedProgress.setProgress(1f)
            speedNote.text = if (dErr.isEmpty() && uErr.isEmpty())
                "Measured just now · ping ${"%.0f".format(ping.avgMs)} ms"
            else "Some endpoints were unreachable; values may be partial."
        }
    }

    private fun showWifiQr() {
        val box = column { }
        box.addView(label("Wi-Fi QR", 16f, Palette.INK).apply { typeBold() })
        box.addView(vspace(6))
        val ssid = Prefs.wifiSsid.ifEmpty { "MyWiFi" }
        val pass = Prefs.wifiPass
        val payload = "WIFI:T:WPA;S:$ssid;P:$pass;;"
        val bmp = qr(payload, dp(220f))
        if (bmp != null) {
            val iv = ImageView(context)
            iv.setImageBitmap(bmp)
            box.addView(iv, LinearLayout.LayoutParams(dp(220f), dp(220f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            box.addView(vspace(10))
            box.addView(label("Scan with any phone camera to join “$ssid”.", 11f, Palette.INK2))
            box.addView(vspace(10))
            box.addView(fullButton("Copy Wi-Fi details", R.drawable.ic_copy) {
                copyToClipboard("WiFi", "Network: $ssid\nPassword: $pass")
            })
        } else {
            box.addView(label("Set the SSID and password in Settings first.", 12f, Palette.INK2))
        }
        Sheets.show(context, box)
    }

    private fun runPing(host: String) {
        launchJob {
            val r = NetTools.ping(host, 4)
            Sheets.show(context, column {
                addView(label("Ping $host", 16f, Palette.INK).apply { typeBold() })
                addView(vspace(8))
                addView(label("${r.received}/${r.sent} replies · avg ${"%.1f".format(r.avgMs)} ms", 12f, Palette.ACCENT))
                addView(vspace(10))
                addView(label(r.output.take(800), 10.5f, Palette.INK2))
            })
        }
    }

    private fun runDns(host: String) {
        launchJob {
            val list = NetTools.dnsLookup(host)
            Sheets.show(context, column {
                addView(label("DNS: $host", 16f, Palette.INK).apply { typeBold() })
                addView(vspace(10))
                if (list.isEmpty()) {
                    addView(label("No answer from the resolver.", 12f, Palette.RED))
                } else {
                    list.take(8).forEachIndexed { i, ip ->
                        addView(label("$ip", 12.5f, Palette.INK))
                        if (i < list.size - 1) addView(vspace(6))
                    }
                }
            })
        }
    }

    private fun runPorts(host: String) {
        launchJob {
            Sheets.show(context, column {
                addView(label("Checking $host…", 14f, Palette.INK2))
            })
            val r = NetTools.portScan(host)
            Sheets.show(context, column {
                addView(label("Open ports on $host", 16f, Palette.INK).apply { typeBold() })
                addView(vspace(10))
                if (r.open.isEmpty()) addView(label("No common port answered.", 12f, Palette.INK2))
                else {
                    addView(label(r.open.joinToString(", "), 13f, Palette.GREEN))
                    addView(vspace(8))
                    addView(label("These services answer on this host.", 10.5f, Palette.INK2))
                }
            })
        }
    }

    private fun LinearLayout.children(): List<View> = (0 until childCount).map { getChildAt(it) }
}

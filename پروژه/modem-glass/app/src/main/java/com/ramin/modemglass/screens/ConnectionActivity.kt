package com.ramin.modemglass.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.ramin.modemglass.R
import com.ramin.modemglass.data.NetInfo
import com.ramin.modemglass.data.isKnown
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Connection / Wi-Fi / Network / DHCP details, read live from the phone.
 *
 * Every row is real data: a row whose value is unknown is not rendered at all and a
 * group without any known row disappears completely, so the screen never shows “-”.
 */
class ConnectionActivity : GlassActivity() {

    private lateinit var host: LinearLayout
    private lateinit var status: TextView
    private var last: NetInfo.Conn? = null

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            refresh()
        } else {
            status.text = "Location permission denied — SSID, BSSID and width stay hidden."
            status.setTextColor(Palette.AMBER)
        }
    }

    override fun title(): String = "Connection"
    override fun subtitle(): String = "Live Wi-Fi, radio and DHCP details"

    override fun build() {
        content.removeAllViews()
        host = column { }
        content.addView(host)
        content.addView(vspace(12))

        content.addView(row {
            addView(fullButton("Refresh", R.drawable.ic_refresh) { refresh() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Copy all", R.drawable.ic_copy, accent = false) { copyAll() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(vspace(10))
        status = label("", 10.5f, Palette.INK3)
        content.addView(status)
        refresh()
    }

    private fun refresh() {
        uiScope.launch {
            status.text = "Reading the connection…"
            status.setTextColor(Palette.INK3)
            val info = NetInfo.collect(this@ConnectionActivity)
            last = info
            render(info)
            status.text = "Updated " + SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            status.setTextColor(Palette.INK3)
        }
    }

    private fun render(info: NetInfo.Conn) {
        host.removeAllViews()

        // ── summary
        val wifiState = when (info.wifiConnected) {
            true -> if (info.vpnActive) "Wi-Fi · VPN" else "Wi-Fi"
            false -> "No Wi-Fi"
            null -> null
        }
        val summary = ArrayList<Pair<String, String>>()
        if (wifiState.isKnown()) summary.add("Connection" to wifiState!!)
        if (info.vpnActive) summary.add("VPN" to ("Active: " + (info.vpnInterface ?: "tunnel")))
        info.linkText?.let { summary.add("Link speed" to it) }
        info.standard?.let { summary.add("Standard" to it) }
        info.signalText?.let { summary.add("Signal" to it) }
        if (summary.isNotEmpty()) {
            host.addView(summaryCard(info, summary))
            host.addView(vspace(16))
        }

        // ── Wi-Fi
        val wifi = ArrayList<Pair<String, String>>()
        when (info.wifiConnected) {
            true -> wifi.add("Status" to "Connected")
            false -> wifi.add("Status" to "Not connected")
            else -> Unit
        }
        wifi.add("VPN" to if (info.vpnActive) "Active: " + (info.vpnInterface ?: "tunnel") else "Inactive")
        info.linkText?.let { wifi.add("Link speed" to it) }
        info.ip?.let { wifi.add("IP address" to it) }
        addGroup("Wi-Fi", wifi)

        // ── Network
        val net = ArrayList<Pair<String, String>>()
        info.ssid?.takeIf { it.isKnown() }?.let { net.add("Network (SSID)" to it) }
        info.bssid?.takeIf { it.isKnown() }?.let { net.add("BSSID" to it) }
        info.linkText?.let { net.add("Link speed" to it) }
        info.signalText?.let { net.add("Signal strength" to it) }
        info.frequencyText?.let { net.add("Frequency" to it) }
        info.widthText?.let { net.add("Width" to it) }
        info.channelText?.let { net.add("Channel" to it) }
        info.standard?.let { net.add("Standard" to it) }
        info.security?.let { net.add("Security" to it) }
        info.band?.let { net.add("Band" to it) }
        info.neighborsText?.let { net.add("Nearby" to it) }
        addGroup("Network", net)

        // ── DHCP
        val dhcp = ArrayList<Pair<String, String>>()
        info.dhcpServer?.let { dhcp.add("DHCP Server" to it) }
        info.leaseText?.let { dhcp.add("DHCP lease duration" to it) }
        info.gateway?.let { dhcp.add("Gateway" to it) }
        info.netmask?.let { dhcp.add("Subnet mask" to it) }
        info.dns1?.let { dhcp.add("DNS1" to it) }
        info.dns2?.let { d2 -> if (d2 != info.dns1) dhcp.add("DNS2" to d2) }
        info.ip?.let { dhcp.add("IP address" to it) }
        info.gatewayMac?.let { dhcp.add("Gateway MAC" to it) }
        info.prefix?.let { dhcp.add("Subnet range" to it) }
        addGroup("DHCP", dhcp)

        // ── this phone
        val phone = ArrayList<Pair<String, String>>()
        info.ip?.let { phone.add("IP address" to it) }
        info.netmask?.let { phone.add("Netmask" to it) }
        info.deviceMac?.let { phone.add("Phone MAC" to it) }
        info.hostname?.let { phone.add("Hostname" to it) }
        info.mtuText?.let { phone.add("MTU" to it) }
        info.ipv6?.let { phone.add("IPv6" to it) }
        addGroup("This phone", phone)

        // ── internet
        val internet = ArrayList<Pair<String, String>>()
        info.publicIp?.let { internet.add("Public IP" to it) }
        info.gatewayPingText?.let { internet.add("Gateway latency" to it) }
        info.dnsText?.let { internet.add("DNS lookup" to it) }
        addGroup("Internet", internet)

        val locationGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!locationGranted) {
            host.addView(vspace(14))
            val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.AMBER)
            card.addView(label("SSID and BSSID are hidden by Android", 12.5f, Palette.INK).apply { typeBold() })
            card.addView(vspace(5))
            card.addView(label(
                "Grant the location permission once and the real network name, BSSID and channel width appear here.",
                11f, Palette.INK2
            ))
            card.addView(vspace(10))
            card.addView(fullButton("Allow and read them", R.drawable.ic_lock) {
                askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            })
            host.addView(card)
        }
    }

    private fun summaryCard(info: NetInfo.Conn, rows: List<Pair<String, String>>): LinearLayout {
        val card = glassCard(radiusDp = 26f, padDp = 16f, accent = Palette.GREEN)
        card.addView(row {
            addView(iconCircle(R.drawable.ic_wifi, 40f, Palette.GREEN, Palette.GREEN))
            addView(hspace(12))
            addView(column {
                val head = label(
                    if (info.wifiConnected == true) "Wi-Fi" else "Connection",
                    15f, Palette.INK
                )
                head.typeface = typeBold()
                addView(head)
                addView(vspace(4))
                val bits = listOfNotNull(info.linkText, info.standard, info.signalText)
                addView(label(bits.joinToString(" · ").ifEmpty { "Details below" }, 11f, Palette.INK2))
                if (info.vpnActive) {
                    addView(vspace(6))
                    val chip = label(
                        "VPN " + (info.vpnInterface ?: "active"),
                        9.5f, Palette.ACCENT, medium = true
                    )
                    chip.background = GlassDrawable(context, 11f, Palette.ACCENT)
                    chip.setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
                    addView(chip)
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(12))
        card.addView(hairline())
        card.addView(vspace(12))
        rows.forEachIndexed { i, (k, v) ->
            card.addView(keyValueRow(k, v))
            if (i < rows.size - 1) card.addView(vspace(8))
        }
        return card
    }

    /** Adds a titled group; nothing is added when every value is unknown. */
    private fun addGroup(title: String, rows: List<Pair<String, String>>) {
        val known = rows.filter { it.second.isKnown() }
        if (known.isEmpty()) return
        host.addView(sectionHeader(title))
        host.addView(vspace(9))
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = accentFor(title))
        known.forEachIndexed { i, (k, v) ->
            card.addView(keyValueRow(k, v))
            if (i < known.size - 1) {
                card.addView(vspace(9))
                card.addView(hairline())
                card.addView(vspace(9))
            }
        }
        host.addView(card)
        host.addView(vspace(16))
    }

    private fun accentFor(title: String): Int = when (title) {
        "Wi-Fi" -> Palette.ACCENT
        "Network" -> Palette.ACCENT_2
        "DHCP" -> Palette.AMBER
        "Internet" -> Palette.GREEN
        else -> Palette.ACCENT_2
    }

    private fun copyAll() {
        val info = last ?: return
        val text = buildString {
            appendLine("Connection")
            info.linkText?.let { appendLine("Link speed: $it") }
            info.standard?.let { appendLine("Standard: $it") }
            info.signalText?.let { appendLine("Signal: $it") }
            appendLine()
            appendLine("Network")
            info.ssid?.let { appendLine("SSID: $it") }
            info.bssid?.let { appendLine("BSSID: $it") }
            info.frequencyText?.let { appendLine("Frequency: $it") }
            info.channelText?.let { appendLine("Channel: $it") }
            info.widthText?.let { appendLine("Width: $it") }
            appendLine()
            appendLine("DHCP")
            info.dhcpServer?.let { appendLine("DHCP Server: $it") }
            info.leaseText?.let { appendLine("Lease: $it") }
            info.gateway?.let { appendLine("Gateway: $it") }
            info.netmask?.let { appendLine("Subnet: $it") }
            info.dns1?.let { appendLine("DNS1: $it") }
            info.ip?.let { appendLine("IP: $it") }
            info.gatewayMac?.let { appendLine("Gateway MAC: $it") }
            info.security?.let { appendLine("Security: $it") }
            info.neighborsText?.let { appendLine("Nearby: $it") }
            info.deviceMac?.let { appendLine("Phone MAC: $it") }
            info.hostname?.let { appendLine("Hostname: $it") }
            info.mtuText?.let { appendLine("MTU: $it") }
            info.ipv6?.let { appendLine("IPv6: $it") }
            info.publicIp?.let { appendLine("Public IP: $it") }
        }
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Connection", text))
            status.text = "Copied the connection details."
            status.setTextColor(Palette.GREEN)
        } catch (_: Throwable) {
            status.text = "Could not copy."
            status.setTextColor(Palette.RED)
        }
    }
}

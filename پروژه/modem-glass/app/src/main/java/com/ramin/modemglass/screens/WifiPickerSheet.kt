package com.ramin.modemglass.screens

import android.Manifest
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.WifiSecrets
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

/**
 * Picks the modem by choosing the Wi-Fi it belongs to. The list is the phone's own
 * scan result with a refresh button, so the name never has to contain "dlink".
 */
object WifiPickerSheet {

    data class Net(val ssid: String, val level: Int, val secured: Boolean, val current: Boolean)

    fun show(context: Context, cancelable: Boolean = true, onPicked: (String) -> Unit = {}): Dialog {
        val box = context.column { }
        val header = context.label("Choose your modem", 18f, Palette.INK).apply { typeface = typeBold() }
        box.addView(header)
        box.addView(context.vspace(5))
        val hint = context.label(
            "Pick the Wi-Fi your modem creates. The name is whatever your network is called — nothing is assumed.",
            10.5f, Palette.INK2
        )
        box.addView(hint)
        box.addView(context.vspace(12))

        val listHost = context.column { }
        box.addView(listHost)
        box.addView(context.vspace(10))

        var dialog: Dialog? = null
        var rescan: () -> Unit = {}
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        /** Android hides Wi-Fi names without location/neighbour permission — ask once. */
        fun ensurePermissions() {
            if (hasWifiPermission(context)) return
            val act = context as? android.app.Activity ?: return
            val perms = if (android.os.Build.VERSION.SDK_INT >= 33) {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, "android.permission.NEARBY_WIFI_DEVICES")
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            androidx.core.app.ActivityCompat.requestPermissions(act, perms, 77)
        }

        fun render(nets: List<Net>) {
            listHost.removeAllViews()
            if (nets.isEmpty()) {
                val card = context.glassCard(radiusDp = 18f, padDp = 14f, accent = Palette.AMBER)
                card.addView(context.label("No Wi-Fi found yet", 12.5f, Palette.INK).apply { typeface = typeBold() })
                card.addView(context.vspace(4))
                card.addView(context.label(
                    if (hasWifiPermission(context))
                        "Turn on Wi-Fi, then tap Refresh. Nothing else is needed."
                    else
                        "Android hides Wi-Fi names until location permission is allowed — tap Allow, then Refresh.",
                    10.5f, Palette.INK2
                ))
                card.addView(context.vspace(10))
                val allow = context.label(
                    if (hasWifiPermission(context)) "Refresh" else "Allow and refresh",
                    12f, Palette.INK, medium = true
                )
                allow.setPadding(context.dp(16f), context.dp(10f), context.dp(16f), context.dp(10f))
                allow.background = com.ramin.modemglass.ui.GlassDrawable(context, 14f, Palette.ACCENT)
                allow.tapFx()
                allow.setOnClickListener {
                    ensurePermissions()
                    rescan()
                }
                card.addView(allow)
                listHost.addView(card)
                return
            }
            nets.forEach { net ->
                val accent = if (net.current) Palette.GREEN else Palette.ACCENT_2
                val card = context.glassCard(radiusDp = 18f, padDp = 13f, accent = accent, vertical = false)
                card.addView(context.iconCircle(R.drawable.ic_wifi, 36f, accent, accent))
                card.addView(context.hspace(11))
                card.addView(context.column {
                    val name = context.label(net.ssid, 13f, Palette.INK).apply { typeface = typeBold() }
                    addView(name)
                    addView(context.vspace(3))
                    val bits = buildString {
                        append(if (net.secured) "Secured" else "Open")
                        append(" · ")
                        append(signalText(net.level))
                        if (net.current) append(" · connected now")
                    }
                    addView(context.label(bits, 10f, Palette.INK2))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                card.tapFx()
                card.setOnClickListener {
                    Prefs.modemSsid = net.ssid
                    Prefs.modemModel = net.ssid
                    // the modem usually serves the panel on the gateway we already know
                    dialog?.dismiss()
                    onPicked(net.ssid)
                }
                listHost.addView(card)
                listHost.addView(context.vspace(8))
            }
        }

        fun scan() {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val results = if (granted) {
                try {
                    @Suppress("DEPRECATION")
                    wm?.scanResults.orEmpty()
                } catch (_: Throwable) {
                    emptyList()
                }
            } else emptyList()

            val current = currentSsid(context)

            val nets = LinkedHashMap<String, Net>()
            for (r in results) {
                val ssid = r.SSID?.trim().orEmpty()
                if (ssid.isEmpty() || ssid == "<unknown ssid>") continue
                val secured = r.capabilities?.contains("WPA") == true || r.capabilities?.contains("WEP") == true
                val prev = nets[ssid]
                if (prev == null || r.level > prev.level) {
                    nets[ssid] = Net(ssid, r.level, secured, ssid == current)
                }
            }
            if (current.isNotEmpty() && !nets.containsKey(current)) {
                nets[current] = Net(current, -50, true, true)
            }
            val sorted = nets.values.sortedWith(
                compareByDescending<Net> { it.current }.thenByDescending { it.level }
            )
            render(sorted)
            hint.text = if (sorted.isEmpty())
                "Tap Refresh once Wi-Fi and location are on."
            else
                "Tap the network your modem creates. Saved on this phone and changeable later in Settings."
            try {
                @Suppress("DEPRECATION")
                wm?.startScan()
            } catch (_: Throwable) {
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                scan()
            }
        }
        try {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Throwable) {
        }

        val controls = context.row { }
        val refresh = context.label("Refresh", 12f, Palette.INK, medium = true)
        refresh.setPadding(context.dp(16f), context.dp(10f), context.dp(16f), context.dp(10f))
        refresh.background = com.ramin.modemglass.ui.GlassDrawable(context, 14f, Palette.ACCENT)
        refresh.tapFx()
        refresh.setOnClickListener { scan() }
        controls.addView(refresh)
        controls.addView(context.hspace(10))
        val manual = context.label("Type a name", 12f, Palette.INK2, medium = true)
        manual.setPadding(context.dp(16f), context.dp(10f), context.dp(16f), context.dp(10f))
        manual.background = com.ramin.modemglass.ui.GlassDrawable(context, 14f, Palette.ACCENT_2)
        manual.tapFx()
        manual.setOnClickListener {
            dialog?.dismiss()
            onPicked(Prefs.modemSsid.ifEmpty { "My modem" })
        }
        controls.addView(manual)
        box.addView(controls)

        if (cancelable) {
            box.addView(context.vspace(6))
            val cancel = context.label("Cancel", 11.5f, Palette.INK3, medium = true)
            cancel.setPadding(context.dp(4f), context.dp(8f), context.dp(4f), 0)
            cancel.tapFx()
            cancel.setOnClickListener { dialog?.dismiss() }
            box.addView(cancel)
        }

        rescan = { scan() }
        ensurePermissions()
        scan()
        dialog = Sheets.show(context, box)
        if (!cancelable) {
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
        }
        dialog.setOnDismissListener {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
        }
        return dialog
    }

    private fun signalText(level: Int): String {
        val pct = ((level + 100) * 2).coerceIn(0, 100)
        return "$pct% · $level dBm"
    }

    private fun hasWifiPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine) return false
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val near = ContextCompat.checkSelfPermission(context, "android.permission.NEARBY_WIFI_DEVICES")
            if (near != PackageManager.PERMISSION_GRANTED) return false
        }
        return true
    }

    /** The connected SSID, from every source Android exposes — never "<unknown ssid>". */
    fun currentSsid(context: Context): String {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val fromWifi = try { wm?.connectionInfo?.ssid } catch (_: Throwable) { null }
        val sources = listOf(
            fromWifi,
            try { WifiSecrets.currentSsid(context) } catch (_: Throwable) { null },
            Prefs.wifiSsid,
            Prefs.modemSsid
        )
        for (raw in sources) {
            if (raw == null) continue
            val clean = raw.replace("\"", "").trim()
            if (clean.isNotEmpty() && !clean.contains("unknown", true) && clean != "<unknown ssid>") return clean
        }
        return ""
    }

    fun currentName(): String = Prefs.modemSsid.ifEmpty { Prefs.modemModel }.ifEmpty { "D-Link DSL-2640U" }

    fun savedLabel(): String = WifiSecrets.currentSsid(com.ramin.modemglass.App.instance)
}

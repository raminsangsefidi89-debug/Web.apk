package com.ramin.modemglass.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Device
import com.ramin.modemglass.data.DeviceKind
import com.ramin.modemglass.data.DeviceStore
import com.ramin.modemglass.data.WatchService
import com.ramin.modemglass.data.NetScan
import com.ramin.modemglass.data.NetTools
import com.ramin.modemglass.data.Oui
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.alpha
import com.ramin.modemglass.ui.animateIn
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.pageHeader
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.typeMedium
import com.ramin.modemglass.ui.vspace
import com.ramin.modemglass.ui.hspace

class DevicesScreen(context: Context, private val onOpenRouter: () -> Unit) : Screen(context) {

    private lateinit var listHost: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var subtitle: TextView
    private lateinit var progress: View
    private lateinit var watchLine: TextView
    private lateinit var feedHost: LinearLayout
    private var selfIp: String = ""

    private var collecting = false

    init {
        build()
        startCollectors()
        refresh()
    }

    private fun startCollectors() {
        if (collecting) return
        collecting = true
        launchJob { Repo.devices.collect { renderList(it) } }
        launchJob { Repo.scanProgress.collect { progress.visibility = if (it > 0f && it < 1f) View.VISIBLE else View.GONE } }
        launchJob { DeviceStore.events.collect { renderFeed(it) } }
        launchJob { DeviceStore.lastCheckAt.collect { refreshWatchLine(it) } }
        launchJob { DeviceStore.records.collect { refreshWatchLine(DeviceStore.lastCheckAt.value) } }
    }

    override fun onShow() {
        startCollectors()
        refresh()
    }

    private fun build() {
        val refreshBtn = iconCircle(R.drawable.ic_refresh, 38f, Palette.INK, Palette.ACCENT)
        refreshBtn.setOnClickOnce { refresh() }
        content.addView(
            pageHeader("Connected devices", "Live from the modem's DHCP table", action = refreshBtn)
        )
        content.addView(vspace(4))
        subtitle = label("Scanning…", 11.5f, Palette.INK2)
        content.addView(subtitle)
        content.addView(vspace(12))

        countLabel = label("0 devices online", 12.5f, Palette.INK, medium = true)
        val summary = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.GREEN)
        summary.addView(row {
            addView(iconCircle(R.drawable.ic_devices, 36f, Palette.GREEN, Palette.GREEN))
            addView(hspace(12))
            addView(column {
                addView(countLabel)
                addView(vspace(4))
                addView(label("Tap any device for details, rename and diagnostics", 11f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(summary)
        content.addView(vspace(10))

        watchLine = label("", 10.5f, Palette.INK3)
        content.addView(watchLine)
        content.addView(vspace(10))

        progress = progressLine(0f, Palette.GREEN)
        progress.visibility = View.GONE
        content.addView(progress)
        content.addView(vspace(10))

        content.addView(fullButton("Scan the network now", R.drawable.ic_scan) { scanNetwork() })
        content.addView(vspace(18))

        content.addView(sectionHeader("Devices"))
        content.addView(vspace(9))

        listHost = column { }
        content.addView(listHost)
        content.addView(vspace(18))

        content.addView(sectionHeader("Recent activity"))
        content.addView(vspace(9))
        feedHost = column { }
        content.addView(feedHost)
        content.addView(vspace(18))

        content.addView(sectionHeader("This phone"))
        content.addView(vspace(9))
        content.addView(thisPhoneCard())
    }

    private fun refreshWatchLine(lastCheck: Long) {
        if (!::watchLine.isInitialized) return
        val online = DeviceStore.onlineCount()
        val whenText = if (lastCheck > 0)
            android.text.format.DateFormat.format("HH:mm:ss", lastCheck).toString() else "—"
        watchLine.text = when {
            WatchService.running ->
                "Watching in the background · $online online · last check $whenText"
            Prefs.watchAlways ->
                "Starting the background watcher…"
            else ->
                "Background watching is off (Settings → Always watch in the background)"
        }
        watchLine.setTextColor(if (WatchService.running) Palette.GREEN else Palette.INK3)
        countLabel.text = "$online devices online"
    }

    private fun renderFeed(list: List<DeviceStore.Event>) {
        if (!::feedHost.isInitialized) return
        feedHost.removeAllViews()
        if (list.isEmpty()) {
            val empty = glassCard(radiusDp = 18f, padDp = 14f)
            empty.addView(label("No joins or leaves recorded yet.", 11f, Palette.INK2))
            feedHost.addView(empty)
            return
        }
        for (e in list.take(8)) {
            val color = when (e.kind) {
                DeviceStore.Event.Kind.JOINED -> Palette.GREEN
                DeviceStore.Event.Kind.NEW -> Palette.AMBER
                DeviceStore.Event.Kind.LEFT -> Palette.RED
            }
            val card = glassCard(radiusDp = 16f, padDp = 12f, accent = color, vertical = false)
            card.addView(dot(color, 8f))
            card.addView(hspace(10))
            card.addView(column {
                val head = label(e.label.ifEmpty { e.ip }, 12f, Palette.INK)
                head.typeface = typeMedium()
                addView(head)
                addView(vspace(3))
                val what = when (e.kind) {
                    DeviceStore.Event.Kind.JOINED -> "joined"
                    DeviceStore.Event.Kind.NEW -> "first time seen"
                    else -> "left"
                }
                addView(label("$what · ${e.ip} · " +
                    android.text.format.DateFormat.format("HH:mm:ss", e.at), 9.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.tapFx()
            card.setOnClickListener {
                copy(e.ip)
            }
            feedHost.addView(card)
            feedHost.addView(vspace(7))
        }
    }

    private fun thisPhoneCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT)
        val net = NetScan.currentNet(context)
        selfIp = net?.ip ?: "—"
        val gateway = com.ramin.modemglass.data.Gateway.cached()?.ip ?: net?.gateway ?: "—"
        card.addView(row {
            addView(iconCircle(R.drawable.ic_person, 34f, Palette.ACCENT, Palette.ACCENT))
            addView(hspace(12))
            addView(column {
                addView(label("این دستگاه: $selfIp", 12.5f, Palette.INK, medium = true))
                addView(vspace(4))
                addView(label("دروازهٔ شبکه: $gateway", 11f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        return card
    }

    /**
     * فقط دستگاه‌هایی که همین حالا جواب داده‌اند. دستگاهی که قطع شود از فهرست
     * حذف می‌شود (نه اینکه با نقطه‌ی خاکستری بماند).
     */
    private fun renderList(list: List<Device>) {
        if (!::listHost.isInitialized) return
        val live = list.filter { it.online }
        countLabel.text = "${live.size} دستگاه آنلاین"
        val last = Prefs.lastScanAt
        subtitle.text = if (last > 0)
            "آخرین بررسی " + android.text.format.DateFormat.format("HH:mm", last) + " · ${live.size} دستگاه"
        else "هنوز بررسی نشده"

        listHost.removeAllViews()
        if (live.isEmpty()) {
            val empty = glassCard(radiusDp = 20f, padDp = 18f)
            empty.addView(label("چیزی روی این وای‌فای جواب نداد. «همین حالا اسکن کن» را بزن.", 12f, Palette.INK2))
            listHost.addView(empty)
            return
        }
        // گوشی خودمان همیشه اول فهرست است و برچسب «این دستگاه» دارد
        val sorted = live.sortedWith(
            compareByDescending<Device> { Repo.isSelf(it) }.thenBy { Repo.ipNum(it.ip) }
        )
        sorted.forEachIndexed { i, d ->
            listHost.addView(deviceCard(d))
            if (i < sorted.size - 1) listHost.addView(vspace(9))
        }
        listHost.animateIn(delay = 30, offsetDp = 10f)
    }

    /** Custom name → discovered name → vendor → a readable IP based label. */
    private fun displayName(d: Device, vendor: String): String {
        val custom = Prefs.deviceNames[d.mac.uppercase()]
        if (!custom.isNullOrBlank()) return custom
        if (d.name.isNotBlank()) return d.name
        if (vendor.isNotBlank()) return vendor
        val last = d.ip.substringAfterLast('.', "")
        return if (last.isNotEmpty()) "Device .$last" else "Device"
    }

    private fun deviceCard(d: Device): LinearLayout {
        val accent = accentFor(d)
        val card = glassCard(radiusDp = 20f, padDp = 14f, accent = accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(iconFor(d), 40f, accent, accent))
        card.addView(hspace(12))
        val col = column {
            val vendor = d.vendor.ifBlank { Oui.vendorFor(d.mac) }
            val name = if (Repo.isSelf(d)) "این دستگاه" else displayName(d, vendor)
            val titleRow = row { }
            titleRow.addView(label(name, 13.5f, Palette.INK, medium = true))
            if (Repo.isSelf(d)) {
                titleRow.addView(hspace(8))
                val tag = label("این دستگاه", 8.5f, Palette.CANVAS, medium = true)
                tag.setBackgroundColor(Palette.GREEN)
                tag.setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
                titleRow.addView(tag)
            }
            addView(titleRow)
            addView(vspace(4))
            val line = buildString {
                append(d.ip)
                if (vendor.isNotBlank() && !name.contains(vendor, true)) append(" · ").append(vendor)
            }
            addView(label(line, 10.5f, Palette.INK2))
            if (d.mac.isNotEmpty()) {
                addView(vspace(2))
                addView(label(d.mac.uppercase(), 9.5f, Palette.INK3))
            }
        }
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val badge = dot(if (d.online) Palette.GREEN else Palette.INK3, 8f)
        card.addView(badge)
        card.tapFx()
        card.setOnClickOnce { showSheet(d) }
        return card
    }

    private fun accentFor(d: Device): Int = when (d.kind) {
        DeviceKind.ROUTER -> Palette.AMBER
        DeviceKind.PHONE -> Palette.ACCENT
        DeviceKind.LAPTOP -> Palette.ACCENT_2
        DeviceKind.TV -> Palette.GREEN
        DeviceKind.IOT -> 0xFF63E6BE.toInt()
        DeviceKind.PRINTER -> 0xFFB0A6FF.toInt()
        DeviceKind.CONSOLE -> 0xFFFF8FA3.toInt()
        else -> Palette.INK2
    }

    private fun iconFor(d: Device): Int = when (d.kind) {
        DeviceKind.ROUTER -> R.drawable.ic_router
        DeviceKind.PHONE -> R.drawable.ic_person
        DeviceKind.LAPTOP -> R.drawable.ic_devices
        DeviceKind.TV -> R.drawable.ic_globe
        DeviceKind.IOT -> R.drawable.ic_wifi
        DeviceKind.PRINTER -> R.drawable.ic_copy
        DeviceKind.CONSOLE -> R.drawable.ic_speed
        else -> R.drawable.ic_devices
    }

    private fun showSheet(d: Device) {
        val box = column { }
        val name = if (Repo.isSelf(d)) "این دستگاه" else displayName(d, d.vendor.ifBlank { Oui.vendorFor(d.mac) })
        box.addView(label(name, 17f, Palette.INK).apply { typeface = typeBold() })
        box.addView(vspace(6))
        box.addView(label(if (d.mac.isEmpty()) d.ip else "${d.ip} · ${d.mac.uppercase()}", 11.5f, Palette.INK2))
        box.addView(vspace(3))
        val vendor = d.vendor.ifBlank { Oui.vendorFor(d.mac) }
        if (vendor.isNotBlank()) {
            box.addView(label(vendor, 11f, Palette.INK2))
        }
        box.addView(vspace(12))

        val nameInput = textInput("Custom name", Prefs.deviceNames[d.mac.uppercase()] ?: "")
        box.addView(nameInput)
        box.addView(vspace(10))

        val dialogRef = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Save name", R.drawable.ic_check, accent = true) {
                Prefs.renameDevice(d.mac.uppercase(), nameInput.text.toString().trim())
                dialogRef[0]?.dismiss()
                renderList(Repo.devices.value)
                toast("Name saved")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Copy MAC", R.drawable.ic_copy, accent = false) {
                copy(d.mac.uppercase())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        box.addView(vspace(9))
        box.addView(row {
            addView(fullButton("Ping", R.drawable.ic_ping, accent = false) {
                dialogRef[0]?.dismiss()
                pingDevice(d)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Open panel", R.drawable.ic_router, accent = true) {
                dialogRef[0]?.dismiss()
                onOpenRouter()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        box.addView(vspace(8))
        box.addView(label("The modem's own web panel stays the safest place to change router-side rules.", 10.5f, Palette.INK2))

        dialogRef[0] = Sheets.show(context, box)
    }

    private fun copy(value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("MAC", value))
        toast("Copied: $value")
    }

    private fun pingDevice(d: Device) {
        launchJob {
            toast("Pinging ${d.ip}…")
            val r = NetTools.ping(d.ip, 3)
            Sheets.show(context, column {
                addView(label("Ping ${d.ip}", 16f, Palette.INK).apply { typeface = typeBold() })
                addView(vspace(10))
                addView(label("${r.received}/${r.sent} replies · avg ${"%.1f".format(r.avgMs)} ms", 12.5f, Palette.ACCENT))
                addView(vspace(10))
                addView(label(r.output.take(600), 10.5f, Palette.INK2))
            })
        }
    }

    private fun scanNetwork() {
        launchJob {
            toast("Scanning every address on this Wi-Fi…")
            Repo.deepScan()
            renderList(Repo.devices.value)
        }
    }

    private fun refresh() {
        launchJob {
            subtitle.text = "Reading the modem table, then scanning this Wi-Fi…"
            Repo.ensureDevices(force = true)
            renderList(Repo.devices.value)
        }
    }
}

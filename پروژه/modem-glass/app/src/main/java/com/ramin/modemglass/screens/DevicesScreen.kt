package com.ramin.modemglass.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Device
import com.ramin.modemglass.data.DeviceKind
import com.ramin.modemglass.data.DeviceStore
import com.ramin.modemglass.data.NetScan
import com.ramin.modemglass.data.NetTools
import com.ramin.modemglass.data.Oui
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.data.WatchService
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.RadarSweepView
import com.ramin.modemglass.ui.RingAvatarView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.animateIn
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.pageHeader
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.typeMedium
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * صفحهٔ دستگاه‌ها — فقط «همین حالا».
 *
 * قانون این صفحه: هر ردیفی که اینجا هست، در همین اسکن جواب داده است. دستگاهی که
 * خاموش/قطع شود از این فهرست حذف می‌شود، حتی اگر در جدول اجارهٔ DHCP مودم
 * هنوز چند ساعت مانده باشد. هر دستگاه یک حلقهٔ دایره‌ای دارد که هنگام اسکن
 * می‌چرخد، لحظهٔ پیداشدن پالس می‌زند و بعد «زنده» می‌ماند.
 */
class DevicesScreen(context: Context, private val onOpenRouter: () -> Unit) : Screen(context) {

    private lateinit var gridHost: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var stepLabel: TextView
    private lateinit var lastLabel: TextView
    private lateinit var radar: RadarSweepView
    private lateinit var radarStage: FrameLayout
    private lateinit var radarText: TextView
    private lateinit var progress: View
    private lateinit var feedHost: LinearLayout
    private lateinit var watchLine: TextView

    private val rings = HashMap<String, RingAvatarView>()
    private var collecting = false
    private var autoLoop: Job? = null

    init {
        build()
        startCollectors()
        refresh(force = true)
    }

    // ------------------------------------------------------------------ collectors
    private fun startCollectors() {
        if (collecting) return
        collecting = true
        launchJob { Repo.devices.collect { renderGrid(it) } }
        launchJob {
            Repo.scanning.collect { on ->
                radar.glow = if (on) 1f else 0f
                radarStage.visibility = if (on) View.VISIBLE else View.GONE
                progress.visibility = if (on) View.VISIBLE else View.GONE
                if (on) scanButtonSpin(true) else scanButtonSpin(false)
            }
        }
        launchJob {
            Repo.scanProgress.collect { p ->
                (progress as? com.ramin.modemglass.ui.ProgressLineView)?.setProgress(p)
            }
        }
        launchJob {
            Repo.scanStep.collect { text ->
                stepLabel.text = text
                stepLabel.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            }
        }
        launchJob { DeviceStore.events.collect { renderFeed(it) } }
        launchJob { DeviceStore.lastCheckAt.collect { refreshWatchLine(it) } }
    }

    override fun onShow() {
        startCollectors()
        refresh(force = false)
        startAutoLoop()
    }

    override fun onHide() {
        autoLoop?.cancel()
        autoLoop = null
        super.onHide()
    }

    /** در حالت «فقط وقتی این صفحه باز است» هر ۲۰ ثانیه یک اسکن تازه. */
    private fun startAutoLoop() {
        autoLoop?.cancel()
        if (!Prefs.watchOnlyForeground) return
        autoLoop = uiScope.launch {
            while (isActive) {
                delay(20_000L)
                if (!Repo.scanning.value) Repo.liveScan()
            }
        }
    }

    // ----------------------------------------------------------------------- build
    private lateinit var scanBtn: View
    private var scanningShown = false

    private fun build() {
        scanBtn = iconCircle(R.drawable.ic_scan, 40f, Palette.INK, Palette.GREEN)
        scanBtn.setOnClickOnce { refresh(force = true) }

        content.addView(pageHeader("دستگاه‌ها", "فقط دستگاه‌هایی که همین لحظه جواب می‌دهند", action = scanBtn))
        content.addView(vspace(10))

        // ── کارت خلاصه
        val summary = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.GREEN)
        countLabel = label("۰ دستگاه زنده", 15f, Palette.INK, medium = true)
        stepLabel = label("", 10.5f, Palette.INK2)
        stepLabel.visibility = View.GONE
        summary.addView(row {
            addView(iconCircle(R.drawable.ic_devices, 38f, Palette.GREEN, Palette.GREEN))
            addView(hspace(12))
            addView(column {
                addView(countLabel)
                addView(vspace(5))
                addView(stepLabel)
                addView(label("با قطع‌شدن هر دستگاه، کارتش همین‌جا حذف می‌شود", 10.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(summary)
        content.addView(vspace(10))

        // ── صحنهٔ رادار (فقط هنگام اسکن)
        radarStage = FrameLayout(context)
        radarStage.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(170f)
        )
        radar = RadarSweepView(context)
        radar.accent = Palette.GREEN
        radar.glow = 0f
        radarStage.addView(radar, FrameLayout.LayoutParams(-1, -1))
        radarText = label("جاروب شبکه…", 11.5f, Palette.INK2, medium = true, gravity = Gravity.CENTER)
        radarStage.addView(
            radarText,
            FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        )
        radarStage.visibility = View.GONE
        content.addView(radarStage)
        content.addView(vspace(8))

        progress = progressLine(0f, Palette.GREEN)
        progress.visibility = View.GONE
        content.addView(progress)
        content.addView(vspace(10))

        content.addView(fullButton("همین حالا اسکن کن", R.drawable.ic_scan) { refresh(force = true) })
        content.addView(vspace(8))
        lastLabel = label("", 10.5f, Palette.INK3)
        content.addView(lastLabel)
        content.addView(vspace(6))
        watchLine = label("", 10f, Palette.INK3)
        content.addView(watchLine)
        content.addView(vspace(16))

        content.addView(sectionHeader("شبکهٔ من"))
        content.addView(vspace(10))
        gridHost = column { }
        content.addView(gridHost)
        content.addView(vspace(18))

        content.addView(sectionHeader("رفت‌وآمد اخیر"))
        content.addView(vspace(9))
        feedHost = column { }
        content.addView(feedHost)
        content.addView(vspace(18))

        content.addView(sectionHeader("این گوشی"))
        content.addView(vspace(9))
        content.addView(thisPhoneCard())
    }

    private fun scanButtonSpin(on: Boolean) {
        if (scanningShown == on) return
        scanningShown = on
        scanBtn.animate().rotationBy(if (on) 360f else 0f).setDuration(700).start()
    }

    // ---------------------------------------------------------------------- device grid
    private fun renderGrid(list: List<Device>) {
        if (!::gridHost.isInitialized) return
        val live = list.filter { it.online }
            .sortedWith(compareByDescending<Device> { Repo.isSelf(it) }.thenBy { Repo.ipNum(it.ip) })

        countLabel.text = if (live.isEmpty()) "هیچ دستگاهی جواب نداد" else "${live.size} دستگاه زنده"
        radarText.text = if (Repo.scanning.value) "جاروب شبکه… ${live.size} پیدا شد" else "${live.size} دستگاه"
        val last = Prefs.lastScanAt
        lastLabel.text = if (last > 0)
            "آخرین اسکن " + android.text.format.DateFormat.format("HH:mm:ss", last)
        else "هنوز اسکن نشده"

        // حلقه‌های دستگاه‌هایی که رفتند پاک می‌شوند
        val liveKeys = live.map { keyOf(it) }.toHashSet()
        rings.keys.retainAll(liveKeys)

        gridHost.removeAllViews()
        if (live.isEmpty()) {
            val empty = glassCard(radiusDp = 20f, padDp = 18f)
            empty.addView(label(
                "چیزی روی این وای‌فای جواب نداد. «همین حالا اسکن کن» را بزن — " +
                    "فقط دستگاهی که پینگ یا پورتش جواب بدهد اینجا می‌آید.",
                12f, Palette.INK2
            ))
            gridHost.addView(empty)
            return
        }

        var i = 0
        while (i < live.size) {
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val cellA = deviceCell(live[i])
            rowView.addView(cellA, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (i + 1 < live.size) {
                rowView.addView(hspace(10))
                val cellB = deviceCell(live[i + 1])
                rowView.addView(cellB, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                rowView.addView(hspace(10))
                rowView.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            }
            gridHost.addView(rowView)
            gridHost.addView(vspace(10))
            i += 2
        }
        gridHost.animateIn(delay = 20, offsetDp = 8f)
    }

    private fun deviceCell(d: Device): View {
        val accent = accentFor(d)
        val key = keyOf(d)
        val cell = column { }
        cell.gravity = Gravity.CENTER_HORIZONTAL

        val ringView = RingAvatarView(context)
        ringView.accent = accent
        ringView.selfDevice = Repo.isSelf(d)
        val name = if (Repo.isSelf(d)) "این دستگاه" else displayName(d, d.vendor.ifBlank { Oui.vendorFor(d.mac) })
        ringView.bind(iconFor(d), letterFor(name))
        ringView.scanning = Repo.scanning.value
        val known = rings[key]
        if (known != null) {
            // همان دستگاه قبلی: حلقه‌اش را نگه می‌داریم، دوباره از صفر شروع نمی‌شود
            ringView.scanning = false
        } else {
            ringView.markLive(withPulse = true)
        }
        rings[key] = ringView
        cell.addView(ringView, LinearLayout.LayoutParams(dp(96f), dp(96f)))

        cell.addView(vspace(7))
        val title = label(name, 12f, Palette.INK, medium = true, gravity = Gravity.CENTER)
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        cell.addView(title)
        cell.addView(vspace(3))
        cell.addView(label(d.ip, 10f, Palette.INK2, gravity = Gravity.CENTER))
        val vendor = d.vendor.ifBlank { Oui.vendorFor(d.mac) }
        if (vendor.isNotBlank() && !name.contains(vendor, true)) {
            cell.addView(vspace(2))
            val v = label(vendor, 9f, Palette.INK3, gravity = Gravity.CENTER)
            v.maxLines = 1
            v.ellipsize = android.text.TextUtils.TruncateAt.END
            cell.addView(v)
        }
        cell.isClickable = true
        cell.tapFx()
        cell.setOnClickOnce { showSheet(d) }
        return cell
    }

    private fun keyOf(d: Device): String = if (d.mac.isNotEmpty()) d.mac else d.ip

    private fun letterFor(name: String): String =
        if (name.isBlank()) "" else name.trim().take(1).uppercase()

    private fun displayName(d: Device, vendor: String): String {
        val custom = Prefs.deviceNames[d.mac.uppercase()]
        if (!custom.isNullOrBlank()) return custom
        if (d.name.isNotBlank()) return d.name
        if (vendor.isNotBlank()) return vendor
        val last = d.ip.substringAfterLast('.', "")
        return if (last.isNotEmpty()) "دستگاه .$last" else "دستگاه"
    }

    private fun accentFor(d: Device): Int = when {
        Repo.isSelf(d) -> Palette.INK
        else -> when (d.kind) {
            DeviceKind.ROUTER -> Palette.AMBER
            DeviceKind.PHONE -> Palette.ACCENT
            DeviceKind.LAPTOP -> Palette.ACCENT_2
            DeviceKind.TV -> Palette.GREEN
            DeviceKind.IOT -> 0xFF63E6BE.toInt()
            DeviceKind.PRINTER -> 0xFFB0A6FF.toInt()
            DeviceKind.CONSOLE -> 0xFFFF8FA3.toInt()
            else -> Palette.INK2
        }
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

    // ------------------------------------------------------------------------- feed
    private fun refreshWatchLine(lastCheck: Long) {
        if (!::watchLine.isInitialized) return
        val whenText = if (lastCheck > 0)
            android.text.format.DateFormat.format("HH:mm:ss", lastCheck).toString() else "—"
        watchLine.text = when {
            Prefs.watchOnlyForeground -> "پایش فقط تا وقتی این صفحه باز است · $whenText"
            WatchService.running -> "پایش در پس‌زمینه روشن است · $whenText"
            else -> "پایش پس‌زمینه خاموش است"
        }
        watchLine.setTextColor(if (WatchService.running || Prefs.watchOnlyForeground) Palette.GREEN else Palette.INK3)
    }

    private fun renderFeed(list: List<DeviceStore.Event>) {
        if (!::feedHost.isInitialized) return
        feedHost.removeAllViews()
        if (list.isEmpty()) {
            val empty = glassCard(radiusDp = 18f, padDp = 14f)
            empty.addView(label("هنوز ورود/خروجی ثبت نشده.", 11f, Palette.INK2))
            feedHost.addView(empty)
            return
        }
        for (e in list.take(6)) {
            val color = when (e.kind) {
                DeviceStore.Event.Kind.JOINED -> Palette.GREEN
                DeviceStore.Event.Kind.NEW -> Palette.AMBER
                DeviceStore.Event.Kind.LEFT -> Palette.RED
            }
            val card = glassCard(radiusDp = 16f, padDp = 12f, accent = color, vertical = false)
            card.gravity = Gravity.CENTER_VERTICAL
            card.addView(dot(color, 8f))
            card.addView(hspace(10))
            card.addView(column {
                val head = label(e.label.ifEmpty { e.ip }, 12f, Palette.INK)
                head.typeface = typeMedium()
                addView(head)
                addView(vspace(3))
                val what = when (e.kind) {
                    DeviceStore.Event.Kind.JOINED -> "وصل شد"
                    DeviceStore.Event.Kind.NEW -> "بار اول دیده شد"
                    else -> "قطع شد"
                }
                addView(label("$what · ${e.ip} · " +
                    android.text.format.DateFormat.format("HH:mm:ss", e.at), 9.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            feedHost.addView(card)
            feedHost.addView(vspace(7))
        }
    }

    private fun thisPhoneCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT)
        val net = NetScan.currentNet(context)
        val selfIp = net?.ip ?: "—"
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

    // ------------------------------------------------------------------------ sheet
    private fun showSheet(d: Device) {
        val box = column { }
        val name = if (Repo.isSelf(d)) "این دستگاه" else displayName(d, d.vendor.ifBlank { Oui.vendorFor(d.mac) })
        box.addView(label(name, 17f, Palette.INK).apply { typeface = typeBold() })
        box.addView(vspace(6))
        box.addView(label(if (d.mac.isEmpty()) d.ip else "${d.ip} · ${d.mac.uppercase()}", 11.5f, Palette.INK2))
        val vendor = d.vendor.ifBlank { Oui.vendorFor(d.mac) }
        if (vendor.isNotBlank()) {
            box.addView(vspace(3))
            box.addView(label(vendor, 11f, Palette.INK2))
        }
        val seen = Repo.seenAt.value[d.ip]
        if (seen != null) {
            box.addView(vspace(3))
            box.addView(label(
                "آخرین پاسخ واقعی: " + android.text.format.DateFormat.format("HH:mm:ss", seen),
                10.5f, Palette.GREEN
            ))
        }
        box.addView(vspace(12))

        val nameInput = textInput("نام دلخواه", Prefs.deviceNames[d.mac.uppercase()] ?: "")
        box.addView(nameInput)
        box.addView(vspace(10))

        val dialogRef = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("ذخیرهٔ نام", R.drawable.ic_check, accent = true) {
                Prefs.renameDevice(d.mac.uppercase(), nameInput.text.toString().trim())
                dialogRef[0]?.dismiss()
                renderGrid(Repo.devices.value)
                toast("نام ذخیره شد")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("کپی MAC", R.drawable.ic_copy, accent = false) {
                copy(d.mac.uppercase())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        box.addView(vspace(9))
        box.addView(row {
            addView(fullButton("پینگ", R.drawable.ic_ping, accent = false) {
                dialogRef[0]?.dismiss()
                pingDevice(d)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("پنل مودم", R.drawable.ic_router, accent = true) {
                dialogRef[0]?.dismiss()
                onOpenRouter()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        box.addView(vspace(8))
        box.addView(label(
            "این دستگاه در همین اسکن جواب داده است. با قطع شدن، از فهرست حذف می‌شود.",
            10.5f, Palette.INK2
        ))
        dialogRef[0] = Sheets.show(context, box)
    }

    private fun copy(value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("MAC", value))
        toast("کپی شد: $value")
    }

    private fun pingDevice(d: Device) {
        launchJob {
            toast("پینگ ${d.ip}…")
            val r = NetTools.ping(d.ip, 3)
            Sheets.show(context, column {
                addView(label("پینگ ${d.ip}", 16f, Palette.INK).apply { typeface = typeBold() })
                addView(vspace(10))
                addView(label("${r.received}/${r.sent} پاسخ · میانگین ${"%.1f".format(r.avgMs)} ms", 12.5f, Palette.ACCENT))
                addView(vspace(10))
                addView(label(r.output.take(600), 10.5f, Palette.INK2))
            })
        }
    }

    // ------------------------------------------------------------------------- scan
    private fun refresh(force: Boolean) {
        launchJob {
            if (force) {
                Repo.liveScan()
            } else if (Repo.devices.value.none { it.online }) {
                Repo.liveScan()
            }
            renderGrid(Repo.devices.value)
        }
    }

}

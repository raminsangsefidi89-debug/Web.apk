package com.ramin.modemglass.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.BlockResult
import com.ramin.modemglass.data.Device
import com.ramin.modemglass.data.DeviceKind
import com.ramin.modemglass.data.NetTools
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.ui.button
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.chip
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.vspace

class DevicesScreen(context: Context, private val onOpenRouter: () -> Unit) : Screen(context) {

    private lateinit var listBox: LinearLayout
    private lateinit var countChip: TextView
    private lateinit var progress: ProgressLineView
    private lateinit var hint: TextView

    init {
        build()
    }

    private fun build() {
        val header = row { }
        val col = LinearLayout(context)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        col.addView(label("دستگاه‌های شبکه", 22f, Palette.INK, true, Gravity.START))
        col.addView(label("تشخیص از پنل مودم + اسکن محلی", 11f, Palette.INK2, false, Gravity.START))
        header.addView(col)
        val scanBtn = iconCircle(R.drawable.ic_scan, 40f, Palette.INK, Palette.ACCENT_2)
        scanBtn.setOnClickListener { scan() }
        header.addView(scanBtn)
        header.addView(hspace(8))
        val refreshBtn = iconCircle(R.drawable.ic_refresh, 40f, Palette.INK, Palette.ACCENT)
        refreshBtn.setOnClickListener { refresh() }
        header.addView(refreshBtn)
        content.addView(header)
        content.addView(vspace(10))

        val chips = row { }
        countChip = chip("۰ دستگاه", true, Palette.ACCENT)
        chips.addView(countChip)
        chips.addView(chip("مودم: D-Link", true, Palette.ACCENT_2))
        content.addView(chips)
        content.addView(vspace(8))
        progress = progressLine()
        progress.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, context.dp(4f)
        )
        content.addView(progress)
        content.addView(vspace(6))
        hint = label("", 11f, Palette.INK2, false, Gravity.START)
        content.addView(hint)
        content.addView(vspace(6))

        listBox = LinearLayout(context)
        listBox.orientation = LinearLayout.VERTICAL
        listBox.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        content.addView(listBox)
    }

    override fun onShow() {
        refresh()
        launchJob {
            Repo.devices.collect { list ->
                renderList(list)
            }
        }
        launchJob {
            Repo.scanProgress.collect { p ->
                progress.setProgress(p)
                hint.text = if (Repo.scanning.value) "در حال اسکن شبکه… ${(p * 100).toInt()}%" else hint.text
            }
        }
        launchJob {
            Repo.scanning.collect { s ->
                hint.text = if (s) "در حال اسکن شبکه…" else if (hint.text.startsWith("در حال")) "" else hint.text
            }
        }
        launchJob {
            Repo.message.collect { m ->
                if (m.isNotEmpty()) hint.text = m
            }
        }
    }

    private fun refresh() {
        launchJob {
            Repo.quickRefresh(false)
        }
    }

    private fun scan() {
        launchJob {
            hint.text = "در حال اسکن…"
            val n = Repo.deepScan()
            hint.text = if (n > 0) "$n دستگاه پیدا شد" else "دستگاهی پیدا نشد — وای‌فای را بررسی کنید"
        }
    }

    private fun renderList(list: List<Device>) {
        listBox.removeAllViews()
        countChip.text = "${list.size} دستگاه"
        if (list.isEmpty()) {
            val empty = glassCard(24f, 18f, Palette.ACCENT)
            empty.addView(label("هنوز دستگاهی شناسایی نشده", 14f, Palette.INK, true, Gravity.CENTER))
            empty.addView(vspace(6))
            empty.addView(
                label("دکمه‌ی اسکن را بزنید یا از صفحه‌ی مودم خارج و دوباره وارد شوید", 11.5f, Palette.INK2, false, Gravity.CENTER)
            )
            empty.addView(vspace(10))
            empty.addView(
                fullButton("اسکن شبکه", R.drawable.ic_scan, true) { scan() }
            )
            listBox.addView(empty)
            return
        }
        for (d in list) {
            listBox.addView(deviceCard(d))
            listBox.addView(vspace(8))
        }
        val note = label(
            "برای دیدن جزئیات و قطع دسترسی، روی دستگاه بزنید",
            10.5f, Palette.INK3, false, Gravity.CENTER
        )
        listBox.addView(vspace(4))
        listBox.addView(note)
    }

    private fun deviceCard(d: Device): LinearLayout {
        val card = glassCard(22f, 13f, accentFor(d), vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(iconFor(d), 42f, Palette.INK, accentFor(d)))
        card.addView(hspace(11))
        val col = LinearLayout(context)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val name = d.name.ifEmpty { d.vendor.ifEmpty { "دستگاه ناشناس" } }
        col.addView(label(name, 13.5f, Palette.INK, true, Gravity.START))
        col.addView(
            label(
                d.ip + (if (d.mac.isNotEmpty()) " • " + d.mac else ""),
                10.5f, Palette.INK2, false, Gravity.START
            )
        )
        card.addView(col)
        card.addView(
            chip(if (d.online) "آنلاین" else "آفلاین", d.online, if (d.online) Palette.GREEN else Palette.INK3)
        )
        card.setOnClickListener { showSheet(d) }
        return card
    }

    private fun accentFor(d: Device): Int = when (d.kind) {
        DeviceKind.ROUTER -> Palette.AMBER
        DeviceKind.PHONE -> Palette.ACCENT
        DeviceKind.LAPTOP -> Palette.ACCENT_2
        DeviceKind.TV -> Palette.GREEN
        DeviceKind.IOT -> Palette.AMBER
        else -> Palette.ACCENT
    }

    private fun iconFor(d: Device): Int = when (d.kind) {
        DeviceKind.ROUTER -> R.drawable.ic_router
        DeviceKind.PHONE -> R.drawable.ic_wifi
        DeviceKind.LAPTOP -> R.drawable.ic_devices
        DeviceKind.TV -> R.drawable.ic_devices
        DeviceKind.IOT -> R.drawable.ic_chart
        else -> R.drawable.ic_globe
    }

    private fun showSheet(d: Device) {
        val box = LinearLayout(context)
        box.orientation = LinearLayout.VERTICAL
        box.addView(label(d.name.ifEmpty { "جزئیات دستگاه" }, 17f, Palette.INK, true, Gravity.START))
        box.addView(vspace(10))
        box.addView(keyValueRow("IP", d.ip))
        box.addView(hairline(context))
        box.addView(keyValueRow("MAC", d.mac.ifEmpty { "نامشخص" }))
        box.addView(hairline(context))
        box.addView(keyValueRow("سازنده", d.vendor.ifEmpty { "نامشخص" }))
        box.addView(hairline(context))
        box.addView(keyValueRow("منبع", if (d.source == "router") "پنل مودم" else "اسکن محلی"))
        box.addView(vspace(14))

        var dlg: android.app.Dialog? = null

        box.addView(
            fullButton("قطع دسترسی این دستگاه", R.drawable.ic_block, true) {
                dlg?.dismiss()
                block(d)
            }
        )
        box.addView(vspace(8))
        box.addView(
            fullButton("پینگ سریع", R.drawable.ic_ping, false) {
                dlg?.dismiss()
                launchJob {
                    val r = io { NetTools.ping(d.ip, 3) }
                    val info = LinearLayout(context)
                    info.orientation = LinearLayout.VERTICAL
                    info.addView(label("پینگ ${r.host}", 15f, Palette.INK, true, Gravity.START))
                    info.addView(vspace(8))
                    info.addView(
                        label(
                            "${r.received}/${r.sent} پاسخ • میانگین ${"%.1f".format(r.avgMs)} ms",
                            12.5f, Palette.INK2, false, Gravity.START
                        )
                    )
                    info.addView(vspace(8))
                    info.addView(label(r.output.take(500), 10.5f, Palette.INK3, false, Gravity.START))
                    Sheets.show(context, info)
                }
            }
        )
        box.addView(vspace(8))
        box.addView(
            fullButton("اسکن پورت‌های باز", R.drawable.ic_scan, false) {
                dlg?.dismiss()
                launchJob {
                    toast("در حال اسکن پورت‌های ${d.ip}…")
                    val r = io { NetTools.portScan(d.ip) }
                    val txt = if (r.open.isEmpty())
                        "هیچ پورتی از ${r.tried} پورت بررسی‌شده باز نبود"
                    else "پورت‌های باز: " + r.open.joinToString(" • ")
                    val info = LinearLayout(context)
                    info.orientation = LinearLayout.VERTICAL
                    info.addView(label("اسکن ${r.host}", 15f, Palette.INK, true, Gravity.START))
                    info.addView(vspace(8))
                    info.addView(label(txt, 12.5f, Palette.INK2, false, Gravity.START))
                    Sheets.show(context, info)
                }
            }
        )
        box.addView(vspace(8))
        val row2 = row { }
        val btnIp = button("کپی IP", false, R.drawable.ic_copy) { copyToClipboard("IP", d.ip) }
        btnIp.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val btnMac = button("کپی MAC", false, R.drawable.ic_copy) { copyToClipboard("MAC", d.mac) }
        btnMac.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row2.addView(btnIp)
        row2.addView(hspace(8))
        row2.addView(btnMac)
        box.addView(row2)
        box.addView(vspace(8))
        box.addView(
            fullButton("باز کردن پنل مودم", R.drawable.ic_router, false) {
                dlg?.dismiss()
                onOpenRouter()
            }
        )
        dlg = Sheets.show(context, box)
    }

    private fun block(d: Device) {
        launchJob {
            toast("در حال ارسال درخواست قطع دسترسی…")
            val result = io { RouterApi.blockMac(d.mac) }
            val text = when (result) {
                BlockResult.SUCCESS ->
                    "دستگاه در فهرست فیلتر MAC مودم ثبت شد و دسترسی‌اش قطع می‌شود."
                BlockResult.NEEDS_WEB_UI ->
                    "مودم ارسال مستقیم را نپذیرفت. در پنل وب، بخش MAC Filter را باز کنید و این آدرس را وارد کنید:\n${d.mac}"
                BlockResult.FAILED -> "ارسال نشد. اتصال به مودم را بررسی کنید."
            }
            val box = LinearLayout(context)
            box.orientation = LinearLayout.VERTICAL
            box.addView(label("قطع دسترسی", 16f, Palette.INK, true, Gravity.START))
            box.addView(vspace(8))
            box.addView(label(text, 12.5f, Palette.INK2, false, Gravity.START))
            box.addView(vspace(12))
            var dlg: android.app.Dialog? = null
            box.addView(
                fullButton("کپی MAC", R.drawable.ic_copy, false) {
                    copyToClipboard("MAC", d.mac)
                }
            )
            box.addView(vspace(8))
            box.addView(
                fullButton("باز کردن پنل مودم", R.drawable.ic_router, true) {
                    dlg?.dismiss()
                    onOpenRouter()
                }
            )
            dlg = Sheets.show(context, box)
        }
    }

    private fun openUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            toast("مرورگری پیدا نشد")
        }
    }

}

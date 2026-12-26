package com.ramin.modemglass.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.data.RouterStatus
import com.ramin.modemglass.ui.AvatarView
import com.ramin.modemglass.ui.Modem3DView
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.alpha
import com.ramin.modemglass.ui.chip
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.icon
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.vspace
import com.ramin.modemglass.ui.dp

class HomeScreen(
    context: Context,
    private val onOpenRouter: () -> Unit,
    private val onOpenDevices: () -> Unit,
    private val onOpenTools: () -> Unit,
    private val onOpenAbout: () -> Unit
) : Screen(context) {

    private lateinit var model3d: Modem3DView
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var statusSub: TextView
    private val kpi = HashMap<String, TextView>()
    private lateinit var ledRow: LinearLayout
    private lateinit var lanRow: LinearLayout

    init {
        build()
    }

    private fun build() {
        // ---------- سرصفحه ----------
        val header = row {
            val col = LinearLayout(context)
            col.orientation = LinearLayout.VERTICAL
            col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            col.addView(label("مودم من", 24f, Palette.INK, true, Gravity.START))
            val sub = label("D-Link DSL-2640U/N — Wireless N150", 11.5f, Palette.INK2, false, Gravity.START)
            sub.setPadding(0, context.dp(3f), 0, 0)
            col.addView(sub)
            addView(col)
            val btn = iconCircle(R.drawable.ic_refresh, 40f, Palette.INK, Palette.ACCENT)
            btn.setOnClickListener { refresh(deep = true) }
            addView(btn)
        }
        content.addView(header)
        content.addView(vspace(12))

        // ---------- وضعیت ----------
        val statusRow = row {
            statusDot = dot(Palette.INK3, 9f)
            addView(statusDot)
            statusText = label("در حال بررسی…", 12.5f, Palette.INK2, true, Gravity.START)
            addView(statusText)
            addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            statusSub = label("", 11f, Palette.INK3, false, Gravity.END)
            addView(statusSub)
        }
        content.addView(statusRow)
        content.addView(vspace(12))

        // ---------- نمای سه‌بعدی ----------
        val hero = FrameLayout(context)
        hero.background = com.ramin.modemglass.ui.GlassDrawable(context, 30f, Palette.ACCENT)
        hero.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, context.dp(300f)
        )
        model3d = Modem3DView(context)
        hero.addView(model3d, FrameLayout.LayoutParams(-1, -1))

        val badge = TextView(context)
        badge.text = "چرخش سه‌بعدی — DSL-2640U"
        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f)
        badge.setTextColor(Palette.INK2)
        badge.typeface = com.ramin.modemglass.ui.typeMedium()
        badge.setPadding(context.dp(9f), context.dp(4f), context.dp(9f), context.dp(4f))
        badge.background = com.ramin.modemglass.ui.GlassDrawable(context, 12f, 0, circle = false)
        val bLp = FrameLayout.LayoutParams(-2, -2)
        bLp.setMargins(context.dp(12f), context.dp(12f), 0, 0)
        hero.addView(badge, bLp)

        ledRow = LinearLayout(context)
        ledRow.orientation = LinearLayout.HORIZONTAL
        ledRow.gravity = Gravity.CENTER_VERTICAL
        val lp = FrameLayout.LayoutParams(-2, -2)
        lp.gravity = Gravity.BOTTOM or Gravity.START
        lp.setMargins(context.dp(12f), 0, 0, context.dp(12f))
        hero.addView(ledRow, lp)

        val hint = label("بکشید تا بچرخد • دوبار لمس = بازنشانی", 10f, Palette.INK3, false, Gravity.END)
        val hLp = FrameLayout.LayoutParams(-2, -2)
        hLp.gravity = Gravity.BOTTOM or Gravity.END
        hLp.setMargins(0, 0, context.dp(12f), context.dp(14f))
        hero.addView(hint, hLp)

        content.addView(hero)
        content.addView(vspace(16))

        // ---------- شاخص‌ها ----------
        content.addView(sectionHeader("وضعیت لحظه‌ای", "تازه‌سازی", { refresh(deep = false) }))
        lanRow = LinearLayout(context)
        lanRow.orientation = LinearLayout.VERTICAL
        val grid1 = row { }
        kpi["wan"] = addTile(grid1, "IP اینترنت", Palette.ACCENT)
        kpi["uptime"] = addTile(grid1, "زمان کارکرد", Palette.ACCENT_2)
        lanRow.addView(grid1)
        lanRow.addView(vspace(8))
        val grid2 = row { }
        kpi["down"] = addTile(grid2, "سرعت دانلود خط", Palette.GREEN)
        kpi["snr"] = addTile(grid2, "کیفیت خط (SNR)", Palette.AMBER)
        lanRow.addView(grid2)
        content.addView(lanRow)
        content.addView(vspace(16))

        // ---------- میان‌بر‌ها ----------
        content.addView(sectionHeader("دسترسی سریع"))
        val q1 = row { }
        q1.addView(quick("پنل مودم", R.drawable.ic_router, Palette.ACCENT, onOpenRouter), weight())
        q1.addView(hspace(8))
        q1.addView(quick("دستگاه‌ها", R.drawable.ic_devices, Palette.ACCENT_2, onOpenDevices), weight())
        content.addView(q1)
        content.addView(vspace(8))
        val q2 = row { }
        q2.addView(quick("تست سرعت", R.drawable.ic_speed, Palette.GREEN, onOpenTools), weight())
        q2.addView(hspace(8))
        q2.addView(quick("ابزار شبکه", R.drawable.ic_tools, Palette.AMBER, onOpenTools), weight())
        content.addView(q2)
        content.addView(vspace(16))

        // ---------- جزئیات مودم ----------
        content.addView(sectionHeader("اطلاعات مودم"))
        val info = glassCard(24f, 14f, Palette.ACCENT_2)
        val rows = listOf(
            "مدل" to "model",
            "فریم‌ور" to "fw",
            "وضعیت اتصال" to "conn",
            "SSID" to "ssid",
            "تعداد دستگاه" to "clients"
        )
        info.addView(keyValueRow("برند و مدل", "D-Link DSL-2640U/N"))
        info.addView(hairline(context))
        var first = true
        for ((k, key) in rows) {
            val tv = keyValueRow(k, "")
            val value = tv.getChildAt(2) as TextView
            kpi[key] = value
            if (!first) info.addView(hairline(context))
            first = false
            info.addView(tv)
        }
        content.addView(info)
        content.addView(vspace(16))

        // ---------- سازنده ----------
        val creator = glassCard(24f, 14f, Palette.AMBER)
        val crow = row { }
        val face = BitmapFactory.decodeResource(context.resources, R.drawable.creator_face)
        val avatar = AvatarView(context, face)
        avatar.layoutParams = LinearLayout.LayoutParams(context.dp(58f), context.dp(58f))
        crow.addView(avatar)
        crow.addView(hspace(12))
        val ccol = LinearLayout(context)
        ccol.orientation = LinearLayout.VERTICAL
        ccol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        ccol.addView(label("رامین سنگ سفیدی", 15f, Palette.INK, true, Gravity.START))
        ccol.addView(label("سازنده‌ی برنامه", 11.5f, Palette.INK2, false, Gravity.START))
        crow.addView(ccol)
        val chev = iconCircle(R.drawable.ic_chevron, 34f, Palette.INK2, 0)
        chev.setOnClickListener { onOpenAbout() }
        crow.addView(chev)
        creator.addView(crow)
        content.addView(creator)
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun addTile(parent: LinearLayout, title: String, accent: Int): TextView {
        val card = glassCard(20f, 13f, accent)
        card.addView(label(title, 11.5f, Palette.INK2, false, Gravity.START))
        card.addView(vspace(6))
        val v = label("—", 17f, Palette.INK, true, Gravity.START)
        v.maxLines = 1
        card.addView(v)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginEnd = context.dp(4f)
        card.layoutParams = lp
        parent.addView(card)
        return v
    }

    private fun quick(title: String, icon: Int, accent: Int, onClick: () -> Unit): LinearLayout {
        val card = glassCard(20f, 12f, accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(icon, 34f, Palette.INK, accent))
        card.addView(W.hspace(context, 9))
        card.addView(label(title, 12.5f, Palette.INK, true, Gravity.CENTER_VERTICAL))
        card.setOnClickListener { onClick() }
        card.isClickable = true
        return card
    }

    override fun onShow() {
        refresh(deep = false)
        launchJob {
            Repo.status.collect {
                applyStatus(it)
            }
        }
        launchJob {
            Repo.devices.collect {
                kpi["clients"]?.text = it.size.toString()
                applyLeds()
            }
        }
        launchJob {
            Repo.scanning.collect { scan ->
                statusSub.text = if (scan) "اسکن شبکه…" else ""
            }
        }
    }

    private fun refresh(deep: Boolean) {
        launchJob {
            Repo.quickRefresh(deep)
            if (deep) Repo.deepScan()
        }
    }

    private fun applyStatus(st: RouterStatus) {
        val color = when {
            st.online -> Palette.GREEN
            st.reachable -> Palette.AMBER
            else -> Palette.RED
        }
        try {
            (statusDot.background as android.graphics.drawable.GradientDrawable).setColor(color)
        } catch (_: Throwable) {
        }
        statusText.text = when {
            st.online -> "متصل به مودم"
            st.reachable -> "مودم پاسخ می‌دهد — ورود نشد"
            else -> "مودم در دسترس نیست"
        }
        statusText.setTextColor(color)
        kpi["wan"]?.text = st.wanIp.ifEmpty { "—" }
        kpi["uptime"]?.text = st.uptime.ifEmpty { "—" }
        kpi["down"]?.text = if (st.downRate.isNotEmpty()) "${st.downRate} Kbps" else "—"
        kpi["snr"]?.text = if (st.snr.isNotEmpty()) "${st.snr} dB" else "—"
        kpi["model"]?.text = st.model.ifEmpty { "DSL-2640U/N" }
        kpi["fw"]?.text = st.firmware.ifEmpty { "—" }
        kpi["conn"]?.text = st.connection.ifEmpty { if (st.online) "فعال" else "—" }
        kpi["ssid"]?.text = st.ssid.ifEmpty { Repo.status.value.ssid.ifEmpty { "—" } }
        applyLeds()
    }

    private fun applyLeds() {
        val st = Repo.status.value
        val devs = Repo.devices.value
        val power = st.reachable
        val dsl = st.downRate.isNotEmpty() || st.online
        val internet = st.wanIp.isNotEmpty() && st.online
        val wlan = st.ssid.isNotEmpty() || st.online
        val status = st.online
        model3d.setLedStates(power, dsl, internet, minOf(4, devs.size), wlan, status)
        try {
            ledRow.removeAllViews()
            val items = listOf(
                "Power" to power, "DSL" to dsl, "Net" to internet, "WiFi" to wlan, "Status" to status
            )
            for ((name, on) in items) {
                ledRow.addView(chip(name, on, if (on) Palette.AMBER else Palette.INK3))
            }
        } catch (_: Throwable) {
        }
    }
}

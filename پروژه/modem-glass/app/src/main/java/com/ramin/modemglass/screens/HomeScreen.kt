package com.ramin.modemglass.screens

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Device
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.data.NetInfo
import com.ramin.modemglass.data.RouterStatus
import com.ramin.modemglass.data.isKnown
import com.ramin.modemglass.data.Cli
import com.ramin.modemglass.data.CliAction
import com.ramin.modemglass.data.toRate
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Modem3DView
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.alpha
import com.ramin.modemglass.ui.animateIn
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.typeMedium
import com.ramin.modemglass.ui.vspace
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.chip
import com.ramin.modemglass.ui.AvatarView

class HomeScreen(
    context: Context,
    private val onOpenRouter: () -> Unit,
    private val onOpenDevices: () -> Unit,
    private val onOpenTools: () -> Unit,
    private val onOpenAbout: () -> Unit
) : Screen(context) {

    private lateinit var model: Modem3DView
    private lateinit var heroStage: FrameLayout
    private lateinit var statusChip: LinearLayout
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var kpiHost: LinearLayout
    private lateinit var connHost: LinearLayout
    private lateinit var modemSubtitle: TextView
    private var devicesOnline = 0
    private lateinit var infoCard: LinearLayout
    private lateinit var heroBadge: TextView

    private var collecting = false

    init {
        build()
        startCollectors()
        refresh(true)
    }

    private fun startCollectors() {
        if (collecting) return
        collecting = true
        launchJob { Repo.status.collect { applyStatus(it) } }
        launchJob { Repo.devices.collect { applyDevices(it) } }
    }

    private fun build() {
        val head = row {
            val col = column {
                addView(label("DL2640", 27f, Palette.INK).apply { typeface = typeBold() })
                addView(vspace(5))
                modemSubtitle = label(modemLine(), 12.5f, Palette.INK2)
                addView(modemSubtitle)
            }
            addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            statusChip = row {
                background = GlassDrawable(context, 18f, Palette.GREEN)
                setPadding(dp(11f), dp(7f), dp(13f), dp(7f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                statusDot = dot(Palette.INK3, 8f)
                addView(statusDot)
                addView(hspace(7))
                statusText = label("Checking…", 11.5f, Palette.INK, medium = true)
                addView(statusText)
            }
            statusChip.setOnClickOnce { refresh(true) }
        }
        content.addView(head)
        content.addView(vspace(14))

        content.addView(hero())
        content.addView(vspace(14))

        kpiHost = row {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        content.addView(kpiHost)
        content.addView(vspace(14))

        content.addView(quickGrid())
        content.addView(vspace(18))

        connHost = column { }
        content.addView(connHost)
        content.addView(vspace(18))

        content.addView(sectionHeader("Modem details"))
        content.addView(vspace(8))
        infoCard = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT_2)
        content.addView(infoCard)
        renderInfo(RouterStatus())

        content.addView(vspace(18))
        content.addView(sectionHeader("Creator"))
        content.addView(vspace(8))
        content.addView(creatorCard())
        content.addView(vspace(18))

        content.children().forEachIndexed { i, v -> v.animateIn(delay = 40L * i.coerceAtMost(8), offsetDp = 14f) }
    }

    private fun hero(): FrameLayout {
        val frame = FrameLayout(context)
        frame.background = GlassDrawable(context, 30f, Palette.ACCENT)
        frame.clipToOutline = true
        frame.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(402f)
        )

        heroStage = frame

        // The hero is a lit cut-out render: glow behind the case and a warm floor line, so a
        // nearly black router still reads on the dark glass card. No decoder, no video, no
        // WebView — the picture is on screen from the first frame on every phone.
        val still = ImageView(context)
        still.scaleType = ImageView.ScaleType.CENTER_INSIDE
        still.setImageBitmap(heroBitmap())
        still.visibility = if (still.drawable != null) View.VISIBLE else View.GONE
        frame.addView(
            still,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Live 3D is optional (Settings → Battery), because it costs frames and battery.
        if (Prefs.live3d && still.drawable != null) {
            model = Modem3DView(context)
            frame.addView(
                model,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
            still.visibility = View.GONE
            // transparent catcher: dragging anywhere inside the card rotates the model
            val catcher = View(context)
            catcher.isClickable = true
            catcher.setOnTouchListener { v, ev ->
                val moved = ev.actionMasked == android.view.MotionEvent.ACTION_MOVE
                model.feed(ev)
                if (!moved) v.performClick()
                true
            }
            frame.addView(catcher, FrameLayout.LayoutParams(-1, -1))
        } else if (Prefs.live3d) {
            model = Modem3DView(context)
            frame.addView(
                model,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }

        val bottom = row {
            setPadding(dp(18f), 0, dp(18f), dp(14f))
            heroBadge = label("", 9f, Palette.INK2, medium = true)
            addView(heroBadge, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val reset = iconCircle(R.drawable.ic_refresh, 34f, Palette.INK, Palette.ACCENT)
            reset.setOnClickOnce {
                if (::model.isInitialized) {
                    model.resetView()
                } else {
                    toast("Still render — turn on the live 3D view in Settings → Battery")
                }
            }
            addView(reset)
        }
        frame.addView(
            bottom,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM
            }
        )

        return frame
    }

    /** The staged cut-out, decoded once per screen. */
    private fun heroBitmap(): android.graphics.Bitmap? = try {
        context.assets.open("modem_hero.webp").use { BitmapFactory.decodeStream(it) }
    } catch (t: Throwable) {
        null
    }

    private fun modemLine(): String {
        val model = Prefs.modemSsid.ifEmpty { Prefs.modemModel }.ifEmpty { "D-Link DSL-2640U" }
        return "$model · ADSL2+"
    }

    /** KPI tiles; a tile is never shown with a placeholder dash. */
    private fun rebuildKpis(st: RouterStatus) {
        if (!::kpiHost.isInitialized) return
        kpiHost.removeAllViews()
        val tiles = ArrayList<Pair<String, Pair<String, Int>>>()
        if (st.downRate.isKnown()) tiles.add("Down" to (st.downRate to Palette.ACCENT))
        if (st.upRate.isKnown()) tiles.add("Up" to (st.upRate.toRate() to Palette.GREEN))
        if (devicesOnline > 0) tiles.add("Devices" to (devicesOnline.toString() to Palette.AMBER))
        if (tiles.isEmpty()) {
            kpiHost.visibility = View.GONE
            return
        }
        kpiHost.visibility = View.VISIBLE
        tiles.forEachIndexed { i, (title, cfg) ->
            val card = glassCard(radiusDp = 18f, padDp = 13f, accent = cfg.second)
            card.addView(label(title, 10.5f, Palette.INK2))
            card.addView(vspace(7))
            card.addView(label(cfg.first, 16f, Palette.INK, medium = true))
            kpiHost.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (i < tiles.size - 1) kpiHost.addView(hspace(9))
        }
    }

    /** Live connection summary; unknown rows and the whole card disappear when empty. */
    private suspend fun refreshConnection() {
        if (!::connHost.isInitialized) return
        val info = io { NetInfo.collect(context) }
        connHost.removeAllViews()
        val rows = ArrayList<Pair<String, String>>()
        if (info.wifiConnected == true) {
            val speed = info.linkMbps?.let { "$it Mbps" }
            rows.add("Wi-Fi" to listOfNotNull(if (info.vpnActive) "Connected · VPN" else "Connected", speed)
                .joinToString(" · "))
        } else if (info.wifiConnected == false) {
            rows.add("Wi-Fi" to "Not connected")
        }
        if (info.vpnActive) info.vpnInterface?.let { rows.add("VPN" to "Active: $it") }
        info.standard?.let { rows.add("Standard" to it) }
        val signal = when {
            info.signalPercent != null && info.rssiDbm != null -> "${info.signalPercent}% · ${info.rssiDbm} dBm"
            info.rssiDbm != null -> "${info.rssiDbm} dBm"
            else -> null
        }
        signal?.let { rows.add("Signal" to it) }
        info.ip?.let { rows.add("IP address" to it) }
        info.publicIp?.let { rows.add("Public IP" to it) }

        if (rows.isEmpty()) {
            connHost.visibility = View.GONE
            return
        }
        connHost.visibility = View.VISIBLE
        connHost.addView(sectionHeader("Connection", "Details") {
            context.startActivity(Intent(context, ConnectionActivity::class.java))
        })
        connHost.addView(vspace(9))
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.GREEN)
        rows.forEachIndexed { i, (k, v) ->
            card.addView(keyValueRow(k, v))
            if (i < rows.size - 1) {
                card.addView(vspace(9))
                card.addView(hairline())
                card.addView(vspace(9))
            }
        }
        card.tapFx()
        card.setOnClickOnce { context.startActivity(Intent(context, ConnectionActivity::class.java)) }
        connHost.addView(card)
    }

    private fun quickGrid(): LinearLayout {
        val col = column {
            addView(sectionHeader("Quick actions"))
            addView(vspace(9))
        }
        fun line(vararg items: Pair<String, Pair<Int, () -> Unit>>): LinearLayout {
            val r = row {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            items.forEachIndexed { i, (title, cfg) ->
                r.addView(quick(title, cfg.first, cfg.second), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (i < items.size - 1) r.addView(hspace(9))
            }
            return r
        }
        col.addView(
            line(
                "Open panel" to (R.drawable.ic_router to onOpenRouter),
                "Devices" to (R.drawable.ic_devices to onOpenDevices)
            )
        )
        col.addView(vspace(9))
        col.addView(
            line(
                "Scan MAC" to (R.drawable.ic_tools to { context.startActivity(Intent(context, ScannerActivity::class.java)) }),
                "Backup" to (R.drawable.ic_share to { context.startActivity(Intent(context, BackupActivity::class.java)) })
            )
        )
        col.addView(vspace(16))
        col.addView(modemCommands())
        return col
    }

    /**
     * Telnet commands straight from the home screen — no panel, no browser.
     * Wi-Fi off deliberately lives only in the Tunnel screen danger zone: it would cut the
     * phone's own link and leave you needing a cable.
     */
    private fun modemCommands(): LinearLayout {
        val col = column {
            addView(sectionHeader("Modem commands"))
            addView(vspace(4))
            addView(label("Real BCM96338 CLI over telnet — the same commands the router's help lists", 10.5f, Palette.INK3))
            addView(vspace(9))
        }
        fun pair(
            a: Triple<String, Int, String>,
            b: Triple<String, Int, String>
        ): LinearLayout {
            val r = row { }
            for ((i, item) in listOf(a, b).withIndex()) {
                r.addView(
                    quick(item.first, item.second, onClick = { runCli(item.third) }),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (i == 0) r.addView(hspace(9))
            }
            return r
        }
        col.addView(pair(
            Triple("DSL stats", R.drawable.ic_ping, "adsl_stats"),
            Triple("ARP devices", R.drawable.ic_devices, "arp")
        ))
        col.addView(vspace(9))
        col.addView(pair(
            Triple("Save config", R.drawable.ic_check, "save"),
            Triple("Reboot", R.drawable.ic_power, "reboot")
        ))
        return col
    }

    private fun runCli(id: String) {
        val action = Cli.actions.firstOrNull { it.id == id } ?: return
        if (action.danger == 0) executeCli(action) else confirmCli(action, second = action.danger > 1)
    }

    private fun confirmCli(action: CliAction, second: Boolean) {
        val box = column {
            addView(
                label(
                    if (second) "Are you sure? — " + action.label else action.label,
                    15f, if (second) Palette.RED else Palette.INK
                ).apply { typeBold() }
            )
            addView(vspace(6))
            addView(label(action.hint, 11f, Palette.INK2))
            addView(vspace(12))
        }
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(
                fullButton(if (second) "Yes, run it" else "Continue", R.drawable.ic_check, accent = false) {
                    ref[0]?.dismiss()
                    if (second) confirmCli(action, second = false) else executeCli(action)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(hspace(8))
            addView(
                fullButton("Cancel", R.drawable.ic_close, accent = true) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        })
        ref[0] = Sheets.show(context, box)
    }

    private fun executeCli(action: CliAction) {
        val wait = column {
            addView(label(action.label, 15f, Palette.INK).apply { typeBold() })
            addView(vspace(6))
            addView(label("Running…", 11.5f, Palette.ACCENT))
        }
        val dialog = Sheets.show(context, wait)
        launchJob {
            val text = io {
                try {
                    Cli.ensureOpen()
                    val outcome = Cli.runAction(action)
                    (outcome.command.ifEmpty { "—" }) + "\n" + outcome.output.trim().ifEmpty { "[empty output]" }
                } catch (t: Throwable) {
                    "[error] " + (t.message ?: "failed")
                }
            }
            dialog.dismiss()
            val box = column {
                addView(label(action.label, 15f, Palette.INK).apply { typeBold() })
                addView(vspace(8))
                addView(label(text.take(1800), 10.5f, Palette.INK2, gravity = Gravity.START or Gravity.TOP))
                addView(vspace(12))
            }
            box.addView(fullButton("Copy output", R.drawable.ic_copy, accent = false) { copyText(text) })
            Sheets.show(context, box)
        }
    }

    private fun copyText(text: String) {
        try {
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("DL2640", text))
            toast("Copied")
        } catch (_: Throwable) {
        }
    }

    private fun quick(title: String, icon: Int, onClick: () -> Unit, accent: Int = Palette.ACCENT): LinearLayout {
        val card = glassCard(radiusDp = 18f, padDp = 13f, accent = accent, vertical = true)
        card.addView(iconCircle(icon, 34f, accent, accent))
        card.addView(vspace(9))
        card.addView(label(title, 12f, Palette.INK, medium = true))
        card.tapFx()
        card.setOnClickOnce { onClick() }
        card.animateIn(delay = 120)
        return card
    }

    private fun renderInfo(st: RouterStatus) {
        if (!::infoCard.isInitialized) return
        infoCard.removeAllViews()
        val model = Prefs.modemModel.ifEmpty { "D-Link DSL-2640U" }
        val all = listOf(
            "Model" to model,
            "Firmware" to st.firmware,
            "WAN IP" to st.wanIp,
            "LAN IP" to st.lanIp,
            "Uptime" to st.uptime,
            "Wi-Fi SSID" to st.ssid,
            "Connection" to st.connection,
            "SNR" to st.snr,
            "Attenuation" to st.attenuation
        )
        val rows = all.filter { it.second.isKnown() }
        if (rows.isEmpty()) {
            infoCard.visibility = View.GONE
            return
        }
        infoCard.visibility = View.VISIBLE
        rows.forEachIndexed { i, (k, v) ->
            infoCard.addView(keyValueRow(k, v))
            if (i < rows.size - 1) {
                infoCard.addView(vspace(9))
                infoCard.addView(hairline())
                infoCard.addView(vspace(9))
            }
        }
    }

    private fun creatorCard(): LinearLayout {
        val card = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.ACCENT)
        card.addView(row {
            val avatar = com.ramin.modemglass.ui.AvatarView(context, faceBitmap())
            addView(avatar, LinearLayout.LayoutParams(dp(66f), dp(66f)))
            addView(hspace(14))
            addView(column {
                addView(label("Ramin Sangsefidi", 16f, Palette.INK).apply { typeface = typeBold() })
                addView(vspace(5))
                addView(label("Designer & developer of DL2640", 11.5f, Palette.INK2))
                addView(vspace(8))
                addView(row {
                    val chip = label("Android · Kotlin · 3D", 10f, Palette.ACCENT, medium = true)
                    chip.background = GlassDrawable(context, 11f, Palette.ACCENT)
                    chip.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
                    addView(chip)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.setOnClickOnce { onOpenAbout() }
        return card
    }

    private fun faceBitmap(): android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.creator_face)
    } catch (_: Throwable) {
        null
    }

    private fun applyStatus(st: RouterStatus) {
        val online = st.online
        val color = if (online) Palette.GREEN else if (st.reachable) Palette.AMBER else Palette.RED
        statusDot.background = rounded(color)
        statusText.text = when {
            online -> "Online"
            st.reachable -> "Login needed"
            else -> "Offline"
        }
        statusChip.background = GlassDrawable(context, 18f, color)
        rebuildKpis(st)
        // the badge under the card only reports the modem state; it never sits on
        // top of the model any more
        heroBadge.text = when {
            Prefs.live3d && online -> "Live 3D · online"
            Prefs.live3d -> "Live 3D view"
            online -> "Modem online · still render"
            else -> "Still render · no background"
        }
        heroBadge.setTextColor(if (online) Palette.GREEN else Palette.INK2)
        renderInfo(st)
        launchJob { refreshConnection() }
        if (::model.isInitialized) model.setLedStates(
            power = st.reachable,
            dsl = st.reachable,
            internet = st.online,
            lan = if (st.lanClients.isNotEmpty()) minOf(4, st.lanClients.toIntOrNull() ?: 1) else 1,
            wlan = true,
            status = st.online
        )
    }

    private fun applyDevices(list: List<Device>) {
        devicesOnline = list.count { it.online }
        rebuildKpis(Repo.status.value)
        if (devicesOnline > 0 && ::connHost.isInitialized) launchJob { refreshConnection() }
    }

    private fun rounded(color: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(color)
            setSize(dp(8f), dp(8f))
        }

    private fun LinearLayout.children(): List<View> = (0 until childCount).map { getChildAt(it) }

    override fun onHide() {
    }

    override fun onShow() {
        startCollectors()
        if (::model.isInitialized) model.nudge()
        if (::modemSubtitle.isInitialized) modemSubtitle.text = modemLine()
        renderInfo(Repo.status.value)
        refresh(false)
    }

    private fun refresh(deep: Boolean) {
        launchJob {
            toast("Checking the modem and this Wi-Fi…")
            Repo.ensureDevices(force = deep)
        }
    }
}

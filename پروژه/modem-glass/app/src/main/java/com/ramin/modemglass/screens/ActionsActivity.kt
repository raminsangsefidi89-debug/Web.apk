package com.ramin.modemglass.screens

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.PanelAction
import com.ramin.modemglass.data.PanelActions
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Panel actions without the browser.
 *
 * The app logs in, crawls the panel, indexes every real form on it and then lets the
 * user fire the same request the router's own buttons would fire — with forms for the
 * fields that need values (SSID, Wi-Fi key, WPS toggle, DHCP, DNS, reboot, …).
 */
class ActionsActivity : GlassActivity() {

    private lateinit var listHost: LinearLayout
    private lateinit var status: TextView
    private lateinit var fallbackHost: LinearLayout

    override fun title(): String = "Panel control without a browser"
    override fun subtitle(): String = "The same real requests the modem forms send"

    override fun build() {
        content.removeAllViews()
        content.addView(label(
            "This modem (D-Link DSL-2640U) serves its panel through the /cgi-bin/webproc form and the sessionid cookie —" +
                "exactly the request a browser makes. The app signs in, finds the forms and sends the same ones.",
            11.5f, Palette.INK2
        ))
        content.addView(vspace(14))
        content.addView(fullButton("Discover panel actions", R.drawable.ic_scan) { discover(deep = true) })
        content.addView(vspace(10))
        content.addView(fullButton("Fetch the backup file from the panel", R.drawable.ic_router) { pullBackup() })
        content.addView(vspace(10))
        content.addView(fullButton("Reboot the modem", R.drawable.ic_power, accent = false) { rebootDirect() })
        content.addView(vspace(12))
        fallbackHost = column { }
        content.addView(fallbackHost)
        content.addView(vspace(12))
        status = label("", 11f, Palette.INK2)
        content.addView(status)
        content.addView(vspace(16))
        content.addView(sectionHeader("Available actions"))
        content.addView(vspace(9))
        listHost = column { }
        content.addView(listHost)

        if (PanelActions.actions.isNotEmpty()) {
            render(PanelActions.actions)
            status.text = "${PanelActions.actions.size} actions from ${PanelActions.scannedPages} pages."
        } else {
            discover(deep = true)
        }
    }

    private fun discover(deep: Boolean) {
        uiScope.launch {
            status.text = "Signing in and reading the panel…"
            listHost.removeAllViews()
            val ok = withContext(Dispatchers.IO) {
                try {
                    RouterApi.configure(Prefs.routerUrl)
                    RouterApi.login()
                } catch (_: Throwable) {
                    false
                }
            }
            if (!ok) {
                status.text = "Sign-in failed — check the password under Panel -> Auto sign-in."
                showFallbackState()
            } else {
                fallbackHost.removeAllViews()
            }
            val actions = PanelActions.discover(deep)
            status.text = when {
                actions.isEmpty() -> PanelActions.lastError ?: "No form found."
                else -> "${actions.size} actions from ${PanelActions.scannedPages} pages · user ${Prefs.username}"
            }
            render(actions)
        }
    }

    private fun showFallbackState() {
        if (!::fallbackHost.isInitialized) return
        fallbackHost.removeAllViews()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // flat, no gradient anywhere
            setBackgroundColor(0xFFF3F5F8.toInt())
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
        }
        val shot = android.widget.ImageView(this)
        shot.setImageResource(R.drawable.panel_shot)
        shot.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        card.addView(shot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190f)))
        card.addView(vspace(10))
        card.addView(label("This router refused the browser-less request", 13f, 0xFF0B1018.toInt()).apply { typeBold() })
        card.addView(vspace(5))
        card.addView(label(
            "Either the login form rejected that session, or the action pages only work through their own JavaScript." +
                "The image above is the real panel (reference view). Do those jobs in the Panel tab of the site itself —" +
                "auto sign-in, shortcuts and automatic backup all work there.",
            10.5f, 0xFF3B4450.toInt()
        ))
        fallbackHost.addView(card)
    }

    private fun pullBackup() {
        uiScope.launch {
            status.text = "Fetching the backup from the panel…"
            val entry = withContext(Dispatchers.IO) { RouterApi.backupConfig(this@ActionsActivity) }
            status.text = if (entry != null)
                "Backup saved: ${entry.name} (${entry.prettySize}) — see the Backup section"
            else
                "The panel returned no file; use the Backup button inside the page itself (it is saved automatically)."
            status.setTextColor(if (entry != null) Palette.GREEN else Palette.AMBER)
        }
    }

    private fun render(actions: List<PanelAction>) {
        listHost.removeAllViews()
        if (actions.isEmpty()) {
            val empty = glassCard(radiusDp = 22f, padDp = 16f)
            empty.addView(label(
                "The panel exposed no usable form. Open the Panel tab once so sign-in happens," +
                    "then tap Discover panel actions again — the rest of this page works after that.",
                11.5f, Palette.INK2
            ))
            listHost.addView(empty)
            return
        }
        var lastGroup = ""
        actions.forEach { a ->
            if (a.group != lastGroup) {
                if (lastGroup.isNotEmpty()) listHost.addView(vspace(12))
                val head = label(a.group.uppercase(), 10f, Palette.ACCENT, medium = true)
                head.letterSpacing = 0.08f
                listHost.addView(head)
                listHost.addView(vspace(7))
                lastGroup = a.group
            }
            listHost.addView(actionRow(a))
            listHost.addView(vspace(8))
        }
    }

    private fun actionRow(a: PanelAction): LinearLayout {
        val accent = when (a.group) {
            "System" -> Palette.RED
            "Wireless", "WPS" -> Palette.GREEN
            "Firewall" -> Palette.AMBER
            else -> Palette.ACCENT
        }
        val card = glassCard(radiusDp = 18f, padDp = 13f, accent = accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(R.drawable.ic_tools, 34f, accent, accent))
        card.addView(hspace(12))
        card.addView(column {
            addView(label(a.label, 12.5f, Palette.INK, medium = true))
            addView(vspace(3))
            addView(label(a.summary, 10.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(label("RUN", 10f, accent, medium = true).apply {
            background = GlassDrawable(context, 11f, accent)
            setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
        })
        card.isClickable = true
        card.setOnClickListener { openForm(a) }
        return card
    }

    private fun openForm(a: PanelAction) {
        val box = column { }
        box.addView(label(a.label, 15f, Palette.INK).apply { typeBold() })
        box.addView(vspace(5))
        box.addView(label(a.group + " · " + a.page.take(70), 10f, Palette.INK2))
        box.addView(vspace(12))

        val editable = a.fields.filter { it.editable }
        val inputs = HashMap<String, EditText>()
        if (editable.isEmpty()) {
            box.addView(label("This action has no fields — it fires the modem's own submit.", 11.5f, Palette.INK2))
        }
        editable.forEach { f ->
            val hint = f.name.replace('_', ' ')
            val input = textInput(
                hint,
                f.value,
                password = f.name.contains("psk", true) || f.name.contains("pass", true) ||
                    f.name.contains("key", true),
                numeric = f.name.contains("port", true)
            )
            if (f.type == "password") input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            inputs[f.name] = input
            box.addView(label(f.name, 10f, Palette.INK3))
            box.addView(vspace(4))
            box.addView(input)
            box.addView(vspace(9))
        }
        box.addView(vspace(4))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        val resultLabel = label("", 11f, Palette.INK2)
        box.addView(row {
            addView(fullButton("Send to modem", R.drawable.ic_check, accent = true) {
                val values = HashMap<String, String>()
                inputs.forEach { (k, v) -> values[k] = v.text.toString() }
                ref[0]?.dismiss()
                execute(a, values)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Cancel", R.drawable.ic_close, accent = false) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        box.addView(vspace(8))
        box.addView(resultLabel)
        ref[0] = Sheets.show(this, box)
    }

    private fun execute(a: PanelAction, values: Map<String, String>) {
        uiScope.launch {
            status.text = "Sending ${a.label}…"
            val r = backUpAndRun(a, values)
            status.text = r.message
            status.setTextColor(if (r.ok) Palette.GREEN else Palette.RED)
            Sheets.show(this@ActionsActivity, column {
                addView(label(if (r.ok) "Applied" else "Not applied", 16f, if (r.ok) Palette.GREEN else Palette.RED).apply { typeBold() })
                addView(vspace(8))
                addView(label(r.message, 11.5f, Palette.INK2))
                addView(vspace(12))
                addView(fullButton("Close", R.drawable.ic_check, accent = false) { })
            })
        }
    }

    private suspend fun backUpAndRun(
        a: PanelAction,
        values: Map<String, String>
    ): com.ramin.modemglass.data.RunResult = withContext(Dispatchers.IO) {
        // automatic backup before every change
        try {
            com.ramin.modemglass.data.Backups.snapshot(this@ActionsActivity, "before:" + a.group)
        } catch (_: Throwable) {
        }
        PanelActions.run(a, values)
    }

    private fun rebootDirect() {
        val box = column { }
        box.addView(label("Reboot the modem?", 16f, Palette.INK).apply { typeBold() })
        box.addView(vspace(8))
        box.addView(label("The DSL link drops for about a minute. Settings are backed up first.", 11.5f, Palette.INK2))
        box.addView(vspace(14))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Reboot now", R.drawable.ic_power, accent = true) {
                ref[0]?.dismiss()
                uiScope.launch {
                    status.text = "Sending reboot…"
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            com.ramin.modemglass.data.Backups.snapshot(this@ActionsActivity, "before:reboot")
                        } catch (_: Throwable) {
                        }
                        try {
                            RouterApi.configure(Prefs.routerUrl)
                            RouterApi.login()
                            RouterApi.reboot()
                        } catch (_: Throwable) {
                            false
                        }
                    }
                    status.text = if (ok) "Reboot request sent." else "The modem did not accept the reboot request."
                    status.setTextColor(if (ok) Palette.GREEN else Palette.RED)
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Cancel", R.drawable.ic_close, accent = false) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

}

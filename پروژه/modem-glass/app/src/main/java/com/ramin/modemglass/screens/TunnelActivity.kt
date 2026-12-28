package com.ramin.modemglass.screens

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Cli
import com.ramin.modemglass.data.CliAction
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.data.Tunnel
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.chip
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.roundedBg
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.say
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.typeMedium
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TunnelActivity : GlassActivity() {

    private lateinit var statusLine: TextView
    private lateinit var stateChip: TextView
    private lateinit var targetValue: TextView
    private lateinit var protoValue: TextView
    private lateinit var telnetValue: TextView
    private lateinit var sshValue: TextView
    private lateinit var httpValue: TextView
    private lateinit var tunnelValue: TextView
    private lateinit var connectButton: LinearLayout
    private lateinit var protoRow: LinearLayout
    private lateinit var hostInput: EditText
    private lateinit var telnetInput: EditText
    private lateinit var sshInput: EditText
    private lateinit var consoleView: TextView
    private lateinit var consoleScroller: ScrollView
    private lateinit var shellBox: LinearLayout
    private lateinit var shellToggle: Switch
    private val buffer = StringBuilder()
    private var ignoreToggle = false

    override fun title(): String = "Tunnel and CLI"
    override fun subtitle(): String = "Command buttons over telnet/SSH, without opening the panel"

    override fun build() {
        content.removeAllViews()
        content.addView(label(
            "The DSL-2640U cannot run Tailscale itself. What this screen does: from anywhere you can reach" +
                "192.168.1.1 (or a tunnel address), you tap the same buttons and the app sends the command over telnet —" +
                "or SSH when available. No command is assumed to work; you always see the modem raw output.",
            11.5f, Palette.INK2
        ))
        content.addView(vspace(12))
        content.addView(fullButton("Discover commands (read-only)", R.drawable.ic_scan, accent = true) {
            discoverAll()
        })
        content.addView(vspace(4))
        content.addView(label(
            "Runs the safe probes once: usage text of every command family, /proc and /etc files, " +
                "ps and df. Whatever really exists is shown, nothing is assumed.",
            10f, Palette.INK3
        ))
        content.addView(vspace(14))
        content.addView(statusCard())
        content.addView(vspace(12))
        content.addView(targetCard())
        content.addView(vspace(12))
        content.addView(consoleCard())
        content.addView(vspace(12))
        for (group in Cli.groups()) {
            content.addView(actionSection(group))
            content.addView(vspace(6))
        }
        content.addView(shellCard())
        content.addView(vspace(20))
        renderProtoRow()
        refresh()
    }

    /**
     * One pass of read-only probing. The point is not to be clever: the router prints its own
     * usage text and its own files, and that is the only trustworthy description of this build.
     */
    private fun discoverAll() {
        uiScope.launch {
            statusLine.text = "Discovering CLI commands…"
            statusLine.setTextColor(Palette.AMBER)
            append("\n── discovery ──\n")
            val transcript = withContext(Dispatchers.IO) {
                val box = StringBuilder()
                try {
                    Cli.ensureOpen()
                    for (command in Cli.discovery) {
                        val out = try {
                            Cli.run(command)
                        } catch (t: Throwable) {
                            "[error] " + (t.message ?: "")
                        }
                        box.append("$ ").append(command).append('\n')
                        box.append(out.trim().ifEmpty { "[empty]" }).append("\n\n")
                    }
                } catch (t: Throwable) {
                    box.append("[error] ").append(t.message ?: "no session").append('\n')
                }
                box.toString()
            }
            append(transcript)
            statusLine.text = "Discovery finished — the raw text is above."
            statusLine.setTextColor(Palette.GREEN)
            refreshStateOnly()
        }
    }

    private fun statusCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT)
        val head = row { }
        head.addView(dot(Palette.INK3, 9f))
        stateChip = chip("Session closed", active = false, color = Palette.ACCENT_2)
        stateChip.text = "Session closed"
        head.addView(label("Status", 13f, Palette.INK, medium = true))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        head.addView(stateChip)
        card.addView(head)
        card.addView(vspace(8))
        card.addView(hairline())
        statusLine = label("Test the target and ports, then connect.", 10.5f, Palette.INK3)
        card.addView(vspace(8))
        card.addView(statusLine)
        card.addView(vspace(4))

        targetValue = valueRow(card, "Target")
        protoValue = valueRow(card, "Protocol")
        telnetValue = valueRow(card, "Telnet")
        sshValue = valueRow(card, "SSH")
        httpValue = valueRow(card, "Panel HTTP")
        tunnelValue = valueRow(card, "Tunnel")

        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("Test reachability", R.drawable.ic_ping, accent = false) { refresh(force = true) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            connectButton = fullButton("Connect", R.drawable.ic_router, accent = true) { toggleSession() }
            addView(connectButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(8))
        card.addView(fullButton("Backup config from the panel (same target)", R.drawable.ic_copy, accent = false) {
            backupOverTarget()
        })
        return card
    }

    private fun valueRow(parent: LinearLayout, key: String): TextView {
        val r = row { }
        r.setPadding(0, dp(6f), 0, dp(6f))
        r.addView(label(key, 11.5f, Palette.INK2))
        r.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val v = label("—", 11.5f, Palette.INK, medium = true, gravity = Gravity.END)
        v.maxLines = 2
        r.addView(v)
        parent.addView(r)
        parent.addView(hairline())
        return v
    }

    private fun refresh(force: Boolean = false) {
        targetValue.text = "${Tunnel.host()} · ${Tunnel.sourceLabel()}"
        protoValue.text = Cli.proto?.name ?: "—"
        tunnelValue.text = Tunnel.tunnelLinks().joinToString(" · ").ifEmpty { "No tunnel interface" }
        stateChip.text = if (Cli.isOpen) "Session open" else "Session closed"
        uiScope.launch {
            statusLine.text = "Testing ports…"
            statusLine.setTextColor(Palette.AMBER)
            val p = withContext(Dispatchers.IO) { Tunnel.probe() }
            telnetValue.text = if (p.telnet) "open · ${p.telnetMs} ms" else "Closed"
            telnetValue.setTextColor(if (p.telnet) Palette.GREEN else Palette.INK3)
            sshValue.text = if (p.ssh) "open · ${p.sshMs} ms" else "Closed"
            sshValue.setTextColor(if (p.ssh) Palette.GREEN else Palette.INK3)
            httpValue.text = if (p.http) "open" else "Closed"
            httpValue.setTextColor(if (p.http) Palette.GREEN else Palette.INK3)
            statusLine.text = when {
                p.telnet && p.ssh -> "Both telnet and SSH answer — Connect tries telnet first."
                p.telnet -> "Telnet is open. If you closed the WAN services this is LAN-only, which is exactly right."
                p.ssh -> "Only SSH is open; the app uses that."
                else -> "Neither is open. On the panel: Management -> Access Control -> Services, and enable TELNET on LAN."
            }
            statusLine.setTextColor(Palette.INK2)
            if (force) say("Test finished")
        }
    }

    private fun targetCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT_2)
        card.addView(label("Connection target", 13f, Palette.INK, medium = true))
        card.addView(vspace(4))
        card.addView(label(
            "Empty = the gateway of this network (auto). For a tunnel enter the modem address or its MagicDNS name," +
                "e.g. 100.x.y.z or modem.tailnet-name.ts.net.",
            10.5f, Palette.INK3
        ))
        card.addView(vspace(9))
        hostInput = textInput("Target address (empty = auto)", Prefs.tunnelHost)
        card.addView(hostInput)
        card.addView(vspace(8))
        card.addView(row {
            telnetInput = textInput("Telnet port", Prefs.telnetPort.toString(), numeric = true)
            addView(telnetInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            sshInput = textInput("SSH port", Prefs.sshPort.toString(), numeric = true)
            addView(sshInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(9))
        card.addView(label("Protocol order", 10f, Palette.INK3))
        card.addView(vspace(6))
        protoRow = row { }
        card.addView(protoRow)
        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("Save", R.drawable.ic_check, accent = true) { saveTarget() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("Forget commands", R.drawable.ic_refresh, accent = false) {
                Prefs.forgetCliBindings()
                say("Learned commands cleared")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        return card
    }

    private fun renderProtoRow() {
        protoRow.removeAllViews()
        val options = listOf("auto" to "Auto", "telnet" to "Telnet", "ssh" to "SSH")
        for ((value, text) in options) {
            val active = Prefs.cliProto == value
            val b = label(
                text, 11f, if (active) Palette.INK else Palette.INK2, medium = true, gravity = Gravity.CENTER
            )
            b.background = GlassDrawable(this, 12f, if (active) Palette.ACCENT else 0)
            b.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            b.tapFx()
            b.setOnClickListener {
                Prefs.cliProto = value
                renderProtoRow()
                say("Order: $text")
            }
            b.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8f) }
            protoRow.addView(b)
        }
    }

    private fun saveTarget() {
        Prefs.tunnelHost = hostInput.text.toString().trim()
        Prefs.telnetPort = telnetInput.text.toString().trim().toIntOrNull() ?: Prefs.telnetPort
        Prefs.sshPort = sshInput.text.toString().trim().toIntOrNull() ?: Prefs.sshPort
        Cli.disconnect()
        say("Saved — target: ${Tunnel.host()}")
        refresh(force = true)
    }

    private fun consoleCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 14f, accent = Palette.ACCENT_2)
        val head = row { }
        head.addView(label("Raw modem output", 13f, Palette.INK, medium = true))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val copy = label("Copy", 11f, Palette.ACCENT, medium = true)
        copy.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        copy.tapFx()
        copy.setOnClickListener { copyConsole() }
        head.addView(copy)
        head.addView(hspace(6))
        val clear = label("Clear", 11f, Palette.ACCENT_2, medium = true)
        clear.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        clear.tapFx()
        clear.setOnClickListener {
            buffer.setLength(0)
            consoleView.text = ""
            say("Console cleared")
        }
        head.addView(clear)
        card.addView(head)
        card.addView(vspace(8))

        consoleScroller = ScrollView(this)
        consoleScroller.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(230f)
        )
        consoleScroller.background = roundedBg(0x8A040608.toInt(), 16f, 0x22FFFFFF)
        consoleView = TextView(this)
        consoleView.typeface = Typeface.MONOSPACE
        consoleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f)
        consoleView.setTextColor(0xFFD9E2EC.toInt())
        consoleView.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        consoleView.textDirection = View.TEXT_DIRECTION_LTR
        consoleView.gravity = Gravity.START
        consoleView.setTextIsSelectable(true)
        consoleView.text = "Nothing has run yet."
        consoleScroller.addView(consoleView)
        card.addView(consoleScroller)
        card.addView(vspace(6))
        card.addView(label(
            "Exactly what the modem says, unedited. If you see invalid/unknown, this firmware lacks that command.",
            10f, Palette.INK3
        ))
        return card
    }

    private fun append(text: String) {
        if (buffer.isEmpty()) buffer.setLength(0)
        buffer.append(text)
        if (buffer.length > 24000) buffer.delete(0, buffer.length - 24000)
        consoleView.text = buffer.toString()
        consoleScroller.post {
            try {
                consoleScroller.fullScroll(View.FOCUS_DOWN)
            } catch (_: Throwable) {
            }
        }
    }

    private fun copyConsole() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("DL2640 CLI", buffer.toString()))
            say("Copied")
        } catch (_: Throwable) {
        }
    }

    private fun actionSection(group: String): LinearLayout {
        val box = column { }
        box.addView(sectionHeader(group))
        val note = when (group) {
            "Danger zone" -> "Needs two confirmations."
            "Control" -> "Needs one short confirmation."
            else -> "Read-only."
        }
        box.addView(label(note, 10f, Palette.INK3))
        box.addView(vspace(7))
        for (a in Cli.byGroup(group)) {
            box.addView(actionButton(a))
            box.addView(vspace(8))
        }
        return box
    }

    private fun actionButton(a: CliAction): LinearLayout {
        val accent = when {
            a.danger == 2 -> Palette.RED
            a.danger == 1 -> Palette.AMBER
            else -> Palette.ACCENT
        }
        val icon = when {
            a.danger == 2 -> R.drawable.ic_power
            a.danger == 1 -> R.drawable.ic_refresh
            else -> R.drawable.ic_ping
        }
        val card = glassCard(radiusDp = 18f, padDp = 12f, accent = accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(icon, 34f, accent, accent))
        card.addView(hspace(11))
        card.addView(column {
            addView(label(a.label, 12.5f, Palette.INK, medium = true))
            if (a.hint.isNotEmpty()) {
                addView(vspace(3))
                addView(label(a.hint, 10.5f, Palette.INK2))
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(label("Run", 10f, accent, medium = true).apply {
            background = GlassDrawable(context, 11f, accent)
            setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
        })
        card.tapFx()
        card.setOnClickListener { runAction(a) }
        return card
    }

    private fun runAction(a: CliAction) {
        if (a.danger == 0) {
            execute(a)
        } else {
            confirm(a)
        }
    }

    private fun confirm(a: CliAction) {
        val box = column { }
        box.addView(label(a.label, 15f, Palette.INK).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            if (a.danger == 2)
                "This command cannot be undone: ${a.candidates.first()} runs on the modem" +
                    (if (a.hint.isNotEmpty()) " — ${a.hint}" else "") + "."
            else
                "${a.candidates.first()} runs on the modem" + (if (a.hint.isNotEmpty()) " — ${a.hint}" else "") + ".",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Continue", R.drawable.ic_check, accent = false) {
                ref[0]?.dismiss()
                if (a.danger == 2) confirmTwice(a) else execute(a)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("Cancel", R.drawable.ic_close, accent = true) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    private fun confirmTwice(a: CliAction) {
        val box = column { }
        box.addView(label("Are you sure? — ${a.label}", 15f, Palette.RED).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            "If you are certain, tap the red button. Wi-Fi and internet may drop for a few minutes.",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Yes, run it", R.drawable.ic_power, accent = false) {
                ref[0]?.dismiss()
                execute(a)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("No", R.drawable.ic_close, accent = true) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    private fun execute(a: CliAction) {
        uiScope.launch {
            statusLine.text = "Running: ${a.label}"
            statusLine.setTextColor(Palette.AMBER)
            append("\n── ${a.label} ──\n")
            val (ok, command, output) = withContext(Dispatchers.IO) {
                try {
                    Cli.ensureOpen()
                    val outcome = Cli.runAction(a)
                    Triple(true, outcome.command, outcome.output)
                } catch (t: Throwable) {
                    Triple(false, "", t.message ?: "Could not run")
                }
            }
            if (ok) {
                if (command.isEmpty()) {
                    append("[none of the spellings of this command answered]\n")
                } else {
                    append("$ $command\n")
                }
                append(output.trim().ifEmpty { "[empty output]" })
                append("\n")
                statusLine.text = if (command.isEmpty())
                    "This firmware does not know that command — try the discovery list or the free shell."
                else
                    "$command ran."
                statusLine.setTextColor(if (command.isEmpty()) Palette.AMBER else Palette.GREEN)
            } else {
                append("[error] $output\n")
                statusLine.text = output
                statusLine.setTextColor(Palette.RED)
            }
            refreshStateOnly()
        }
    }

    private fun refreshStateOnly() {
        protoValue.text = Cli.proto?.name ?: "—"
        stateChip.text = if (Cli.isOpen) "Session open" else "Session closed"
        stateChip.setTextColor(if (Cli.isOpen) Palette.GREEN else Palette.INK2)
    }

    private fun toggleSession() {
        uiScope.launch {
            if (Cli.isOpen) {
                withContext(Dispatchers.IO) { Cli.disconnect() }
                append("\n[session closed]\n")
                statusLine.text = "Session closed."
                statusLine.setTextColor(Palette.INK2)
                refreshStateOnly()
                say("Left")
                return@launch
            }
            statusLine.text = "Connecting to ${Tunnel.host()}…"
            statusLine.setTextColor(Palette.AMBER)
            val result = withContext(Dispatchers.IO) {
                try {
                    val p = Cli.connect()
                    "opened with ${p.name}" to true
                } catch (t: Throwable) {
                    (t.message ?: "Connection failed") to false
                }
            }
            append("\n── connection ──\n")
            append(if (result.second) "[${result.first}]\n" else "[error] ${result.first}\n")
            if (result.second) {
                val banner = Cli.transcript.takeLast(700)
                append(banner)
                statusLine.text = result.first
                statusLine.setTextColor(Palette.GREEN)
            } else {
                statusLine.text = result.first
                statusLine.setTextColor(Palette.RED)
            }
            refreshStateOnly()
        }
    }

    private fun backupOverTarget() {
        uiScope.launch {
            statusLine.text = "Fetching the panel backup on ${Tunnel.host()}…"
            statusLine.setTextColor(Palette.AMBER)
            val entry = withContext(Dispatchers.IO) {
                try {
                    RouterApi.configure("http://${Tunnel.host()}")
                    RouterApi.login()
                    RouterApi.backupConfig(this@TunnelActivity)
                } catch (_: Throwable) {
                    null
                }
            }
            if (entry != null) {
                statusLine.text = "Backup saved: ${entry.name} (${entry.prettySize})"
                statusLine.setTextColor(Palette.GREEN)
                append("\n[backup] ${entry.name} · ${entry.prettySize}\n")
            } else {
                statusLine.text = "The panel returned no file for this target — check reachability first, then the panel login."
                statusLine.setTextColor(Palette.AMBER)
            }
        }
    }

    private fun shellCard(): LinearLayout {
        val card = glassCard(radiusDp = 20f, padDp = 14f, accent = Palette.ACCENT_2)
        card.addView(label("Free shell (advanced)", 13f, Palette.INK, medium = true))
        card.addView(vspace(4))
        card.addView(label(
            "Anything you type runs on the modem immediately. Until you switch it on there is no input box.",
            10.5f, Palette.INK3
        ))
        card.addView(vspace(9))
        shellToggle = Switch(this)
        shellToggle.text = "Open the free shell"
        shellToggle.setTextColor(Palette.INK)
        shellToggle.typeface = typeMedium()
        shellToggle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
        shellToggle.isChecked = Prefs.shellUnlocked
        shellToggle.setOnCheckedChangeListener { _, checked ->
            if (ignoreToggle) return@setOnCheckedChangeListener
            if (checked) {
                askShellUnlock()
            } else {
                Prefs.shellUnlocked = false
                renderShellBox()
                say("Free shell closed")
            }
        }
        card.addView(shellToggle)
        card.addView(vspace(8))
        shellBox = column { }
        card.addView(shellBox)
        renderShellBox()
        return card
    }

    private fun askShellUnlock() {
        val box = column { }
        box.addView(label("Turn on the free shell?", 15f, Palette.INK).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            "The free shell lets you send any command — exactly what you need to discover this firmware. " +
                "The risk: one wrong command can change the modem settings. From now on every command " +
                "is sent without an extra confirmation.",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Turn on", R.drawable.ic_check, accent = false) {
                ref[0]?.dismiss()
                Prefs.shellUnlocked = true
                renderShellBox()
                say("Free shell enabled")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("No", R.drawable.ic_close, accent = true) {
                ref[0]?.dismiss()
                ignoreToggle = true
                shellToggle.isChecked = false
                ignoreToggle = false
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    private fun renderShellBox() {
        if (!::shellBox.isInitialized) return
        shellBox.removeAllViews()
        if (!Prefs.shellUnlocked) {
            shellBox.addView(label("It is closed.", 10.5f, Palette.INK3))
            return
        }
        val input = textInput("Command (e.g. help)", "")
        input.typeface = Typeface.MONOSPACE
        shellBox.addView(input)
        shellBox.addView(vspace(8))
        shellBox.addView(row {
            addView(fullButton("Run", R.drawable.ic_check, accent = true) {
                val cmd = input.text.toString().trim()
                if (cmd.isEmpty()) {
                    say("Nothing typed")
                } else {
                    runRaw(cmd)
                    input.setText("")
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("help", R.drawable.ic_info, accent = false) {
                runRaw("help")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
    }

    private fun runRaw(command: String) {
        uiScope.launch {
            statusLine.text = "Running: $command"
            statusLine.setTextColor(Palette.AMBER)
            append("\n$ $command\n")
            val out = withContext(Dispatchers.IO) {
                try {
                    Cli.ensureOpen()
                    Cli.run(command)
                } catch (t: Throwable) {
                    "[error] ${t.message ?: "Could not run"}"
                }
            }
            append(out.trim().ifEmpty { "[empty output]" })
            append("\n")
            statusLine.text = "Ran: $command"
            statusLine.setTextColor(Palette.INK2)
            refreshStateOnly()
        }
    }

    override fun onDestroy() {
        try {
            Cli.disconnect()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}

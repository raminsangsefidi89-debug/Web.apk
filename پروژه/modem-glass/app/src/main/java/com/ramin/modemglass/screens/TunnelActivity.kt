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

/**
 * «تونل و CLI» — دکمه‌های ارتباطی، بدون باز کردن صفحهٔ پنل.
 *
 * دو چیز را از هم جدا نگه داشته‌ام:
 *   ۱. هدف (کجا وصل شویم): دروازهٔ خودکار، یا آدرسی که برای تونل (Tailscale/…) می‌دهی.
 *   ۲. فرمان (چه بگوییم): تلنت روی همین مودم، یا SSH اگر سرور SSH جایی جواب بدهد.
 *
 * هیچ دستوری از پیش «موفق» فرض نمی‌شود: خروجی خام مودم در کنسول می‌آید و
 * املایی که برای هر دکمه واقعاً جواب داد ذخیره می‌شود.
 */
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

    override fun title(): String = "تونل و CLI"
    override fun subtitle(): String = "دکمه‌های ارتباطی، بدون باز کردن صفحهٔ پنل"

    override fun build() {
        content.removeAllViews()
        content.addView(label(
            "مودم DSL-2640U خودش Tailscale ندارد. کاری که این صفحه می‌کند: از هر جایی که به " +
                "‎192.168.1.1‎ (یا آدرس تونلی) برسی، همان دکمه‌ها را می‌زنی و اپ روی تلنت — " +
                "یا اگر بود SSH — فرمان می‌فرستد. هیچ دستوری از پیش موفق فرض نشده؛ خروجی خام مودم را می‌بینی.",
            11.5f, Palette.INK2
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

    // ------------------------------------------------------------- وضعیت

    private fun statusCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT)
        val head = row { }
        head.addView(dot(Palette.INK3, 9f))
        stateChip = chip("جلسه بسته", active = false, color = Palette.ACCENT_2)
        stateChip.text = "جلسه بسته"
        head.addView(label("وضعیت", 13f, Palette.INK, medium = true))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        head.addView(stateChip)
        card.addView(head)
        card.addView(vspace(8))
        card.addView(hairline())
        statusLine = label("هدف و پورت‌ها را تست کن، بعد وصل شو.", 10.5f, Palette.INK3)
        card.addView(vspace(8))
        card.addView(statusLine)
        card.addView(vspace(4))

        targetValue = valueRow(card, "هدف")
        protoValue = valueRow(card, "پروتکل")
        telnetValue = valueRow(card, "تلنت")
        sshValue = valueRow(card, "SSH")
        httpValue = valueRow(card, "HTTP پنل")
        tunnelValue = valueRow(card, "تونل")

        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("تست دسترسی", R.drawable.ic_ping, accent = false) { refresh(force = true) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            connectButton = fullButton("اتصال", R.drawable.ic_router, accent = true) { toggleSession() }
            addView(connectButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(8))
        card.addView(fullButton("بکاپ config از پنل (از همین هدف)", R.drawable.ic_copy, accent = false) {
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
        tunnelValue.text = Tunnel.tunnelLinks().joinToString(" · ").ifEmpty { "بدون رابط تونل" }
        stateChip.text = if (Cli.isOpen) "جلسه باز" else "جلسه بسته"
        uiScope.launch {
            statusLine.text = "در حال تست پورت‌ها…"
            statusLine.setTextColor(Palette.AMBER)
            val p = withContext(Dispatchers.IO) { Tunnel.probe() }
            telnetValue.text = if (p.telnet) "باز · ${p.telnetMs} ms" else "بسته"
            telnetValue.setTextColor(if (p.telnet) Palette.GREEN else Palette.INK3)
            sshValue.text = if (p.ssh) "باز · ${p.sshMs} ms" else "بسته"
            sshValue.setTextColor(if (p.ssh) Palette.GREEN else Palette.INK3)
            httpValue.text = if (p.http) "باز" else "بسته"
            httpValue.setTextColor(if (p.http) Palette.GREEN else Palette.INK3)
            statusLine.text = when {
                p.telnet && p.ssh -> "هم تلنت هم SSH جواب می‌دهد — «اتصال» اول تلنت را امتحان می‌کند."
                p.telnet -> "تلنت باز است. اگر «سرویس‌های WAN» را بسته باشی، این باز بودن فقط از LAN است — درست است."
                p.ssh -> "فقط SSH باز است؛ اپ همان را استفاده می‌کند."
                else -> "هیچ‌کدام باز نیست. در پنل: «Management → Access Control → Services» و ردیف TELNET روی LAN را فعال کن."
            }
            statusLine.setTextColor(Palette.INK2)
            if (force) say("تست تمام شد")
        }
    }

    // ------------------------------------------------------------- هدف

    private fun targetCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT_2)
        card.addView(label("هدف اتصال", 13f, Palette.INK, medium = true))
        card.addView(vspace(4))
        card.addView(label(
            "خالی = دروازهٔ همین شبکه (خودکار). برای تونل، آدرس یا نام MagicDNS مودم را بگذار — " +
                "مثلاً ‎100.x.y.z‎ یا ‎modem.tailnet-name.ts.net‎.",
            10.5f, Palette.INK3
        ))
        card.addView(vspace(9))
        hostInput = textInput("آدرس هدف (خالی = خودکار)", Prefs.tunnelHost)
        card.addView(hostInput)
        card.addView(vspace(8))
        card.addView(row {
            telnetInput = textInput("پورت تلنت", Prefs.telnetPort.toString(), numeric = true)
            addView(telnetInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            sshInput = textInput("پورت SSH", Prefs.sshPort.toString(), numeric = true)
            addView(sshInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(9))
        card.addView(label("ترتیب پروتکل", 10f, Palette.INK3))
        card.addView(vspace(6))
        protoRow = row { }
        card.addView(protoRow)
        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("ذخیره", R.drawable.ic_check, accent = true) { saveTarget() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("فراموشی دستورها", R.drawable.ic_refresh, accent = false) {
                Prefs.forgetCliBindings()
                say("دستورهای یادگرفته‌شده پاک شد")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        return card
    }

    private fun renderProtoRow() {
        protoRow.removeAllViews()
        val options = listOf("auto" to "خودکار", "telnet" to "Telnet", "ssh" to "SSH")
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
                say("ترتیب: $text")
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
        say("ذخیره شد — هدف: ${Tunnel.host()}")
        refresh(force = true)
    }

    // ------------------------------------------------------------- کنسول

    private fun consoleCard(): LinearLayout {
        val card = glassCard(radiusDp = 22f, padDp = 14f, accent = Palette.ACCENT_2)
        val head = row { }
        head.addView(label("خروجی خام مودم", 13f, Palette.INK, medium = true))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val copy = label("کپی", 11f, Palette.ACCENT, medium = true)
        copy.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        copy.tapFx()
        copy.setOnClickListener { copyConsole() }
        head.addView(copy)
        head.addView(hspace(6))
        val clear = label("پاک", 11f, Palette.ACCENT_2, medium = true)
        clear.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        clear.tapFx()
        clear.setOnClickListener {
            buffer.setLength(0)
            consoleView.text = ""
            say("کنسول پاک شد")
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
        consoleView.text = "هنوز چیزی اجرا نشده."
        consoleScroller.addView(consoleView)
        card.addView(consoleScroller)
        card.addView(vspace(6))
        card.addView(label(
            "همان چیزی که مودم می‌گوید، بی‌ویرایش. اگر جایی «invalid/unknown» دیدی، یعنی این فریمور آن دستور را ندارد.",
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
            say("کپی شد")
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------- دکمه‌ها

    private fun actionSection(group: String): LinearLayout {
        val box = column { }
        box.addView(sectionHeader(group))
        val note = when (group) {
            "خطرناک" -> "دو تأیید می‌خواهد."
            "کنترل" -> "یک تأیید کوتاه."
            else -> "فقط‌خواندنی."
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
        card.addView(label("اجرا", 10f, accent, medium = true).apply {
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
                "این فرمان برگشت‌پذیر نیست: «${a.candidates.first()}» روی مودم اجرا می‌شود" +
                    (if (a.hint.isNotEmpty()) " — ${a.hint}" else "") + "."
            else
                "«${a.candidates.first()}» روی مودم اجرا می‌شود" + (if (a.hint.isNotEmpty()) " — ${a.hint}" else "") + ".",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("ادامه", R.drawable.ic_check, accent = false) {
                ref[0]?.dismiss()
                if (a.danger == 2) confirmTwice(a) else execute(a)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("انصراف", R.drawable.ic_close, accent = true) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    /** تأیید دوم برای کارهای برگشت‌ناپذیر. */
    private fun confirmTwice(a: CliAction) {
        val box = column { }
        box.addView(label("مطمئنی؟ — ${a.label}", 15f, Palette.RED).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            "اگر مطمئنی، دکمهٔ قرمز را بزن. اتصال Wi-Fi/اینترنت ممکن است چند دقیقه قطع شود.",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("بله، اجرا کن", R.drawable.ic_power, accent = false) {
                ref[0]?.dismiss()
                execute(a)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("نه", R.drawable.ic_close, accent = true) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    private fun execute(a: CliAction) {
        uiScope.launch {
            statusLine.text = "اجرا: ${a.label}"
            statusLine.setTextColor(Palette.AMBER)
            append("\n── ${a.label} ──\n")
            val (ok, command, output) = withContext(Dispatchers.IO) {
                try {
                    Cli.ensureOpen()
                    val outcome = Cli.runAction(a)
                    Triple(true, outcome.command, outcome.output)
                } catch (t: Throwable) {
                    Triple(false, "", t.message ?: "اجرا نشد")
                }
            }
            if (ok) {
                if (command.isEmpty()) {
                    append("[هیچ‌کدام از املاهای این دستور جواب نداد]\n")
                } else {
                    append("$ $command\n")
                }
                append(output.trim().ifEmpty { "[خروجی خالی]" })
                append("\n")
                statusLine.text = if (command.isEmpty())
                    "این فریمور این دستور را نشناخت — «فهرست دستورها» یا شل آزاد را امتحان کن."
                else
                    "«$command» اجرا شد."
                statusLine.setTextColor(if (command.isEmpty()) Palette.AMBER else Palette.GREEN)
            } else {
                append("[خطا] $output\n")
                statusLine.text = output
                statusLine.setTextColor(Palette.RED)
            }
            refreshStateOnly()
        }
    }

    private fun refreshStateOnly() {
        protoValue.text = Cli.proto?.name ?: "—"
        stateChip.text = if (Cli.isOpen) "جلسه باز" else "جلسه بسته"
        stateChip.setTextColor(if (Cli.isOpen) Palette.GREEN else Palette.INK2)
    }

    private fun toggleSession() {
        uiScope.launch {
            if (Cli.isOpen) {
                withContext(Dispatchers.IO) { Cli.disconnect() }
                append("\n[جلسه بسته شد]\n")
                statusLine.text = "جلسه بسته شد."
                statusLine.setTextColor(Palette.INK2)
                refreshStateOnly()
                say("قطع شد")
                return@launch
            }
            statusLine.text = "در حال اتصال به ${Tunnel.host()}…"
            statusLine.setTextColor(Palette.AMBER)
            val result = withContext(Dispatchers.IO) {
                try {
                    val p = Cli.connect()
                    "باز شد با ${p.name}" to true
                } catch (t: Throwable) {
                    (t.message ?: "اتصال انجام نشد") to false
                }
            }
            append("\n── اتصال ──\n")
            append(if (result.second) "[${result.first}]\n" else "[خطا] ${result.first}\n")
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
            statusLine.text = "در حال گرفتن بکاپ از پنل روی ${Tunnel.host()}…"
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
                statusLine.text = "بکاپ ذخیره شد: ${entry.name} (${entry.prettySize})"
                statusLine.setTextColor(Palette.GREEN)
                append("\n[بکاپ] ${entry.name} · ${entry.prettySize}\n")
            } else {
                statusLine.text = "پنل روی این هدف فایلی برنگرداند — اول «تست دسترسی» و بعد ورود پنل را بررسی کن."
                statusLine.setTextColor(Palette.AMBER)
            }
        }
    }

    // ------------------------------------------------------------- شل آزاد

    private fun shellCard(): LinearLayout {
        val card = glassCard(radiusDp = 20f, padDp = 14f, accent = Palette.ACCENT_2)
        card.addView(label("شل آزاد (پیشرفته)", 13f, Palette.INK, medium = true))
        card.addView(vspace(4))
        card.addView(label(
            "هر دستوری که تایپ کنی همان لحظه روی مودم اجرا می‌شود. تا خودت روشنش نکنی، جعبهٔ تایپ وجود ندارد.",
            10.5f, Palette.INK3
        ))
        card.addView(vspace(9))
        shellToggle = Switch(this)
        shellToggle.text = "باز کردن شل آزاد"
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
                say("شل آزاد بسته شد")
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
        box.addView(label("شل آزاد روشن شود؟", 15f, Palette.INK).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            "با شل آزاد می‌توانی دستور دلخواه بفرستی؛ همان چیزی که برای کشف دستورهای همین فریمور لازم است. " +
                "خطرش این است که یک دستور اشتباه می‌تواند تنظیمات مودم را عوض کند. از این به بعد هر دستور " +
                "بدون تأیید اضافه ارسال می‌شود.",
            11f, Palette.INK2
        ))
        box.addView(vspace(12))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("روشن کن", R.drawable.ic_check, accent = false) {
                ref[0]?.dismiss()
                Prefs.shellUnlocked = true
                renderShellBox()
                say("شل آزاد روشن شد")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("نه", R.drawable.ic_close, accent = true) {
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
            shellBox.addView(label("بسته است.", 10.5f, Palette.INK3))
            return
        }
        val input = textInput("دستور (مثلاً help)", "")
        input.typeface = Typeface.MONOSPACE
        shellBox.addView(input)
        shellBox.addView(vspace(8))
        shellBox.addView(row {
            addView(fullButton("اجرا", R.drawable.ic_check, accent = true) {
                val cmd = input.text.toString().trim()
                if (cmd.isEmpty()) {
                    say("چیزی تایپ نشده")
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
            statusLine.text = "اجرا: $command"
            statusLine.setTextColor(Palette.AMBER)
            append("\n$ $command\n")
            val out = withContext(Dispatchers.IO) {
                try {
                    Cli.ensureOpen()
                    Cli.run(command)
                } catch (t: Throwable) {
                    "[خطا] ${t.message ?: "اجرا نشد"}"
                }
            }
            append(out.trim().ifEmpty { "[خروجی خالی]" })
            append("\n")
            statusLine.text = "اجرا شد: $command"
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

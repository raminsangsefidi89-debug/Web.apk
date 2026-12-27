package com.ramin.modemglass.screens

import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Tool
import com.ramin.modemglass.data.ToolCtx
import com.ramin.modemglass.data.ToolResult
import com.ramin.modemglass.data.Toolkit
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.launch

/**
 * جعبه‌ابزار: همهٔ ابزارها واقعی‌اند و همین‌جا اجرا می‌شوند.
 * جست‌وجو، گروه‌بندی و یک برگهٔ نتیجه برای هر ابزار.
 */
class ToolboxActivity : GlassActivity() {

    private lateinit var listHost: LinearLayout
    private lateinit var search: EditText
    private lateinit var countLabel: TextView
    private var filter = ""

    override fun title(): String = "جعبه‌ابزار"
    override fun subtitle(): String = "${Toolkit.count()} ابزار واقعی · شبکه، MAC، آی‌پی، امنیت"

    override fun build() {
        content.removeAllViews()
        content.addView(label(
            "${Toolkit.count()} ابزار دیگر اضافه شد. هر کدام روی همین گوشی یا همین شبکه اجرا می‌شود؛ " +
                "هیچ نتیجه‌ای از پیش نوشته نشده. ابزارهایی که ورودی می‌خواهند، همان‌جا فرم نشان می‌دهند.",
            11.5f, Palette.INK2
        ))
        content.addView(vspace(12))
        search = textInput("جست‌وجو در ابزارها…", "")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter = s?.toString()?.trim().orEmpty()
                render()
            }
        })
        content.addView(search)
        content.addView(vspace(10))
        countLabel = label("", 10.5f, Palette.INK3)
        content.addView(countLabel)
        content.addView(vspace(10))
        listHost = column { }
        content.addView(listHost)
        content.addView(vspace(20))
        render()
    }

    private fun render() {
        listHost.removeAllViews()
        val all = Toolkit.all
        val list = if (filter.isEmpty()) all else all.filter {
            it.title.contains(filter, true) || it.subtitle.contains(filter, true) ||
                it.group.contains(filter, true) || it.id.contains(filter, true)
        }
        countLabel.text = "${list.size} ابزار از ${all.size}"
        if (list.isEmpty()) {
            val empty = glassCard(radiusDp = 20f, padDp = 16f)
            empty.addView(label("ابزاری با این نام پیدا نشد.", 12f, Palette.INK2))
            listHost.addView(empty)
            return
        }
        var group = ""
        for (tool in list) {
            if (tool.group != group) {
                if (group.isNotEmpty()) listHost.addView(vspace(12))
                listHost.addView(sectionHeader(tool.group))
                listHost.addView(vspace(8))
                group = tool.group
            }
            listHost.addView(toolRow(tool))
            listHost.addView(vspace(8))
        }
    }

    private fun toolRow(tool: Tool): LinearLayout {
        val accent = accentFor(tool.group)
        val card = glassCard(radiusDp = 18f, padDp = 13f, accent = accent, vertical = false)
        card.gravity = Gravity.CENTER_VERTICAL
        card.addView(iconCircle(R.drawable.ic_tools, 34f, accent, accent))
        card.addView(hspace(12))
        card.addView(column {
            addView(label(tool.title, 12.5f, Palette.INK, medium = true))
            addView(vspace(3))
            addView(label(tool.subtitle, 10.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(label(if (tool.inputs.isEmpty()) "اجرا" else "ورودی", 10f, accent, medium = true).apply {
            background = GlassDrawable(context, 11f, accent)
            setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
        })
        card.isClickable = true
        card.setOnClickListener { open(tool) }
        return card
    }

    private fun accentFor(group: String): Int = when (group) {
        "شبکه" -> Palette.ACCENT
        "MAC" -> Palette.AMBER
        "آی‌پی" -> Palette.ACCENT_2
        "امنیت" -> Palette.RED
        "دستگاه" -> Palette.GREEN
        "پنل مودم" -> Palette.AMBER
        "وای‌فای" -> 0xFF63E6BE.toInt()
        else -> Palette.INK2
    }

    private fun open(tool: Tool) {
        if (tool.inputs.isEmpty()) {
            run(tool, emptyList())
            return
        }
        val box = column { }
        box.addView(label(tool.title, 16f, Palette.INK).apply { typeBold() })
        box.addView(vspace(4))
        box.addView(label(tool.subtitle, 11f, Palette.INK2))
        box.addView(vspace(12))
        val inputs = ArrayList<EditText>()
        for (field in tool.inputs) {
            box.addView(label(field.hint, 10f, Palette.INK3))
            box.addView(vspace(4))
            val input = textInput(field.hint, field.value, numeric = field.numeric)
            inputs.add(input)
            box.addView(input)
            box.addView(vspace(9))
        }
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("اجرا", R.drawable.ic_check, accent = true) {
                val values = inputs.map { it.text.toString() }
                ref[0]?.dismiss()
                run(tool, values)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("بستن", R.drawable.ic_close, accent = false) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

    private fun run(tool: Tool, values: List<String>) {
        uiScope.launch {
            val working = column { }
            working.addView(label(tool.title, 15f, Palette.INK).apply { typeBold() })
            working.addView(vspace(10))
            working.addView(label("در حال اجرا…", 12f, Palette.ACCENT))
            val dialog = Sheets.show(this@ToolboxActivity, working)
            val result: ToolResult = try {
                tool.run(ToolCtx(this@ToolboxActivity, values))
            } catch (t: Throwable) {
                ToolResult(note = t.message ?: "اجرا نشد", ok = false)
            }
            dialog.dismiss()
            showResult(tool, result)
        }
    }

    private fun showResult(tool: Tool, result: ToolResult) {
        val box = column { }
        box.addView(label(tool.title, 16f, Palette.INK).apply { typeBold() })
        box.addView(vspace(4))
        box.addView(label(
            if (result.ok) "انجام شد" else "بدون نتیجهٔ قطعی",
            11f, if (result.ok) Palette.GREEN else Palette.AMBER, medium = true
        ))
        box.addView(vspace(12))
        if (result.rows.isEmpty()) {
            box.addView(label("ردیفی برای نمایش نیست.", 11.5f, Palette.INK2))
        }
        for ((k, v) in result.rows) {
            val r = row { }
            r.setPadding(0, dp(5f), 0, dp(5f))
            r.addView(label(k, 11.5f, Palette.INK2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f))
            r.addView(label(v, 11.5f, Palette.INK, medium = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f))
            box.addView(r)
            box.addView(hairline())
        }
        if (result.note.isNotEmpty()) {
            box.addView(vspace(10))
            box.addView(label(result.note, 10.5f, Palette.INK3))
        }
        box.addView(vspace(12))
        box.addView(row {
            addView(fullButton("کپی نتیجه", R.drawable.ic_copy, accent = true) {
                val text = buildString {
                    append(tool.title).append('\n')
                    for ((k, v) in result.rows) append(k).append(": ").append(v).append('\n')
                    if (result.copy.isNotEmpty()) append(result.copy)
                }
                copy(text)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("بستن", R.drawable.ic_close, accent = false) { },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        Sheets.show(this, box)
    }

    private fun copy(text: String) {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("DL2640", text))
            toast("کپی شد")
        } catch (_: Throwable) {
        }
    }
}

package com.ramin.modemglass.screens

import android.app.Dialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

/**
 * First-run modem picker. The choice is stored on the device, so the app asks once
 * and never again; it can be changed later from Settings.
 */
object ModemPicker {

    data class Option(val model: String, val title: String, val subtitle: String, val accent: Int)

    val options = listOf(
        Option("D-Link DSL-2640U", "D-Link DSL-2640U", "ADSL2+ · 4 × LAN · Wi-Fi N · WPS", Palette.ACCENT),
        Option("D-Link DSL-2640U/N", "D-Link DSL-2640U/N", "Same panel, alternate hardware revision", Palette.ACCENT_2),
        Option("Other D-Link ADSL modem", "Another D-Link ADSL modem", "The app will use the same panel flow", Palette.AMBER),
        Option("Auto-detect", "Auto-detect from the modem", "Read the model from the panel banner", Palette.GREEN)
    )

    fun show(context: Context, cancelable: Boolean = true, onPicked: (String) -> Unit = {}): Dialog {
        val box = column { }
        box.addView(label("Choose your modem", 18f, Palette.INK).apply { typeBold() })
        box.addView(vspace(6))
        box.addView(label(
            "This is saved on the phone, so you are asked only once. You can change it later in Settings.",
            11f, Palette.INK2
        ))
        box.addView(vspace(14))

        var dialog: Dialog? = null
        options.forEach { opt ->
            val card = glassCard(radiusDp = 20f, padDp = 14f, accent = opt.accent, vertical = false)
            card.addView(iconCircle(R.drawable.ic_router, 38f, opt.accent, opt.accent))
            card.addView(spacer(context, 12))
            card.addView(column {
                addView(label(opt.title, 13f, Palette.INK).apply { typeBold() })
                addView(vspace(4))
                addView(label(opt.subtitle, 10.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.isClickable = true
            card.setOnClickListener {
                Prefs.modemModel = opt.model
                dialog?.dismiss()
                onPicked(opt.model)
            }
            box.addView(card)
            box.addView(vspace(9))
        }
        if (cancelable) {
            box.addView(vspace(4))
            box.addView(label("Cancel", 12f, Palette.INK3, medium = true).apply {
                setPadding(dp(4f), dp(10f), dp(4f), dp(4f))
                setOnClickListener { dialog?.dismiss() }
            })
        }
        dialog = Sheets.show(context, box)
        if (!cancelable) {
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
        }
        return dialog
    }

    fun current(): String = Prefs.modemModel.ifEmpty { "D-Link DSL-2640U" }

    private fun spacer(context: Context, dp: Int): View {
        val v = View(context)
        v.layoutParams = LinearLayout.LayoutParams(context.dp(dp.toFloat()), 1)
        return v
    }
}

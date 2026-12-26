package com.ramin.modemglass.screens

import android.app.Dialog
import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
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
        val ctx = context
        val box = ctx.column { }
        box.addView(ctx.label("Choose your modem", 18f, Palette.INK).apply { typeface = typeBold() })
        box.addView(ctx.vspace(6))
        box.addView(ctx.label(
            "This is saved on the phone, so you are asked only once. You can change it later in Settings.",
            11f, Palette.INK2
        ))
        box.addView(ctx.vspace(14))

        var dialog: Dialog? = null
        options.forEach { opt ->
            val card = ctx.glassCard(radiusDp = 20f, padDp = 14f, accent = opt.accent, vertical = false)
            card.addView(ctx.iconCircle(R.drawable.ic_router, 38f, opt.accent, opt.accent))
            card.addView(ctx.hspace(12))
            card.addView(ctx.column {
                addView(ctx.label(opt.title, 13f, Palette.INK).apply { typeface = typeBold() })
                addView(ctx.vspace(4))
                addView(ctx.label(opt.subtitle, 10.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.isClickable = true
            card.setOnClickListener {
                Prefs.modemModel = opt.model
                dialog?.dismiss()
                onPicked(opt.model)
            }
            box.addView(card)
            box.addView(ctx.vspace(9))
        }
        if (cancelable) {
            box.addView(ctx.vspace(4))
            box.addView(ctx.label("Cancel", 12f, Palette.INK3, medium = true).apply {
                setPadding(ctx.dp(4f), ctx.dp(10f), ctx.dp(4f), ctx.dp(4f))
                setOnClickListener { dialog?.dismiss() }
            })
        }
        dialog = Sheets.show(ctx, box)
        if (!cancelable) {
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
        }
        return dialog
    }

    fun current(): String = Prefs.modemModel.ifEmpty { "D-Link DSL-2640U" }
}

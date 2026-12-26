package com.ramin.modemglass.ui

import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// نسخه‌ی View از سازنده‌ها تا داخل ویوها بتوان بدون context صدا زد

fun View.label(
    txt: CharSequence,
    sizeSp: Float = 14f,
    color: Int = Palette.INK,
    medium: Boolean = false,
    gravity: Int = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
): TextView = context.label(txt, sizeSp, color, medium, gravity)

fun View.row(build: LinearLayout.() -> Unit): LinearLayout = context.row(build)
fun View.column(build: LinearLayout.() -> Unit): LinearLayout = context.column(build)
fun View.vspace(dp: Int): View = context.vspace(dp)
fun View.hspace(dp: Int): View = context.hspace(dp)
fun View.glassCard(radiusDp: Float = 26f, padDp: Float = 16f, accent: Int = 0, vertical: Boolean = true): LinearLayout =
    context.glassCard(radiusDp, padDp, accent, vertical)

fun View.chip(text: String, active: Boolean = true, color: Int = Palette.ACCENT): TextView = context.chip(text, active, color)
fun View.dot(color: Int, sizeDp: Float = 9f): View = context.dot(color, sizeDp)
fun View.sectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null): LinearLayout =
    context.sectionHeader(title, action, onAction)

fun View.keyValueRow(key: String, value: String, accent: Int = Palette.INK): LinearLayout =
    context.keyValueRow(key, value, accent)

fun View.hairline(): View = context.hairline()
fun View.button(text: String, accent: Boolean = true, iconRes: Int = 0, onClick: () -> Unit): LinearLayout =
    context.button(text, accent, iconRes, onClick)

fun View.fullButton(text: String, iconRes: Int = 0, accent: Boolean = true, onClick: () -> Unit): LinearLayout =
    context.fullButton(text, iconRes, accent, onClick)

fun View.toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
    context.toggle(title, subtitle, checked, onChange)

fun View.textInput(hint: String, value: String, password: Boolean = false, numeric: Boolean = false): EditText =
    context.textInput(hint, value, password, numeric)

fun View.icon(res: Int, sizeDp: Float, tint: Int = Palette.INK): ImageView = context.icon(res, sizeDp, tint)
fun View.iconCircle(res: Int, sizeDp: Float = 40f, tint: Int = Palette.INK, accent: Int = 0): FrameLayout =
    context.iconCircle(res, sizeDp, tint, accent)

fun View.progressLine(progress: Float = 0f, color: Int = Palette.ACCENT): ProgressLineView = context.progressLine(progress, color)

fun View.pageHeader(title: String, subtitle: String? = null, action: View? = null): LinearLayout =
    context.pageHeader(title, subtitle, action)

fun View.dp(v: Float): Int = context.dp(v)
fun View.dpf(v: Float): Float = context.dpf(v)
fun View.qr(text: String, size: Int): android.graphics.Bitmap? = context.qr(text, size)

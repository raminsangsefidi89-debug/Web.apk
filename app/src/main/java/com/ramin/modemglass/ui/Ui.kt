package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** پالت رنگی — تکیه بر یک رنگ تأکید و شیشه‌ی خنثی */
object Palette {
    const val CANVAS = 0xFF05070A.toInt()
    const val CANVAS_2 = 0xFF0A0F16.toInt()
    const val INK = 0xFFF2F6FB.toInt()
    const val INK2 = 0xFF9EA9B8.toInt()
    const val INK3 = 0xFF6C7888.toInt()
    const val ACCENT = 0xFF37B6FF.toInt()
    const val ACCENT_2 = 0xFF7C6BFF.toInt()
    const val AMBER = 0xFFFFB347.toInt()
    const val AMBER_DIM = 0xFF8A6526.toInt()
    const val GREEN = 0xFF34D399.toInt()
    const val RED = 0xFFFF5A5F.toInt()
    const val HAIRLINE = 0x1FFFFFFF
}

fun Int.alpha(a: Int): Int = (this and 0x00FFFFFF) or ((a.coerceIn(0, 255)) shl 24)

fun Int.mix(other: Int, t: Float): Int {
    val r = (Color.red(this) * (1 - t) + Color.red(other) * t).toInt()
    val g = (Color.green(this) * (1 - t) + Color.green(other) * t).toInt()
    val b = (Color.blue(this) * (1 - t) + Color.blue(other) * t).toInt()
    return Color.rgb(r, g, b)
}

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.sp(v: Float): Float = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics
)

fun typeMedium(): Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
fun typeRegular(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

fun Context.label(
    txt: CharSequence,
    sizeSp: Float = 14f,
    color: Int = Palette.INK,
    medium: Boolean = false,
    gravity: Int = Gravity.END or Gravity.CENTER_VERTICAL
): TextView {
    val t = TextView(this)
    t.text = txt
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    t.setTextColor(color)
    t.typeface = if (medium) typeMedium() else typeRegular()
    t.gravity = gravity
    t.includeFontPadding = false
    t.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return t
}

fun Context.vspace(dpValue: Int): View {
    val v = View(this)
    v.layoutParams = LinearLayout.LayoutParams(1, dp(dpValue.toFloat()))
    return v
}

fun Context.hspace(dpValue: Int): View {
    val v = View(this)
    v.layoutParams = LinearLayout.LayoutParams(dp(dpValue.toFloat()), 1)
    return v
}

fun Context.row(build: LinearLayout.() -> Unit): LinearLayout {
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER_VERTICAL
    r.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    r.build()
    return r
}

fun Context.column(build: LinearLayout.() -> Unit): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = LinearLayout.VERTICAL
    c.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    c.build()
    return c
}

/** کارت شیشه‌ای با گوشه‌های گرد و حاشیه‌ی نوری */
fun Context.glassCard(
    radiusDp: Float = 26f,
    padDp: Float = 16f,
    accent: Int = 0,
    vertical: Boolean = true
): LinearLayout {
    val box = LinearLayout(this)
    box.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    box.background = GlassDrawable(this, radiusDp, accent)
    box.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
    box.clipToOutline = false
    box.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return box
}

/** دایره‌ی شیشه‌ای (برای آواتار و آیکون) */
fun glassCircle(context: Context, sizeDp: Float): FrameLayout {
    val f = FrameLayout(context)
    f.background = GlassDrawable(context, sizeDp / 2f, Palette.ACCENT, circle = true)
    f.layoutParams = LinearLayout.LayoutParams(context.dp(sizeDp), context.dp(sizeDp))
    return f
}

fun roundedBg(color: Int, radiusDp: Float, strokeColor: Int = 0, strokeDp: Float = 1f): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusDp * 3f
    d.setColor(color)
    if (strokeColor != 0) d.setStroke(strokeDp.toInt().coerceAtLeast(1), strokeColor)
    return d
}

fun View.setOnClickOnce(block: () -> Unit) {
    setOnClickListener { block() }
}

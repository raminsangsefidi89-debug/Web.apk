package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.ramin.modemglass.R

object Palette {
    const val CANVAS = 0xFF000000.toInt()
    const val CANVAS_2 = 0xFF07080B.toInt()
    const val INK = 0xFFF6F8FB.toInt()
    const val INK2 = 0xFFA4ACB7.toInt()
    const val INK3 = 0xFF6E747C.toInt()
    const val ACCENT = 0xFFE9EEF5.toInt()
    const val ACCENT_2 = 0xFF97A1AE.toInt()
    const val AMBER = 0xFFFFB347.toInt()
    const val GREEN = 0xFF34D399.toInt()
    const val RED = 0xFFFF5A5F.toInt()
}

fun Int.alpha(a: Int): Int = (this and 0x00FFFFFF) or ((a.coerceIn(0, 255)) shl 24)

fun Int.mix(other: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    val a = ((this ushr 24) and 0xFF)
    val r = ((this shr 16) and 0xFF)
    val g = ((this shr 8) and 0xFF)
    val b = (this and 0xFF)
    val ar = ((other shr 16) and 0xFF)
    val ag = ((other shr 8) and 0xFF)
    val ab = (other and 0xFF)
    val na = (a + (((other ushr 24) and 0xFF) - a) * f).toInt()
    val nr = (r + (ar - r) * f).toInt()
    val ng = (g + (ag - g) * f).toInt()
    val nb = (b + (ab - b) * f).toInt()
    return (na shl 24) or (nr shl 16) or (ng shl 8) or nb
}

/** فونت Inter که در App بارگذاری می‌شود؛ اگر نبود، فونت سیستم. */
object Fonts {
    private var regularTf: Typeface? = null
    private var mediumTf: Typeface? = null
    private var boldTf: Typeface? = null
    private var blackTf: Typeface? = null

    fun init(context: Context) {
        val app = context.applicationContext
        fun load(id: Int, family: String): Typeface? = try {
            ResourcesCompat.getFont(app, id) ?: Typeface.create(family, Typeface.NORMAL)
        } catch (_: Throwable) {
            Typeface.create(family, Typeface.NORMAL)
        }
        regularTf = load(R.font.inter_regular, "sans-serif")
        mediumTf = load(R.font.inter_medium, "sans-serif-medium")
        boldTf = load(R.font.inter_semibold, "sans-serif-medium")
        blackTf = load(R.font.inter_extrabold, "sans-serif-black")
    }

    val regular: Typeface get() = regularTf ?: Typeface.DEFAULT
    val medium: Typeface get() = mediumTf ?: Typeface.DEFAULT_BOLD
    val bold: Typeface get() = boldTf ?: Typeface.DEFAULT_BOLD
    val black: Typeface get() = blackTf ?: Typeface.DEFAULT_BOLD
}

fun typeRegular(): Typeface = Fonts.regular
fun typeMedium(): Typeface = Fonts.medium
fun typeBold(): Typeface = Fonts.bold
fun typeBlack(): Typeface = Fonts.black

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.sp(v: Float): Float = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics
)

fun Context.label(
    txt: CharSequence,
    sizeSp: Float = 14f,
    color: Int = Palette.INK,
    medium: Boolean = false,
    gravity: Int = Gravity.START or Gravity.CENTER_VERTICAL
): TextView {
    val t = TextView(this)
    t.text = txt
    t.setTextColor(color)
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    t.typeface = if (medium) typeMedium() else typeRegular()
    t.includeFontPadding = false
    t.gravity = gravity
    t.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return t
}

/** فاصله‌ی افقی داخل ردیف‌ها (بدون نیاز به Context) */
fun android.widget.LinearLayout.hspace(dpValue: Int): View {
    val v = View(context)
    v.layoutParams = android.widget.LinearLayout.LayoutParams(context.dp(dpValue.toFloat()), 1)
    return v
}

/** فاصله‌ی عمودی داخل ستون‌ها */
fun android.widget.LinearLayout.vgap(dpValue: Int): View {
    val v = View(context)
    v.layoutParams = android.widget.LinearLayout.LayoutParams(1, context.dp(dpValue.toFloat()))
    return v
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

/** کارت شیشه‌ای با شعاع و حاشیهٔ داخلی */
fun Context.glassCard(
    radiusDp: Float = 24f,
    padDp: Float = 16f,
    accent: Int = 0,
    vertical: Boolean = true
): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    c.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
    c.background = GlassDrawable(this, radiusDp, accent)
    c.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return c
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
    var busy = false
    setOnClickListener {
        if (busy) return@setOnClickListener
        busy = true
        block()
        postDelayed({ busy = false }, 450)
    }
}

/** ورود نرم کارت‌ها: محو + کمی بالا آمدن (انیمیشن صفحه) */
fun View.animateIn(delay: Long = 0, offsetDp: Float = 18f) {
    alpha = 0f
    translationY = context.dpf(offsetDp)
    postDelayed({
        animate().alpha(1f).translationY(0f)
            .setDuration(340)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }, delay)
}

/**
 * بازخورد لمس: موج شیشه‌ای + کوچک‌شدن کوتاه + لرزش خفیف.
 * روی هر کارت یا دکمه‌ای که کلیک‌پذیر است صدا زده می‌شود تا کاربر همیشه
 * بفهمد ضربه‌اش ثبت شده است.
 */
fun View.tapFx(scale: Float = 0.975f) {
    isClickable = true
    isFocusable = true
    try {
        foreground = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, null
        )
    } catch (_: Throwable) {
    }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN ->
                v.animate().scaleX(scale).scaleY(scale).setDuration(80).start()
            android.view.MotionEvent.ACTION_UP,
            android.view.MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }
    setOnLongClickListener { false }
}

/** پیام کوتاه یکسان در کل برنامه (به‌جای دکمهٔ بی‌واکنش). */
fun Context.say(message: String) {
    try {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
    }
}

/** ضربهٔ کوچک برای دکمه‌ها */
fun View.pressBounce() {
    setOnTouchListener { v, e ->
        when (e.action) {
            android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }
        false
    }
}

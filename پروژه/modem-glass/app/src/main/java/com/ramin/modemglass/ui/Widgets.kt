package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

// ---------------------------------------------------------------- سازنده‌ها

fun Context.icon(res: Int, sizeDp: Float, tint: Int = Palette.INK): ImageView {
    val iv = ImageView(this)
    iv.setImageResource(res)
    iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
    val s = dp(sizeDp)
    iv.layoutParams = LinearLayout.LayoutParams(s, s)
    iv.scaleType = ImageView.ScaleType.FIT_CENTER
    return iv
}

fun Context.iconCircle(res: Int, sizeDp: Float = 40f, tint: Int = Palette.INK, accent: Int = 0): FrameLayout {
    val f = FrameLayout(this)
    f.background = GlassDrawable(this, sizeDp / 2f, accent, circle = true)
    val s = dp(sizeDp)
    f.layoutParams = LinearLayout.LayoutParams(s, s)
    val iv = icon(res, sizeDp * 0.44f, tint)
    val lp = FrameLayout.LayoutParams(dp(sizeDp * 0.44f), dp(sizeDp * 0.44f))
    lp.gravity = Gravity.CENTER
    iv.layoutParams = lp
    f.addView(iv)
    return f
}

fun Context.chip(text: String, active: Boolean = true, color: Int = Palette.ACCENT): TextView {
    val t = label(text, 12f, if (active) Palette.INK else Palette.INK2, true, Gravity.CENTER)
    val bg = GradientDrawable()
    bg.shape = GradientDrawable.RECTANGLE
    bg.cornerRadius = dpf(13f)
    bg.setColor(if (active) color.alpha(52) else 0x14FFFFFF)
    bg.setStroke(dp(1f).coerceAtLeast(1), if (active) color.alpha(130) else 0x1FFFFFFF)
    t.background = bg
    t.setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
    t.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { marginEnd = dp(6f) }
    return t
}

fun Context.dot(color: Int, sizeDp: Float = 9f): View {
    val v = View(this)
    val s = dp(sizeDp)
    val d = GradientDrawable()
    d.shape = GradientDrawable.OVAL
    d.setColor(color)
    v.background = d
    v.layoutParams = LinearLayout.LayoutParams(s, s).apply { marginEnd = dp(6f) }
    return v
}

fun Context.sectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null): LinearLayout {
    val r = row { }
    r.addView(label(title, 15f, Palette.INK, true, Gravity.START))
    r.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
    if (action != null) {
        val a = label(action, 12f, Palette.ACCENT, true, Gravity.END)
        a.setPadding(dp(8f), dp(4f), dp(2f), dp(4f))
        if (onAction != null) a.setOnClickListener { onAction() }
        r.addView(a)
    }
    r.setPadding(dp(2f), dp(8f), dp(2f), dp(8f))
    return r
}

fun Context.keyValueRow(key: String, value: String, accent: Int = Palette.INK): LinearLayout {
    val r = row { }
    r.setPadding(0, dp(8f), 0, dp(8f))
    r.addView(label(key, 12.5f, Palette.INK2, false, Gravity.START))
    r.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
    val v = label(value.ifEmpty { "—" }, 12.5f, accent, true, Gravity.END)
    v.maxLines = 2
    v.gravity = Gravity.END
    r.addView(v)
    return r
}

fun Context.hairline(): View {
    val v = View(this)
    v.setBackgroundColor(0x18FFFFFF)
    v.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(1f).coerceAtLeast(1)
    )
    return v
}

fun Context.button(text: String, accent: Boolean = true, iconRes: Int = 0, onClick: () -> Unit): LinearLayout {
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER
    r.setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
    val bg = GradientDrawable()
    bg.shape = GradientDrawable.RECTANGLE
    bg.cornerRadius = dpf(18f)
    if (accent) {
        bg.colors = intArrayOf(Palette.ACCENT.alpha(80), Palette.ACCENT_2.alpha(70))
        bg.orientation = GradientDrawable.Orientation.LEFT_RIGHT
        bg.setStroke(dp(1f).coerceAtLeast(1), Palette.ACCENT.alpha(150))
    } else {
        bg.setColor(0x1AFFFFFF)
        bg.setStroke(dp(1f).coerceAtLeast(1), 0x28FFFFFF)
    }
    r.background = bg
    if (iconRes != 0) {
        r.addView(icon(iconRes, 17f, Palette.INK))
        r.addView(hspace(7))
    }
    r.addView(label(text, 13.5f, Palette.INK, true, Gravity.CENTER))
    r.setOnClickListener { onClick() }
    r.isClickable = true
    r.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return r
}

fun Context.fullButton(text: String, iconRes: Int = 0, accent: Boolean = true, onClick: () -> Unit): LinearLayout {
    val b = button(text, accent, iconRes, onClick)
    b.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return b
}

fun Context.toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
    val r = row { }
    r.setPadding(0, dp(6f), 0, dp(6f))
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    col.addView(label(title, 13f, Palette.INK, true, Gravity.START))
    if (subtitle.isNotEmpty()) col.addView(label(subtitle, 11f, Palette.INK3, false, Gravity.START))
    r.addView(col)
    r.addView(hspace(10))
    val sw = SwitchView(this, checked)
    sw.setOnToggle { v -> onChange(v) }
    r.addView(sw)
    return r
}

fun Context.textInput(hint: String, value: String, password: Boolean = false, numeric: Boolean = false): EditText {
    val e = EditText(this)
    e.hint = hint
    e.setText(value)
    e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    e.setTextColor(Palette.INK)
    e.setHintTextColor(Palette.INK3)
    e.typeface = typeRegular()
    e.background = GlassDrawable(this, 16f)
    e.setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
    e.isSingleLine = true
    e.inputType = when {
        password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        numeric -> InputType.TYPE_CLASS_NUMBER
        else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    }
    if (password) e.transformationMethod = PasswordTransformationMethod()
    e.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return e
}

fun Context.qr(text: String, size: Int): Bitmap? {
    return try {
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 1
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bmp.setPixel(x, y, if (bits[x, y]) Color.BLACK else Color.TRANSPARENT)
            }
        }
        bmp
    } catch (t: Throwable) {
        null
    }
}

fun Context.progressLine(progress: Float = 0f, color: Int = Palette.ACCENT): ProgressLineView {
    val p = ProgressLineView(this, progress, color)
    p.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5f))
    return p
}

fun Context.ellipsize(t: TextView): TextView {
    t.ellipsize = TextUtils.TruncateAt.END
    t.maxLines = 1
    return t
}

// -------------------------------------------------------------------- ویوها

/** سوییچ کوچک شیشه‌ای */
class SwitchView(context: Context, checked: Boolean) : FrameLayout(context) {
    private var on = checked
    private var listener: ((Boolean) -> Unit)? = null

    init {
        layoutParams = LinearLayout.LayoutParams(context.dp(46f), context.dp(27f))
        isClickable = true
        setOnClickListener {
            on = !on
            invalidate()
            listener?.invoke(on)
        }
    }

    fun setOnToggle(l: (Boolean) -> Unit) {
        listener = l
    }

    fun isOn(): Boolean = on

    override fun onDraw(canvas: Canvas) {
        val track = Paint(Paint.ANTI_ALIAS_FLAG)
        val w = width.toFloat()
        val h = height.toFloat()
        track.color = if (on) Palette.ACCENT.alpha(160) else 0x22FFFFFF
        canvas.drawRoundRect(RectF(0f, 0f, w, h), h / 2f, h / 2f, track)
        val knob = Paint(Paint.ANTI_ALIAS_FLAG)
        knob.color = if (on) Color.WHITE else Palette.INK2
        val r = h / 2f - context.dpf(3f)
        val cx = if (on) w - r - context.dpf(3f) else r + context.dpf(3f)
        canvas.drawCircle(cx, h / 2f, r, knob)
    }
}

/** نوار پیشرفت نازک */
class ProgressLineView(context: Context, progress: Float, private val color: Int) : View(context) {
    private var value = progress.coerceIn(0f, 1f)

    fun setProgress(p: Float) {
        value = p.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val h = height.toFloat()
        val r = h / 2f
        p.color = 0x1FFFFFFF
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), h), r, r, p)
        p.color = color
        val w = width.toFloat() * value
        if (w > 0f) canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
    }
}

/** عنوان صفحه + زیرعنوان + اکشن اختیاری */
fun Context.pageHeader(title: String, subtitle: String? = null, action: View? = null): LinearLayout {
    val head = row {
        val col = column {
            addView(label(title, 25f, Palette.INK, medium = false).apply { typeface = typeBold() })
            if (subtitle != null) {
                addView(vspace(4))
                addView(label(subtitle, 12.5f, Palette.INK2))
            }
        }
        addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) addView(action)
    }
    return head
}

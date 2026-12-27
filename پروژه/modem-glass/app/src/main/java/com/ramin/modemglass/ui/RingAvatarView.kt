package com.ramin.modemglass.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import com.ramin.modemglass.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * آواتار دایره‌ای «زنده»ی هر دستگاه.
 *
 *  • در حال اسکن: کمانِ خط‌چین دور دایره می‌چرخد.
 *  • لحظه‌ای که دستگاه جواب می‌دهد: حلقه کامل می‌شود و یک پالس نوری می‌زند.
 *  • بعد از آن: یک «دنبالهٔ دنباله‌دار» آرام دور حلقه می‌گردد = همین حالا زنده است.
 *  • دستگاه خودت: حلقهٔ مشکی‌اکسنت و نشان کوچک کنارش.
 */
class RingAvatarView(context: Context) : View(context) {

    var accent: Int = Palette.ACCENT
        set(v) { field = v; rebuildIcon(); invalidate() }

    var scanning: Boolean = true
        set(v) { field = v; invalidate() }

    var selfDevice: Boolean = false
        set(v) { field = v; invalidate() }

    private var iconRes: Int = R.drawable.ic_devices
    private var icon: Bitmap? = null
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glyph: String = ""

    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val comet = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var phase = 0f
    private var animator: ValueAnimator? = null
    private val pulses = ArrayList<Long>()

    fun bind(iconResId: Int, letter: String = "") {
        iconRes = iconResId
        glyph = letter.take(2)
        rebuildIcon()
        invalidate()
    }

    /** دستگاه «همین حالا» جواب داد. */
    fun markLive(withPulse: Boolean = true) {
        if (scanning) scanning = false
        if (withPulse) pulses.add(android.os.SystemClock.uptimeMillis())
        invalidate()
    }

    fun pulse() {
        pulses.add(android.os.SystemClock.uptimeMillis())
        invalidate()
    }

    private fun rebuildIcon() {
        icon?.recycle()
        icon = try {
            BitmapFactory.decodeResource(resources, iconRes, null)
        } catch (_: Throwable) {
            null
        }
        iconPaint.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (icon == null) rebuildIcon()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = min(width, height) / 2f
        val stroke = dp(2.2f)
        val r = outer - stroke * 1.6f
        val now = android.os.SystemClock.uptimeMillis()

        // ── هالهٔ نفس‌کش
        val breath = 1f + 0.045f * sin((phase * 2f * Math.PI).toFloat())
        halo.shader = RadialGradient(
            cx, cy, r * 1.12f * breath,
            intArrayOf(Color.TRANSPARENT, withAlpha(accent, 26), Color.TRANSPARENT),
            floatArrayOf(0.62f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.12f * breath, halo)

        // ── حلقهٔ پایه
        ring.color = withAlpha(accent, if (scanning) 54 else 120)
        ring.strokeWidth = stroke * if (scanning) 1.1f else 0.9f
        canvas.drawCircle(cx, cy, r, ring)

        if (scanning) {
            // کمانِ خط‌چین چرخان
            val dashRing = Paint(ring)
            dashRing.pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(dp(5f), dp(7f)), 0f
            )
            dashRing.color = withAlpha(accent, 120)
            dashRing.strokeWidth = stroke * 1.5f
            val start = -90f + phase * 360f
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, start, 300f, false, dashRing)
        } else {
            // دنبالهٔ نوری که آرام دور حلقه می‌گردد
            val head = -90f + phase * 360f
            comet.shader = SweepGradient(
                cx, cy,
                intArrayOf(Color.TRANSPARENT, withAlpha(accent, 30), withAlpha(accent, 235)),
                floatArrayOf(0f, 0.72f, 1f)
            )
            comet.strokeWidth = stroke * 1.7f
            comet.shader?.let { sh ->
                val m = android.graphics.Matrix()
                m.setRotate(head, cx, cy)
                sh.setLocalMatrix(m)
            }
            canvas.drawCircle(cx, cy, r, comet)
            comet.shader = null
        }

        // ── پالس‌های «پیدا شد»
        val it = pulses.iterator()
        while (it.hasNext()) {
            val start = it.next()
            val age = (now - start).toFloat() / 1000f
            if (age > 0.8f) {
                it.remove()
                continue
            }
            val k = age / 0.8f
            pulsePaint.color = withAlpha(accent, ((1f - k) * 190f).toInt())
            pulsePaint.strokeWidth = stroke * (1.6f - k)
            canvas.drawCircle(cx, cy, r * (1f + 0.42f * k), pulsePaint)
        }

        // ── قرص شیشه‌ای داخلی
        val inner = r - stroke * 3.4f
        disc.shader = RadialGradient(
            cx, cy - inner * 0.35f, inner * 1.35f,
            intArrayOf(withAlpha(accent, 44), withAlpha(accent, 14)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, inner, disc)
        disc.shader = null

        // ── آیکن یا حرف اول نام
        val bmp = icon
        if (bmp != null && glyph.isEmpty()) {
            val target = inner * 1.02f
            val sc = min(target / bmp.width, target / bmp.height)
            val dw = bmp.width * sc
            val dh = bmp.height * sc
            canvas.save()
            canvas.translate(cx - dw / 2f, cy - dh / 2f)
            canvas.drawBitmap(bmp, null, android.graphics.RectF(0f, 0f, dw, dh), iconPaint)
            canvas.restore()
        } else {
            glyphPaint.textSize = inner * 1.05f
            glyphPaint.color = accent
            val txt = glyph.ifEmpty { "?" }
            val ty = cy - (glyphPaint.descent() + glyphPaint.ascent()) / 2f
            canvas.drawText(txt, cx, ty, glyphPaint)
        }

        // ── نشان دستگاه خودت / دستگاه زنده
        if (selfDevice) {
            val badge = dp(9.5f)
            val bx = cx + r * 0.68f
            val by = cy + r * 0.68f
            pulsePaint.color = Palette.INK
            pulsePaint.style = Paint.Style.FILL
            canvas.drawCircle(bx, by, badge, pulsePaint)
            pulsePaint.style = Paint.Style.STROKE
            pulsePaint.color = Color.WHITE
            pulsePaint.strokeWidth = dp(1.4f)
            canvas.drawCircle(bx, by, badge - dp(2.4f), pulsePaint)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}

package com.ramin.modemglass.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min
import kotlin.math.sin

/**
 * جاروب رادار پشت شبکهٔ دستگاه‌ها.
 *
 * یک شعاع نرم که دور دایره‌ها می‌چرخد، دو حلقهٔ موج که از مرکز بیرون می‌زند و
 * سه دایرهٔ راهنما. فقط وقتی اسکن در جریان است دیده می‌شود؛ در پایان محو می‌شود
 * تا کارت‌ها آرام بمانند.
 */
class RadarSweepView(context: Context) : View(context) {

    var accent: Int = Palette.ACCENT
        set(v) { field = v; invalidate() }

    private var phase = 0f
    private var animator: ValueAnimator? = null

    /** 0 = خاموش، 1 = روشن (با محوشدن نرم) */
    var glow: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            if (field > 0f && animator == null) startAnim()
            if (field <= 0.01f) stopAnim()
            invalidate()
        }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun startAnim() {
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnim() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (glow <= 0.01f) return
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f * 0.96f

        // سه دایرهٔ راهنما
        ring.color = withAlpha(accent, (26 * glow).toInt())
        ring.strokeWidth = dp(1f)
        for (k in 1..3) {
            canvas.drawCircle(cx, cy, maxR * (k / 3f), ring)
        }

        // خط‌های صلیبی
        ring.color = withAlpha(accent, (16 * glow).toInt())
        canvas.drawLine(cx - maxR, cy, cx + maxR, cy, ring)
        canvas.drawLine(cx, cy - maxR, cx, cy + maxR, ring)

        // شعاع چرخان با دنبالهٔ نرم
        val head = -90f + phase * 360f
        val g = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.TRANSPARENT,
                withAlpha(accent, (10 * glow).toInt()),
                withAlpha(accent, (58 * glow).toInt())
            ),
            floatArrayOf(0f, 0.80f, 1f)
        )
        val m = android.graphics.Matrix()
        m.setRotate(head, cx, cy)
        g.setLocalMatrix(m)
        sweep.shader = g
        canvas.drawCircle(cx, cy, maxR, sweep)
        sweep.shader = null

        // دو موج از مرکز
        for (k in 0..1) {
            val t = (phase + k * 0.5f) % 1f
            wave.color = withAlpha(accent, ((1f - t) * 70 * glow).toInt())
            wave.strokeWidth = dp(1.6f)
            canvas.drawCircle(cx, cy, maxR * t, wave)
        }

        // نقطهٔ مرکزی با نفس آرام
        core.color = withAlpha(accent, (110 * glow).toInt())
        val pulse = 1f + 0.18f * sin((phase * 2f * Math.PI).toFloat())
        canvas.drawCircle(cx, cy, dp(3.2f) * pulse, core)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}

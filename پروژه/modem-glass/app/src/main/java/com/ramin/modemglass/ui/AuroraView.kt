package com.ramin.modemglass.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/** پس‌زمینه‌ی زنده: هاله‌های رنگی آرام (بدون کتابخانه‌ی اضافه) */
class AuroraView(context: Context) : View(context) {

    private val paints = ArrayList<Paint>()
    private var t = 0f
    private val animator: ValueAnimator

    private val blobs = arrayOf(
        // x, y, radius, color, speed, phase
        floatArrayOf(0.22f, 0.16f, 0.72f, 0f, 1.0f, 0f),
        floatArrayOf(0.86f, 0.34f, 0.62f, 1f, 0.72f, 1.7f),
        floatArrayOf(0.55f, 0.92f, 0.80f, 2f, 0.55f, 3.1f)
    )

    private val colors = intArrayOf(
        0xFF191C21.toInt(),
        0xFF23262C.toInt(),
        0xFF121418.toInt()
    )

    init {
        for (i in 0 until 3) paints.add(Paint(Paint.ANTI_ALIAS_FLAG))
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 24000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        canvas.drawColor(Palette.CANVAS)

        for (i in blobs.indices) {
            val b = blobs[i]
            val phase = b[5] + t * 6.283f * b[4]
            val cx = (b[0] + 0.07f * cos(phase)) * w
            val cy = (b[1] + 0.05f * sin(phase * 1.3f)) * h
            val r = b[2] * w * 0.8f
            val p = paints[i]
            p.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(colors[b[3].toInt()].alpha(150), colors[b[3].toInt()].alpha(0)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r, p)
        }

        // تیرگی پایین صفحه با گرادیان مشکی برای خوانایی
        val v = Paint(Paint.ANTI_ALIAS_FLAG)
        v.shader = LinearGradient(
            0f, h * 0.45f, 0f, h,
            intArrayOf(0x00000000, 0xD9000000.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.45f, w, h, v)
    }
}

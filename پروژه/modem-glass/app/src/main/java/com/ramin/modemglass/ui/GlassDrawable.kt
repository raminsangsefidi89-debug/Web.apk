package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * سطح شیشه‌ای: بدنه‌ی نیمه‌شفاف با گرادیان، هاله‌ی رنگ تأکید،
 * حاشیه‌ی نوری (rim) و براقی بالای کارت — نزدیک به زبان «Liquid Glass».
 */
class GlassDrawable(
    private val context: Context,
    private val radiusDp: Float = 26f,
    private val accent: Int = 0,
    private val circle: Boolean = false,
    private val tint: Int = Color.WHITE,
    /** 0 = normal translucent glass, 255 = fully opaque surface in [tint]. */
    private val solidAlpha: Int = 0
) : Drawable() {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val pad = context.dpf(1.5f)
        rect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad)
        val radius = if (circle) rect.width() / 2f else context.dpf(radiusDp)

        path.reset()
        if (circle) {
            path.addCircle(rect.centerX(), rect.centerY(), rect.width() / 2f, Path.Direction.CW)
        } else {
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // سایه‌ی نرم پایین کارت
        shadow.color = 0x4D000000
        canvas.save()
        canvas.translate(0f, context.dpf(3f))
        canvas.drawPath(path, shadow)
        canvas.restore()

        // بدنه: شیشهٔ نیمه‌شفاف یا سطح کامل (solidAlpha) وقتی شفافیت لازم نیست
        if (solidAlpha > 0) {
            fill.shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(
                    tint.alpha(solidAlpha),
                    tint.alpha((solidAlpha * 0.97f).toInt()),
                    tint.alpha((solidAlpha * 0.94f).toInt())
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            fill.shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(
                    tint.alpha(15),
                    tint.alpha(6),
                    tint.alpha(11)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(path, fill)

        // هاله‌ی رنگ تأکید در گوشه
        if (accent != 0) {
            glow.shader = RadialGradient(
                rect.right - rect.width() * 0.18f, rect.top + rect.height() * 0.1f,
                rect.width() * 0.75f,
                intArrayOf(accent.alpha(26), accent.alpha(0)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, glow)
        }

        // براقی بالای سطح
        sheen.shader = LinearGradient(
            rect.left, rect.top, rect.left + rect.width() * 0.35f, rect.bottom,
            intArrayOf(Color.WHITE.alpha(if (solidAlpha > 0) 8 else 16), Color.WHITE.alpha(0), Color.WHITE.alpha(if (solidAlpha > 0) 4 else 6)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, sheen)

        // حاشیه‌ی نوری
        rim.strokeWidth = context.dpf(1f)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.WHITE.alpha(86), Color.WHITE.alpha(12), Color.WHITE.alpha(40)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, rim)
    }

    override fun setAlpha(alpha: Int) {
        // برای سادگی نادیده گرفته می‌شود
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

package com.ramin.arenaweb

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * انیمیشن سبک «Ramin» با Canvas — بدون Lottie تا APK کوچک و سریع بماند.
 *
 * تایم‌لاین (~۱٫۴ ثانیه):
 *  ۰ تا ۴۰۰ms   : حروف با fade + slide از پایین، یکی‌یکی (stagger)
 *  ۴۰۰ تا ۱۰۰۰ms: درخشش طلایی (shine sweep) روی متن
 *  ۱۰۰۰ تا ۱۴۰۰ms: fade-out کل ویو و مخفی‌شدن
 *
 * وقتی صفحه آماده شد (onPageFinished) با [finishNow] فوراً قطع می‌شود.
 */
class RaminSplashView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val text = "Ramin"
    private var animator: ValueAnimator? = null
    private var progress = 0f // 0..1
    private var finished = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
        color = Color.parseColor("#000000")
        alpha = 120
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }

    private var onDone: (() -> Unit)? = null

    fun startAnimation(onDone: () -> Unit) {
        this.onDone = onDone
        finished = false
        progress = 0f
        visibility = VISIBLE
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                progress = va.animatedValue as Float
                invalidate()
                if (progress >= 1f && !finished) {
                    finished = true
                    visibility = GONE
                    onDone.invoke()
                }
            }
            start()
        }
    }

    /** قطع فوری — وقتی onPageFinished آمد. */
    fun finishNow() {
        if (finished) return
        finished = true
        animator?.cancel()
        // fade-out سریع ۱۸۰ms
        animate()
            .alpha(0f)
            .setDuration(180)
            .withEndAction {
                visibility = GONE
                alpha = 1f
                onDone?.invoke()
            }
            .start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // پس‌زمینه تیره با گرادیان شعاعی ملایم
        val bgGrad = RadialGradient(
            w / 2f, h / 2f, maxOf(w, h) * 0.75f,
            intArrayOf(
                Color.parseColor("#1A1A24"),
                Color.parseColor("#0B0B10"),
                Color.parseColor("#050508")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        bgPaint.shader = bgGrad
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val fontSize = minOf(w, h) * 0.16f
        textPaint.textSize = fontSize
        shadowPaint.textSize = fontSize
        shinePaint.textSize = fontSize

        // محاسبه عرض کل متن برای چیدمان حروف
        val widths = FloatArray(text.length) { textPaint.measureText(text[it].toString()) }
        val totalWidth = widths.sum()
        var x = w / 2f - totalWidth / 2f
        val baseY = h / 2f + fontSize * 0.35f

        // گرادیان طلایی عمودی برای متن
        val goldGrad = LinearGradient(
            0f, baseY - fontSize, 0f, baseY + fontSize * 0.2f,
            intArrayOf(
                Color.parseColor("#FFF3C4"),
                Color.parseColor("#FFD700"),
                Color.parseColor("#D4A017"),
                Color.parseColor("#8A6D1B")
            ),
            floatArrayOf(0f, 0.35f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
        textPaint.shader = goldGrad
        textPaint.setShadowLayer(fontSize * 0.08f, 0f, fontSize * 0.04f, Color.parseColor("#B8860B"))

        // فازها
        val appearEnd = 0.30f   // 0..0.30 ظاهرشدن حروف
        val shineStart = 0.30f
        val shineEnd = 0.72f
        val fadeStart = 0.72f

        // fade-out کلی در انتها
        val globalAlpha = when {
            progress < fadeStart -> 1f
            else -> 1f - ((progress - fadeStart) / (1f - fadeStart)).coerceIn(0f, 1f)
        }

        for (i in text.indices) {
            val charW = widths[i]
            val cx = x + charW / 2f
            x += charW

            // stagger: هر حرف با تأخیر خودش ظاهر می‌شود
            val stagger = i * 0.045f
            val local = ((progress - stagger) / (appearEnd - stagger)).coerceIn(0f, 1f)
            if (local <= 0f) continue

            val alpha = (local * globalAlpha * 255).toInt().coerceIn(0, 255)
            val yOff = (1f - local) * fontSize * 0.6f // slide از پایین

            // سایه
            shadowPaint.alpha = (alpha * 0.5f).toInt()
            canvas.drawText(text[i].toString(), cx, baseY + yOff + fontSize * 0.06f, shadowPaint)

            // متن اصلی طلایی
            textPaint.alpha = alpha
            canvas.drawText(text[i].toString(), cx, baseY + yOff, textPaint)

            // درخشش: نوار سفید متحرک روی حروف در فاز shine
            if (progress in shineStart..shineEnd) {
                val shineP = ((progress - shineStart) / (shineEnd - shineStart)).coerceIn(0f, 1f)
                // موقعیت نوار نسبت به کل متن
                val shineX = w / 2f - totalWidth / 2f + totalWidth * (shineP * 1.4f - 0.2f)
                val dist = kotlin.math.abs(cx - shineX)
                val shineStrength = (1f - dist / (totalWidth * 0.35f)).coerceIn(0f, 1f)
                if (shineStrength > 0f) {
                    shinePaint.alpha = (alpha * shineStrength * 0.85f).toInt()
                    shinePaint.color = Color.WHITE
                    canvas.drawText(text[i].toString(), cx, baseY + yOff, shinePaint)
                }
            }
        }

        // زیرنویس کوچک
        if (progress > 0.25f) {
            val subAlpha = (((progress - 0.25f) / 0.2f).coerceIn(0f, 1f) * globalAlpha * 180).toInt()
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSize * 0.22f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#9A9AA5")
                alpha = subAlpha
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            }
            canvas.drawText("ARENA  •  WEB", w / 2f, baseY + fontSize * 0.9f, subPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}

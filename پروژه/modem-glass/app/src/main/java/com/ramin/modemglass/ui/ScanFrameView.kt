package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * کادر اسکن وسط دوربین.
 *
 *  • فقط داخل همین مربع خوانده می‌شود: همان ناحیه‌ای است که OCR روی آن اجرا می‌شود.
 *  • با دو انگشت (pinch) یا کشیدن گوشه‌ی پایین-راست بزرگ و کوچک می‌شود.
 *  • یک خط نور داخل کادر بالا و پایین می‌رود؛ وقتی MAC پیدا شود کادر سبز می‌شود و
 *    همان مقدار با انیمیشن داخل کادر می‌آید.
 */
class ScanFrameView(context: Context) : View(context) {

    /** ضلع مربع به نسبت کوچک‌ترین ضلع ویو (۰٫۲۸ تا ۰٫۹۲). */
    var fraction = 0.64f
        set(value) {
            val next = value.coerceIn(MIN, MAX)
            if (next != field) {
                field = next
                onFractionChanged?.invoke(next)
            }
            invalidate()
        }

    /** برای اینکه میزبان نسبت جدید را ذخیره کند. */
    var onFractionChanged: ((Float) -> Unit)? = null

    /** آخرین MAC خوانده‌شده — با انیمیشن داخل کادر نشان داده می‌شود. */
    var hitText = ""
    private var hitAlpha = 0f
    private var hitScale = 1f

    private var scanPhase = 0f
    private var running = false

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x77000000 }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3.2f)
        strokeCap = Paint.Cap.ROUND
        color = 0xFF56ECAC.toInt()
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(7f)
        color = 0x3356ECAC
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = dp(1.6f)
        color = 0xCC56ECAC.toInt()
    }
    private val hitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        typeface = android.graphics.Typeface.MONOSPACE
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = 0x66FFFFFF
    }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            fraction *= detector.scaleFactor
            return true
        }
    })

    private var dragging = false
    private var downX = 0f
    private var downY = 0f

    init {
        setWillNotDraw(false)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun start() {
        if (running) return
        running = true
        postOnAnimation(anim)
    }

    fun stop() {
        running = false
    }

    private val anim = object : Runnable {
        override fun run() {
            scanPhase += 0.012f
            if (scanPhase > 1f) scanPhase -= 1f
            if (hitAlpha > 0f) {
                hitAlpha = max(0f, hitAlpha - 0.008f)
                hitScale = 1f + (1f - hitAlpha) * 0.10f
            }
            invalidate()
            if (running) postOnAnimationDelayed(this, 33)
        }
    }

    /** کادر فعلی به مختصات ویو. */
    fun boxRect(): RectF {
        val side = min(width, height) * fraction
        val cx = width / 2f
        val cy = height / 2f
        return RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
    }

    /**
     * همان کادر روی فریم دوربین (PreviewView با FILL_CENTER).
     * OCR فقط همین مستطیل را می‌خواند.
     */
    fun cropRect(imageW: Int, imageH: Int): Rect {
        if (imageW <= 0 || imageH <= 0 || width == 0 || height == 0) return Rect(0, 0, imageW, imageH)
        val scale = max(width / imageW.toFloat(), height / imageH.toFloat())
        val offX = (width - imageW * scale) / 2f
        val offY = (height - imageH * scale) / 2f
        val b = boxRect()
        val l = ((b.left - offX) / scale).toInt().coerceIn(0, imageW - 2)
        val t = ((b.top - offY) / scale).toInt().coerceIn(0, imageH - 2)
        val r = ((b.right - offX) / scale).toInt().coerceIn(l + 2, imageW)
        val bo = ((b.bottom - offY) / scale).toInt().coerceIn(t + 2, imageH)
        return Rect(l, t, r, bo)
    }

    /** یک MAC پیدا شد: کادر سبز می‌شود و مقدار داخل آن می‌آید. */
    fun capture(mac: String) {
        hitText = mac
        hitAlpha = 1f
        hitScale = 1.16f
        animate().cancel()
        invalidate()
    }

    fun nudge(delta: Float) {
        fraction += delta
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val box = boxRect()

        // بیرونِ کادر تیره می‌شود تا محدوده‌ی اسکن واضح باشد
        canvas.drawRect(0f, 0f, width.toFloat(), box.top, dimPaint)
        canvas.drawRect(0f, box.bottom, width.toFloat(), height.toFloat(), dimPaint)
        canvas.drawRect(0f, box.top, box.left, box.bottom, dimPaint)
        canvas.drawRect(box.right, box.top, width.toFloat(), box.bottom, dimPaint)

        val accent = if (hitAlpha > 0.05f) 0xFF6CFFC0.toInt() else 0xFF56ECAC.toInt()
        bracketPaint.color = accent
        linePaint.color = (accent and 0x00FFFFFF) or 0xCC000000.toInt()

        // گوشه‌ها
        val arm = min(box.width(), box.height()) * 0.20f
        glowPaint.color = (accent and 0x00FFFFFF) or 0x33000000
        drawCorners(canvas, box, arm, glowPaint)
        drawCorners(canvas, box, arm, bracketPaint)
        canvas.drawRect(box, boxPaint)

        // خط نورِ جارو
        val y = box.top + box.height() * (0.5f + 0.5f * kotlin.math.sin((scanPhase * 2 * Math.PI).toFloat()))
        linePaint.alpha = 210
        canvas.drawLine(box.left + dp(6f), y, box.right - dp(6f), y, linePaint)
        linePaint.alpha = 70
        canvas.drawLine(box.left + dp(6f), y - dp(5f), box.right - dp(6f), y - dp(5f), linePaint)

        // مقدارِ خوانده‌شده، داخل کادر
        if (hitAlpha > 0.02f && hitText.isNotEmpty()) {
            hitPaint.alpha = (255 * hitAlpha).toInt().coerceIn(0, 255)
            val size = min(box.width() * 0.115f, dp(22f)) * hitScale
            hitPaint.textSize = size
            val cy = box.bottom - dp(16f)
            val pad = dp(5f)
            val w = hitPaint.measureText(hitText)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xE60A1014.toInt()
                alpha = (230 * hitAlpha).toInt().coerceIn(0, 255)
            }
            canvas.drawRoundRect(
                box.centerX() - w / 2 - pad, cy - size - pad,
                box.centerX() + w / 2 + pad, cy + pad,
                dp(6f), dp(6f), bg
            )
            canvas.drawText(hitText, box.centerX(), cy, hitPaint)
        }
    }

    private fun drawCorners(canvas: Canvas, box: RectF, arm: Float, paint: Paint) {
        canvas.drawLine(box.left, box.top, box.left + arm, box.top, paint)
        canvas.drawLine(box.left, box.top, box.left, box.top + arm, paint)
        canvas.drawLine(box.right, box.top, box.right - arm, box.top, paint)
        canvas.drawLine(box.right, box.top, box.right, box.top + arm, paint)
        canvas.drawLine(box.left, box.bottom, box.left + arm, box.bottom, paint)
        canvas.drawLine(box.left, box.bottom, box.left, box.bottom - arm, paint)
        canvas.drawLine(box.right, box.bottom, box.right - arm, box.bottom, paint)
        canvas.drawLine(box.right, box.bottom, box.right, box.bottom - arm, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        val box = boxRect()
        val handleZone = dp(48f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = abs(event.x - box.right) < handleZone && abs(event.y - box.bottom) < handleZone
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging && !scaleDetector.isInProgress) {
                    val side = max(abs(event.x - box.centerX()), abs(event.y - box.centerY())) * 2f
                    fraction = side / min(width, height).coerceAtLeast(1).toFloat()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    companion object {
        const val MIN = 0.28f
        const val MAX = 0.92f
        val interpolator = AccelerateDecelerateInterpolator()
    }
}

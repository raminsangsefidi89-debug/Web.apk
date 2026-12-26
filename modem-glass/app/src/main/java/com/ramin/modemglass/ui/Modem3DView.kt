package com.ramin.modemglass.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * رندر سه‌بعدی مودم با Canvas و drawVertices (سخت‌افزاری، بدون کتابخانه‌ی گرافیکی).
 * چرخش خودکار + کشیدن با انگشت + پینچ برای زوم + چراغ‌های کهربایی زنده.
 */
class Modem3DView(context: Context) : View(context) {

    private var mesh: Mesh? = null

    var yaw = -0.62f
        private set
    var pitch = 0.30f
        private set

    var autoRotate = true
        set(value) {
            field = value
            invalidate()
        }

    private var zoom = 1f
    private var spinVelocity = 0f
    private var lastFrameTime = 0L

    // وضعیت چراغ‌ها: 0 power، 1 dsl، 2 internet، 3..6 lan، 7 wlan، 8 status
    private val leds = booleanArrayOf(true, true, true, false, false, false, false, true, true)
    private var ledsKnown = false

    private val ledPos = floatArrayOf(
        -0.25675f, -0.00115f, 0.43305f, // power
        -0.18933f, -0.00115f, 0.43305f, // dsl
        -0.12191f, -0.00115f, 0.43305f, // internet
        -0.06242f, -0.00115f, 0.43305f, // lan1
        -0.00689f, -0.00115f, 0.43305f, // lan2
        0.04466f, -0.00115f, 0.43305f,  // lan3
        0.09622f, -0.00115f, 0.43305f,  // lan4
        0.15175f, -0.00115f, 0.43305f,  // wlan
        0.24693f, -0.00115f, 0.43305f   // status
    )

    private var projX = FloatArray(0)
    private var projY = FloatArray(0)
    private var depth = FloatArray(0)
    private var shade = IntArray(0)
    private var positions = FloatArray(0)
    private var colors = IntArray(0)
    private var orderArr = IntArray(0)
    private var bucketCounts = IntArray(0)
    private var bucketCursor = IntArray(0)

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isAntiAlias = true
        isDither = true
        color = Color.WHITE
        alpha = 255
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val gestureDetector: GestureDetector
    private val scaleDetector: ScaleGestureDetector

    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                yaw = -0.62f
                pitch = 0.30f
                zoom = 1f
                spinVelocity = 0f
                autoRotate = true
                invalidate()
                return true
            }

            override fun onFling(
                e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float
            ): Boolean {
                spinVelocity = velocityX / 900f
                return true
            }
        })
        scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom / detector.scaleFactor).coerceIn(0.62f, 1.9f)
                invalidate()
                return true
            }
        })
        loadMesh()
    }

    private fun loadMesh() {
        val m = Mesh.load(context, "modem_mesh.bin") ?: return
        mesh = m
        val n = m.vertexCount
        projX = FloatArray(n)
        projY = FloatArray(n)
        depth = FloatArray(n)
        shade = IntArray(n)
        positions = FloatArray(m.triCount * 6)
        colors = IntArray(m.triCount * 3)
        orderArr = IntArray(m.triCount)
        bucketCounts = IntArray(BUCKETS + 1)
        bucketCursor = IntArray(BUCKETS + 1)
        invalidate()
    }

    fun setLedStates(power: Boolean, dsl: Boolean, internet: Boolean, lan: Int, wlan: Boolean, status: Boolean) {
        leds[0] = power
        leds[1] = dsl
        leds[2] = internet
        for (i in 0 until 4) leds[3 + i] = i < lan
        leds[7] = wlan
        leds[8] = status
        ledsKnown = true
        invalidate()
    }

    fun nudge() {
        autoRotate = true
        spinVelocity = 0.001f
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = true
                autoRotate = false
                spinVelocity = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && dragging) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    yaw += dx * 0.011f
                    pitch = (pitch + dy * 0.006f).coerceIn(-0.25f, 1.05f)
                    lastX = event.x
                    lastY = event.y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun ensureAnimating() {
        val now = System.currentTimeMillis()
        val dt = if (lastFrameTime == 0L) 16f else (now - lastFrameTime).toFloat()
        lastFrameTime = now
        var needMore = false
        if (autoRotate) {
            yaw += 0.00022f * dt
            needMore = true
        }
        if (!dragging && abs(spinVelocity) > 0.0004f) {
            yaw += spinVelocity * dt
            spinVelocity *= 0.965f.pow(dt / 16f)
            needMore = true
        }
        if (needMore) postInvalidateOnAnimation()
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        val m = mesh ?: return
        ensureAnimating()

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // هاله‌ی نور پشت دستگاه
        haloPaint.shader = RadialGradient(
            w * 0.5f, h * 0.40f, max(w, h) * 0.62f,
            intArrayOf(0xFF2C6FA8.toInt().alpha(46), 0x00000000),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.5f, h * 0.40f, max(w, h) * 0.62f, haloPaint)

        val cyaw = cos(yaw)
        val syaw = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val dist = 1.85f * zoom
        val focal = min(w * 0.98f, h * 1.32f)

        val px = m.pos
        val nx = m.nrm

        val targetY = 0.16f
        for (i in 0 until m.vertexCount) {
            val x = px[i * 3]
            val y = px[i * 3 + 1]
            val z = px[i * 3 + 2]
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y0 = y - targetY
            val y2 = y0 * cp - z1 * sp
            val z2 = y0 * sp + z1 * cp
            val d = dist - z2
            val s = focal / max(d, 0.08f)
            projX[i] = w * 0.5f + x1 * s
            projY[i] = h * 0.5f - y2 * s
            depth[i] = d
        }

        // نورپردازی در فضای دوربین
        val l1x = -0.4213f; val l1y = 0.7021f; val l1z = 0.5817f
        val l2x = 0.7442f; val l2y = 0.0496f; val l2z = 0.4465f
        val l3x = 0.1145f; val l3y = -0.9730f; val l3z = 0.2290f
        val h1x = l1x; val h1y = l1y; val h1z = l1z + 1f
        val h1l = 1f / sqrt(h1x * h1x + h1y * h1y + h1z * h1z)
        val h2x = l2x; val h2y = l2y; val h2z = l2z + 1f
        val h2l = 1f / sqrt(h2x * h2x + h2y * h2y + h2z * h2z)
        val hx1 = h1x * h1l; val hy1 = h1y * h1l; val hz1 = h1z * h1l
        val hx2 = h2x * h2l; val hy2 = h2y * h2l; val hz2 = h2z * h2l

        for (i in 0 until m.vertexCount) {
            val nx0 = nx[i * 3]
            val ny0 = nx[i * 3 + 1]
            val nz0 = nx[i * 3 + 2]
            val nX = nx0 * cyaw + nz0 * syaw
            val nZ1 = -nx0 * syaw + nz0 * cyaw
            val nY = ny0 * cp - nZ1 * sp
            val nZ = ny0 * sp + nZ1 * cp

            val diff = max(0f, nX * l1x + nY * l1y + nZ * l1z)
            val diff2 = max(0f, nX * l2x + nY * l2y + nZ * l2z)
            val diff3 = max(0f, nX * l3x + nY * l3y + nZ * l3z)
            val spec = max(0f, nX * hx1 + nY * hy1 + nZ * hz1).pow(46f)
            val spec2 = max(0f, nX * hx2 + nY * hy2 + nZ * hz2).pow(22f)
            val rim = (1f - min(1f, abs(nZ))).pow(2.6f)
            val env = min(1f, max(0f, nY * 0.5f + 0.5f)).pow(1.3f)

            val c = m.col[i]
            val br = ((c shr 16) and 0xFF) / 255f
            val bg = ((c shr 8) and 0xFF) / 255f
            val bb = (c and 0xFF) / 255f
            val lum = (br + bg + bb) / 3f
            val sh = 0.30f + 0.62f * diff + 0.20f * diff2 + 0.12f * diff3
            val envAmp = 0.16f * (0.35f + 0.65f * lum)
            var r = br * sh + 0.60f * env * envAmp + spec * 0.95f + spec2 * 0.45f + rim * 0.42f * 0.45f
            var g = bg * sh + 0.72f * env * envAmp + spec * 0.95f + spec2 * 0.45f + rim * 0.42f * 0.70f
            var b = bb * sh + 0.92f * env * envAmp + spec * 0.95f + spec2 * 0.45f + rim * 0.42f * 1.0f
            r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
            shade[i] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
        }

        // سایه‌ی تماس زیر دستگاه
        drawContactShadow(canvas, w, h, cyaw, syaw, cp, sp, focal, dist)

        // مرتب‌سازی نقاش (bucket sort بر اساس عمق)
        val triCount = m.triCount
        val buckets = BUCKETS
        val counts = bucketCounts
        java.util.Arrays.fill(counts, 0)
        var minD = Float.MAX_VALUE
        var maxD = -Float.MAX_VALUE
        val idx = m.idx
        for (t in 0 until triCount) {
            val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
            val d = (depth[a] + depth[b] + depth[c]) / 3f
            if (d < minD) minD = d
            if (d > maxD) maxD = d
        }
        if (maxD <= minD) maxD = minD + 1f
        val span = maxD - minD
        for (t in 0 until triCount) {
            val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
            val d = (depth[a] + depth[b] + depth[c]) / 3f
            val bucket = (((d - minD) / span) * (buckets - 1)).toInt().coerceIn(0, buckets - 1)
            counts[bucket + 1]++
        }
        for (i in 1..buckets) counts[i] += counts[i - 1]
        val order = orderArr
        val cursor = bucketCursor
        System.arraycopy(counts, 0, cursor, 0, counts.size)
        for (t in 0 until triCount) {
            val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
            val d = (depth[a] + depth[b] + depth[c]) / 3f
            val bucket = (((d - minD) / span) * (buckets - 1)).toInt().coerceIn(0, buckets - 1)
            order[cursor[bucket]++] = t
        }

        var vcount = 0
        // از دورترین bucket به نزدیک‌ترین
        var bi = buckets - 1
        while (bi >= 0) {
            var k = counts[bi]
            val end = counts[bi + 1]
            while (k < end) {
                val t = order[k]
                k++
                val ia = idx[t * 3]
                val ib = idx[t * 3 + 1]
                val ic = idx[t * 3 + 2]
                val ax = projX[ia]; val ay = projY[ia]
                val bx = projX[ib]; val by = projY[ib]
                val cx = projX[ic]; val cyy = projY[ic]
                val area = (bx - ax) * (cyy - ay) - (cx - ax) * (by - ay)
                if (area >= 0f) continue // پشت‌رو
                val o = vcount * 2
                positions[o] = ax; positions[o + 1] = ay
                positions[o + 2] = bx; positions[o + 3] = by
                positions[o + 4] = cx; positions[o + 5] = cyy
                colors[vcount] = shade[ia]
                colors[vcount + 1] = shade[ib]
                colors[vcount + 2] = shade[ic]
                vcount += 3
            }
            bi--
        }

        if (vcount > 0) {
            canvas.drawVertices(
                Canvas.VertexMode.TRIANGLES,
                vcount,
                positions,
                0,
                null,
                0,
                colors,
                0,
                null,
                0,
                0,
                facePaint
            )
        }

        drawLeds(canvas, w, h, cyaw, syaw, cp, sp, focal, dist)
    }

    private fun drawContactShadow(
        canvas: Canvas, w: Float, h: Float,
        cyaw: Float, syaw: Float, cp: Float, sp: Float,
        focal: Float, dist: Float
    ) {
        // نقطه‌ی پایین دستگاه (y = -0.09) در مرکز x/z
        val y0 = -0.09f - 0.16f
        val y2 = y0 * cp
        val z2 = y0 * sp
        val d = dist - z2
        if (d <= 0.1f) return
        val s = focal / d
        val cx = w * 0.5f
        val cy = h * 0.5f - y2 * s
        val rx = s * 0.56f
        val ry = rx * 0.26f
        shadowPaint.shader = RadialGradient(
            cx, cy, max(rx, 1f),
            intArrayOf(0xCC000000.toInt(), 0x33000000, 0x00000000),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.scale(1f, ry / rx, cx, cy)
        canvas.drawCircle(cx, cy, rx, shadowPaint)
        canvas.restore()
    }

    private fun drawLeds(
        canvas: Canvas, w: Float, h: Float,
        cyaw: Float, syaw: Float, cp: Float, sp: Float,
        focal: Float, dist: Float
    ) {
        // آیا نمای جلو به سمت دوربین است؟
        val nz1 = -0f * syaw + 1f * cyaw
        val nz = 0f * sp + nz1 * cp
        val ny = 0f * cp - nz1 * sp
        if (nz <= 0.12f) return

        val facing = min(1f, (nz - 0.12f) / 0.5f)
        for (i in 0 until 9) {
            val x = ledPos[i * 3]
            val y = ledPos[i * 3 + 1] - 0.16f
            val z = ledPos[i * 3 + 2]
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = dist - z2
            if (d <= 0.1f) continue
            val s = focal / d
            val px = w * 0.5f + x1 * s
            val py = h * 0.5f - y2 * s
            val r = max(1.4f, 0.013f * s)
            val on = leds[i]
            if (on) {
                glowPaint.shader = RadialGradient(
                    px, py, r * 5.2f,
                    intArrayOf(
                        0xFFFFD79A.toInt().alpha((200 * facing).toInt()),
                        0xFFFFB347.toInt().alpha((150 * facing).toInt()),
                        0x00FF9A2E
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(px, py, r * 5.2f, glowPaint)
                glowPaint.shader = RadialGradient(
                    px, py, r,
                    intArrayOf(0x00FFFFFF, 0xFFFFF3DA.toInt(), 0xFFFFC56B.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(px, py, r, glowPaint)
            } else {
                glowPaint.shader = null
                glowPaint.color = 0xFF2B2A22.toInt().alpha((120 * facing).toInt())
                canvas.drawCircle(px, py, r * 0.72f, glowPaint)
            }
        }
    }

    companion object {
        private const val BUCKETS = 384
        private const val MODEL_TARGET_Y = 0.16f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        if (mode == MeasureSpec.UNSPECIFIED) {
            setMeasuredDimension(w, (w * 0.78f).toInt())
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}

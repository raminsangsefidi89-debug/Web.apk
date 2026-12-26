package com.ramin.modemglass.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Modem renderer.
 *
 * - Loads the pre-baked mesh from assets once (cached for every instance).
 * - Renders with Canvas.drawVertices (hardware accelerated), painter's algorithm.
 * - Faces are drawn double sided, so a wrong winding order can never hide the model.
 * - Auto rotates continuously; drag to spin, pinch to zoom, double tap to reset.
 */
class Modem3DView(context: Context) : View(context) {

    private var mesh: Mesh? = MeshCache.get(context)
    private var loadFailed = mesh == null

    var yaw = -0.55f
        private set
    var pitch = 0.26f
        private set

    var autoRotate = true
        set(value) {
            field = value
            invalidate()
        }

    var zoom = 1f
        private set
    private var spinVelocity = 0f
    private var lastFrameTime = 0L

    /** power, dsl, internet, lan1..4, wlan, status */
    private val leds = booleanArrayOf(true, true, true, false, false, false, false, true, true)

    private val ledPos = floatArrayOf(
        -0.25675f, -0.00115f, 0.43305f,
        -0.18933f, -0.00115f, 0.43305f,
        -0.12191f, -0.00115f, 0.43305f,
        -0.06242f, -0.00115f, 0.43305f,
        -0.00689f, -0.00115f, 0.43305f,
        0.04466f, -0.00115f, 0.43305f,
        0.09622f, -0.00115f, 0.43305f,
        0.15175f, -0.00115f, 0.43305f,
        0.24693f, -0.00115f, 0.43305f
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
        isDither = true
        color = Color.WHITE
        alpha = 255
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)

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
                resetView()
                return true
            }

            override fun onFling(
                e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float
            ): Boolean {
                spinVelocity = velocityX / 820f
                return true
            }
        })
        scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom / detector.scaleFactor).coerceIn(0.55f, 2.3f)
                invalidate()
                return true
            }
        })
        prepare()
    }

    private fun prepare() {
        val m = mesh ?: run {
            Log.e("Modem3D", "mesh not loaded — using fallback renderer")
            return
        }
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
    }

    fun resetView() {
        yaw = -0.55f
        pitch = 0.26f
        zoom = 1f
        spinVelocity = 0f
        autoRotate = true
        invalidate()
    }

    fun setLedStates(power: Boolean, dsl: Boolean, internet: Boolean, lan: Int, wlan: Boolean, status: Boolean) {
        leds[0] = power
        leds[1] = dsl
        leds[2] = internet
        for (i in 0 until 4) leds[3 + i] = i < lan
        leds[7] = wlan
        leds[8] = status
        invalidate()
    }

    fun nudge() {
        autoRotate = true
        spinVelocity = 0.02f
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
                    yaw += dx * 0.0105f
                    pitch = (pitch + dy * 0.0055f).coerceIn(-0.30f, 1.05f)
                    lastX = event.x
                    lastY = event.y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                performClick()
                if (abs(spinVelocity) < 0.002f) {
                    postDelayed({ autoRotate = true }, 1400)
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun advance() {
        val now = System.currentTimeMillis()
        val dt = if (lastFrameTime == 0L) 16f else (now - lastFrameTime).toFloat().coerceIn(4f, 48f)
        lastFrameTime = now
        if (autoRotate) yaw += 0.00028f * dt
        if (!dragging && abs(spinVelocity) > 0.0004f) {
            yaw += spinVelocity * dt
            spinVelocity *= 0.968f.pow(dt / 16f)
        }
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        advance()
        postInvalidateOnAnimation()

        // soft halo behind the device
        haloPaint.shader = RadialGradient(
            w * 0.5f, h * 0.46f, max(w, h) * 0.58f,
            intArrayOf(0xFF2C6FA8.toInt().alpha(52), 0x00000000),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.5f, h * 0.46f, max(w, h) * 0.58f, haloPaint)

        val m = mesh
        if (m == null) {
            drawFallback(canvas, w, h)
            return
        }

        val cyaw = cos(yaw)
        val syaw = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val dist = 1.42f * zoom
        val focal = min(w * 1.16f, h * 1.62f)

        val px = m.pos
        val nx = m.nrm
        val targetY = 0.18f

        for (i in 0 until m.vertexCount) {
            val x = px[i * 3]
            val y = px[i * 3 + 1] - targetY
            val z = px[i * 3 + 2]
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = dist - z2
            val s = focal / max(d, 0.06f)
            projX[i] = w * 0.5f + x1 * s
            projY[i] = h * 0.5f - y2 * s
            depth[i] = d
        }

        val l1 = -0.4213f; val l1y = 0.7021f; val l1z = 0.5817f
        val l2 = 0.7442f; val l2y = 0.0496f; val l2z = 0.4465f
        val l3 = 0.1145f; val l3y = -0.9730f; val l3z = 0.2290f
        val h1l = 1f / sqrt(l1 * l1 + l1y * l1y + (l1z + 1f) * (l1z + 1f))
        val h2l = 1f / sqrt(l2 * l2 + l2y * l2y + (l2z + 1f) * (l2z + 1f))
        val hx1 = l1 * h1l; val hy1 = l1y * h1l; val hz1 = (l1z + 1f) * h1l
        val hx2 = l2 * h2l; val hy2 = l2y * h2l; val hz2 = (l2z + 1f) * h2l

        for (i in 0 until m.vertexCount) {
            val nx0 = nx[i * 3]
            val ny0 = nx[i * 3 + 1]
            val nz0 = nx[i * 3 + 2]
            val nX = nx0 * cyaw + nz0 * syaw
            val nZ1 = -nx0 * syaw + nz0 * cyaw
            val nY = ny0 * cp - nZ1 * sp
            val nZ = ny0 * sp + nZ1 * cp

            val diff = max(0f, nX * l1 + nY * l1y + nZ * l1z)
            val diff2 = max(0f, nX * l2 + nY * l2y + nZ * l2z)
            val diff3 = max(0f, nX * l3 + nY * l3y + nZ * l3z)
            val spec = max(0f, nX * hx1 + nY * hy1 + nZ * hz1).pow(42f)
            val spec2 = max(0f, nX * hx2 + nY * hy2 + nZ * hz2).pow(20f)
            val rim = (1f - min(1f, abs(nZ))).pow(2.4f)
            val env = min(1f, max(0f, nY * 0.5f + 0.5f)).pow(1.2f)

            val c = m.col[i]
            val br = ((c shr 16) and 0xFF) / 255f
            val bg = ((c shr 8) and 0xFF) / 255f
            val bb = (c and 0xFF) / 255f
            val lum = (br + bg + bb) / 3f
            val sh = 0.42f + 0.60f * diff + 0.20f * diff2 + 0.12f * diff3
            val envAmp = 0.18f * (0.35f + 0.65f * lum)
            var r = br * sh + 0.60f * env * envAmp + spec * 1.05f + spec2 * 0.45f + rim * 0.34f
            var g = bg * sh + 0.74f * env * envAmp + spec * 1.05f + spec2 * 0.45f + rim * 0.52f
            var b = bb * sh + 0.96f * env * envAmp + spec * 1.05f + spec2 * 0.45f + rim * 0.80f
            r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
            shade[i] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
        }

        drawContactShadow(canvas, w, h, cp, sp, focal, dist)

        val triCount = m.triCount
        val idx = m.idx
        val counts = bucketCounts
        java.util.Arrays.fill(counts, 0)
        var minD = Float.MAX_VALUE
        var maxD = -Float.MAX_VALUE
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
            val bucket = (((d - minD) / span) * (BUCKETS - 1)).toInt().coerceIn(0, BUCKETS - 1)
            counts[bucket + 1]++
        }
        for (i in 1..BUCKETS) counts[i] += counts[i - 1]
        val order = orderArr
        val cursor = bucketCursor
        System.arraycopy(counts, 0, cursor, 0, counts.size)
        for (t in 0 until triCount) {
            val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
            val d = (depth[a] + depth[b] + depth[c]) / 3f
            val bucket = (((d - minD) / span) * (BUCKETS - 1)).toInt().coerceIn(0, BUCKETS - 1)
            order[cursor[bucket]++] = t
        }

        var vcount = 0
        var bi = BUCKETS - 1
        while (bi >= 0) {
            var k = counts[bi]
            val end = counts[bi + 1]
            while (k < end) {
                val t = order[k]
                k++
                val ia = idx[t * 3]
                val ib = idx[t * 3 + 1]
                val ic = idx[t * 3 + 2]
                val o = vcount * 2
                positions[o] = projX[ia]; positions[o + 1] = projY[ia]
                positions[o + 2] = projX[ib]; positions[o + 3] = projY[ib]
                positions[o + 4] = projX[ic]; positions[o + 5] = projY[ic]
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

    private fun drawContactShadow(canvas: Canvas, w: Float, h: Float, cp: Float, sp: Float, focal: Float, dist: Float) {
        val y0 = -0.12f - 0.18f
        val y2 = y0 * cp
        val z2 = y0 * sp
        val d = dist - z2
        if (d <= 0.1f) return
        val s = focal / d
        val cx = w * 0.5f
        val cy = h * 0.5f - y2 * s
        val rx = s * 0.62f
        val ry = rx * 0.24f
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
        val nz1 = cyaw
        val nz = nz1 * cp
        if (nz <= 0.05f) return
        val facing = min(1f, (nz - 0.05f) / 0.45f)

        for (i in 0 until 9) {
            val x = ledPos[i * 3]
            val y = ledPos[i * 3 + 1] - 0.18f
            val z = ledPos[i * 3 + 2]
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = dist - z2
            val s = focal / max(d, 0.06f)
            val cx = w * 0.5f + x1 * s
            val cy = h * 0.5f - y2 * s
            val r = max(2.2f, 0.0125f * s)
            val on = leds[i]
            if (on) {
                glowPaint.shader = RadialGradient(
                    cx, cy, r * 6.2f,
                    intArrayOf(
                        0xFFFFD79A.toInt().alpha((120 * facing).toInt()),
                        0xFFFFB347.toInt().alpha((46 * facing).toInt()),
                        0x00FFB347
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r * 6.2f, glowPaint)
                glowPaint.shader = null
                glowPaint.color = 0xFFFFC46B.toInt().alpha((235 * facing).toInt())
                canvas.drawCircle(cx, cy, r * 0.95f, glowPaint)
            } else {
                glowPaint.shader = null
                glowPaint.color = 0xFF4A4132.toInt().alpha((170 * facing).toInt())
                canvas.drawCircle(cx, cy, r * 0.9f, glowPaint)
            }
        }
    }

    /** اگر مش در دسترس نبود، بدنه‌ی ساده با LEDها رسم می‌شود تا صفحه خالی نماند. */
    private fun drawFallback(canvas: Canvas, w: Float, h: Float) {
        val bw = w * 0.78f
        val bh = h * 0.26f
        val left = (w - bw) / 2f
        val top = h * 0.46f
        fallbackPaint.shader = android.graphics.LinearGradient(
            left, top, left + bw, top + bh,
            intArrayOf(0xFF2A2F3A.toInt(), 0xFF0E131A.toInt()),
            null, Shader.TileMode.CLAMP
        )
        val path = Path()
        val r = bh * 0.18f
        path.addRoundRect(android.graphics.RectF(left, top, left + bw, top + bh), r, r, Path.Direction.CW)
        canvas.drawPath(path, fallbackPaint)
        fallbackPaint.shader = null
        fallbackPaint.style = Paint.Style.STROKE
        fallbackPaint.strokeWidth = 2f
        fallbackPaint.color = 0x55FFFFFF
        canvas.drawPath(path, fallbackPaint)
        fallbackPaint.style = Paint.Style.FILL

        val ledY = top + bh * 0.52f
        var lx = left + bw * 0.16f
        for (i in 0 until 9) {
            val on = leds[i]
            if (on) {
                glowPaint.shader = RadialGradient(
                    lx, ledY, 16f,
                    intArrayOf(0xFFFFD79A.toInt().alpha(120), 0xFFFFB347.toInt().alpha(40), 0x00FFB347),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(lx, ledY, 16f, glowPaint)
                glowPaint.shader = null
                glowPaint.color = 0xFFFFC46B.toInt()
            } else {
                glowPaint.shader = null
                glowPaint.color = 0xFF4A4132.toInt()
            }
            canvas.drawCircle(lx, ledY, 3.4f, glowPaint)
            lx += bw * 0.082f
        }
    }

    private companion object {
        const val BUCKETS = 384
    }
}

/** mesh را یک‌بار می‌خواند و بین همه‌ی نمونه‌ها به اشتراک می‌گذارد */
object MeshCache {
    @Volatile
    private var cached: Mesh? = null
    private var tried = false

    fun get(context: Context): Mesh? {
        cached?.let { return it }
        if (tried) return cached
        synchronized(this) {
            if (!tried) {
                tried = true
                cached = Mesh.load(context.applicationContext, "modem_mesh.bin")
                if (cached == null) Log.e("Modem3D", "failed to load assets/modem_mesh.bin")
                else Log.i("Modem3D", "mesh loaded: ${cached!!.vertexCount} vertices")
            }
        }
        return cached
    }
}

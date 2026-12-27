package com.ramin.modemglass.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
 * Product-quality renderer for the bundled modem mesh.
 *
 *  • Triangle winding is repaired at load time so every face agrees with its vertex normals.
 *  • Back faces are culled by the rotated normal, so no interior geometry shows through.
 *  • The model is auto-centred and auto-scaled: it always fills the card and is never clipped.
 *  • Smooth per-vertex shading with key/fill/rim lights, specular and depth occlusion.
 *  • Drag anywhere in the card (feed touches from a transparent overlay), pinch to zoom.
 */
class Modem3DView(context: Context) : View(context) {

    private val mesh: Mesh? = MeshCache.get(context)

    var yaw = -0.62f
        private set
    var pitch = 0.30f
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

    // ── frame budget: on slower phones the expensive extras step aside so the
    //    model itself always keeps turning smoothly
    private var frameMs = 16f
    private var fastFrames = 0
    private var glowEnabled = true

    companion object {
        const val BUCKETS = 384
        private const val LED_COUNT = 9
        private const val LED_AMBER = 0xFFFFB347.toInt()
        private const val LED_GREEN = 0xFF56ECAC.toInt()
    }

    private val leds = BooleanArray(LED_COUNT) { true }
    // the nine indicator windows of the DSL-2640U (power · dsl · internet ·
    // lan 1-4 · wlan · status), taken straight from the mesh long before it ships
    private val ledPos = floatArrayOf(
        -0.2568f, 0.0920f, 0.3874f,
        -0.1894f, 0.0920f, 0.3874f,
        -0.1220f, 0.0920f, 0.3874f,
        -0.0625f, 0.0920f, 0.3874f,
        -0.0070f, 0.0920f, 0.3874f,
        0.0446f, 0.0920f, 0.3874f,
        0.0961f, 0.0920f, 0.3874f,
        0.1517f, 0.0920f, 0.3874f,
        0.2468f, 0.0920f, 0.3874f
    )

    // per-vertex scratch
    private var projX = FloatArray(0)
    private var projY = FloatArray(0)
    private var depth = FloatArray(0)
    private var nRotX = FloatArray(0)
    private var nRotY = FloatArray(0)
    private var nRotZ = FloatArray(0)
    private var shade = IntArray(0)
    private var positions = FloatArray(0)
    private var colors = IntArray(0)
    private var orderArr = IntArray(0)
    private var bucketCounts = IntArray(0)
    private var bucketCursor = IntArray(0)
    private var triDepthArr = FloatArray(0)

    // bbox corners (centred) for auto-fit
    private var corners = FloatArray(0)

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
        prepare()
    }

    private fun prepare() {
        val m = mesh ?: run {
            Log.e("Modem3D", "mesh missing — fallback renderer")
            return
        }
        val n = m.vertexCount
        projX = FloatArray(n)
        projY = FloatArray(n)
        depth = FloatArray(n)
        nRotX = FloatArray(n)
        nRotY = FloatArray(n)
        nRotZ = FloatArray(n)
        shade = IntArray(n)
        positions = FloatArray(m.triCount * 6)
        colors = IntArray(m.triCount * 3)
        orderArr = IntArray(m.triCount)
        bucketCounts = IntArray(BUCKETS + 1)
        bucketCursor = IntArray(BUCKETS + 1)
        triDepthArr = FloatArray(m.triCount)

        val cx = (m.minX + m.maxX) * 0.5f
        val cy = (m.minY + m.maxY) * 0.5f
        val cz = (m.minZ + m.maxZ) * 0.5f
        val hx = (m.maxX - m.minX) * 0.5f
        val hy = (m.maxY - m.minY) * 0.5f
        val hz = (m.maxZ - m.minZ) * 0.5f
        m.centerX = cx
        m.centerY = cy
        m.centerZ = cz
        corners = floatArrayOf(
            -hx, -hy, -hz, hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz,
            -hx, -hy, hz, hx, -hy, hz, -hx, hy, hz, hx, hy, hz
        )
    }

    fun resetView() {
        yaw = -0.62f
        pitch = 0.30f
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

    /** Told when this phone cannot keep up; the host swaps in the motion-graphic loop. */
    var onTooSlow: (() -> Unit)? = null

    fun nudge() {
        autoRotate = true
        spinVelocity = 0.015f
        invalidate()
    }

    /** Taps/drags fed from a transparent overlay that covers the whole card. */
    fun feed(event: MotionEvent): Boolean {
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
                    yaw += dx * 0.0115f
                    pitch = (pitch + dy * 0.006f).coerceIn(-0.34f, 1.05f)
                    lastX = event.x
                    lastY = event.y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                if (abs(spinVelocity) < 0.002f) {
                    postDelayed({ autoRotate = true }, 1600)
                }
            }
        }
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = feed(event)

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // no frames while the app is in the background
        if (visibility == VISIBLE) postInvalidateOnAnimation() else lastFrameTime = 0L
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun advance() {
        val now = System.currentTimeMillis()
        val raw = if (lastFrameTime == 0L) 16f else (now - lastFrameTime).toFloat().coerceIn(4f, 48f)
        frameMs = frameMs * 0.9f + raw * 0.1f
        if (frameMs > 24f) {
            fastFrames++
            if (fastFrames > 45 && glowEnabled) glowEnabled = false
            // still slow with the extras off → the phone needs the rendered video instead
            if (fastFrames > 120) {
                fastFrames = 0
                onTooSlow?.invoke()
            }
        } else if (frameMs < 18f) {
            fastFrames = 0
            if (!glowEnabled) glowEnabled = true
        }
        val dt = raw
        lastFrameTime = now
        if (autoRotate) yaw += 0.00026f * dt
        if (!dragging && abs(spinVelocity) > 0.0004f) {
            yaw += spinVelocity * dt
            spinVelocity *= 0.965f.pow(dt / 16f)
        }
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        advance()
        postInvalidateOnAnimation()

        haloPaint.shader = RadialGradient(
            w * 0.5f, h * 0.52f, max(w, h) * 0.62f,
            intArrayOf(0xFF2A5F8F.toInt().alpha(58), 0x00000000),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.5f, h * 0.52f, max(w, h) * 0.62f, haloPaint)

        val m = mesh
        if (m == null) {
            drawFallback(canvas, w, h)
            return
        }

        val cyaw = cos(yaw)
        val syaw = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)

        // ── auto-fit: rotate the 8 bbox corners, project with focal = 1, then solve focal
        val dist = 2.65f * zoom
        var maxSx = 0.001f
        var maxSy = 0.001f
        var i2 = 0
        while (i2 < 24) {
            val x = corners[i2]
            val y = corners[i2 + 1]
            val z = corners[i2 + 2]
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = (dist - z2).coerceAtLeast(0.15f)
            maxSx = max(maxSx, abs(x1 / d))
            maxSy = max(maxSy, abs(y2 / d))
            i2 += 3
        }
        val focal = min(w * 0.47f / maxSx, h * 0.47f / maxSy)

        // ── project vertices + rotate normals
        val px = m.pos
        val nx = m.nrm
        val cx = m.centerX
        val cyC = m.centerY
        val cz = m.centerZ
        for (i in 0 until m.vertexCount) {
            val x = px[i * 3] - cx
            val y = px[i * 3 + 1] - cyC
            val z = px[i * 3 + 2] - cz
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = (dist - z2).coerceAtLeast(0.15f)
            val s = focal / d
            projX[i] = w * 0.5f + x1 * s
            projY[i] = h * 0.5f - y2 * s
            depth[i] = d

            val vx = nx[i * 3]
            val vy = nx[i * 3 + 1]
            val vz = nx[i * 3 + 2]
            val vx1 = vx * cyaw + vz * syaw
            val vz1 = -vx * syaw + vz * cyaw
            nRotX[i] = vx1
            nRotY[i] = vy * cp - vz1 * sp
            nRotZ[i] = vy * sp + vz1 * cp
        }

        // ── smooth shading (key, fill, top, rim, speculars, depth occlusion)
        val l1x = -0.4213f; val l1y = 0.7021f; val l1z = 0.5817f
        val l2x = 0.7442f; val l2y = 0.0496f; val l2z = 0.4465f
        val l3x = 0.1145f; val l3y = -0.9730f; val l3z = 0.2290f
        val h1l = 1f / sqrt(l1x * l1x + l1y * l1y + (l1z + 1f) * (l1z + 1f))
        val h2l = 1f / sqrt(l2x * l2x + l2y * l2y + (l2z + 1f) * (l2z + 1f))
        val hx1 = l1x * h1l; val hy1 = l1y * h1l; val hz1 = (l1z + 1f) * h1l
        val hx2 = l2x * h2l; val hy2 = l2y * h2l; val hz2 = (l2z + 1f) * h2l
        var dMin = Float.MAX_VALUE
        var dMax = 0f
        for (i in 0 until m.vertexCount) {
            val d = depth[i]
            if (d < dMin) dMin = d
            if (d > dMax) dMax = d
        }
        val dSpan = (dMax - dMin).coerceAtLeast(0.0001f)

        for (i in 0 until m.vertexCount) {
            val nX = nRotX[i]
            val nY = nRotY[i]
            val nZ = nRotZ[i]
            val diff = max(0f, nX * l1x + nY * l1y + nZ * l1z)
            val diff2 = max(0f, nX * l2x + nY * l2y + nZ * l2z)
            val diff3 = max(0f, nX * l3x + nY * l3y + nZ * l3z)
            // speculars by repeated squaring: same look, a fraction of the cost
            var s0 = max(0f, nX * hx1 + nY * hy1 + nZ * hz1)
            s0 *= s0; s0 *= s0; s0 *= s0; s0 *= s0; s0 *= s0; s0 *= s0   // ^64
            val spec = s0
            var s1 = max(0f, nX * hx2 + nY * hy2 + nZ * hz2)
            s1 *= s1; s1 *= s1; s1 *= s1; s1 *= s1                        // ^16
            val spec2 = s1
            val rimA = 1f - min(1f, abs(nZ))
            val rim = rimA * rimA * (0.6f + 0.4f * rimA)
            val envA = min(1f, max(0f, nY * 0.5f + 0.5f))
            val env = envA * (0.86f + 0.14f * envA)
            val ao = 0.72f + 0.28f * ((dMax - depth[i]) / dSpan)

            val c = m.col[i]
            val br = ((c shr 16) and 0xFF) / 255f
            val bg = ((c shr 8) and 0xFF) / 255f
            val bb = (c and 0xFF) / 255f
            val lum = (br + bg + bb) / 3f

            val key = 0.50f + 0.62f * diff
            val fill = 0.16f * diff2
            val top = 0.10f * diff3
            val envAmp = 0.16f * (0.35f + 0.65f * lum)

            var r = (br * (key + fill + top) + 0.55f * env * envAmp + spec * 0.95f + spec2 * 0.38f + rim * 0.30f) * ao
            var g = (bg * (key + fill + top) + 0.72f * env * envAmp + spec * 0.95f + spec2 * 0.38f + rim * 0.46f) * ao
            var b = (bb * (key + fill + top) + 0.98f * env * envAmp + spec * 0.95f + spec2 * 0.38f + rim * 0.72f) * ao
            r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
            shade[i] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
        }

        if (glowEnabled) drawContactShadow(canvas, w, h, cyaw, syaw, cp, sp, focal, dist, m)

        // ── cull back faces by rotated normal, then bucket-sort far → near
        val triCount = m.triCount
        val idx = m.idx
        val counts = bucketCounts
        java.util.Arrays.fill(counts, 0)
        var minD = Float.MAX_VALUE
        var maxD = -Float.MAX_VALUE
        var visible = 0
        val triDepth = triDepthArr
        for (t in 0 until triCount) {
            val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
            val nz = (nRotZ[a] + nRotZ[b] + nRotZ[c]) / 3f
            if (nz <= 0.015f) {
                triDepth[t] = -1f
                continue
            }
            visible++
            val d = (depth[a] + depth[b] + depth[c]) / 3f
            triDepth[t] = d
            if (d < minD) minD = d
            if (d > maxD) maxD = d
        }
        if (visible == 0) return
        if (maxD <= minD) maxD = minD + 1f
        val span = maxD - minD
        for (t in 0 until triCount) {
            val d = triDepth[t]
            if (d < 0f) continue
            val bucket = (((d - minD) / span) * (BUCKETS - 1)).toInt().coerceIn(0, BUCKETS - 1)
            counts[bucket + 1]++
        }
        for (i in 1..BUCKETS) counts[i] += counts[i - 1]
        val order = orderArr
        val cursor = bucketCursor
        System.arraycopy(counts, 0, cursor, 0, counts.size)
        for (t in 0 until triCount) {
            val d = triDepth[t]
            if (d < 0f) continue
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
                Canvas.VertexMode.TRIANGLES, vcount, positions, 0,
                null, 0, colors, 0, null, 0, 0, facePaint
            )
        }

        if (glowEnabled) drawLeds(canvas, w, h, cyaw, syaw, cp, sp, focal, dist, m)
    }

    private fun drawContactShadow(
        canvas: Canvas, w: Float, h: Float,
        cyaw: Float, syaw: Float, cp: Float, sp: Float,
        focal: Float, dist: Float, m: Mesh
    ) {
        val x = 0f
        val y = (m.minY - m.centerY) - 0.015f
        val z = 0f
        val x1 = x * cyaw + z * syaw
        val z1 = -x * syaw + z * cyaw
        val y2 = y * cp - z1 * sp
        val z2 = y * sp + z1 * cp
        val d = dist - z2
        if (d <= 0.1f) return
        val s = focal / d
        val cx = w * 0.5f + x1 * s
        val cy = h * 0.5f - y2 * s
        val rx = (m.maxX - m.minX) * 0.55f * s
        val ry = rx * 0.22f
        shadowPaint.shader = RadialGradient(
            cx, cy, max(rx, 1f),
            intArrayOf(0xD0000000.toInt(), 0x40000000, 0x00000000),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.scale(1f, (ry / max(rx, 1f)).coerceAtLeast(0.02f), cx, cy)
        canvas.drawCircle(cx, cy, rx, shadowPaint)
        canvas.restore()
    }

    private fun drawLeds(
        canvas: Canvas, w: Float, h: Float,
        cyaw: Float, syaw: Float, cp: Float, sp: Float,
        focal: Float, dist: Float, m: Mesh
    ) {
        val nz = cyaw * cp
        if (nz <= 0.05f) return
        val facing = min(1f, (nz - 0.05f) / 0.45f)
        for (i in 0 until LED_COUNT) {
            val x = ledPos[i * 3] - m.centerX
            val y = ledPos[i * 3 + 1] - m.centerY
            val z = ledPos[i * 3 + 2] - m.centerZ
            val x1 = x * cyaw + z * syaw
            val z1 = -x * syaw + z * cyaw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            val d = (dist - z2).coerceAtLeast(0.15f)
            val s = focal / d
            val cx = w * 0.5f + x1 * s
            val cy = h * 0.5f - y2 * s
            // the nine windows sit only ~5 % of the model width apart, so the halo
            // has to stay tight or they merge into one smear
            val r = max(1.4f, 0.0062f * s)
            val on = leds[i]
            val tint = if (i == 0) LED_AMBER else LED_GREEN
            if (on) {
                glowPaint.shader = RadialGradient(
                    cx, cy, r * 5f,
                    intArrayOf(
                        tint.alpha((120 * facing).toInt()),
                        tint.alpha((44 * facing).toInt()),
                        tint.alpha(0)
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r * 5f, glowPaint)
                glowPaint.shader = null
                glowPaint.color = tint.alpha((245 * facing).toInt())
                canvas.drawCircle(cx, cy, r, glowPaint)
            } else {
                glowPaint.shader = null
                glowPaint.color = 0xFF2B3138.toInt().alpha((190 * facing).toInt())
                canvas.drawCircle(cx, cy, r * 0.85f, glowPaint)
            }
        }
    }

    /** Still frame of the same model, used when the mesh cannot be read at all. */
    private val poster: android.graphics.Bitmap? by lazy {
        try {
            context.assets.open("modem_poster.jpg").use { android.graphics.BitmapFactory.decodeStream(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawFallback(canvas: Canvas, w: Float, h: Float) {
        val img = poster
        if (img != null) {
            val scale = max(w / img.width, h / img.height)
            val dw = img.width * scale
            val dh = img.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            canvas.drawBitmap(img, null, android.graphics.RectF(left, top, left + dw, top + dh), fallbackPaint)
            return
        }
        val bw = w * 0.8f
        val bh = h * 0.24f
        val left = (w - bw) / 2f
        val top = h * 0.46f
        fallbackPaint.shader = android.graphics.LinearGradient(
            left, top, left + bw, top + bh,
            intArrayOf(0xFF2A2F3A.toInt(), 0xFF0E131A.toInt()),
            null, Shader.TileMode.CLAMP
        )
        val path = android.graphics.Path()
        val r = bh * 0.18f
        path.addRoundRect(android.graphics.RectF(left, top, left + bw, top + bh), r, r, android.graphics.Path.Direction.CW)
        canvas.drawPath(path, fallbackPaint)
        fallbackPaint.shader = null
        fallbackPaint.style = Paint.Style.STROKE
        fallbackPaint.strokeWidth = 2f
        fallbackPaint.color = 0x55FFFFFF
        canvas.drawPath(path, fallbackPaint)
        fallbackPaint.style = Paint.Style.FILL

        val ledY = top + bh * 0.52f
        var lx = left + bw * 0.17f
        for (i in 0 until LED_COUNT) {
            if (leds[i]) {
                glowPaint.shader = RadialGradient(
                    lx, ledY, 18f,
                    intArrayOf(0xFFFFD79A.toInt().alpha(130), 0xFFFFB347.toInt().alpha(44), 0x00FFB347),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(lx, ledY, 18f, glowPaint)
                glowPaint.shader = null
                glowPaint.color = 0xFFFFC46B.toInt()
            } else {
                glowPaint.shader = null
                glowPaint.color = 0xFF463F33.toInt()
            }
            canvas.drawCircle(lx, ledY, 3.4f, glowPaint)
            lx += bw * 0.075f
        }
    }

}

/** Loads the bundled mesh once, repairs its winding order and caches the bounds. */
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
                val m = Mesh.load(context.applicationContext, "modem_mesh.bin")
                if (m != null) {
                    repairWinding(m)
                    m.measure()
                    Log.i("Modem3D", "mesh ready: ${m.vertexCount} verts / ${m.triCount} tris")
                } else {
                    Log.e("Modem3D", "assets/modem_mesh.bin could not be read")
                }
                cached = m
            }
        }
        return cached
    }

    /**
     * The exported mesh has ~3% of triangles whose winding disagrees with their
     * vertex normals; they used to show up as inward-facing shards. Flip those.
     */
    private fun repairWinding(m: Mesh) {
        val p = m.pos
        val n = m.nrm
        val idx = m.idx
        var flipped = 0
        var t = 0
        while (t < m.triCount) {
            val a = idx[t * 3]
            val b = idx[t * 3 + 1]
            val c = idx[t * 3 + 2]
            val ux = p[b * 3] - p[a * 3]
            val uy = p[b * 3 + 1] - p[a * 3 + 1]
            val uz = p[b * 3 + 2] - p[a * 3 + 2]
            val vx = p[c * 3] - p[a * 3]
            val vy = p[c * 3 + 1] - p[a * 3 + 1]
            val vz = p[c * 3 + 2] - p[a * 3 + 2]
            val gx = uy * vz - uz * vy
            val gy = uz * vx - ux * vz
            val gz = ux * vy - uy * vx
            val nx = n[a * 3] + n[b * 3] + n[c * 3]
            val ny = n[a * 3 + 1] + n[b * 3 + 1] + n[c * 3 + 1]
            val nz = n[a * 3 + 2] + n[b * 3 + 2] + n[c * 3 + 2]
            if (gx * nx + gy * ny + gz * nz < 0f) {
                idx[t * 3 + 1] = c
                idx[t * 3 + 2] = b
                flipped++
            }
            t++
        }
        if (flipped > 0) Log.i("Modem3D", "repaired $flipped triangle windings")
    }
}

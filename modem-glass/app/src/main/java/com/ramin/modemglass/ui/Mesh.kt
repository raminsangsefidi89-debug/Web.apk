package com.ramin.modemglass.ui

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Lightweight 3D mesh read from the binary asset (MDL1). */
class Mesh(
    val pos: FloatArray,
    val nrm: FloatArray,
    val col: IntArray,
    val idx: IntArray
) {
    val vertexCount: Int get() = pos.size / 3
    val triCount: Int get() = idx.size / 3

    var minX = 0f; private set
    var minY = 0f; private set
    var minZ = 0f; private set
    var maxX = 0f; private set
    var maxY = 0f; private set
    var maxZ = 0f; private set

    var centerX = 0f
    var centerY = 0f
    var centerZ = 0f

    /** Fills the bounding box so the renderer can centre and auto-fit the model. */
    fun measure() {
        var ax = Float.MAX_VALUE
        var ay = Float.MAX_VALUE
        var az = Float.MAX_VALUE
        var bx = -Float.MAX_VALUE
        var by = -Float.MAX_VALUE
        var bz = -Float.MAX_VALUE
        for (i in 0 until vertexCount) {
            val x = pos[i * 3]
            val y = pos[i * 3 + 1]
            val z = pos[i * 3 + 2]
            if (x < ax) ax = x
            if (y < ay) ay = y
            if (z < az) az = z
            if (x > bx) bx = x
            if (y > by) by = y
            if (z > bz) bz = z
        }
        if (vertexCount == 0) return
        minX = ax; minY = ay; minZ = az
        maxX = bx; maxY = by; maxZ = bz
        centerX = (ax + bx) * 0.5f
        centerY = (ay + by) * 0.5f
        centerZ = (az + bz) * 0.5f
    }

    companion object {
        fun load(context: Context, asset: String): Mesh? {
            return try {
                val bytes = context.assets.open(asset).use { it.readBytes() }
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(4)
                buf.get(magic)
                if (String(magic) != "MDL1") return null
                val vCount = buf.int
                val iCount = buf.int
                buf.int // reserved
                val pos = FloatArray(vCount * 3)
                buf.asFloatBuffer().get(pos, 0, vCount * 3)
                buf.position(buf.position() + vCount * 12)
                val nrm = FloatArray(vCount * 3)
                buf.asFloatBuffer().get(nrm, 0, vCount * 3)
                buf.position(buf.position() + vCount * 12)
                val colors = ByteArray(vCount * 3)
                buf.get(colors)
                val col = IntArray(vCount)
                for (i in 0 until vCount) {
                    val r = colors[i * 3].toInt() and 0xFF
                    val g = colors[i * 3 + 1].toInt() and 0xFF
                    val b = colors[i * 3 + 2].toInt() and 0xFF
                    col[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                val idx = IntArray(iCount)
                for (i in 0 until iCount) idx[i] = buf.getInt()
                Mesh(pos, nrm, col, idx).also { it.measure() }
            } catch (t: Throwable) {
                null
            }
        }
    }
}

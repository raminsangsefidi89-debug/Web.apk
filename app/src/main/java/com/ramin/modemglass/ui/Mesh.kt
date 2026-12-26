package com.ramin.modemglass.ui

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** مش سه‌بعدی سبک خوانده‌شده از فایل باینری داخل assets (MDL1) */
class Mesh(
    val pos: FloatArray,
    val nrm: FloatArray,
    val col: IntArray,
    val idx: IntArray
) {
    val vertexCount: Int get() = pos.size / 3
    val triCount: Int get() = idx.size / 3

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
                Mesh(pos, nrm, col, idx)
            } catch (t: Throwable) {
                null
            }
        }
    }
}

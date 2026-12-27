package com.ramin.modemglass.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.max

/**
 * The pre-rendered motion graphic of the same modem model, played as a seamless loop.
 *
 * This is the guaranteed-smooth path: it costs one video decoder instead of a full
 * software 3D pipeline, so it keeps 30 fps even on phones where the live view drops
 * frames. Assets come from `assets/modem_motion.webm` (VP9, 960×600, 8 s loop).
 */
class MotionHero(context: Context) : FrameLayout(context) {

    private val texture = TextureView(context)
    private var player: MediaPlayer? = null
    private var released = false
    private var ready = false

    /** Called when the clip cannot be played, so the host can fall back to live 3D. */
    var onFail: (() -> Unit)? = null

    init {
        // a still frame of the same clip behind the surface: no black flash while it decodes
        try {
            context.assets.open("modem_poster.jpg").use { input ->
                val bmp = android.graphics.BitmapFactory.decodeStream(input)
                if (bmp != null) {
                    background = android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
                        setFilterBitmap(true)
                    }
                }
            }
        } catch (_: Throwable) {
            setBackgroundColor(0x00000000)
        }
        addView(
            texture,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) = start()
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                stop()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun start() {
        if (released || player != null) return
        try {
            val afd = context.assets.openFd("modem_motion.webm")
            player = MediaPlayer().apply {
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setSurface(android.view.Surface(texture.surfaceTexture))
                isLooping = true
                setVolume(0f, 0f)
                setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                setOnPreparedListener {
                    ready = true
                    it.start()
                }
                setOnErrorListener { _, _, _ ->
                    onFail?.invoke()
                    true
                }
                prepareAsync()
            }
        } catch (_: Throwable) {
            onFail?.invoke()
        }
    }

    private fun stop() {
        try {
            player?.pause()
        } catch (_: Throwable) {
        }
    }

    fun resume() {
        if (released) return
        try {
            if (player == null) start() else if (ready) player?.start()
        } catch (_: Throwable) {
        }
    }

    fun pause() {
        try {
            player?.pause()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        released = true
        try {
            player?.release()
        } catch (_: Throwable) {
        }
        player = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resume()
    }

    override fun onDetachedFromWindow() {
        pause()
        super.onDetachedFromWindow()
    }

    /**
     * Centre-crops the clip inside the card without stretching it.
     * Called from the host after layout so the scale always matches the card.
     */
    fun fitTo(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        val scale = max(widthPx / VIDEO_W.toFloat(), heightPx / VIDEO_H.toFloat())
        texture.layoutParams = LayoutParams(
            (VIDEO_W * scale).toInt().coerceAtLeast(1),
            (VIDEO_H * scale).toInt().coerceAtLeast(1)
        ).apply { gravity = android.view.Gravity.CENTER }
        texture.requestLayout()
    }

    companion object {
        const val VIDEO_W = 960
        const val VIDEO_H = 600
    }
}

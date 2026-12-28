package com.ramin.modemglass.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView

class MotionHero(context: Context) : FrameLayout(context) {

    private val web = WebView(context)
    private val still = ImageView(context)
    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var playing = false
    private var failed = false

    /** Called when the clip cannot be played, so the host can show something else. */
    var onFail: (() -> Unit)? = null

    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipToOutline = true

        still.setImageBitmap(poster())
        still.scaleType = ImageView.ScaleType.CENTER_INSIDE
        // Visible from the very first frame: the still is the guaranteed view,
        // the clip only replaces it once it is really painting.
        still.visibility = if (still.drawable != null) View.VISIBLE else View.GONE
        addView(still, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        web.setBackgroundColor(Color.TRANSPARENT)
        web.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.isClickable = false
        web.isFocusable = false
        addView(web, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** The transparent cut-out first, the older poster as a second chance. */
    private fun poster(): android.graphics.Bitmap? {
        for (name in listOf("modem_hero.webp", "modem_poster.png")) {
            try {
                context.assets.open(name).use { BitmapFactory.decodeStream(it) }?.let { return it }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start() {
        if (started || failed) return
        started = true
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                handler.postDelayed({ probe(0) }, 700)
            }
        }
        val html = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              html,body{margin:0;padding:0;background:transparent;overflow:hidden;height:100%;width:100%}
              video{position:absolute;inset:0;width:100%;height:100%;object-fit:contain;background:transparent;
                    outline:none;border:0;mix-blend-mode:normal}
            </style></head><body>
            <video id="v" src="modem_motion.webm" autoplay muted loop playsinline preload="auto"></video>
            <script>
              var v=document.getElementById('v');
              v.muted=true;
              function go(){ var p=v.play(); if(p&&p.catch){p.catch(function(){});} }
              v.addEventListener('canplay',go); v.addEventListener('loadeddata',go); go();
            </script></body></html>
        """.trimIndent()
        try {
            web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null)
        } catch (_: Throwable) {
            fail()
        }
    }

    /** Is the decoder actually painting? If not after a few tries, fall back. */
    private fun probe(attempt: Int) {
        if (playing || failed) return
        try {
            web.evaluateJavascript(
                "(function(){var v=document.getElementById('v');" +
                    "if(!v) return 'none';" +
                    "return v.readyState+'|'+v.videoWidth+'|'+(v.paused?1:0)+'|'+v.currentTime;})()"
            ) { raw ->
                if (playing || failed) return@evaluateJavascript
                val clean = raw?.replace("\"", "") ?: ""
                val parts = clean.split("|")
                val ready = parts.getOrNull(0)?.toIntOrNull() ?: 0
                val width = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val time = parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0
                if (ready >= 2 && width > 0 && (time > 0.0 || parts.getOrNull(2) == "0")) {
                    playing = true
                    web.visibility = View.VISIBLE
                    still.visibility = View.GONE
                } else if (attempt >= 8) {
                    fail()
                } else {
                    handler.postDelayed({ probe(attempt + 1) }, 500)
                }
            }
        } catch (_: Throwable) {
            fail()
        }
    }

    private fun fail() {
        if (failed) return
        failed = true
        try {
            web.visibility = View.GONE
        } catch (_: Throwable) {
        }
        still.visibility = if (still.drawable != null) View.VISIBLE else View.GONE
        onFail?.invoke()
    }

    fun resume() {
        if (failed || !started) {
            start()
            return
        }
        try {
            web.evaluateJavascript(
                "(function(){var v=document.getElementById('v');if(v){v.play();}})()", null
            )
        } catch (_: Throwable) {
        }
    }

    fun pause() {
        try {
            web.evaluateJavascript(
                "(function(){var v=document.getElementById('v');if(v){v.pause();}})()", null
            )
        } catch (_: Throwable) {
        }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        try {
            web.loadUrl("about:blank")
            web.destroy()
        } catch (_: Throwable) {
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resume()
    }

    override fun onDetachedFromWindow() {
        pause()
        super.onDetachedFromWindow()
    }

    /** Kept for the host: the clip is rendered at 960×600 and simply fits the card. */
    fun fitTo(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        requestLayout()
    }

    companion object {
        const val VIDEO_W = 960
        const val VIDEO_H = 600
    }
}

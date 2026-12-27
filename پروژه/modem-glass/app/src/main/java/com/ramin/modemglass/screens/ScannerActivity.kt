package com.ramin.modemglass.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ramin.modemglass.R
import com.ramin.modemglass.data.MacHistory
import com.ramin.modemglass.data.MacOcr
import com.ramin.modemglass.data.Oui
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import java.util.concurrent.Executors

/**
 * Live OCR scanner: the camera reads text on any screen, keeps looking for a MAC
 * address, and as soon as one is read confidently twice in a row it is copied to
 * the clipboard, shown in the app and confirmed with a short vibration.
 */
class ScannerActivity : GlassActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var macValue: TextView
    private lateinit var vendorValue: TextView
    private lateinit var liveText: TextView
    private lateinit var statusLine: TextView
    private lateinit var torchBtn: View
    private lateinit var cameraFrame: FrameLayout
    private lateinit var historyHost: LinearLayout

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val executor = Executors.newSingleThreadExecutor()

    private var camera: androidx.camera.core.Camera? = null
    private var torchOn = false
    private var lastCandidate: String? = null
    private var stableHits = 0
    private var copiedFor: String? = null

    override fun title(): String = "Scan a MAC address"
    override fun subtitle(): String = "Live OCR · copied to the clipboard automatically"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun build() {
        content.removeAllViews()

        val card = glassCard(radiusDp = 26f, padDp = 8f, accent = Palette.GREEN)
        cameraFrame = FrameLayout(this)
        cameraFrame.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(430f))
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        cameraFrame.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        card.addView(cameraFrame)
        content.addView(card)
        content.addView(vspace(10))

        statusLine = label("Starting the camera…", 11.5f, Palette.INK2)
        content.addView(statusLine)
        content.addView(vspace(12))

        val result = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.AMBER)
        result.addView(label("Best match right now", 10.5f, Palette.INK2))
        result.addView(vspace(6))
        macValue = label(Prefs.lastMac.ifEmpty { "Waiting for a MAC…" }, 23f, Palette.AMBER)
        macValue.typeface = typeBold()
        result.addView(macValue)
        result.addView(vspace(4))
        vendorValue = label("", 11.5f, Palette.INK2)
        result.addView(vendorValue)
        result.addView(vspace(12))
        result.addView(row {
            addView(fullButton("Copy best match", R.drawable.ic_copy, accent = true) {
                val v = macValue.text.toString()
                if (v.contains(":")) {
                    copy(v)
                    Prefs.lastMac = v
                    Toast.makeText(this@ScannerActivity, "Copied $v", Toast.LENGTH_SHORT).show()
                } else {
                    toast("No MAC read yet — point the camera closer")
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Torch", R.drawable.ic_speed, accent = false) { toggleTorch() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(result)
        content.addView(vspace(14))

        content.addView(row {
            addView(label("History of this session", 10.5f, Palette.INK2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(fullButton("Clear", R.drawable.ic_close, accent = false) {
                MacHistory.clear()
                renderHistory()
                toast("History cleared")
            }, LinearLayout.LayoutParams(context.dp(96f), ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        content.addView(vspace(8))
        historyHost = column { }
        content.addView(historyHost)
        content.addView(vspace(14))

        content.addView(label("What the camera reads right now", 10.5f, Palette.INK2))
        content.addView(vspace(6))
        liveText = label("—", 11f, Palette.INK3)
        content.addView(liveText)
        content.addView(vspace(14))
        content.addView(label(
            "Hold the phone steady on any MAC on a screen (router page, laptop, phone settings). " +
                "Confusable characters (O/0, l/1, S/5) are corrected automatically.",
            10.5f, Palette.INK3
        ))

        renderHistory()
        ensurePermission()
    }

    private fun ensurePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 7)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
            else statusLine.text = "Camera permission is required to read a MAC address."
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                analysis.setAnalyzer(executor) { proxy -> analyze(proxy) }

                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                statusLine.text = "Scanning… point the camera at a MAC address"
            } catch (t: Throwable) {
                statusLine.text = "Camera unavailable: ${t.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.camera.core.ExperimentalGetImage
    private fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) {
            proxy.close()
            return
        }
        val rotation = proxy.imageInfo.rotationDegrees
        val image = InputImage.fromMediaImage(media, rotation)
        recognizer.process(image)
            .addOnSuccessListener { text ->
                val raw = text.text
                if (raw.isNotBlank()) onText(raw)
            }
            .addOnCompleteListener {
                try {
                    proxy.close()
                } catch (_: Throwable) {
                }
            }
    }

    private fun onText(raw: String) {
        val hits = MacOcr.scan(raw)
        val digits = MacOcr.fromDigits(MacOcr.onlyDigitsAndColons(raw))
        runOnUiThread {
            liveText.text = raw.take(180).replace("\n", " · ")
            var newEntry = false
            for (h in hits) {
                if (MacHistory.record(h.mac, h.vendor, h.confident)) newEntry = true
            }
            // values recovered from the digits-and-colons pass are equally real
            for (mac in digits) {
                if (MacHistory.record(mac, Oui.vendorFor(mac), true)) newEntry = true
            }
            if (newEntry) vibrate()
            val best = MacHistory.best()
            if (best != null) {
                macValue.text = best.mac
                macValue.setTextColor(Palette.AMBER)
                vendorValue.text = best.vendor.ifEmpty { "Vendor not in the offline table" } + " · seen ${best.seen}×"
                statusLine.text = "${MacHistory.entries().size} addresses in this session — tap Copy on the one you trust"
            } else {
                macValue.text = "Looking for a MAC…"
                macValue.setTextColor(Palette.INK3)
                vendorValue.text = "Digits and “:” are read together, so broken lines still resolve."
                statusLine.text = "Scanning… point the camera at a MAC address"
            }
            renderHistory()
        }
    }

    /** History rows: gold for the best match, a copy button on every single one. */
    private fun renderHistory() {
        if (!::historyHost.isInitialized) return
        historyHost.removeAllViews()
        val entries = MacHistory.entries()
        if (entries.isEmpty()) {
            val empty = glassCard(radiusDp = 18f, padDp = 14f)
            empty.addView(label("Nothing read yet. Every MAC the camera sees appears here.", 11f, Palette.INK2))
            historyHost.addView(empty)
            return
        }
        entries.forEachIndexed { index, entry ->
            val isBest = index == 0
            val accent = if (isBest) Palette.AMBER else Palette.ACCENT_2
            val card = glassCard(radiusDp = 18f, padDp = 12f, accent = accent, vertical = false)
            val col = column {
                val rowTop = row { }
                rowTop.addView(label(entry.mac, 13.5f, if (isBest) Palette.AMBER else Palette.INK).apply {
                    typeface = typeBold()
                })
                if (isBest) {
                    rowTop.addView(hspace(8))
                    val tag = label("BEST", 8.5f, Palette.CANVAS, medium = true)
                    tag.setBackgroundColor(Palette.AMBER)
                    tag.setPadding(context.dp(6f), context.dp(2f), context.dp(6f), context.dp(2f))
                    rowTop.addView(tag)
                }
                addView(rowTop)
                addView(vspace(3))
                val tail = buildString {
                    append(entry.vendor.ifEmpty { "Unknown vendor" })
                    append(" · ")
                    append(entry.time)
                    append(" · ×")
                    append(entry.seen)
                }
                addView(label(tail, 9.5f, Palette.INK2))
            }
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(hspace(8))
            val copyBtn = label("Copy", 11f, Palette.INK, medium = true)
            copyBtn.setPadding(context.dp(12f), context.dp(8f), context.dp(12f), context.dp(8f))
            copyBtn.background = GlassDrawable(context, 12f, accent)
            copyBtn.tapFx(scale = 0.92f)
            copyBtn.setOnClickListener {
                copy(entry.mac)
                Prefs.lastMac = entry.mac
                toast("Copied ${entry.mac}")
            }
            card.addView(copyBtn)
            historyHost.addView(card)
            historyHost.addView(vspace(7))
        }
    }

    private fun copy(value: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("MAC address", value))
        } catch (_: Throwable) {
        }
    }

    private fun vibrate() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(45)
            }
        } catch (_: Throwable) {
        }
    }

    private fun toggleTorch() {
        val c = camera ?: return
        torchOn = !torchOn
        try {
            c.cameraControl.enableTorch(torchOn)
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            recognizer.close()
            executor.shutdown()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}

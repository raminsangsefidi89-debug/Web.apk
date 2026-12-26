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
import com.ramin.modemglass.data.MacOcr
import com.ramin.modemglass.data.Oui
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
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

        val result = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.ACCENT)
        result.addView(label("Detected MAC", 10.5f, Palette.INK2))
        result.addView(vspace(6))
        macValue = label(Prefs.lastMac.ifEmpty { "—"}, 24f, Palette.ACCENT)
        macValue.typeface = typeBold()
        result.addView(macValue)
        result.addView(vspace(4))
        vendorValue = label("", 11.5f, Palette.INK2)
        result.addView(vendorValue)
        result.addView(vspace(12))
        result.addView(row {
            addView(fullButton("Copy", R.drawable.ic_copy, accent = true) {
                val v = macValue.text.toString()
                if (v.isNotEmpty() && v != "—") {
                    copy(v)
                    Toast.makeText(this@ScannerActivity, "Copied $v", Toast.LENGTH_SHORT).show()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Torch", R.drawable.ic_speed, accent = false) { toggleTorch() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(result)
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
        runOnUiThread {
            liveText.text = raw.take(180).replace("\n", " · ")
            val best = hits.firstOrNull { it.confident }
            if (best == null) {
                stableHits = 0
                lastCandidate = null
                return@runOnUiThread
            }
            if (best.mac == lastCandidate) {
                stableHits++
            } else {
                lastCandidate = best.mac
                stableHits = 1
            }
            macValue.text = best.mac
            vendorValue.text = best.vendor.ifEmpty { "Vendor unknown" }
            statusLine.text = "Reading… ${best.mac}"
            if (stableHits >= 2 && copiedFor != best.mac) {
                copiedFor = best.mac
                Prefs.lastMac = best.mac
                copy(best.mac)
                vibrate()
                statusLine.text = "Copied ${best.mac} to the clipboard"
            }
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

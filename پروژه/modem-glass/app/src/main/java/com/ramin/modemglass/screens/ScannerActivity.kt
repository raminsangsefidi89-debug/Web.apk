package com.ramin.modemglass.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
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
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ramin.modemglass.R
import com.ramin.modemglass.data.MacHistory
import com.ramin.modemglass.data.MacOcr
import com.ramin.modemglass.data.Oui
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.ScanFrameView
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import java.util.concurrent.Executors

/**
 * اسکن MAC با دوربین.
 *
 * قواعد سخت‌گیرانه‌ی این نسخه:
 *  • فقط چیزی قبول می‌شود که شکل کامل ‎XX:XX:XX:XX:XX:XX‎ را داشته باشد (۱۷ کاراکتر،
 *    ۱۲ هگز + ۵ جداکننده) — پس دیگر چند عدد جدا با هم ترکیب نمی‌شوند.
 *  • حرف کوچک به بزرگ تبدیل می‌شود و حرف‌های شبیه‌رقم (O/0، I/1، S/5، B/8) فقط
 *    داخل همان جفت دو کاراکتری اصلاح می‌شوند.
 *  • فقط داخل کادر وسط خوانده می‌شود؛ کادر با دو انگشت یا کشیدن گوشه بزرگ/کوچک می‌شود.
 *  • MAC پیدا شده با انیمیشن داخل همان کادر می‌آید و کادر سبز می‌شود.
 */
class ScannerActivity : GlassActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var scanBox: ScanFrameView
    private lateinit var macValue: TextView
    private lateinit var vendorValue: TextView
    private lateinit var liveText: TextView
    private lateinit var statusLine: TextView
    private lateinit var sizeLabel: TextView
    private lateinit var historyHost: LinearLayout

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val executor = Executors.newSingleThreadExecutor()

    private var camera: androidx.camera.core.Camera? = null
    private var torchOn = false
    private var lastPulseAt = 0L

    override fun title(): String = "اسکن MAC با دوربین"
    override fun subtitle(): String = "فقط داخل کادر · ۱۷ کاراکتر · بدون خطای ترکیب ارقام"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun build() {
        content.removeAllViews()

        val card = glassCard(radiusDp = 26f, padDp = 8f, accent = Palette.GREEN)
        val cameraFrame = FrameLayout(this)
        cameraFrame.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(430f))
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        cameraFrame.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        scanBox = ScanFrameView(this).apply { fraction = Prefs.scanBoxFraction }
        scanBox.onFractionChanged = { Prefs.scanBoxFraction = it }
        cameraFrame.addView(scanBox, FrameLayout.LayoutParams(-1, -1))
        card.addView(cameraFrame)
        content.addView(card)
        content.addView(vspace(8))

        // اندازه‌ی کادر اسکن: با دکمه یا با دو انگشت روی تصویر
        content.addView(row {
            addView(label("محدودهٔ اسکن", 11f, Palette.INK2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            sizeLabel = label(percent(Prefs.scanBoxFraction), 11.5f, Palette.GREEN, medium = true)
            addView(sizeLabel)
            addView(hspace(10))
            addView(sizer("−") { scanBox.nudge(-0.08f); syncSize() })
            addView(hspace(6))
            addView(sizer("+") { scanBox.nudge(0.08f); syncSize() })
        })
        content.addView(vspace(4))
        content.addView(label(
            "کادر وسط همان محدوده‌ای است که خوانده می‌شود؛ با دو انگشت (pinch) یا کشیدن گوشهٔ پایین-راست بزرگ و کوچک می‌شود.",
            10f, Palette.INK3
        ))
        content.addView(vspace(10))

        statusLine = label("دوربین در حال روشن شدن…", 11.5f, Palette.INK2)
        content.addView(statusLine)
        content.addView(vspace(12))

        val result = glassCard(radiusDp = 24f, padDp = 16f, accent = Palette.AMBER)
        result.addView(label("دقیق‌ترین MAC این لحظه", 10.5f, Palette.INK2))
        result.addView(vspace(6))
        macValue = label(Prefs.lastMac.ifEmpty { "هنوز چیزی خوانده نشده" }, 22f, Palette.AMBER)
        macValue.typeface = typeBold()
        result.addView(macValue)
        result.addView(vspace(4))
        vendorValue = label("", 11.5f, Palette.INK2)
        result.addView(vendorValue)
        result.addView(vspace(12))
        result.addView(row {
            addView(fullButton("کپی", R.drawable.ic_copy, accent = true) {
                val v = macValue.text.toString()
                if (v.count { it == ':' } == 5) {
                    copy(v)
                    Prefs.lastMac = v
                    toast("کپی شد: $v")
                } else {
                    toast("هنوز MAC کاملی خوانده نشده — کادر را روی نوشته تنظیم کن")
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("چراغ", R.drawable.ic_speed, accent = false) { toggleTorch() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(result)
        content.addView(vspace(14))

        content.addView(row {
            addView(label("تاریخچهٔ این نشست", 10.5f, Palette.INK2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(fullButton("پاک کردن", R.drawable.ic_close, accent = false) {
                MacHistory.clear()
                renderHistory()
                toast("تاریخچه پاک شد")
            }, LinearLayout.LayoutParams(dp(96f), ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        content.addView(vspace(8))
        historyHost = column { }
        content.addView(historyHost)
        content.addView(vspace(14))

        content.addView(label("متنی که داخل کادر خوانده می‌شود", 10.5f, Palette.INK2))
        content.addView(vspace(6))
        liveText = label("—", 11f, Palette.INK3)
        content.addView(liveText)
        content.addView(vspace(14))
        content.addView(label(
            "MAC همیشه ۱۷ کاراکتر است: شش جفت هگز با پنج «:» — مثلاً AA:BB:CC:DD:EE:01. " +
                "هر جفت می‌تواند حرف بزرگ (A تا F) یا رقم باشد؛ حروف کوچک خودشان بزرگ می‌شوند.",
            10.5f, Palette.INK3
        ))

        renderHistory()
        ensurePermission()
    }

    private fun percent(f: Float): String = "${(f * 100).toInt()}%"

    private fun syncSize() {
        if (::sizeLabel.isInitialized) sizeLabel.text = percent(scanBox.fraction)
        Prefs.scanBoxFraction = scanBox.fraction
    }

    private fun sizer(text: String, onClick: () -> Unit): TextView {
        val v = label(text, 15f, Palette.INK, medium = true, gravity = Gravity.CENTER)
        v.background = GlassDrawable(this, 12f, Palette.GREEN)
        v.layoutParams = LinearLayout.LayoutParams(dp(38f), dp(32f))
        v.tapFx()
        v.setOnClickListener { onClick() }
        return v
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
            else statusLine.text = "برای خواندن MAC، اجازهٔ دوربین لازم است."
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
                scanBox.start()
                statusLine.text = "در حال اسکن… کادر وسط را روی نوشتهٔ MAC بگیر"
            } catch (t: Throwable) {
                statusLine.text = "دوربین در دسترس نیست: ${t.message}"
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
        val image = try {
            InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
        } catch (_: Throwable) {
            proxy.close()
            return
        }
        val crop = scanBox.cropRect(image.width, image.height)
        // کمک به کارایی: هر جا پشتیبانی شود، خود موتور هم فقط همین ناحیه را می‌خواند
        try {
            media.cropRect = crop
        } catch (_: Throwable) {
        }
        recognizer.process(image)
            .addOnSuccessListener { text -> onText(text, crop) }
            .addOnCompleteListener {
                try {
                    proxy.close()
                } catch (_: Throwable) {
                }
            }
    }

    /** فقط خطوطی که داخل کادر اسکن هستند به MacOcr می‌رسند. */
    private fun onText(text: Text, crop: Rect) {
        val inside = StringBuilder()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val bb = line.boundingBox
                if (bb == null || Rect.intersects(bb, crop)) {
                    inside.append(line.text).append('\n')
                }
            }
        }
        val raw = inside.toString()
        val hits = MacOcr.scan(raw)
        runOnUiThread {
            liveText.text = raw.trim().ifEmpty { "—" }.take(180).replace("\n", " · ")
            var newEntry = false
            for (h in hits) {
                if (MacHistory.record(h.mac, h.vendor, true)) newEntry = true
            }
            if (newEntry) {
                vibrate()
                val best = MacHistory.best()
                if (best != null) {
                    scanBox.capture(best.mac)
                    macValue.animate().cancel()
                    macValue.animate().scaleX(1.12f).scaleY(1.12f).setDuration(140)
                        .withEndAction {
                            macValue.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
                        }
                        .start()
                }
            }
            val best = MacHistory.best()
            if (best != null) {
                macValue.text = best.mac
                macValue.setTextColor(Palette.AMBER)
                vendorValue.text = best.vendor.ifEmpty { "سازنده در جدول آفلاین نیست" } + " · ${best.seen}×"
                statusLine.text = "${MacHistory.entries().size} آدرس در این نشست · هر کدام کپی جدا دارد"
                statusLine.setTextColor(Palette.GREEN)
            } else {
                macValue.text = "در حال جست‌وجوی MAC…"
                macValue.setTextColor(Palette.INK3)
                vendorValue.text = "کادر وسط را روی خطی که MAC نوشته شده تنظیم کن."
                statusLine.text = "در حال اسکن… فقط داخل کادر خوانده می‌شود"
                statusLine.setTextColor(Palette.INK2)
            }
            renderHistory()
        }
    }

    private fun renderHistory() {
        if (!::historyHost.isInitialized) return
        historyHost.removeAllViews()
        val entries = MacHistory.entries()
        if (entries.isEmpty()) {
            val empty = glassCard(radiusDp = 18f, padDp = 14f)
            empty.addView(label("هنوز چیزی خوانده نشده. هر MAC معتبری که دوربین ببیند اینجا می‌آید.", 11f, Palette.INK2))
            historyHost.addView(empty)
            return
        }
        entries.forEachIndexed { index, entry ->
            val isBest = index == 0
            val accent = if (isBest) Palette.AMBER else Palette.ACCENT_2
            val card = glassCard(radiusDp = 18f, padDp = 12f, accent = accent, vertical = false)
            card.gravity = Gravity.CENTER_VERTICAL
            val col = column {
                val top = row { }
                top.addView(label(entry.mac, 13.5f, if (isBest) Palette.AMBER else Palette.INK).apply {
                    typeface = typeBold()
                })
                if (isBest) {
                    top.addView(hspace(8))
                    val tag = label("BEST", 8.5f, Palette.CANVAS, medium = true)
                    tag.setBackgroundColor(Palette.AMBER)
                    tag.setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
                    top.addView(tag)
                }
                addView(top)
                addView(vspace(3))
                addView(label(
                    "${entry.vendor.ifEmpty { "سازنده نامشخص" }} · ${entry.time} · ×${entry.seen}",
                    9.5f, Palette.INK2
                ))
            }
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(hspace(8))
            val copyBtn = label("کپی", 11f, Palette.INK, medium = true)
            copyBtn.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            copyBtn.background = GlassDrawable(this, 12f, accent)
            copyBtn.tapFx(scale = 0.92f)
            copyBtn.setOnClickListener {
                copy(entry.mac)
                Prefs.lastMac = entry.mac
                toast("کپی شد: ${entry.mac}")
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
            toast(if (torchOn) "چراغ روشن" else "چراغ خاموش")
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            scanBox.stop()
            recognizer.close()
            executor.shutdown()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}

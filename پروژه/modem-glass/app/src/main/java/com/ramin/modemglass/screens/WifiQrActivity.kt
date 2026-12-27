package com.ramin.modemglass.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.WifiSecrets
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.qr
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Wi-Fi sharing: reads the password of the network this phone is on (root, or the
 * password the user saved), then draws a genuine scannable WIFI: QR code.
 */
class WifiQrActivity : GlassActivity() {

    private lateinit var host: LinearLayout
    private var ssid: String = ""
    private var password: String = ""
    private var status: TextView? = null
    private var revealed = false

    override fun title(): String = "Wi-Fi QR"
    override fun subtitle(): String = "Real scannable code for the network this phone uses"

    override fun build() {
        content.removeAllViews()
        host = column { }
        content.addView(host)
        ssid = WifiSecrets.currentSsid(this)
        password = com.ramin.modemglass.data.Prefs.wifiPass
        render()
        readPassword()
    }

    private fun readPassword() {
        uiScope.launch {
            status?.text = "Reading the saved key…"
            val found = withContext(Dispatchers.IO) { WifiSecrets.passwordFor(this@WifiQrActivity, ssid) }
            if (!found.password.isNullOrEmpty()) {
                password = found.password!!
                if (found.ssid.isNotEmpty()) ssid = found.ssid
                render()
                status?.text = "Password found in the ${found.source}."
                status?.setTextColor(Palette.GREEN)
            } else {
                status?.text = if (ssid.isEmpty())
                    "Not on Wi-Fi right now — type the network name and its password."
                else
                    "Android hides Wi-Fi keys without root. Type the password once and it is stored encrypted on this phone."
                status?.setTextColor(Palette.AMBER)
            }
        }
    }

    private fun render() {
        host.removeAllViews()

        // ── QR card
        val card = glassCard(radiusDp = 26f, padDp = 18f, accent = Palette.ACCENT)
        val payload = WifiSecrets.qrPayload(ssid.ifEmpty { "MyWiFi" }, password)
        val size = dp(250f)
        val bmp: Bitmap? = qr(payload, size)
        if (bmp != null) {
            val frame = LinearLayout(this)
            frame.gravity = Gravity.CENTER
            frame.background = GlassDrawable(this, 20f, Palette.ACCENT_2)
            frame.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            val iv = ImageView(this)
            iv.setImageBitmap(bmp)
            frame.addView(iv, LinearLayout.LayoutParams(size, size))
            card.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        card.addView(vspace(12))
        val nameView = label(ssid.ifEmpty { "No network name yet" }, 17f, Palette.INK)
        nameView.typeface = typeBold()
        nameView.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(nameView)
        card.addView(vspace(5))
        val passView = label(
            when {
                password.isEmpty() -> "Open network (no password)"
                revealed -> password
                else -> "•".repeat(password.length.coerceIn(6, 18))
            },
            13f, Palette.AMBER
        )
        passView.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(passView)
        card.addView(vspace(12))
        card.addView(row {
            addView(fullButton(if (revealed) "Hide" else "Reveal", R.drawable.ic_lock, accent = false) {
                revealed = !revealed
                render()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Copy details", R.drawable.ic_copy, accent = false) {
                copyText("Network: ${ssid}\nPassword: ${password}")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(9))
        card.addView(fullButton("Share the code", R.drawable.ic_share) { share(bmp, payload) })
        card.addView(vspace(8))
        val st = label("", 10.5f, Palette.INK3)
        status = st
        card.addView(st)
        host.addView(card)
        host.addView(vspace(16))

        // ── manual entry card
        host.addView(row {
            addView(iconCircle(R.drawable.ic_wifi, 34f, Palette.GREEN, Palette.GREEN))
            addView(hspace(10))
            addView(label("Network name and key", 12.5f, Palette.INK, medium = true))
        })
        host.addView(vspace(8))
        val form = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.GREEN)
        val ssidInput = textInput("Wi-Fi name (SSID)", ssid)
        val passInput = textInput("Password", password, password = true)
        form.addView(ssidInput)
        form.addView(vspace(8))
        form.addView(passInput)
        form.addView(vspace(10))
        form.addView(fullButton("Save and rebuild the code", R.drawable.ic_check) {
            val s = ssidInput.text.toString().trim()
            val p = passInput.text.toString()
            if (s.isEmpty()) {
                toast("Type the Wi-Fi name first")
            } else {
                ssid = s
                password = p
                WifiSecrets.save(s, p)
                render()
                toast("Saved — the code above is live")
            }
        })
        form.addView(vspace(8))
        form.addView(fullButton("Try to read the key again", R.drawable.ic_refresh, accent = false) {
            readPassword()
        })
        host.addView(form)
        if (status == null) status = label("", 10.5f, Palette.INK3)
    }

    private fun share(bmp: Bitmap?, payload: String) {
        try {
            val dir = java.io.File(cacheDir, "share")
            dir.mkdirs()
            val file = java.io.File(dir, "wifi-qr.png")
            java.io.FileOutputStream(file).use { out ->
                (bmp ?: qr(payload, dp(300f)))?.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "Wi-Fi: $ssid")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share Wi-Fi QR"))
        } catch (t: Throwable) {
            copyText(payload)
            toast("Copied the QR text instead")
        }
    }

    private fun copyText(value: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Wi-Fi", value))
            toast("Copied")
        } catch (_: Throwable) {
            toast("Could not copy")
        }
    }
}

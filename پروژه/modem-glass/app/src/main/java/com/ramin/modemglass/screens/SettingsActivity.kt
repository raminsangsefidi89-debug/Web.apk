package com.ramin.modemglass.screens

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Backups
import com.ramin.modemglass.data.DeviceWatch
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.SwitchView
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Credentials, appearance and settings migration. Everything stays on the phone. */
class SettingsActivity : GlassActivity() {

    private lateinit var status: TextView
    private lateinit var modelLabel: TextView
    private lateinit var watchStatus: TextView
    private lateinit var urlInput: EditText
    private lateinit var userInput: EditText
    private lateinit var passInput: EditText
    private lateinit var ssidInput: EditText
    private lateinit var wifiPassInput: EditText
    private lateinit var autoSwitch: SwitchView
    private lateinit var notifySwitch: SwitchView

    private val createFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportSettings(uri)
    }

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSettings(uri)
    }

    override fun title(): String = "Settings"
    override fun subtitle(): String = "Encrypted credentials · on-device only"

    override fun build() {
        content.removeAllViews()

        content.addView(sectionHeader("Modem"))
        content.addView(vspace(9))
        val modelCard = glassCard(radiusDp = 22f, padDp = 15f, accent = Palette.ACCENT)
        modelLabel = label(WifiPickerSheet.currentName(), 14f, Palette.INK).apply { typeBold() }
        modelCard.addView(label("Selected model", 10.5f, Palette.INK2))
        modelCard.addView(vspace(4))
        modelCard.addView(modelLabel)
        modelCard.addView(vspace(10))
        modelCard.addView(fullButton("Change modem (Wi-Fi list)", R.drawable.ic_wifi, accent = false) {
            WifiPickerSheet.show(this, cancelable = true) { picked ->
                modelLabel.text = picked
                setStatus("Modem set to $picked")
            }
        })
        content.addView(modelCard)
        content.addView(vspace(16))

        content.addView(sectionHeader("Modem login"))
        content.addView(vspace(9))
        val creds = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.AMBER)
        urlInput = textInput("Modem address", Prefs.routerUrl)
        userInput = textInput("Username", Prefs.username)
        passInput = textInput("Password", Prefs.password, password = true)
        creds.addView(urlInput)
        creds.addView(vspace(8))
        creds.addView(userInput)
        creds.addView(vspace(8))
        creds.addView(passInput)
        creds.addView(vspace(10))
        creds.addView(toggleRow("Sign in automatically", "Fills and submits the panel login for you", Prefs.autoLogin) { autoSwitch = it })
        creds.addView(vspace(6))
        creds.addView(label(
            "The default is admin / admin. Passwords are encrypted with AES-GCM using a key that never " +
                "leaves the Android Keystore, so nothing readable is stored on disk.",
            10.5f, Palette.INK3
        ))
        creds.addView(vspace(12))
        creds.addView(fullButton("Save credentials", R.drawable.ic_lock) { saveCredentials() })
        content.addView(creds)
        content.addView(vspace(16))

        content.addView(sectionHeader("Wi-Fi sharing"))
        content.addView(vspace(9))
        val wifi = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.GREEN)
        ssidInput = textInput("Wi-Fi name (SSID)", Prefs.wifiSsid)
        wifiPassInput = textInput("Wi-Fi password", Prefs.wifiPass, password = true)
        wifi.addView(ssidInput)
        wifi.addView(vspace(8))
        wifi.addView(wifiPassInput)
        wifi.addView(vspace(10))
        wifi.addView(fullButton("Save Wi-Fi details", R.drawable.ic_wifi) {
            Prefs.wifiSsid = ssidInput.text.toString()
            Prefs.wifiPass = wifiPassInput.text.toString()
            setStatus("Wi-Fi details saved.")
        })
        content.addView(wifi)
        content.addView(vspace(16))

        content.addView(sectionHeader("Appearance & alerts"))
        content.addView(vspace(9))
        val look = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.ACCENT_2)
        look.addView(toggleRow("Device notifications", "Alerts when a new device joins the network", Prefs.notifications) { notifySwitch = it })
        look.addView(vspace(10))
        look.addView(toggleRow(
            "Smooth video model",
            "Plays the rendered motion-graphic loop of the same modem instead of live 3D — best on weaker phones",
            Prefs.heroVideo
        ) { sw ->
            sw.setOnToggle { on ->
                Prefs.heroVideo = on
                setStatus(if (on) "Home will use the video loop" else "Home will use live 3D")
            }
        })
        look.addView(vspace(12))
        watchStatus = label("", 10.5f, Palette.INK3)
        look.addView(watchStatus)
        look.addView(vspace(10))
        look.addView(toggleRow(
            "Watch only while this screen is open",
            "Lighter on battery: no background service; scanning happens only while the Devices screen is open",
            Prefs.watchOnlyForeground
        ) { sw ->
            sw.setOnToggle { on ->
                Prefs.watchOnlyForeground = on
                DeviceWatch.applyPreference(this)
                refreshWatchStatus()
                setStatus(if (on) "Watch only on the Devices screen" else "Background watching allowed")
            }
        })
        look.addView(vspace(10))
        look.addView(toggleRow(
            "Always watch in the background",
            "Keeps scanning your network every minute behind a silent notification, even when the app is closed",
            Prefs.watchAlways
        ) { sw ->
            sw.setOnToggle { on ->
                Prefs.watchAlways = on
                DeviceWatch.applyPreference(this)
                refreshWatchStatus()
                setStatus(if (on) "Background watching is on" else "Background watching is off")
            }
        })
        look.addView(vspace(10))
        look.addView(fullButton("Allow background running", R.drawable.ic_power, accent = false) {
            askBatteryExemption()
        })
        look.addView(vspace(8))
        look.addView(fullButton("Send a test notification", R.drawable.ic_bell, accent = false) {
            DeviceWatch.notify(
                this,
                "DL2640 is watching",
                "If you can read this, alerts work on this phone."
            )
            setStatus("Test notification sent")
        })
        look.addView(vspace(12))
        look.addView(fullButton("Save preferences", R.drawable.ic_check) {
            Prefs.notifications = notifySwitch.isOn()
            if (Prefs.notifications) DeviceWatch.schedule(this) else DeviceWatch.cancel(this)
            setStatus("Preferences saved.")
        })
        content.addView(look)
        content.addView(vspace(16))

        content.addView(sectionHeader("Migrate settings"))
        content.addView(vspace(9))
        val migrate = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.ACCENT)
        migrate.addView(label("Export a JSON file you can import on another phone.", 11f, Palette.INK2))
        migrate.addView(vspace(10))
        migrate.addView(row {
            migrateRow("Export settings", R.drawable.ic_share) {
                try {
                    createFile.launch("modem-glass-settings.json")
                } catch (t: Throwable) {
                    setStatus("Could not open the save dialog: ${t.message}", Palette.RED)
                }
            }
            hspace(9)
            migrateRow("Import settings", R.drawable.ic_refresh, accent = false) {
                try {
                    openFile.launch(arrayOf("application/json", "text/plain", "*/*"))
                } catch (t: Throwable) {
                    setStatus("Could not open the file picker: ${t.message}", Palette.RED)
                }
            }
        })
        content.addView(migrate)
        content.addView(vspace(16))

        status = label("", 11f, Palette.GREEN)
        content.addView(status)
        content.addView(vspace(16))

        content.addView(fullButton("Clear stored credentials", R.drawable.ic_close, accent = false) {
            Prefs.username = "admin"
            Prefs.password = "admin"
            Prefs.autoLogin = false
            RouterApi.configure(Prefs.routerUrl)
            userInput.setText(Prefs.username)
            passInput.setText(Prefs.password)
            setStatus("Credentials reset to the factory default.")
        })
        content.addView(vspace(30))
    }

    override fun onResume() {
        super.onResume()
        refreshWatchStatus()
    }

    /** Battery-optimisation exemption is what keeps a foreground service alive on MIUI/One UI. */
    private fun askBatteryExemption() {
        try {
            val pm = getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            if (pm.isIgnoringBatteryOptimizations(packageName)) {
                setStatus("Background running is already allowed")
                return
            }
            val direct = android.content.Intent(
                android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                android.net.Uri.parse("package:$packageName")
            )
            startActivity(direct)
            setStatus("Allow DL2640 to run in the background")
        } catch (_: Throwable) {
            try {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {
                setStatus("Open Settings → Battery → Unrestricted for DL2640")
            }
        }
    }

    private fun refreshWatchStatus() {
        if (!::watchStatus.isInitialized) return
        val running = com.ramin.modemglass.data.WatchService.running
        watchStatus.text = if (running)
            "Background watcher: running · ${com.ramin.modemglass.data.DeviceStore.onlineCount()} devices online"
        else if (Prefs.watchAlways)
            "Background watcher: starting…"
        else
            "Background watcher: stopped (the 15-minute check still runs)"
        watchStatus.setTextColor(if (running) Palette.GREEN else Palette.INK3)
    }

    private fun setStatus(text: String, color: Int = Palette.GREEN) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
    }

    private fun saveCredentials() {
        Prefs.routerUrl = urlInput.text.toString()
        Prefs.username = userInput.text.toString().ifEmpty { "admin" }
        Prefs.password = passInput.text.toString().ifEmpty { "admin" }
        Prefs.autoLogin = autoSwitch.isOn()
        RouterApi.configure(Prefs.routerUrl)
        setStatus("Saved. The panel will sign in automatically.")
    }

    private fun exportSettings(uri: Uri) {
        uiScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = Backups.settingsJson(this@SettingsActivity, "export")
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } != null
                } catch (_: Throwable) {
                    false
                }
            }
            setStatus(if (ok) "Settings exported." else "Export failed.", if (ok) Palette.GREEN else Palette.RED)
        }
    }

    private fun importSettings(uri: Uri) {
        uiScope.launch {
            setStatus("Reading the settings file…", Palette.INK2)
            val count = withContext(Dispatchers.IO) {
                try {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    if (text.length > 20 * 1024 * 1024) -1 else Backups.applyJson(this@SettingsActivity, text)
                } catch (_: Throwable) {
                    -1
                }
            }
            if (count > 0) {
                urlInput.setText(Prefs.routerUrl)
                userInput.setText(Prefs.username)
                passInput.setText(Prefs.password)
                ssidInput.setText(Prefs.wifiSsid)
                wifiPassInput.setText(Prefs.wifiPass)
                RouterApi.configure(Prefs.routerUrl)
                setStatus("Imported $count settings.")
            } else {
                setStatus("That file is not a DL2640 settings backup.", Palette.RED)
            }
        }
    }

    private fun toggleRow(title: String, subtitle: String, checked: Boolean, assign: (SwitchView) -> Unit): LinearLayout {
        val r = row { }
        r.addView(column {
            addView(label(title, 12.5f, Palette.INK).apply { typeBold() })
            addView(vspace(3))
            addView(label(subtitle, 10.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchView(this, checked)
        assign(sw)
        r.addView(sw)
        return r
    }

    private fun LinearLayout.migrateRow(text: String, icon: Int, accent: Boolean = true, onClick: () -> Unit) {
        addView(fullButton(text, icon, accent, onClick), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
}

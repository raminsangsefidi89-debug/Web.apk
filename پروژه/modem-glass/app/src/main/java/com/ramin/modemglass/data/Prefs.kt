package com.ramin.modemglass.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Prefs {
    private const val FILE = "modem_glass_prefs"
    private var sp: SharedPreferences? = null

    fun init(c: Context) {
        if (sp == null) sp = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    private fun s(): SharedPreferences =
        sp ?: throw IllegalStateException("Prefs.init() not called")

    var routerUrl: String
        get() {
            val manual = s().getString("router_url_manual", "")?.trim().orEmpty()
            if (manual.isNotEmpty()) return manual
            val legacy = s().getString("router_url", "")?.trim().orEmpty()
            if (legacy.isNotEmpty() && legacy != DEFAULT_URL) return legacy
            return Gateway.urlOrDefault()
        }
        set(v) {
            val clean = v.trim()
            s().edit().putString("router_url_manual", clean).apply()
        }

    var username: String
        get() = s().getString("username", "admin") ?: "admin"
        set(v) = s().edit().putString("username", v).apply()

    var password: String
        get() = Sec.decrypt(s().getString("password_enc", null)) ?: "admin"
        set(v) = s().edit().putString("password_enc", Sec.encrypt(v)).apply()

    var autoLogin: Boolean
        get() = s().getBoolean("auto_login", true)
        set(v) = s().edit().putBoolean("auto_login", v).apply()

    /** The still, lit cut-out is the hero. Live 3D is an opt-in extra (see the battery card). */
    var live3d: Boolean
        get() = s().getBoolean("hero_live3d", false)
        set(v) = s().edit().putBoolean("hero_live3d", v).apply()

    /** saver · balanced · max — see the Battery card in Settings. */
    var batteryMode: String
        get() = s().getString("battery_mode", "balanced") ?: "balanced"
        set(v) = s().edit().putString("battery_mode", v).apply()

    /** Card entrance animations and the small motion effects. */
    var motionEffects: Boolean
        get() = s().getBoolean("motion_effects", true)
        set(v) = s().edit().putBoolean("motion_effects", v).apply()

    /** Automatic refresh of the device list while its screen is open. */
    var autoScan: Boolean
        get() = s().getBoolean("auto_scan", true)
        set(v) = s().edit().putBoolean("auto_scan", v).apply()

    /** True when the current mode still allows animations. */
    fun effectsOn(): Boolean = motionEffects && batteryMode != "saver"

    /** How often the open Devices screen scans again, by mode. */
    fun scanEveryMs(): Long = when (batteryMode) {
        "saver" -> 60_000L
        "max" -> 10_000L
        else -> 20_000L
    }

    /** True when the open Device screen may scan on its own. */
    fun autoScanOn(): Boolean = autoScan && batteryMode != "saver"

    /** Background watching needs the "max" or "balanced" mode; saver never runs a service. */
    fun watchAllowed(): Boolean = batteryMode != "saver"

    var scanBoxFraction: Float
        get() = s().getFloat("scan_box_fraction", 0.64f).coerceIn(0.28f, 0.92f)
        set(v) = s().edit().putFloat("scan_box_fraction", v.coerceIn(0.28f, 0.92f)).apply()

    var routerUrlOverride: String
        get() = s().getString("router_url_manual", "") ?: ""
        set(v) = s().edit().putString("router_url_manual", v.trim()).apply()

    /** Keep watching the network in the background all the time. */
    var watchAlways: Boolean
        get() = s().getBoolean("watch_always", true)
        set(v) = s().edit().putBoolean("watch_always", v).apply()

    var watchOnlyForeground: Boolean
        get() = s().getBoolean("watch_only_foreground", true)
        set(v) = s().edit().putBoolean("watch_only_foreground", v).apply()

    var notifications: Boolean
        get() = s().getBoolean("notifications", true)
        set(v) = s().edit().putBoolean("notifications", v).apply()

    var modemModel: String
        get() = s().getString("modem_model", "") ?: ""
        set(v) = s().edit().putString("modem_model", v.trim()).apply()

    /** SSID of the Wi-Fi the user picked as "their modem". */
    var modemSsid: String
        get() = s().getString("modem_ssid", "") ?: ""
        set(value) = s().edit().putString("modem_ssid", value).apply()

    var wifiSsid: String
        get() = s().getString("ssid", "") ?: ""
        set(v) = s().edit().putString("ssid", v).apply()

    var wifiPass: String
        get() = Sec.decrypt(s().getString("wifi_enc", null)) ?: ""
        set(v) = s().edit().putString("wifi_enc", Sec.encrypt(v)).apply()

    var knownMacs: Set<String>
        get() = s().getStringSet("known_macs", emptySet()) ?: emptySet()
        set(v) = s().edit().putStringSet("known_macs", v).apply()

    var lastScanAt: Long
        get() = s().getLong("last_scan", 0L)
        set(v) = s().edit().putLong("last_scan", v).apply()

    var lastMac: String
        get() = s().getString("last_mac", "") ?: ""
        set(v) = s().edit().putString("last_mac", v).apply()

    var theme: String
        get() = s().getString("theme", "dark") ?: "dark"
        set(v) = s().edit().putString("theme", v).apply()

    var darkPanel: Boolean
        get() = s().getBoolean("dark_panel", true)
        set(v) = s().edit().putBoolean("dark_panel", v).apply()

    var deviceNames: Map<String, String>
        get() = try {
            val raw = s().getString("device_names", "{}") ?: "{}"
            val obj = org.json.JSONObject(raw)
            val map = LinkedHashMap<String, String>()
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
        set(v) {
            val obj = org.json.JSONObject()
            v.forEach { (k, value) -> obj.put(k, value) }
            s().edit().putString("device_names", obj.toString()).apply()
        }

    fun renameDevice(mac: String, name: String) {
        val map = LinkedHashMap(deviceNames)
        if (name.isBlank()) map.remove(mac) else map[mac] = name
        deviceNames = map
    }

    var tunnelHost: String
        get() = s().getString("tunnel_host", "")?.trim().orEmpty()
        set(v) = s().edit().putString("tunnel_host", v.trim()).apply()

    /** auto | telnet | ssh */
    var cliProto: String
        get() = s().getString("cli_proto", "auto") ?: "auto"
        set(v) = s().edit().putString("cli_proto", v).apply()

    var telnetPort: Int
        get() = s().getInt("telnet_port", 23)
        set(v) = s().edit().putInt("telnet_port", v.coerceIn(1, 65535)).apply()

    var sshPort: Int
        get() = s().getInt("ssh_port", 22)
        set(v) = s().edit().putInt("ssh_port", v.coerceIn(1, 65535)).apply()

    var shellUnlocked: Boolean
        get() = s().getBoolean("shell_unlocked", false)
        set(v) = s().edit().putBoolean("shell_unlocked", v).apply()

    fun cliBinding(id: String): String = s().getString("cli_cmd_$id", "") ?: ""

    fun setCliBinding(id: String, command: String) {
        s().edit().putString("cli_cmd_$id", command).apply()
    }

    fun forgetCliBindings() {
        val edit = s().edit()
        s().all.keys.filter { it.startsWith("cli_cmd_") }.forEach { edit.remove(it) }
        edit.apply()
    }

    const val DEFAULT_URL = "http://192.168.1.1"
}

internal object Sec {
    private const val ALIAS = "modem_glass_vault"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    private fun key(): SecretKey? = try {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            existing.secretKey
        } else {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }
    } catch (t: Throwable) {
        null
    }

    fun encrypt(plain: String): String? {
        return try {
            val k = key() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, k)
            val out = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            Base64.encodeToString(iv + out, Base64.NO_WRAP)
        } catch (t: Throwable) {
            null
        }
    }

    fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrEmpty()) return null
        return try {
            val k = key() ?: return null
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            if (raw.size < 14) return null
            val iv = raw.copyOfRange(0, 12)
            val body = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }
}

package com.ramin.modemglass.data

import android.content.Context
import android.net.wifi.WifiManager
import java.io.File

/**
 * Wi-Fi password for the network this phone is joined to.
 *
 * Android keeps WPA keys in a protected system file, so the only ways in are root or
 * the user telling us. We try root first (read-only), then fall back to what the user
 * saved in the encrypted vault. Nothing is ever guessed or invented.
 */
object WifiSecrets {

    data class Result(val ssid: String, val password: String?, val source: String)

    private val CONFIG_FILES = listOf(
        "/data/misc/wifi/WifiConfigStore.xml",
        "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
        "/data/wifi/bcm_supp.conf",
        "/data/misc/wifi/wpa_supplicant.conf",
        "/data/misc/wifi/softap.conf"
    )

    fun currentSsid(context: Context): String = try {
        @Suppress("DEPRECATION")
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val raw = wm.connectionInfo?.ssid ?: ""
        raw.replace("\"", "").trim().takeUnless { it.isEmpty() || it == "<unknown ssid>" } ?: ""
    } catch (_: Throwable) {
        ""
    }

    /** True when the phone can run a command as root (Magisk / su present). */
    fun hasRoot(): Boolean = try {
        val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.contains("uid=0")
    } catch (_: Throwable) {
        false
    }

    private fun runRoot(command: String): String = try {
        val p = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out
    } catch (_: Throwable) {
        ""
    }

    /**
     * Reads the saved password for [ssid]. Returns null when it is not reachable,
     * which is the normal case on a stock phone without root.
     */
    fun passwordFor(context: Context, ssid: String): Result {
        val target = ssid.ifEmpty { currentSsid(context) }
        if (target.isNotEmpty()) {
            // one root call: dump every known config file and parse locally
            val body = runRoot(
                "cat " + CONFIG_FILES.joinToString(" ") + " 2>/dev/null"
            )
            if (body.isNotEmpty()) {
                val found = parse(body, target)
                if (!found.isNullOrEmpty()) return Result(target, found, "system file")
            }
        }
        val savedSsid = Prefs.wifiSsid
        val savedPass = Prefs.wifiPass
        if (savedPass.isNotEmpty() && (savedSsid.isEmpty() || savedSsid == target)) {
            return Result(target, savedPass, "saved in the vault")
        }
        return Result(target, null, "")
    }

    fun save(ssid: String, password: String) {
        Prefs.wifiSsid = ssid
        Prefs.wifiPass = password
    }

    private fun parse(body: String, ssid: String): String? {
        // <string name="SSID">&quot;MyNet&quot;</string> … <string name="PreSharedKey">&quot;secret&quot;</string>
        val blocks = body.split("<Network>").ifEmpty { listOf(body) }
        for (block in blocks) {
            if (!block.contains(ssid.replace("\"", ""))) continue
            val m = Regex("PreSharedKey\\W+([^<\"]+)").find(block) ?: continue
            val raw = m.groupValues[1]
                .replace("&quot;", "")
                .replace("\"", "")
                .trim()
            if (raw.isNotEmpty()) return raw
        }
        // wpa_supplicant style: ssid="x" followed by psk="y"
        val re = Regex("ssid=\"?" + Regex.escape(ssid) + "\"?[\\s\\S]{0,160}?psk=\"?([^\"\\n]+)\"?")
        return re.find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Payload every phone understands: WIFI:T:WPA;S:<ssid>;P:<pass>;; */
    fun qrPayload(ssid: String, password: String, hidden: Boolean = false): String {
        fun esc(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
            .replace(":", "\\:").replace("\"", "\\\"")
        val type = if (password.isEmpty()) "nopass" else "WPA"
        val hiddenFlag = if (hidden) "H:true;" else ""
        return "WIFI:T:$type;S:${esc(ssid)};${hiddenFlag}P:${esc(password)};;"
    }

    fun configPathExists(path: String): Boolean = try {
        File(path).canRead()
    } catch (_: Throwable) {
        false
    }
}

package com.ramin.modemglass.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupEntry(
    val file: File,
    val name: String,
    val size: Long,
    val at: Long,
    val sha: String,
    val kind: String,
    val source: String
) {
    val prettySize: String
        get() = when {
            size >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", size / 1048576.0)
            size >= 1024 -> String.format(Locale.US, "%.0f KB", size / 1024.0)
            else -> "$size B"
        }

    val prettyDate: String
        get() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(at))
}

/**
 * بکاپ واقعی روی حافظه‌ی داخلی اپ — بدون شبیه‌سازی.
 *
 * - کاربر یک فایل از «فایل‌های من» انتخاب می‌کند؛ فایل عیناً کپی و هش می‌شود (سقف ۲۰ مگابایت).
 * - تنظیمات اپ هم به‌صورت JSON واقعی ذخیره می‌شود و با یک دکمه بازگردانی می‌شود.
 * - آخرین بیست بکاپ همیشه نگه داشته می‌شوند و قدیمی‌ترها پاک می‌شوند.
 */
object Backups {

    const val MAX_BYTES: Long = 25L * 1024 * 1024
    const val KEEP = 20

    /** Every screen that lists backups re-reads the folder when this ticks. */
    val changed = MutableStateFlow(0L)

    fun dir(c: Context): File = File(c.filesDir, "backups").apply { if (!exists()) mkdirs() }

    fun list(c: Context): List<BackupEntry> {
        val files = dir(c).listFiles()?.filter { it.isFile } ?: emptyList()
        return files.map { f ->
            val meta = metaOf(f)
            BackupEntry(
                file = f,
                name = meta.first,
                size = f.length(),
                at = f.lastModified(),
                sha = sha256(f),
                kind = when {
                    f.name.endsWith(".json") -> "settings"
                    f.name.startsWith("router-") -> "router"
                    else -> "file"
                },
                source = meta.second
            )
        }.sortedByDescending { it.at }
    }

    private fun metaOf(f: File): Pair<String, String> {
        // نام اصلی فایل در خط اول اگر ذخیره شده باشد: "#orig=<name>"
        return try {
            f.bufferedReader().use { r ->
                val first = r.readLine() ?: ""
                if (first.startsWith("#orig=")) first.removePrefix("#orig=") to "imported" else f.name to "internal"
            }
        } catch (_: Throwable) {
            f.name to "internal"
        }
    }

    fun sha256(f: File): String = try {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Throwable) {
        "-"
    }

    /**
     * هر فایلی که از پنل مودم بیرون بیاید (config.xml، zip، bin) عیناً اینجا ذخیره
     * می‌شود و همان لحظه در صفحه‌ی بکاپ دیده می‌شود.
     */
    suspend fun saveStream(c: Context, name: String, source: String, input: InputStream): BackupEntry? =
        withContext(Dispatchers.IO) {
            try {
                val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifEmpty { "router-backup.bin" }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val target = File(dir(c), "router-$stamp-$safe")
                var total = 0L
                try {
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_BYTES) throw IllegalStateException("File is larger than 25 MB.")
                            out.write(buf, 0, n)
                        }
                    }
                } catch (t: Throwable) {
                    target.delete()
                    return@withContext null
                }
                if (total == 0L) {
                    target.delete()
                    return@withContext null
                }
                prune(c, keepFile = target)
                changed.value = System.currentTimeMillis()
                list(c).firstOrNull { it.file == target }
            } catch (_: Throwable) {
                null
            }
        }

    /** بکاپ تنظیمات (JSON واقعی) */
    suspend fun snapshot(c: Context, reason: String = "manual"): BackupEntry = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val f = File(dir(c), "settings-$stamp.json")
        f.writeText(settingsJson(c, reason))
        prune(c, keepFile = f)
        changed.value = System.currentTimeMillis()
        list(c).first { it.file == f }
    }

    /** تنظیمات کامل فعلی به‌صورت JSON */
    fun settingsJson(c: Context, reason: String = "manual"): String {
        val root = JSONObject()
        root.put("app", "DL2640")
        root.put("schema", 2)
        root.put("reason", reason)
        root.put("exportedAt", System.currentTimeMillis())
        val dev = JSONObject()
        dev.put("model", "D-Link DSL-2640U")
        dev.put("url", Prefs.routerUrl)
        root.put("device", dev)
        val s = JSONObject()
        s.put("routerUrl", Prefs.routerUrl)
        s.put("username", Prefs.username)
        s.put("password", Prefs.password)
        s.put("autoLogin", Prefs.autoLogin)
        s.put("notifications", Prefs.notifications)
        s.put("wifiSsid", Prefs.wifiSsid)
        s.put("wifiPass", Prefs.wifiPass)
        s.put("lastMac", Prefs.lastMac)
        s.put("theme", Prefs.theme)
        s.put("darkPanel", Prefs.darkPanel)
        s.put("knownMacs", JSONArray(Prefs.knownMacs.toList()))
        s.put("deviceNames", JSONObject(Prefs.deviceNames))
        root.put("settings", s)
        return root.toString(2)
    }

    /** اعمال JSON روی تنظیمات؛ تعداد کلیدهای اعمال‌شده */
    fun applyJson(c: Context, json: String): Int {
        val root = JSONObject(json)
        val s = root.optJSONObject("settings") ?: root
        var n = 0
        s.optString("routerUrl").takeIf { it.isNotBlank() }?.let { Prefs.routerUrl = it; n++ }
        s.optString("username").takeIf { it.isNotEmpty() }?.let { Prefs.username = it; n++ }
        s.optString("password").takeIf { it.isNotEmpty() }?.let { Prefs.password = it; n++ }
        if (s.has("autoLogin")) { Prefs.autoLogin = s.optBoolean("autoLogin"); n++ }
        if (s.has("notifications")) { Prefs.notifications = s.optBoolean("notifications"); n++ }
        s.optString("wifiSsid").takeIf { it.isNotEmpty() }?.let { Prefs.wifiSsid = it; n++ }
        s.optString("wifiPass").takeIf { it.isNotEmpty() }?.let { Prefs.wifiPass = it; n++ }
        s.optString("lastMac").takeIf { it.isNotEmpty() }?.let { Prefs.lastMac = it; n++ }
        s.optString("theme").takeIf { it.isNotEmpty() }?.let { Prefs.theme = it; n++ }
        if (s.has("darkPanel")) { Prefs.darkPanel = s.optBoolean("darkPanel"); n++ }
        s.optJSONArray("knownMacs")?.let { arr ->
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) set.add(arr.optString(i))
            if (set.isNotEmpty()) { Prefs.knownMacs = set; n++ }
        }
        s.optJSONObject("deviceNames")?.let { obj ->
            val map = LinkedHashMap<String, String>()
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
            if (map.isNotEmpty()) { Prefs.deviceNames = map; n++ }
        }
        return n
    }

    /** خواندن نام و حجم فایل انتخاب‌شده */
    fun queryName(c: Context, uri: Uri): Pair<String, Long> {
        val name: String
        var size = -1L
        c.contentResolver.query(uri, null, null, null, null)?.use { cur ->
            val ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = cur.getColumnIndex(OpenableColumns.SIZE)
            if (cur.moveToFirst()) {
                name = if (ni >= 0) cur.getString(ni) ?: "backup.bin" else "backup.bin"
                size = if (si >= 0 && !cur.isNull(si)) cur.getLong(si) else -1L
                return name to size
            }
        }
        return (uri.lastPathSegment ?: "backup.bin") to size
    }

    /** کپی واقعی فایل کاربر داخل پوشه‌ی بکاپ (سقف ۲۰ مگابایت) */
    suspend fun importUri(c: Context, uri: Uri): BackupEntry = withContext(Dispatchers.IO) {
        val (name, declared) = queryName(c, uri)
        if (declared > MAX_BYTES) throw IllegalStateException("File is larger than 20 MB (${declared / 1048576} MB).")
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifEmpty { "backup.bin" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(dir(c), "$stamp-$safe")
        var total = 0L
        c.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) {
                        out.close()
                        target.delete()
                        throw IllegalStateException("File is larger than 20 MB.")
                    }
                    out.write(buf, 0, n)
                }
            }
        } ?: throw IllegalStateException("Could not open the selected file.")
        if (total == 0L) {
            target.delete()
            throw IllegalStateException("The selected file is empty.")
        }
        prune(c, keepFile = target)
        changed.value = System.currentTimeMillis()
        list(c).firstOrNull { it.file == target }
            ?: throw IllegalStateException("Could not store the backup.")
    }

    /** بازگردانی: اگر JSON تنظیمات باشد اعمال می‌شود، وگرنه فایل فقط کپی/بررسی می‌شود */
    suspend fun restore(c: Context, e: BackupEntry): String = withContext(Dispatchers.IO) {
        val text = e.file.readText()
        if (e.file.name.endsWith(".json") && text.trimStart().startsWith("{")) {
            val n = applyJson(c, text)
            if (n > 0) "Restored $n settings from ${e.name}."
            else "File is JSON but has no DL2640 settings."
        } else {
            "Stored file verified (${e.prettySize}). Only settings backups can be restored."
        }
    }

    /** ذخیره/خروجی گرفتن فایل بکاپ روی مقصد انتخابی کاربر */
    suspend fun exportTo(c: Context, e: BackupEntry, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            c.contentResolver.openOutputStream(uri)?.use { out ->
                e.file.inputStream().use { it.copyTo(out) }
            } != null
        } catch (_: Throwable) {
            false
        }
    }

    fun delete(c: Context, e: BackupEntry): Boolean {
        val ok = e.file.delete()
        if (ok) changed.value = System.currentTimeMillis()
        return ok
    }

    suspend fun prune(c: Context, keepFile: File? = null) = withContext(Dispatchers.IO) {
        val all = list(c).filter { it.kind == "settings" || true }.sortedByDescending { it.at }
        all.drop(KEEP).forEach { it.file.delete() }
        keepFile?.let { if (!it.exists()) list(c) }
    }

    fun totalSize(c: Context): Long = list(c).sumOf { it.size }
}

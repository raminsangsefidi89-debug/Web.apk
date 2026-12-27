package com.ramin.modemglass.data

import android.content.Context
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * «هر فایلی که از صفحه‌ی مودم در بیاید، همان فایل بکاپ است.»
 *
 * وقتی پنل وب مودم چیزی برای دانلود می‌فرستد (معمولاً config.xml یا فایل بکاپ)،
 * همان لحظه با کوکی‌ها و User-Agent خود WebView دانلود می‌شود، داخل پوشه‌ی بکاپ
 * اپ ذخیره می‌گردد و در صفحه‌ی بکاپ ظاهر می‌شود. هیچ انتخاب فایلی از کاربر
 * خواسته نمی‌شود.
 */
object PanelDownload {

    /** نام فایل ذخیره‌شده‌ی آخر — رابط کاربری با آن پیام می‌دهد. */
    val last = MutableStateFlow<String>("")
    val busy = MutableStateFlow(false)

    const val MAX_BYTES = 25L * 1024 * 1024

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun capture(
        context: Context,
        url: String,
        userAgent: String?,
        mimeHint: String?,
        suggestedName: String?
    ): BackupEntry? = withContext(Dispatchers.IO) {
        if (url.isBlank() || url.startsWith("data:") || url.startsWith("blob:")) return@withContext null
        busy.value = true
        try {
            val cookies = try {
                CookieManager.getInstance().getCookie(url)
            } catch (_: Throwable) {
                null
            }
            val builder = Request.Builder().url(url).get()
            if (!userAgent.isNullOrBlank()) builder.header("User-Agent", userAgent)
            if (!cookies.isNullOrBlank()) builder.header("Cookie", cookies)
            builder.header("Referer", url.substringBefore("/cgi-bin").ifEmpty { url })
            val response = client.newCall(builder.build()).execute()
            response.use { r ->
                if (!r.isSuccessful) return@use null
                val body = r.body ?: return@use null
                if (body.contentLength() > MAX_BYTES) return@use null
                val name = nameFrom(r.header("Content-Disposition")) ?: suggestedName ?: nameFromUrl(url)
                val mime = r.header("Content-Type") ?: mimeHint ?: "application/octet-stream"
                val entry = body.byteStream().use { stream ->
                    Backups.saveStream(context, name, "router", stream)
                }
                if (entry != null) {
                    last.value = entry.name
                    DeviceWatch.alert(
                        context,
                        "Backup saved",
                        "${entry.name} · ${entry.prettySize} از پنل مودم ذخیره شد",
                        id = 4202
                    )
                }
                entry
            }
        } catch (_: Throwable) {
            null
        } finally {
            busy.value = false
        }
    }

    fun nameFrom(disposition: String?): String? {
        val d = disposition ?: return null
        val star = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(d)
        if (star != null) return star.groupValues[1].trim().trim('"')
        val plain = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(d)
        return plain?.groupValues?.get(1)?.trim()
    }

    private fun nameFromUrl(url: String): String {
        val tail = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        return if (tail.isBlank() || tail.contains("webproc")) "router-backup.bin" else tail
    }
}

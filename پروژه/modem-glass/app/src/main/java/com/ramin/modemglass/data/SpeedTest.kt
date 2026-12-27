package com.ramin.modemglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit

/** تست سرعت سبک با نقاط تست عمومی (Cloudflare و جایگزین‌ها) */
object SpeedTest {

    data class Result(val downMbps: Double = 0.0, val upMbps: Double = 0.0, val error: String = "") {
        val ok: Boolean get() = error.isEmpty() && (downMbps > 0 || upMbps > 0)
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(14, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val DOWN_URLS = listOf(
        "https://speed.cloudflare.com/__down?bytes=50000000",
        "https://proof.ovh.net/files/10Mb.dat",
        "http://speedtest.tele2.net/10MB.zip"
    )

    suspend fun download(onProgress: (Double) -> Unit = {}): Pair<Double, String> = withContext(Dispatchers.IO) {
        var lastError = ""
        for (url in DOWN_URLS) {
            try {
                val req = Request.Builder().url(url).header("User-Agent", "ModemGlass/1.0").get().build()
                client.newCall(req).execute().use { resp ->
                    val stream = resp.body?.byteStream() ?: return@use
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    val start = System.currentTimeMillis()
                    val deadline = start + 6000
                    while (System.currentTimeMillis() < deadline) {
                        val n = stream.read(buf)
                        if (n <= 0) break
                        total += n
                        val secs = (System.currentTimeMillis() - start) / 1000.0
                        if (secs > 0.2) onProgress(total * 8.0 / secs / 1_000_000.0)
                    }
                    val secs = (System.currentTimeMillis() - start) / 1000.0
                    if (secs > 0.15 && total > 0) {
                        return@withContext Pair(total * 8.0 / secs / 1_000_000.0, "")
                    }
                    lastError = "Empty response from the test server"
                }
            } catch (t: Throwable) {
                lastError = t.message ?: "Network error"
            }
        }
        Pair(0.0, lastError.ifEmpty { "Could not reach the test server" })
    }

    suspend fun upload(onProgress: (Double) -> Unit = {}): Pair<Double, String> = withContext(Dispatchers.IO) {
        val size = 4 * 1024 * 1024
        try {
            val body = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaTypeOrNull()
                override fun contentLength(): Long = size.toLong()
                override fun writeTo(sink: BufferedSink) {
                    val buf = ByteArray(64 * 1024)
                    var sent = 0
                    val start = System.currentTimeMillis()
                    while (sent < size) {
                        val n = minOf(buf.size, size - sent)
                        sink.write(buf, 0, n)
                        sent += n
                        val secs = (System.currentTimeMillis() - start) / 1000.0
                        if (secs > 0.2) onProgress(sent * 8.0 / secs / 1_000_000.0)
                    }
                }
            }
            val req = Request.Builder()
                .url("https://speed.cloudflare.com/__up")
                .header("User-Agent", "ModemGlass/1.0")
                .post(body)
                .build()
            val start = System.currentTimeMillis()
            client.newCall(req).execute().use { resp ->
                val secs = (System.currentTimeMillis() - start) / 1000.0
                if (secs > 0.2) {
                    return@withContext Pair(size * 8.0 / secs / 1_000_000.0, "")
                }
            }
            Pair(0.0, "Measurement window was too short")
        } catch (t: Throwable) {
            Pair(0.0, t.message ?: "Upload error")
        }
    }
}

package com.ramin.arenaweb

import android.util.Log
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread

/**
 * Preconnect به arena.ai:
 * ۱) DNS lookup
 * ۲) TCP connect به پورت 443
 * ۳) یک HEAD سبک به https://arena.ai تا TLS handshake هم گرم شود.
 *
 * همه در ترد پس‌زمینه اجرا می‌شود و UI را بلاک نمی‌کند.
 */
object PreconnectHelper {

    private const val TAG = "Preconnect"
    private const val HOST = "arena.ai"
    private const val URL_STR = "https://arena.ai"

    @Volatile
    private var started = false

    fun preconnect() {
        if (started) return
        started = true
        thread(name = "arena-preconnect", isDaemon = true) {
            try {
                // 1) DNS
                try {
                    val addrs = InetAddress.getAllByName(HOST)
                    Log.d(TAG, "DNS ok: ${addrs.size} addr(s)")
                } catch (e: Exception) {
                    Log.d(TAG, "DNS failed: ${e.message}")
                }

                // 2) TCP
                try {
                    Socket().use { socket ->
                        socket.connect(java.net.InetSocketAddress(HOST, 443), 3000)
                    }
                    Log.d(TAG, "TCP 443 ok")
                } catch (e: Exception) {
                    Log.d(TAG, "TCP failed: ${e.message}")
                }

                // 3) HTTPS HEAD (گرم‌کردن TLS + کش)
                try {
                    val conn = (URL(URL_STR).openConnection() as HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 4000
                        readTimeout = 4000
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                        instanceFollowRedirects = true
                    }
                    val code = conn.responseCode
                    conn.disconnect()
                    Log.d(TAG, "HEAD $URL_STR -> $code")
                } catch (e: Exception) {
                    Log.d(TAG, "HEAD failed: ${e.message}")
                }
            } catch (e: Exception) {
                Log.d(TAG, "preconnect failed: ${e.message}")
            }
        }
    }
}

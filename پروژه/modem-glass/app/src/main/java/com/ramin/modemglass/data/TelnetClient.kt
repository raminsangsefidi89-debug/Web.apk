package com.ramin.modemglass.data

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * کلاینت تلنتِ کوچک و کامل برای CLI مودم.
 *
 * چرا دستی نوشته شده؟ چون مودم‌های D-Link قدیمی قبل از هر چیز با مذاکرهٔ
 * بایت‌های IAC شروع می‌کنند؛ هر کلاینتی که این بایت‌ها را نادیده بگیرد یا
 * خروجی را خراب می‌بیند یا اصلاً پاسخ نمی‌گیرد. اینجا:
 *   • به همهٔ DO با WONT و به همهٔ WILL با DONT جواب می‌دهیم (ساده‌ترین و
 *     سازگارترین حالت — چیزی از ما نمی‌خواهد، پس چیزی هم پیشنهاد نمی‌دهیم)،
 *   • بلوک‌های SB … SE حذف می‌شوند،
 *   • CR و backspace‌های مودم تمیز می‌شوند،
 *   • خواندن «تا وقتی ساکت شد» است، نه «تا وقتی فلان خط رسید» — چون CLI این
 *     فریمورها پرامپت ثابتی ندارد.
 */
class TelnetClient(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String
) {

    private companion object {
        const val IAC = 255
        const val DONT = 254
        const val DO = 253
        const val WONT = 252
        const val WILL = 251
        const val SB = 250
        const val SE = 240
    }

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    /** هر چه رد و بدل شد، برای نمایش در کنسول. */
    val log = StringBuilder()

    var connected = false
        private set

    var banner: String = ""
        private set

    fun connect(connectTimeout: Int = 6000): Boolean {
        close()
        val s = Socket()
        s.connect(InetSocketAddress(host, port), connectTimeout)
        s.tcpNoDelay = true
        socket = s
        input = s.getInputStream()
        output = s.getOutputStream()
        socket?.soTimeout = 1200

        banner = read(idleMs = 900, budgetMs = 8000, limit = 6000)
        append(banner)

        if (asksLogin(banner)) {
            send(user)
            val afterUser = read(idleMs = 900, budgetMs = 6000, limit = 4000)
            append(afterUser)
            if (asksPassword(afterUser) || asksPassword(banner)) {
                send(password)
                append(read(idleMs = 1200, budgetMs = 8000, limit = 8000))
            }
        } else if (asksPassword(banner)) {
            send(password)
            append(read(idleMs = 1200, budgetMs = 8000, limit = 8000))
        }

        connected = true
        return true
    }

    private fun asksLogin(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("login") || t.contains("username") || t.contains("user name") ||
            t.contains("user:")
    }

    private fun asksPassword(text: String): Boolean = text.lowercase().contains("password")

    /** یک فرمان می‌فرستد و هر چه مودم گفت برمی‌گرداند. */
    fun run(command: String, idleMs: Int = 1300, budgetMs: Int = 9000, limit: Int = 14000): String {
        if (!connected) return ""
        append("\n» $command\n")
        send(command)
        val out = read(idleMs = idleMs, budgetMs = budgetMs, limit = limit)
        append(out)
        return out
    }

    /** خط خام (برای شل آزاد) — بدون پیشوند ‎»‎. */
    fun send(command: String) {
        val o = output ?: return
        try {
            o.write((command + "\r\n").toByteArray(Charsets.UTF_8))
            o.flush()
        } catch (_: Throwable) {
        }
    }

    private fun append(text: String) {
        if (text.isEmpty()) return
        log.append(text)
        if (log.length > 60000) log.delete(0, log.length - 60000)
    }

    /**
     * تا وقتی مودم ساکت شود می‌خواند. [idleMs] مدت سکوت، [budgetMs] سقف کل زمان.
     */
    private fun read(idleMs: Int, budgetMs: Int, limit: Int): String {
        val s = socket ?: return ""
        val inp = input ?: return ""
        s.soTimeout = idleMs
        val sb = StringBuilder()
        val started = System.currentTimeMillis()
        while (sb.length < limit && System.currentTimeMillis() - started < budgetMs) {
            val buf = ByteArray(2048)
            val n = try {
                inp.read(buf)
            } catch (_: SocketTimeoutException) {
                break
            } catch (_: Throwable) {
                break
            }
            if (n <= 0) break
            sb.append(clean(buf, n))
        }
        return sb.toString()
    }

    /** IAC را می‌خورد، به مذاکره جواب می‌دهد، و متن قابل خواندن برمی‌گرداند. */
    private fun clean(buf: ByteArray, count: Int): String {
        val out = StringBuilder()
        var i = 0
        while (i < count) {
            val b = buf[i].toInt() and 0xFF
            if (b != IAC) {
                when (b) {
                    13 -> out.append('\n')
                    10 -> Unit                        // CRLF → یک خط
                    8, 127 -> if (out.isNotEmpty()) out.deleteCharAt(out.length - 1)
                    0 -> Unit
                    9 -> out.append("  ")
                    else -> out.append(b.toChar())
                }
                i++
                continue
            }
            if (i + 1 >= count) break
            val cmd = buf[i + 1].toInt() and 0xFF
            when (cmd) {
                DO, DONT, WILL, WONT -> {
                    if (i + 2 >= count) break
                    val opt = buf[i + 2].toInt() and 0xFF
                    when (cmd) {
                        DO -> raw(WONT, opt)          // هر پیشنهادی را رد کن
                        WILL -> raw(DONT, opt)
                    }
                    i += 3
                }
                SB -> {
                    var j = i + 2
                    while (j + 1 < count) {
                        if ((buf[j].toInt() and 0xFF) == IAC && (buf[j + 1].toInt() and 0xFF) == SE) break
                        j++
                    }
                    i = (j + 2).coerceAtMost(count)
                }
                IAC -> {
                    out.append('\u00FF')
                    i += 2
                }
                else -> i += 2
            }
        }
        return out.toString()
    }

    private fun raw(command: Int, option: Int) {
        val o = output ?: return
        try {
            o.write(byteArrayOf(IAC.toByte(), command.toByte(), option.toByte()))
            o.flush()
        } catch (_: Throwable) {
        }
    }

    fun close() {
        connected = false
        try {
            socket?.close()
        } catch (_: Throwable) {
        }
        socket = null
        input = null
        output = null
    }
}

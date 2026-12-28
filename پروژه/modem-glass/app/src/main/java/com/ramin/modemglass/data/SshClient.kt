package com.ramin.modemglass.data

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.util.Properties

/**
 * کلاینت SSH با JSch (پیاده‌سازی خالص جاوا از SSH2 — بدون کد بومی، روی اندروید کار می‌کند).
 *
 * این مودم احتمالاً سرور SSH ندارد؛ این کلاینت برای حالتی است که یا فریمور
 * دیگری روی آن باشد، یا از داخل تونل به یک میزبان لینوکسی وصل شوی که خودش به
 * مودم دسترسی دارد. هر فرمان در یک کانال `exec` جدا اجرا می‌شود.
 */
class SshClient(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String
) {

    private var session: Session? = null

    val log = StringBuilder()

    var connected = false
        private set

    fun connect(timeoutMs: Int = 8000): Boolean {
        close()
        val jsch = JSch()
        val s = jsch.getSession(user, host, port)
        s.setPassword(password)
        val cfg = Properties()
        cfg["StrictHostKeyChecking"] = "no"
        cfg["PreferredAuthentications"] = "password,keyboard-interactive,publickey"
        cfg["PubkeyAuthentication"] = "yes"
        s.setConfig(cfg)
        s.serverAliveInterval = 20000
        s.timeout = timeoutMs
        s.connect(timeoutMs)
        session = s
        connected = true
        return true
    }

    fun run(command: String, timeoutMs: Int = 9000, limit: Int = 14000): String {
        val s = session ?: return ""
        val ch = s.openChannel("exec") as ChannelExec
        return try {
            ch.setCommand(command)
            ch.setPty(false)
            val input = ch.inputStream
            ch.connect(timeoutMs)
            val sb = StringBuilder()
            val buf = ByteArray(2048)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (sb.length < limit && System.currentTimeMillis() < deadline) {
                val n = try {
                    input.read(buf)
                } catch (_: Throwable) {
                    break
                }
                if (n <= 0) break
                sb.append(String(buf, 0, n, Charsets.UTF_8))
            }
            ch.disconnect()
            log.append(sb)
            sb.toString()
        } catch (t: Throwable) {
            try {
                ch.disconnect()
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    fun close() {
        connected = false
        try {
            session?.disconnect()
        } catch (_: Throwable) {
        }
        session = null
    }
}

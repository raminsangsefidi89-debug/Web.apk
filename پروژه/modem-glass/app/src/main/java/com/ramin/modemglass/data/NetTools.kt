package com.ramin.modemglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** ابزارهای عیب‌یابی شبکه */
object NetTools {

    data class PingResult(val host: String, val sent: Int, val received: Int, val avgMs: Double, val output: String)

    suspend fun ping(host: String, count: Int = 4): PingResult = withContext(Dispatchers.IO) {
        val target = host.trim().ifEmpty { "192.168.1.1" }
        val sb = StringBuilder()
        try {
            val proc = ProcessBuilder("ping", "-c", "$count", "-W", "2", target)
                .redirectErrorStream(true)
                .start()
            proc.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    sb.append(line).append('\n')
                }
            }
            proc.waitFor()
        } catch (t: Throwable) {
            sb.append("ping is not available: ").append(t.message).append('\n')
            // روش جایگزین: اتصال TCP
            try {
                Socket().use { it.connect(InetSocketAddress(target, 80), 800) }
                sb.append("TCP connection to port 80 succeeded\n")
            } catch (_: Throwable) {
            }
        }
        val out = sb.toString()
        val sent = Regex("(\\d+) packets transmitted").find(out)?.groupValues?.get(1)?.toIntOrNull() ?: count
        val recv = Regex("(\\d+) (?:packets )?received").find(out)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val avg = Regex("rtt [^=]*= ([\\d.]+)/([\\d.]+)/([\\d.]+)").find(out)
            ?.groupValues?.get(2)?.toDoubleOrNull()
            ?: Regex("([\\d.]+)/([\\d.]+)/([\\d.]+) ms").find(out)?.groupValues?.get(2)?.toDoubleOrNull()
            ?: 0.0
        PingResult(target, sent, recv, avg, out)
    }

    suspend fun dnsLookup(host: String): List<String> = withContext(Dispatchers.IO) {
        try {
            InetAddress.getAllByName(host.trim()).mapNotNull { it.hostAddress }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    data class PortResult(val host: String, val open: List<Int>, val tried: Int)

    fun commonPorts(): List<Int> =
        listOf(21, 22, 23, 53, 80, 139, 443, 445, 554, 631, 1900, 3389, 5000, 7547, 8080, 8443, 9100)

    suspend fun portScan(host: String, ports: List<Int> = commonPorts(), timeoutMs: Int = 350): PortResult =
        withContext(Dispatchers.IO) {
            val open = ArrayList<Int>()
            for (p in ports) {
                try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(host, p), timeoutMs)
                        synchronized(open) { open.add(p) }
                    }
                } catch (_: Throwable) {
                }
            }
            PortResult(host, open.sorted(), ports.size)
        }
}

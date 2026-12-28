package com.ramin.modemglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds a human name for a device by trying several sources in order and stopping at
 * the first one that answers. Every stage has a hard time limit, so nothing can block
 * the list: names appear within a second or two instead of minutes.
 *
 * 1. a name the user gave it (stored on the phone)
 * 2. the DHCP client name the modem already knows
 * 3. a name we resolved earlier in this session
 * 4. reverse DNS (PTR), 400 ms
 * 5. NetBIOS node status (UDP 137), 350 ms — Windows PCs answer this
 * 6. Android's own network service lookup through the router's DNS may fail: last try
 *    is the vendor from the MAC prefix, so the row still says something real
 */
object NameResolver {

    private val byIp = ConcurrentHashMap<String, String>()
    private val byMac = ConcurrentHashMap<String, String>()

    fun cached(ip: String, mac: String = ""): String {
        val m = if (mac.isNotEmpty()) byMac[mac.uppercase()] else null
        return m ?: byIp[ip] ?: ""
    }

    fun remember(ip: String, mac: String, name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        byIp[ip] = n
        if (mac.isNotEmpty()) byMac[mac.uppercase()] = n
    }

    /** One device, all fallbacks. Cheap: it returns as soon as a stage answers. */
    suspend fun resolve(ip: String, mac: String = "", dhcp: String = ""): String {
        val custom = Prefs.deviceNames[mac.uppercase()]
        if (!custom.isNullOrBlank()) return custom

        if (dhcp.isNotBlank()) {
            remember(ip, mac, dhcp)
            return dhcp
        }
        val known = cached(ip, mac)
        if (known.isNotBlank()) return known

        reverseDns(ip)?.let { remember(ip, mac, it); return it }
        netbios(ip)?.let { remember(ip, mac, it); return it }

        val vendor = if (mac.isNotEmpty()) Oui.vendorFor(mac) else ""
        val fallback = vendor.ifBlank { "" }
        if (fallback.isNotBlank()) remember(ip, mac, fallback)
        return fallback
    }

    /** 4th stage: PTR lookup with a hard cap. */
    private suspend fun reverseDns(ip: String): String? = try {
        withTimeoutOrNull(400) {
            withContext(Dispatchers.IO) {
                val host = InetAddress.getByName(ip).canonicalHostName
                if (host == null || host == ip) null else host.substringBefore(".").takeUnless { it.isBlank() }
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** 5th stage: NetBIOS node status — what Windows and many NAS boxes answer. */
    private suspend fun netbios(ip: String): String? = try {
        withTimeoutOrNull(350) {
            withContext(Dispatchers.IO) {
                val query = byteArrayOf(
                    0xA2.toByte(), 0x48, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x20,
                    0x43, 0x4B, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                    0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                    0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                    0x41, 0x41, 0x41, 0x00, 0x00, 0x21, 0x00, 0x01
                )
                DatagramSocket().use { sock ->
                    sock.soTimeout = 340
                    sock.send(DatagramPacket(query, query.size, InetAddress.getByName(ip), 137))
                    val buf = ByteArray(1024)
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    parseNetbios(buf, packet.length)
                }
            }
        }
    } catch (_: Throwable) {
        null
    }

    private fun parseNetbios(buf: ByteArray, len: Int): String? {
        if (len < 57) return null
        // header (12) + name count (1); each entry is 18 bytes: 15 name + 1 type/flag
        var off = 56
        if (off >= len) return null
        val count = buf[55].toInt() and 0x0F
        for (i in 0 until count) {
            val start = 56 + i * 18
            if (start + 16 > len) break
            val raw = String(buf, start, 15, Charsets.US_ASCII).trim()
            val type = buf[start + 15].toInt() and 0xFF
            // 0x00 = workstation, 0x20 = file server, 0x03 = messenger
            if (raw.isNotBlank() && (type == 0x00 || type == 0x20)) return raw
        }
        return null
    }

    /**
     * Resolves names for a whole list in parallel (16 at a time) and reports each one as
     * soon as it is known, so the screen fills in without waiting for the slowest device.
     */
    suspend fun enrich(list: List<Device>, onUpdate: (Device) -> Unit) = coroutineScope {
        val gate = Semaphore(16)
        for (d in list) {
            launch(Dispatchers.IO) {
                gate.withPermit {
                    if (d.ip.isBlank()) return@withPermit
                    val name = resolve(d.ip, d.mac, d.name)
                    if (name.isNotBlank() && !name.equals(d.name, true)) {
                        onUpdate(d.copy(name = name, vendor = d.vendor.ifBlank { Oui.vendorFor(d.mac) }))
                    }
                }
            }
        }
    }
}

package com.ramin.modemglass.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

/** Does this value carry real information (so we never show a bare dash)? */
fun String?.isKnown(): Boolean {
    val v = this?.trim() ?: return false
    if (v.isEmpty()) return false
    return when (v.lowercase()) {
        "-", "—", "–", "n/a", "na", "null", "unknown", "?", "0.0.0.0", "00:00:00:00:00:00" -> false
        else -> true
    }
}

/** Identical to isKnown but readable at call sites that want a formatted value. */
fun String?.toRate(): String = if (isKnown()) this!! else ""

/**
 * Everything about the current connection, read from Android itself:
 * Wi-Fi link, VPN tunnel, radio details and the DHCP lease we actually hold.
 */
object NetInfo {

    data class Conn(
        val wifiConnected: Boolean? = null,
        val ssid: String? = null,
        val bssid: String? = null,
        val linkMbps: Int? = null,
        val rssiDbm: Int? = null,
        val signalPercent: Int? = null,
        val frequencyMhz: Int? = null,
        val channel: Int? = null,
        val band: String? = null,
        val widthMhz: Int? = null,
        val standard: String? = null,
        val vpnActive: Boolean = false,
        val vpnInterface: String? = null,
        val ip: String? = null,
        val netmask: String? = null,
        val gateway: String? = null,
        val dns1: String? = null,
        val dns2: String? = null,
        val dhcpServer: String? = null,
        val leaseHours: Int? = null,
        val ipv6: String? = null,
        val publicIp: String? = null,
        val security: String? = null,
        val neighbors: Int? = null,
        val gatewayMac: String? = null,
        val deviceMac: String? = null,
        val hostname: String? = null,
        val mtu: Int? = null,
        val prefix: String? = null,
        val gatewayPingMs: Long? = null,
        val dnsMs: Long? = null
    ) {
        val signalText: String?
            get() = when {
                signalPercent != null && rssiDbm != null -> "$signalPercent% · $rssiDbm dBm"
                rssiDbm != null -> "$rssiDbm dBm"
                signalPercent != null -> "$signalPercent%"
                else -> null
            }

        val linkText: String? get() = linkMbps?.toString()?.plus(" Mbps")
        val frequencyText: String? get() = frequencyMhz?.let { "$it MHz" }
        val channelText: String? get() = channel?.let { "$it" }
        val widthText: String? get() = widthMhz?.let { "$it MHz" }
        val leaseText: String? get() = leaseHours?.let { if (it >= 1) "$it hours" else "$it h" }
        val neighborsText: String? get() = neighbors?.let { if (it <= 1) "1 network in range" else "$it networks in range" }
        val mtuText: String? get() = mtu?.let { "$it bytes" }
        val gatewayPingText: String? get() = gatewayPingMs?.let { "$it ms" }
        val dnsText: String? get() = dnsMs?.let { "$it ms" }
    }

    private var cachedPublicIp: String? = null
    private var cachedPublicAt = 0L

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private fun hasLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun collect(context: Context, withPublicIp: Boolean = true): Conn = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        var wifiConnected: Boolean? = null
        var ssid: String? = null
        var bssid: String? = null
        var linkMbps: Int? = null
        var rssi: Int? = null
        var freq: Int? = null
        var standard: String? = null
        var width: Int? = null
        var ip: String? = null
        var gateway: String? = null
        var netmask: String? = null
        var dns1: String? = null
        var dns2: String? = null
        var dhcpServer: String? = null
        var leaseHours: Int? = null

        try {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ?: false
        } catch (_: Throwable) {
        }

        try {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val info = wm?.connectionInfo
            if (info != null) {
                if (info.networkId != -1 || wifiConnected != true) {
                    @Suppress("DEPRECATION")
                    if (info.networkId != -1) wifiConnected = true
                }
                if (info.linkSpeed > 0) linkMbps = info.linkSpeed
                if (info.rssi in -100..0) rssi = info.rssi
                if (info.frequency in 2400..7200) freq = info.frequency

                // SSID/BSSID need location on Android 8+
                if (hasLocation(app)) {
                    val s = info.ssid?.replace("\"", "")?.trim()
                    if (s != null && !s.contains("unknown", true) && s != "<unknown ssid>") ssid = s
                    val b = info.bssid?.uppercase()
                    if (b != null && b.matches(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}"))) bssid = b
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    standard = when (info.wifiStandard) {
                        android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> legacyStandard(freq)
                        android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "802.11n"
                        android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "802.11ac"
                        android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "802.11ax"
                        android.net.wifi.ScanResult.WIFI_STANDARD_11AD -> "802.11ad"
                        else -> legacyStandard(freq)
                    }
                } else {
                    standard = legacyStandard(freq)
                }

                // exact channel width from a scan entry, when allowed
                if (hasLocation(app) && bssid != null) {
                    try {
                        @Suppress("DEPRECATION")
                        val sr = wm.scanResults.firstOrNull { it.BSSID.equals(bssid, true) }
                        if (sr != null) {
                            width = sr.channelWidth
                            if (freq == null && sr.frequency > 0) freq = sr.frequency
                            if (rssi == null) rssi = sr.level
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                standard = when (sr.wifiStandard) {
                                    android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> legacyStandard(freq)
                                    android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "802.11n"
                                    android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "802.11ac"
                                    android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "802.11ax"
                                    else -> standard
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }

                @Suppress("DEPRECATION")
                val dhcp = wm.dhcpInfo
                if (dhcp != null) {
                    ip = intToIp(dhcp.ipAddress) ?: ip
                    gateway = intToIp(dhcp.gateway)
                    netmask = intToIp(dhcp.netmask)
                    dns1 = intToIp(dhcp.dns1)
                    dns2 = intToIp(dhcp.dns2)
                    dhcpServer = intToIp(dhcp.serverAddress)
                    if (dhcp.leaseDuration > 0) leaseHours = dhcp.leaseDuration / 3600
                }
            }
        } catch (_: Throwable) {
        }

        if (ip == null) {
            try {
                for (nif in NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (addr in nif.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            ip = addr.hostAddress
                            break
                        }
                    }
                    if (ip != null) break
                }
            } catch (_: Throwable) {
            }
        }

        var vpnActive = false
        var vpnIf: String? = null
        try {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        } catch (_: Throwable) {
        }
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                val n = nif.name.lowercase()
                if (n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("wg") ||
                    n.startsWith("tap") || n.contains("ipsec")
                ) {
                    vpnActive = true
                    vpnIf = nif.name
                    break
                }
            }
        } catch (_: Throwable) {
        }

        var ipv6: String? = null
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                val local = nif.inetAddresses.toList().any {
                    it is Inet4Address && it.isSiteLocalAddress
                }
                if (!local && ipv6 != null) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet6Address && !addr.isLoopbackAddress && !addr.isMulticastAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("fe80") || host.contains('.') || host.length < 8) continue
                        if (ipv6 == null || host.length < ipv6.length) ipv6 = host.substringBefore('%')
                    }
                }
            }
        } catch (_: Throwable) {
        }
        if (ipv6 == null) {
            try {
                // link-local fallback is still real information
                for (nif in NetworkInterface.getNetworkInterfaces()) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (addr in nif.inetAddresses) {
                        if (addr is Inet6Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress ?: continue
                            if (host.startsWith("fe80")) {
                                ipv6 = host.substringBefore('%')
                                break
                            }
                        }
                    }
                    if (ipv6 != null) break
                }
            } catch (_: Throwable) {
            }
        }

        var publicIp: String? = null
        if (withPublicIp) publicIp = publicIp()

        // ── signal quality, security, neighbours
        var security: String? = null
        var neighbors: Int? = null
        try {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val results = wm?.scanResults.orEmpty()
            neighbors = results.size.takeIf { it > 0 }
            if (bssid != null) {
                val mine = results.firstOrNull { it.BSSID.equals(bssid, true) }
                val caps = mine?.capabilities ?: ""
                security = when {
                    caps.contains("WPA3") && caps.contains("SAE") -> "WPA3-SAE"
                    caps.contains("WPA2") && caps.contains("WPA") -> "WPA/WPA2-PSK"
                    caps.contains("WPA2") -> "WPA2-PSK"
                    caps.contains("WPA") -> "WPA-PSK"
                    caps.contains("WEP") -> "WEP"
                    caps.contains("ESS") -> "Open"
                    else -> null
                }
            }
        } catch (_: Throwable) {
        }

        val arpNow = NetScan.arpTable()
        val gatewayIp = gateway
        val gatewayMac: String? = if (gatewayIp == null) null else arpNow[gatewayIp]
        val deviceMac = NetScan.selfMac().takeIf { it.isKnown() }
        val hostname = try {
            InetAddress.getLocalHost().canonicalHostName.takeIf { it.isNotBlank() && it != "localhost" }
        } catch (_: Throwable) {
            null
        }
        var mtu: Int? = null
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                val hasV4 = nif.inetAddresses.toList().any { it is Inet4Address && !it.isLoopbackAddress }
                if (hasV4) {
                    mtu = nif.mtu
                    break
                }
            }
        } catch (_: Throwable) {
        }
        val prefix = ip?.let { ipAddr ->
            val parts = ipAddr.split(".")
            if (parts.size == 4) parts[0] + "." + parts[1] + "." + parts[2] + ".0/24" else null
        }

        // ── latency to the gateway and to DNS
        var gatewayPing: Long? = null
        if (gateway != null) {
            gatewayPing = try {
                val start = System.nanoTime()
                val socket = java.net.Socket()
                socket.connect(java.net.InetSocketAddress(gateway, 80), 500)
                socket.close()
                (System.nanoTime() - start) / 1_000_000
            } catch (_: Throwable) {
                null
            }
        }
        var dnsLatency: Long? = null
        try {
            val start = System.nanoTime()
            InetAddress.getByName("one.one.one.one")
            dnsLatency = (System.nanoTime() - start) / 1_000_000
        } catch (_: Throwable) {
            dnsLatency = null
        }

        val freqNow = freq
        val percent = rssi?.let { ((it + 100) * 2).coerceIn(0, 100) }

        Conn(
            wifiConnected = wifiConnected,
            ssid = ssid,
            bssid = bssid,
            linkMbps = linkMbps,
            rssiDbm = rssi,
            signalPercent = percent,
            frequencyMhz = freqNow,
            channel = freqNow?.let { channelOf(it) },
            band = freqNow?.let { bandOf(it) },
            widthMhz = width,
            standard = standard,
            vpnActive = vpnActive,
            vpnInterface = vpnIf,
            ip = ip?.takeIf { it.isKnown() && it != "0.0.0.0" },
            netmask = netmask?.takeIf { it.isKnown() && it != "0.0.0.0" },
            gateway = gateway?.takeIf { it.isKnown() && it != "0.0.0.0" },
            dns1 = dns1?.takeIf { it.isKnown() && it != "0.0.0.0" },
            dns2 = dns2?.takeIf { it.isKnown() && it != "0.0.0.0" },
            dhcpServer = dhcpServer?.takeIf { it.isKnown() && it != "0.0.0.0" },
            leaseHours = leaseHours,
            ipv6 = ipv6,
            publicIp = publicIp,
            security = security,
            neighbors = neighbors,
            gatewayMac = gatewayMac,
            deviceMac = deviceMac,
            hostname = hostname,
            mtu = mtu,
            prefix = prefix,
            gatewayPingMs = gatewayPing,
            dnsMs = dnsLatency
        )
    }

    suspend fun publicIp(): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cachedPublicIp?.let { if (now - cachedPublicAt < 5 * 60_000) return@withContext it }
        val endpoints = listOf("https://api.ipify.org", "https://ifconfig.me/ip", "https://icanhazip.com")
        for (url in endpoints) {
            try {
                val req = Request.Builder().url(url).header("User-Agent", "curl/8").get().build()
                http.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val body = res.body?.string()?.trim()
                        if (body != null && body.matches(Regex("[0-9a-fA-F:.]{7,45}"))) {
                            cachedPublicIp = body
                            cachedPublicAt = now
                            return@withContext body
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        null
    }

    fun channelOf(freqMhz: Int): Int? = when {
        freqMhz == 2484 -> 14
        freqMhz in 2400..2500 -> (freqMhz - 2407) / 5
        freqMhz in 4900..5900 -> (freqMhz - 5000) / 5
        freqMhz in 5925..7125 -> (freqMhz - 5950) / 5
        else -> null
    }

    fun bandOf(freqMhz: Int): String? = when {
        freqMhz in 2400..2500 -> "2.4 GHz"
        freqMhz in 4900..5900 -> "5 GHz"
        freqMhz in 5925..7125 -> "6 GHz"
        else -> null
    }

    private fun legacyStandard(freqMhz: Int?): String? = when {
        freqMhz == null -> null
        freqMhz < 2500 -> "802.11b/g/n"
        else -> "802.11a/n/ac"
    }

    private fun intToIp(value: Int): String? {
        if (value == 0) return null
        return try {
            val bytes = byteArrayOf(
                (value and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 24) and 0xFF).toByte()
            )
            val addr = Inet4Address.getByAddress(bytes)
            addr.hostAddress
        } catch (_: Throwable) {
            @Suppress("DEPRECATION")
            try {
                Formatter.formatIpAddress(value)
            } catch (_: Throwable) {
                null
            }
        }
    }
}

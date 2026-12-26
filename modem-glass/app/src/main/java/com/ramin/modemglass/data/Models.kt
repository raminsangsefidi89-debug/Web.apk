package com.ramin.modemglass.data

enum class DeviceKind { ROUTER, PHONE, LAPTOP, TV, IOT, PRINTER, CONSOLE, UNKNOWN }

data class Device(
    val ip: String,
    val mac: String,
    val name: String,
    val vendor: String = "",
    val online: Boolean = true,
    val source: String = "router"
) {
    val kind: DeviceKind
        get() {
            val n = (name + " " + vendor).lowercase()
            return when {
                mac.equals(RouterApi.routerMac, true) -> DeviceKind.ROUTER
                ip.endsWith(".1") && (n.contains("d-link") || n.contains("dlink") || n.contains("router")) -> DeviceKind.ROUTER
                n.contains("iphone") || n.contains("samsung") || n.contains("xiaomi") || n.contains("redmi") ||
                    n.contains("oppo") || n.contains("vivo") || n.contains("pixel") || n.contains("galaxy") ||
                    n.contains("honor") || n.contains("huawei") || n.contains("oneplus") || n.contains("nokia") -> DeviceKind.PHONE
                n.contains("macbook") || n.contains("laptop") || n.contains("notebook") || n.contains("lenovo") ||
                    n.contains("dell") || n.contains("hp ") || n.contains("asus") || n.contains("acer") ||
                    n.contains("thinkpad") || n.contains("surface") -> DeviceKind.LAPTOP
                n.contains("tv") || n.contains("bravia") || n.contains("samsung tv") || n.contains("lg webos") ||
                    n.contains("apple tv") || n.contains("chromecast") -> DeviceKind.TV
                n.contains("printer") || n.contains("hp laser") || n.contains("canon") || n.contains("epson") -> DeviceKind.PRINTER
                n.contains("playstation") || n.contains("xbox") || n.contains("nintendo") -> DeviceKind.CONSOLE
                n.contains("esp") || n.contains("sonoff") || n.contains("tuya") || n.contains("nest") ||
                    n.contains("camera") || n.contains("plug") || n.contains("bulb") || n.contains("alexa") -> DeviceKind.IOT
                else -> DeviceKind.UNKNOWN
            }
        }
}

/** وضعیت کلی مودم که از پنل وب خوانده می‌شود */
data class RouterStatus(
    val reachable: Boolean = false,
    val loggedIn: Boolean = false,
    val message: String = "",
    val model: String = "",
    val firmware: String = "",
    val wanIp: String = "",
    val lanIp: String = "",
    val uptime: String = "",
    val downRate: String = "",
    val upRate: String = "",
    val snr: String = "",
    val attenuation: String = "",
    val ssid: String = "",
    val connection: String = "",
    val lanClients: String = ""
) {
    val online: Boolean get() = reachable && loggedIn
}

/** نتیجه تلاش برای قطع/بلاک کردن دستگاه */
enum class BlockResult { SUCCESS, NEEDS_WEB_UI, FAILED }

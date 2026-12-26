package com.ramin.modemglass.data

/** نگاشت کوچک OUI برای تشخیص سازنده از روی MAC (بدون نیاز به اینترنت) */
object Oui {
    private val map: Map<String, String> = mapOf(
        "00095B" to "Netgear", "0018E7" to "Cameo/TP-Link", "001CDF" to "Belkin",
        "0024B2" to "Netgear", "0026F2" to "Netgear", "0050F2" to "Microsoft",
        "0090A9" to "Western Digital", "00A0C9" to "Intel", "00E04C" to "Realtek",
        "00EEBD" to "HTC", "0418D6" to "Ubiquiti", "04A151" to "Samsung",
        "04E676" to "AMPAK", "083E5D" to "Samsung", "0C1DAF" to "Xiaomi",
        "0C715D" to "Samsung", "10D561" to "Tuya", "14E9B2" to "Fiberhome",
        "1831BF" to "ASUSTek", "18FE34" to "Espressif (ESP)", "1C5A3E" to "Samsung",
        "1C77F6" to "Guangdong Oppo", "20DFB9" to "Google", "24DA9B" to "Motorola",
        "28C68E" to "Netgear", "2C3033" to "Netgear", "2CF432" to "Espressif (ESP)",
        "34CDB0" to "Espressif (ESP)", "3C5282" to "Huawei", "3C5A37" to "Samsung",
        "3C9C0F" to "Intel", "40B4CD" to "Amazon", "44D9E7" to "Ubiquiti",
        "48A472" to "Intel", "4C1744" to "Amazon", "4CE173" to "Huawei",
        "50F520" to "Samsung", "54A050" to "ASUSTek", "5C3A3D" to "Samsung",
        "5CA6E6" to "TP-Link", "60A4D0" to "Samsung", "641666" to "Nest Labs",
        "68C63A" to "Espressif (ESP)", "6C5AB0" to "TCL", "70F11C" to "Shenzhen",
        "74DADA" to "D-Link", "78E103" to "Amazon", "7CD95C" to "Google",
        "802AA8" to "Ubiquiti", "84C9B2" to "D-Link", "8C8EF2" to "Apple",
        "9009DF" to "Intel", "90848B" to "Huawei", "94E8C5" to "Cisco",
        "98DED0" to "TP-Link", "A020A6" to "Espressif (ESP)", "A4C138" to "TP-Link",
        "A4DA22" to "Espressif (ESP)", "A85B78" to "Shenzhen", "A8BB50" to "Xiaomi",
        "A8E77D" to "Samsung", "AC84C6" to "TP-Link", "B04E26" to "TP-Link",
        "B0BE76" to "TP-Link", "B4B676" to "Intel", "B8AEED" to "Elitegroup",
        "BC0F64" to "Intel", "C025E9" to "TP-Link", "C46E1F" to "TP-Link",
        "C8D719" to "Samsung", "D0176A" to "Samsung", "D46E5D" to "Samsung",
        "D8D43C" to "Shenzhen", "DC0EA1" to "Espressif (ESP)", "DC4A3E" to "Samsung",
        "E0B9BA" to "Apple", "E4F3E3" to "Samsung", "E894F6" to "Samsung",
        "EC2280" to "D-Link", "ECFA5C" to "Espressif (ESP)", "F0B4D2" to "D-Link",
        "F48E38" to "D-Link", "F4F5D8" to "Google", "F8D0AC" to "Sony",
        "FCA47A" to "Xiaomi", "FCFBFB" to "Cisco"
    )

    private val apple: Set<String> = setOf(
        "000A27", "0017F2", "0025BC", "0026B0", "0452F3", "3C0754", "5C9598",
        "64B9E8", "70DEE2", "8C8590", "9C04EB", "A4C361", "AC293A", "B8E856",
        "D89E3F", "F0DBF8", "F8FFC2"
    )

    fun vendorFor(mac: String): String {
        val clean = mac.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        if (clean.length < 6) return ""
        val p = clean.substring(0, 6)
        map[p]?.let { return it }
        if (apple.contains(p)) return "Apple"
        return ""
    }
}

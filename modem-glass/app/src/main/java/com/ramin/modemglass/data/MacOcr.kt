package com.ramin.modemglass.data

/**
 * خواندن MAC از متن تشخیص‌داده‌شده توسط دوربین.
 *
 * OCR اغلب ۰ را O و ۱ را l/I و ۵ را S می‌خوانَد؛ این کلاس این خطاهای رایج را
 * درون رشته‌های شبه-MAC اصلاح می‌کند و فقط MACهای معتبر را برمی‌گرداند.
 */
object MacOcr {

    data class Hit(val mac: String, val vendor: String, val confident: Boolean)

    private val labelled = Regex(
        "(?i)(mac\\s*(address|addr|:)?\\s*[:=\\-]?\\s*)((?:[0-9a-z]{2}[\\s:\\-.]){5,11}[0-9a-z]{2})"
    )
    private val loose = Regex("(?i)\\b((?:[0-9a-z]{2}[\\s:\\-]){5}[0-9a-z]{2})\\b")
    private val plain = Regex("(?i)\\b([0-9a-z]{12})\\b")
    private val dotted = Regex("(?i)\\b([0-9a-z]{4}\\.[0-9a-z]{4}\\.[0-9a-z]{4})\\b")

    private const val HEXISH = "0123456789ABCDEF"

    fun scan(text: String): List<Hit> {
        val out = LinkedHashMap<String, Hit>()
        val normalizedText = text.replace('\u00A0', ' ')

        for (m in labelled.findAll(normalizedText)) {
            add(out, m.groupValues[3], true)
        }
        for (m in loose.findAll(normalizedText)) {
            add(out, m.groupValues[1], true)
        }
        for (m in dotted.findAll(normalizedText)) {
            add(out, m.groupValues[1].replace(".", ""), true)
        }
        for (m in plain.findAll(normalizedText)) {
            add(out, m.groupValues[1], false)
        }
        return out.values.toList()
    }

    private fun add(out: MutableMap<String, Hit>, raw: String, confident: Boolean) {
        val mac = normalize(raw) ?: return
        if (!isUsable(mac)) return
        val prev = out[mac]
        if (prev == null || (!prev.confident && confident)) {
            out[mac] = Hit(mac, Oui.vendorFor(mac), confident)
        }
    }

    /** اصلاح خطاهای OCR و تبدیل به XX:XX:XX:XX:XX:XX */
    fun normalize(raw: String): String? {
        val kept = StringBuilder()
        for (ch in raw.uppercase()) {
            when {
                ch in HEXISH -> kept.append(ch)
                ch == 'O' || ch == 'Q' || ch == 'D' -> kept.append('0')
                ch == 'I' || ch == 'L' || ch == 'T' || ch == '|' || ch == '!' || ch == 'J' -> kept.append('1')
                ch == 'S' -> kept.append('5')
                ch == 'B' -> kept.append('8')
                ch == 'G' -> kept.append('6')
                ch == 'Z' -> kept.append('2')
                ch == 'A' -> kept.append('A')
                else -> Unit
            }
        }
        val hex = kept.toString()
        if (hex.length != 12) return null
        val sb = StringBuilder()
        for (i in 0 until 12) {
            if (i > 0 && i % 2 == 0) sb.append(':')
            sb.append(hex[i])
        }
        return sb.toString()
    }

    private fun isUsable(mac: String): Boolean {
        val parts = mac.split(':')
        if (parts.size != 6) return false
        if (parts.all { it == "00" } || parts.all { it == "FF" }) return false
        val first = parts[0].toIntOrNull(16) ?: return false
        if (first and 0x01 != 0) return false // multicast/broadcast
        return true
    }

    /** آیا این رشته در متن، شبیه یک MAC کامل است؟ (برای تصمیم کپی خودکار) */
    fun looksLikeMac(text: String): Boolean = scan(text).any { it.confident }
}

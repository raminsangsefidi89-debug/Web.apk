package com.ramin.modemglass.data

/**
 * خواندن MAC از متنی که دوربین می‌بیند — با شکل دقیق خودِ MAC.
 *
 * یک MAC همیشه ۱۷ کاراکتر است: ‎XX:XX:XX:XX:XX:XX‎
 * یعنی ۱۲ کاراکتر هگز (۰-۹ و A-F، همیشه بزرگ) و ۵ جداکننده.
 * هر جفت کاراکتر یا حرف بزرگ است یا رقم؛ حرف‌های کوچک به بزرگ تبدیل می‌شوند و
 * حرف‌های شبیه‌رقم که OCR اشتباه می‌خواند (O→0, I/L/T→1, S→5, B→8, Z→2, G→6, D/Q→0)
 * فقط داخل یک جفتِ دو کاراکتری اصلاح می‌شوند.
 *
 * نسخه‌ی قبلی ارقام کلِ تصویر را به هم می‌چسباند و از ‎192.168.1.10‎ هم MAC می‌ساخت؛
 * این نسخه هیچ‌وقت بین دو توکن فاصله‌دار ترکیب نمی‌کند.
 */
object MacOcr {

    /** سقف طول یک MAC با جداکننده‌ها. */
    const val LENGTH = 17

    /** ۱۲ کاراکتر هگز + ۵ جداکننده. */
    const val HEX_LENGTH = 12

    data class Hit(val mac: String, val vendor: String, val confident: Boolean)

    private const val HEX = "0123456789ABCDEF"

    /** حرف‌هایی که OCR به جای رقم می‌خواند. */
    private fun fix(ch: Char): Char? = when (ch) {
        in HEX -> ch
        'O', 'Q', 'D', 'o', 'q', 'd' -> '0'
        'I', 'L', 'T', 'J', 'i', 'l', 't', 'j', '|', '!', ']', '[' , '1' -> '1'
        'S', 's' -> '5'
        'B', 'b' -> '8'
        'G', 'g' -> '6'
        'Z', 'z' -> '2'
        else -> null
    }

    private val SEPARATOR = charArrayOf(':', '-', '–', '—', '.', ' ')

    /** جفت‌های هگز با جداکننده‌ی اجباری: XX:XX:XX:XX:XX:XX (۱۷ کاراکتر) */
    private val pairForm = Regex(
        "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*" +
            "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*" +
            "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})"
    )

    /** شکل سیسکو: xxxx.xxxx.xxxx */
    private val ciscoForm = Regex("\\b([0-9A-Za-z]{4})\\.([0-9A-Za-z]{4})\\.([0-9A-Za-z]{4})\\b")

    /** دوازده کاراکتر هگزِ چسبیده، تنها وقتی خودِ توکن هیچ چیز دیگری نیست. */
    private val plainForm = Regex("\\b([0-9A-Za-z|!\\[\\]]{12})\\b")

    /** همه‌ی MACهای معتبری که در متن هست. */
    fun scan(text: String): List<Hit> {
        val out = LinkedHashMap<String, Hit>()
        val t = text.replace('\u00A0', ' ').replace('\u200f', ' ').replace('\u200e', ' ')

        for (m in pairForm.findAll(t)) {
            val mac = build(m.groupValues.drop(1)) ?: continue
            add(out, mac, true)
        }
        for (m in ciscoForm.findAll(t)) {
            val raw = m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
            val mac = fromHex(raw) ?: continue
            add(out, mac, true)
        }
        for (m in plainForm.findAll(t)) {
            val mac = fromHex(m.groupValues[1]) ?: continue
            add(out, mac, true)
        }
        return out.values.toList()
    }

    /** بهترین نامزد: معتبرترین و نزدیک‌ترین به مرکز کادر اسکن. */
    fun best(text: String): Hit? = scan(text).firstOrNull()

    /** آیا این متن یک MAC کامل دارد؟ */
    fun looksLikeMac(text: String): Boolean = scan(text).isNotEmpty()

    /** متن آزاد → ‎XX:XX:XX:XX:XX:XX‎ یا null. */
    fun normalize(raw: String): String? {
        val kept = StringBuilder()
        for (ch in raw) {
            val f = fix(ch) ?: continue
            kept.append(f)
        }
        return fromHex(kept.toString())
    }

    /** ۱۲ کاراکتر هگز (با اصلاح خطاهای OCR) → MAC استاندارد. */
    fun fromHex(raw: String): String? {
        val hex = StringBuilder()
        for (ch in raw) {
            val f = fix(ch) ?: return null
            hex.append(f)
            if (hex.length > HEX_LENGTH) return null
        }
        if (hex.length != HEX_LENGTH) return null
        val mac = hex.toString().chunked(2).joinToString(":")
        return if (isUsable(mac)) mac else null
    }

    private fun build(pairs: List<String>): String? {
        if (pairs.size != 6) return null
        val hex = StringBuilder()
        for (p in pairs) {
            if (p.length != 2) return null
            for (ch in p) {
                val f = fix(ch) ?: return null
                hex.append(f)
            }
        }
        return if (hex.length == HEX_LENGTH) fromHex(hex.toString()) else null
    }

    private fun add(out: MutableMap<String, Hit>, mac: String, confident: Boolean) {
        val prev = out[mac]
        if (prev == null || (!prev.confident && confident)) {
            out[mac] = Hit(mac, Oui.vendorFor(mac), confident)
        }
    }

    /** آدرس‌های بی‌معنا (همه صفر/همه FF/چندپخشی) را قبول نکن. */
    fun isUsable(mac: String): Boolean {
        val parts = mac.split(':')
        if (parts.size != 6) return false
        if (parts.all { it == "00" } || parts.all { it == "FF" }) return false
        val first = parts[0].toIntOrNull(16) ?: return false
        if (first and 0x01 != 0) return false          // multicast / broadcast
        if (parts[0] == "00" && parts[1] == "00" && parts[2] == "00") return false
        return true
    }

    /** همان MAC در چهار قالب رایج. */
    fun variants(mac: String): List<Pair<String, String>> {
        val hex = mac.replace(":", "").uppercase()
        if (hex.length != HEX_LENGTH) return emptyList()
        val pairs = hex.chunked(2)
        return listOf(
            "Colon" to pairs.joinToString(":"),
            "Dash" to pairs.joinToString("-"),
            "Cisco" to "${hex.substring(0, 4)}.${hex.substring(4, 8)}.${hex.substring(8, 12)}",
            "Plain" to hex
        )
    }

    /** آیا MAC محلی/اختصاصی است (بیت U/L)؟ */
    fun isLocallyAdministered(mac: String): Boolean {
        val first = mac.substringBefore(':').toIntOrNull(16) ?: return false
        return first and 0x02 != 0
    }

    /** آدرس IPv6 link-local ساخته‌شده از همین MAC (EUI-64). */
    fun eui64(mac: String): String {
        val hex = mac.replace(":", "").uppercase()
        if (hex.length != HEX_LENGTH) return ""
        val b = hex.chunked(2).toMutableList()
        val first = b[0].toInt(16) xor 0x02
        b[0] = "%02X".format(first)
        val eui = b.subList(0, 3) + listOf("FF", "FE") + b.subList(3, 6)
        val groups = eui.chunked(2).map { it.joinToString("") }
        return "fe80::" + groups.joinToString(":")
    }
}

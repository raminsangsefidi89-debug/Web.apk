package com.ramin.modemglass.data

object MacOcr {

    const val LENGTH = 17

    const val HEX_LENGTH = 12

    data class Hit(val mac: String, val vendor: String, val confident: Boolean)

    private const val HEX = "0123456789ABCDEF"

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

    private val pairForm = Regex(
        "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*" +
            "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*" +
            "([0-9A-Za-z|!\\[\\]]{2})\\s*[:\\-–—.]\\s*([0-9A-Za-z|!\\[\\]]{2})"
    )

    private val ciscoForm = Regex("\\b([0-9A-Za-z]{4})\\.([0-9A-Za-z]{4})\\.([0-9A-Za-z]{4})\\b")

    private val plainForm = Regex("\\b([0-9A-Za-z|!\\[\\]]{12})\\b")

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

    fun best(text: String): Hit? = scan(text).firstOrNull()

    fun looksLikeMac(text: String): Boolean = scan(text).isNotEmpty()

    fun normalize(raw: String): String? {
        val kept = StringBuilder()
        for (ch in raw) {
            val f = fix(ch) ?: continue
            kept.append(f)
        }
        return fromHex(kept.toString())
    }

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

    fun isUsable(mac: String): Boolean {
        val parts = mac.split(':')
        if (parts.size != 6) return false
        if (parts.all { it == "00" } || parts.all { it == "FF" }) return false
        val first = parts[0].toIntOrNull(16) ?: return false
        if (first and 0x01 != 0) return false          // multicast / broadcast
        if (parts[0] == "00" && parts[1] == "00" && parts[2] == "00") return false
        return true
    }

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

    fun isLocallyAdministered(mac: String): Boolean {
        val first = mac.substringBefore(':').toIntOrNull(16) ?: return false
        return first and 0x02 != 0
    }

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

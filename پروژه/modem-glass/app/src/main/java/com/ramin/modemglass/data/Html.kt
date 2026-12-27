package com.ramin.modemglass.data

/** ابزارهای سبک برای خواندن HTML پنل مودم‌های قدیمی (بدون کتابخانه اضافه) */
object Html {

    enum class FieldKind { TEXT, PASSWORD, HIDDEN, CHECKBOX, RADIO, SUBMIT, OTHER }

    data class Field(val name: String, val value: String, val kind: FieldKind)

    data class Form(
        val action: String,
        val method: String,
        val fields: List<Field>
    )

    private val TAG = Regex("<[^>]+>")
    private val WS = Regex("\\s+")

    fun toText(html: String): String {
        var s = html
        s = s.replace(Regex("(?is)<script.*?</script>"), " ")
        s = s.replace(Regex("(?is)<style.*?</style>"), " ")
        s = s.replace(Regex("(?i)</t[dh]>"), "\t")
        s = s.replace(Regex("(?i)</tr>"), "\n")
        s = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
        s = s.replace(TAG, " ")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"")
        s = s.replace(Regex("[ \\t]{2,}"), " ")
        return s
    }

    fun attr(tag: String, name: String): String {
        val m = Regex("(?i)" + Regex.escape(name) + "\\s*=\\s*\"([^\"]*)\"").find(tag)
            ?: Regex("(?i)" + Regex.escape(name) + "\\s*=\\s*'([^']*)'").find(tag)
            ?: Regex("(?i)" + Regex.escape(name) + "\\s*=\\s*([^\\s>]+)").find(tag)
        return m?.groupValues?.get(1)?.trim() ?: ""
    }

    fun findFrameSrcs(html: String): List<String> {
        val out = ArrayList<String>()
        Regex("(?i)<frame[^>]*>").findAll(html).forEach { m ->
            val src = attr(m.value, "src")
            if (src.isNotEmpty()) out.add(src)
        }
        Regex("(?i)<iframe[^>]*>").findAll(html).forEach { m ->
            val src = attr(m.value, "src")
            if (src.isNotEmpty() && !src.startsWith("http")) out.add(src)
        }
        return out
    }

    fun findForm(html: String, preferNames: List<String> = emptyList()): Form? {
        val forms = Regex("(?is)<form([^>]*)>(.*?)</form>").findAll(html).map { m ->
            val tag = "<form" + m.groupValues[1] + ">"
            val inner = m.groupValues[2]
            val action = attr(tag, "action")
            val method = attr(tag, "method").ifEmpty { "post" }
            val fields = ArrayList<Field>()
            Regex("(?is)<input([^>]*)>").findAll(inner).forEach { im ->
                val it2 = "<input" + im.groupValues[1] + ">"
                val name = attr(it2, "name")
                if (name.isEmpty()) return@forEach
                val value = attr(it2, "value")
                val type = attr(it2, "type").lowercase()
                val kind = when (type) {
                    "password" -> FieldKind.PASSWORD
                    "hidden" -> FieldKind.HIDDEN
                    "checkbox" -> FieldKind.CHECKBOX
                    "radio" -> FieldKind.RADIO
                    "submit", "button", "image", "reset" -> FieldKind.SUBMIT
                    "", "text", "email", "tel", "number" -> FieldKind.TEXT
                    else -> FieldKind.OTHER
                }
                fields.add(Field(name, value, kind))
            }
            Regex("(?is)<select([^>]*)>").findAll(inner).forEach { sm ->
                val name = attr("<select" + sm.groupValues[1] + ">", "name")
                if (name.isNotEmpty()) fields.add(Field(name, "", FieldKind.OTHER))
            }
            Form(action, method, fields)
        }.toList()

        if (forms.isEmpty()) return null
        if (preferNames.isEmpty()) {
            return forms.firstOrNull { f -> f.fields.any { it.kind == FieldKind.PASSWORD } } ?: forms.first()
        }
        for (f in forms) {
            for (p in preferNames) {
                if (f.fields.any { it.name.lowercase().contains(p) }) return f
            }
        }
        return forms.firstOrNull { f -> f.fields.any { it.kind == FieldKind.PASSWORD } } ?: forms.first()
    }

    private val IP_RE = Regex("\\b(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})\\b")
    private val MAC_RE = Regex("\\b([0-9A-Fa-f]{2}[:-][0-9A-Fa-f]{2}[:-][0-9A-Fa-f]{2}[:-][0-9A-Fa-f]{2}[:-][0-9A-Fa-f]{2}[:-][0-9A-Fa-f]{2})\\b")

    private fun validIp(ip: String): Boolean {
        val p = ip.split(".")
        if (p.size != 4) return false
        for (x in p) {
            val v = x.toIntOrNull() ?: return false
            if (v < 0 || v > 255) return false
        }
        if (ip == "0.0.0.0" || ip == "255.255.255.255") return false
        if (ip.startsWith("255.")) return false
        return true
    }

    /** استخراج دستگاه‌ها از جدول‌های DHCP / Wireless Client */
    fun parseDevices(html: String): List<Device> {
        val out = ArrayList<Device>()
        val seen = HashSet<String>()
        val rows = Regex("(?is)<tr[^>]*>(.*?)</tr>").findAll(html)
        for (row in rows) {
            val cells = Regex("(?is)<t[dh][^>]*>(.*?)</t[dh]>").findAll(row.groupValues[1])
                .map { it.groupValues[1].replace(TAG, " ").replace("&nbsp;", " ").trim() }
                .toList()
            if (cells.isEmpty()) continue
            val rowText = cells.joinToString(" | ")
            val macMatch = MAC_RE.find(rowText) ?: continue
            val mac = macMatch.value.uppercase().replace("-", ":")
            val ip = cells.mapNotNull { c -> IP_RE.find(c)?.value }.firstOrNull { validIp(it) } ?: continue
            if (seen.contains(mac)) continue
            seen.add(mac)
            var name = ""
            for (c in cells) {
                if (c.isEmpty()) continue
                if (IP_RE.containsMatchIn(c) && IP_RE.find(c)?.value == c) continue
                if (MAC_RE.containsMatchIn(c)) continue
                if (c.matches(Regex("[0-9:,\\- ]+"))) continue
                name = c.take(40)
                break
            }
            out.add(
                Device(
                    ip = ip,
                    mac = mac,
                    name = name,
                    vendor = Oui.vendorFor(mac),
                    online = true,
                    source = "router"
                )
            )
        }
        return out
    }

    /** گرفتن مقدار یک برچسب از متن صفحه */
    fun grab(text: String, vararg labels: String): String {
        for (label in labels) {
            val idx = text.indexOf(label, ignoreCase = true)
            if (idx < 0) continue
            var rest = text.substring(idx + label.length)
            rest = rest.trimStart(':', ' ', '\t', '\n', '|', '-', '=')
            val m = Regex("^[^\\t\\n|]{1,48}").find(rest)
            val value = m?.value?.trim()?.trim(':', '|', ' ', '\t')
            if (value.isNullOrEmpty()) continue
            if (value.equals(label, ignoreCase = true)) continue
            val cleaned = value.replace(WS, " ").trim()
            if (cleaned.length in 1..48) return cleaned
        }
        return ""
    }
}

package com.ramin.modemglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URLDecoder

/** یک فیلد واقعی از فرم‌های پنل مودم */
data class PanelField(
    val name: String,
    val type: String,
    val value: String,
    val options: List<String> = emptyList()
) {
    val editable: Boolean
        get() = type == "text" || type == "password" || type == "number" ||
            type == "tel" || type == "select" || type == "textarea"

    val isCheckbox: Boolean get() = type == "checkbox" || type == "radio"
}

/** یک دکمه‌ی آماده که مستقیماً همان فرم واقعی پنل را ارسال می‌کند */
data class PanelAction(
    val id: String,
    val label: String,
    val group: String,
    val page: String,
    val action: String,
    val method: String,
    val fields: List<PanelField>
) {
    val summary: String
        get() {
            val names = fields.filter { it.editable }.map { it.name }
            return if (names.isEmpty()) "direct request" else names.joinToString(", ")
        }
}

data class RunResult(val ok: Boolean, val message: String)

/**
 * موتور اجرای خودکار پنل مودم.
 *
 * هیچ آدرسی از پیش حدس زده نمی‌شود: برنامه پس از ورود، صفحه‌های پنل را می‌خوانَد،
 * همه‌ی فرم‌های واقعی (اکشن + فیلدها) را ایندکس می‌کند و بعد همان فرم‌ها را
 * بدون باز کردن مرورگر و بدون دخالت دستی برای کاربر ارسال می‌کند.
 * نتیجه: reboot، تغییر SSID/پسورد وای‌فای، WPS، DHCP، DNS، فایروال و … از داخل خودِ اپ.
 */
object PanelActions {

    private val lock = Mutex()

    var actions: List<PanelAction> = emptyList()
        private set

    var lastDiscoverAt: Long = 0L
        private set

    var lastError: String? = null
        private set

    var scannedPages: Int = 0
        private set

    /** صفحه‌های استاندارد فریم‌ور D-Link DSL-2640U و خانواده‌ی webproc */
    private val candidates = listOf(
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=status&var:page=devstatus",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=status&var:page=status",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=status&var:page=adslstatus",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=status&var:page=wlanstatus",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=setup&var:page=wan",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=setup&var:page=lan",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=setup&var:page=dhcp",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=setup&var:page=wizard",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=wireless&var:page=wlan_basic",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=wireless&var:page=wlan_security",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=wireless&var:page=wlan_macfilter",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=wireless&var:page=wps",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=advanced&var:page=adv_dhcpd",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=advanced&var:page=adv_dns",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=advanced&var:page=adv_portforward",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=advanced&var:page=fwmacfilter",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=advanced&var:page=adv_qos",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=firewall&var:page=fwmacfilter",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=tools&var:page=reboot",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=tools&var:page=admin",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=tools&var:page=syslog",
        "/cgi-bin/webproc?getpage=html/index.html&var:menu=system&var:page=reboot",
        "/", "/index.html", "/html/index.html", "/login.html", "/html/login.html"
    )

    private val loginHints = Regex("(?i)(login|auth|signin|password)")

    suspend fun discover(deep: Boolean = true): List<PanelAction> = lock.withLock {
        withContext(Dispatchers.IO) {
            lastError = null
            val found = LinkedHashMap<String, PanelAction>()
            val seenPages = HashSet<String>()
            val queue = ArrayDeque<String>()
            candidates.forEach { queue.add(it) }
            var pages = 0

            while (queue.isNotEmpty() && pages < 46) {
                val path = queue.removeFirst()
                if (!seenPages.add(path)) continue
                val res = RouterApi.get(path, referer = true) ?: continue
                if (res.first !in 200..399) continue
                val html = res.second
                if (html.isBlank()) continue
                pages++

                if (looksLoggedOut(html)) continue

                for (f in parseForms(html, path)) {
                    if (f.fields.none { it.editable } && !isTrigger(f)) continue
                    if (f.fields.any { it.type == "password" } && f.fields.none { it.editable && it.type != "password" }) continue
                    val key = f.action + "|" + f.fields.sortedBy { it.name }.joinToString(",") { it.name }
                    if (found.containsKey(key)) continue
                    val group = groupOf(path, f.action, f.fields)
                    found[key] = PanelAction(
                        id = key.hashCode().toString(16),
                        label = labelOf(path, f.action, f.fields),
                        group = group,
                        page = path,
                        action = f.action,
                        method = f.method,
                        fields = f.fields
                    )
                }

                if (deep) {
                    for (link in extractLinks(html)) {
                        if (link !in seenPages) queue.add(link)
                    }
                }
            }

            // صفحه‌های کشف‌شده از خود پنل را هم برای دورهای بعد نگه می‌داریم
            discoveredLinks.clear()
            discoveredLinks.addAll(seenPages)

            scannedPages = pages
            actions = found.values.sortedWith(
                compareBy<PanelAction> { groupOrder(it.group) }.thenBy { it.label }
            )
            lastDiscoverAt = System.currentTimeMillis()
            if (actions.isEmpty()) lastError = "No reachable form found in the modem panel."
            actions
        }
    }

    private val discoveredLinks = LinkedHashSet<String>()

    private fun looksLoggedOut(html: String): Boolean {
        val h = html.lowercase()
        return (h.contains("type=\"password\"") || h.contains("type='password'")) &&
            loginHints.containsMatchIn(h) &&
            !h.contains("logout") && !h.contains("reboot")
    }

    private data class RawForm(
        val action: String,
        val method: String,
        val fields: List<PanelField>
    )

    private fun parseForms(html: String, page: String): List<RawForm> {
        val out = ArrayList<RawForm>()
        val baseAction = page.substringBefore('?')
        Regex("(?is)<form([^>]*)>(.*?)</form>").findAll(html).forEach { m ->
            val attrs = m.groupValues[1]
            val inner = m.groupValues[2]
            var action = attr(attrs, "action")
            val method = attr(attrs, "method").ifEmpty { "post" }.lowercase()
            if (action.isEmpty()) action = page
            if (!action.startsWith("http")) {
                action = if (action.startsWith("/")) action else "$baseAction${if (action.startsWith("?")) "" else "/"}$action"
            }
            val fields = ArrayList<PanelField>()
            Regex("(?is)<input([^>]*)>").findAll(inner).forEach { im ->
                val a = im.groupValues[1]
                val name = attr(a, "name")
                if (name.isEmpty()) return@forEach
                val type = attr(a, "type").ifEmpty { "text" }.lowercase()
                if (type == "submit" || type == "button" || type == "reset" || type == "image") return@forEach
                fields.add(PanelField(name, type, attr(a, "value")))
            }
            Regex("(?is)<select([^>]*)>(.*?)</select>").findAll(inner).forEach { sm ->
                val name = attr(sm.groupValues[1], "name")
                if (name.isEmpty()) return@forEach
                val options = Regex("(?is)<option([^>]*)>").findAll(sm.groupValues[2])
                    .map { o ->
                        val v = attr(o.groupValues[1], "value")
                        if (v.isNotEmpty()) v else Html.toText(o.groupValues[0]).trim()
                    }.toList()
                val selected = Regex("(?is)<option([^>]*)selected[^>]*>").find(sm.groupValues[2])
                    ?.let { attr(it.groupValues[1], "value") } ?: options.firstOrNull() ?: ""
                fields.add(PanelField(name, "select", selected, options))
            }
            Regex("(?is)<textarea([^>]*)>(.*?)</textarea>").findAll(inner).forEach { tm ->
                val name = attr(tm.groupValues[1], "name")
                if (name.isNotEmpty()) fields.add(PanelField(name, "textarea", tm.groupValues[2].trim()))
            }
            // دکمه‌ی submit برای اکشن‌های بدون فیلد (مثل reboot)
            Regex("(?is)<input([^>]*)>").findAll(inner).forEach { im ->
                val a = im.groupValues[1]
                val type = attr(a, "type").lowercase()
                val name = attr(a, "name")
                if ((type == "submit" || type == "button") && name.isNotEmpty()) {
                    fields.add(PanelField(name, "submit", attr(a, "value")))
                }
            }
            if (fields.isNotEmpty()) out.add(RawForm(action, method, fields))
        }
        return out
    }

    private fun attr(attrs: String, name: String): String {
        val m = Regex("(?i)\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))").find(attrs) ?: return ""
        return (m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }).trim()
    }

    private fun extractLinks(html: String): List<String> {
        val out = LinkedHashSet<String>()
        Regex("(?i)(?:href|src|action)\\s*=\\s*[\"']([^\"']*getpage=[^\"']+)[\"']").findAll(html).forEach { m ->
            val raw = m.groupValues[1].replace("&amp;", "&")
            out.add(if (raw.startsWith("http")) raw else if (raw.startsWith("/")) raw else "/$raw")
        }
        return out.take(24)
    }

    private fun isTrigger(f: RawForm): Boolean {
        val blob = (f.action + " " + f.fields.joinToString(" ") { it.name + it.value }).lowercase()
        return blob.contains("reboot") || blob.contains("restart") || blob.contains("reset") ||
            blob.contains("apply") || blob.contains("submit")
    }

    fun groupOf(page: String, action: String, fields: List<PanelField>): String {
        val blob = (page + " " + action + " " + fields.joinToString(" ") { it.name + " " + it.value }).lowercase()
        return when {
            blob.contains("reboot") || blob.contains("restart") || blob.contains("factory") -> "System"
            blob.contains("wsc") || blob.contains("wps") -> "WPS"
            blob.contains("wlan") || blob.contains("wireless") || blob.contains("ssid") ||
                blob.contains("wpa") || blob.contains("psk") -> "Wireless"
            blob.contains("dhcp") || blob.contains("lan_") || blob.contains("subnet") -> "LAN & DHCP"
            blob.contains("dns") -> "DNS"
            blob.contains("macfilter") || blob.contains("firewall") || blob.contains("acl") -> "Firewall"
            blob.contains("port") || blob.contains("forward") || blob.contains("virtual") -> "Port forwarding"
            blob.contains("wan") || blob.contains("vpi") || blob.contains("vci") || blob.contains("adsl") -> "WAN / ADSL"
            blob.contains("admin") || blob.contains("passwd") || blob.contains("password") -> "Administration"
            blob.contains("qos") || blob.contains("bandwidth") -> "QoS"
            blob.contains("ntp") || blob.contains("time") || blob.contains("upnp") -> "Services"
            else -> "Advanced"
        }
    }

    private fun groupOrder(g: String): Int = when (g) {
        "System" -> 0
        "Wireless" -> 1
        "WPS" -> 2
        "LAN & DHCP" -> 3
        "DNS" -> 4
        "Firewall" -> 5
        "Port forwarding" -> 6
        "WAN / ADSL" -> 7
        "QoS" -> 8
        "Services" -> 9
        "Administration" -> 10
        else -> 11
    }

    private fun labelOf(page: String, action: String, fields: List<PanelField>): String {
        val pretty = page.substringAfter("var:page=", "")
            .ifEmpty { page.substringAfterLast('/').substringBefore('?') }
            .ifEmpty { "panel" }
            .replace('_', ' ')
            .replace('-', ' ')
            .split(' ')
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        val keys = fields.filter { it.editable }.take(3).joinToString(" / ") { it.name }
        return if (keys.isEmpty()) pretty else "$pretty — $keys"
    }

    /** ارسال واقعی فرم با مقادیر کاربر */
    suspend fun run(action: PanelAction, values: Map<String, String>): RunResult =
        withContext(Dispatchers.IO) {
            val body = LinkedHashMap<String, String>()
            for (f in action.fields) {
                when {
                    values.containsKey(f.name) -> body[f.name] = values.getValue(f.name)
                    f.type == "checkbox" -> body[f.name] = if (f.value.isEmpty() || f.value == "on") "on" else f.value
                    f.type == "submit" -> body[f.name] = f.value.ifEmpty { "Apply" }
                    f.type == "select" -> body[f.name] = f.value
                    else -> if (!f.editable || f.value.isNotEmpty()) body[f.name] = f.value
                }
            }
            val res = try {
                RouterApi.submit(action.action, body)
            } catch (t: Throwable) {
                return@withContext RunResult(false, t.message ?: "Request failed")
            } ?: return@withContext RunResult(false, "No response from the modem.")

            val text = Html.toText(res.second).trim()
            val ok = res.first in 200..399
            val lower = text.lowercase()
            val failed = lower.contains("invalid") || lower.contains("error") || lower.contains("failed")
            val message = when {
                !ok -> "Modem replied HTTP ${res.first}"
                failed -> "Rejected: " + text.take(140).replace("\n", " ")
                text.isEmpty() -> "Sent (HTTP ${res.first})."
                else -> "Applied (HTTP ${res.first}): " + text.take(140).replace("\n", " ")
            }
            RunResult(ok && !failed, message)
        }

    /** ساخت فرم از پارامترهای آدرس (برای اکشن‌های GET مانند webproc) */
    fun queryOf(url: String): Map<String, String> {
        val q = url.substringAfter('?', "")
        if (q.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        q.split('&').forEach { part ->
            val k = part.substringBefore('=')
            val v = part.substringAfter('=', "")
            if (k.isNotEmpty()) map[decode(k)] = decode(v)
        }
        return map
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Throwable) {
        s
    }
}

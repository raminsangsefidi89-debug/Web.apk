package com.ramin.modemglass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * ارتباط با پنل وب مودم D-Link DSL-2640U (و مودم‌های مشابه).
 *
 * سه لایه کار می‌کند:
 *  ۱) ورود خودکار به رابط وب‌پروک (firmware قدیمی ME و NRU)
 *  ۲) ورود خودکار به هر فرم لاگین دیگری (تشخیص عمومی فرم)
 *  ۳) خواندن صفحات با HTML عمومی (فریم‌ست، جدول DHCP، آمار خط)
 */
object RouterApi {

    var routerMac: String = ""

    private val cookieJar = object : CookieJar {
        private val store = HashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val key = url.host
            val list = store.getOrPut(key) { ArrayList() }
            for (c in cookies) {
                list.removeAll { it.name == c.name }
                list.add(c)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return store[url.host]?.filter { it.matches(url) } ?: emptyList()
        }
    }

    private var baseUrl: String = Prefs.DEFAULT_URL

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .writeTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun configure(url: String) {
        baseUrl = normalise(url)
        routerMac = ""
    }

    fun base(): String = baseUrl

    fun normalise(url: String): String {
        var u = url.trim()
        if (!u.startsWith("http")) u = "http://$u"
        while (u.endsWith("/")) u = u.dropLast(1)
        return u
    }

    // ------------------------------------------------------------------ HTTP

    private fun exec(req: Request): Pair<Int, String>? {
        return try {
            val call = client.newCall(req)
            call.execute().use { resp ->
                val body = try {
                    resp.body?.string().orEmpty()
                } catch (t: Throwable) {
                    ""
                }
                Pair(resp.code, body)
            }
        } catch (t: Throwable) {
            null
        }
    }

    private fun withAuth(builder: Request.Builder) {
        if (Prefs.username.isNotEmpty() || Prefs.password.isNotEmpty()) {
            builder.header("Authorization", okhttp3.Credentials.basic(Prefs.username, Prefs.password))
        }
    }

    suspend fun get(path: String, referer: Boolean = false): Pair<Int, String>? = withContext(Dispatchers.IO) {
        val url = if (path.startsWith("http")) path else baseUrl + path
        val b = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", UA)
            .header("Accept-Language", "en-US,en;q=0.9")
        if (referer) b.header("Referer", baseUrl + "/")
        withAuth(b)
        var result = exec(b.build())
        if (result != null && result.first == 401) {
            val b2 = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", UA)
                .header("Authorization", okhttp3.Credentials.basic(Prefs.username, Prefs.password))
            result = exec(b2.build())
        }
        result
    }

    // ------------------------------------------------------- generic page probing
    /**
     * پنل این مودم صفحه‌هایش را با `var:menu` / `var:page` می‌دهد و اسم دقیق هر
     * صفحه بین فرم‌ورها کمی فرق دارد. این تابع چند نام محتمل را امتحان می‌کند و
     * اولین صفحه‌ای را برمی‌گرداند که یکی از کلیدواژه‌ها را داشته باشد.
     */
    data class PageHit(val menu: String, val page: String, val html: String)

    suspend fun findPage(
        keywords: List<String>,
        candidates: List<Pair<String, String>>
    ): PageHit? = withContext(Dispatchers.IO) {
        for ((menu, page) in candidates) {
            val path = "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html" +
                "&var:menu=$menu&var:page=$page"
            val res = try {
                get(path)
            } catch (_: Throwable) {
                null
            } ?: continue
            if (res.first !in 200..399) continue
            val html = res.second
            if (html.length < 200) continue
            if (looksLoggedOut(html)) continue
            if (keywords.any { html.contains(it, ignoreCase = true) }) {
                return@withContext PageHit(menu, page, html)
            }
        }
        null
    }

    suspend fun post(path: String, body: RequestBody, extraHeaders: Map<String, String> = emptyMap()): Pair<Int, String>? =
        withContext(Dispatchers.IO) {
            val url = if (path.startsWith("http")) path else baseUrl + path
            val b = Request.Builder()
                .url(url)
                .post(body)
                .header("User-Agent", UA)
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", baseUrl + "/")
                .header("Origin", baseUrl)
            if (extraHeaders["Cookie"] != null) b.header("Cookie", extraHeaders["Cookie"]!!)
            withAuth(b)
            exec(b.build())
        }

    // ----------------------------------------------------------------- login

    private fun looksLoggedOut(html: String): Boolean {
        val h = html.lowercase()
        val hasPassInput = h.contains("type=\"password\"") || h.contains("type='password'")
        val hasLoginWord = h.contains("login") || h.contains("password") || h.contains("رمز")
        return hasPassInput && hasLoginWord
    }

    private suspend fun verifyLoggedIn(): Boolean {
        val pages = listOf("/", "/cgi-bin/webproc?getpage=html/index.html&var:menu=status&var:page=devstatus")
        for (p in pages) {
            val r = get(p) ?: continue
            if (r.first !in 200..399) continue
            val html = r.second
            if (html.isBlank()) continue
            if (looksLoggedOut(html)) continue
            val h = html.lowercase()
            if (h.contains("logout") || h.contains("reboot") || html.contains("<frame")) return true
        }
        return false
    }

    suspend fun login(): Boolean {
        val user = Prefs.username
        val pass = Prefs.password
        get("/")
        if (dlinkWebProcLogin(user, pass) && verifyLoggedIn()) return true
        if (genericFormLogin(user, pass) && verifyLoggedIn()) return true
        return false
    }

    /** ورود مخصوص فریم‌ور SOHO دی‌لینک (obj-action=auth روی /cgi-bin/webproc) */
    private suspend fun dlinkWebProcLogin(user: String, pass: String): Boolean {
        val sid = randomSid()
        val paths = listOf("/cgi-bin/webproc", "/webproc", "/cgi-bin/webproc.cgi")
        for (p in paths) {
            val body = FormBody.Builder()
                .add("getpage", "html/index.html")
                .add("errorpage", "html/main.html")
                .add("var:menu", "setup")
                .add("var:page", "wizard")
                .add("obj-action", "auth")
                .add(":username", user)
                .add(":password", pass)
                .add(":action", "login")
                .add(":sessionid", sid)
                .build()
            val r = post(p, body, mapOf("Cookie" to "sessionid=$sid; language=en_us")) ?: continue
            val h = r.second.lowercase()
            if (r.first in 200..399 && !h.contains("password wrong") && !h.contains("incorrect") && !h.contains("invalid")) {
                val url = baseUrl.toHttpUrlOrNull()
                if ((url != null && cookieJar.loadForRequest(url).isNotEmpty()) || verifyLoggedIn()) {
                    return true
                }
            }
        }
        return false
    }

    /** ورود عمومی: فرم لاگین صفحه اصلی را پیدا می‌کند، پر می‌کند و ارسال می‌کند */
    private suspend fun genericFormLogin(user: String, pass: String): Boolean {
        val page = get("/") ?: return false
        if (page.first !in 200..399) return false
        val form = Html.findForm(page.second) ?: return false
        val fields = HashMap<String, String>()
        for (f in form.fields) {
            when (f.kind) {
                Html.FieldKind.PASSWORD -> fields[f.name] = pass
                Html.FieldKind.TEXT -> if (f.name.lowercase().contains("user") || f.name.lowercase().contains("login") ||
                    f.name.lowercase().contains("name") || f.name.lowercase().contains("admin")
                ) {
                    fields[f.name] = user
                } else {
                    fields[f.name] = f.value
                }
                Html.FieldKind.HIDDEN -> fields[f.name] = f.value
                else -> Unit
            }
        }
        val action = if (form.action.startsWith("http")) form.action else baseUrl + if (form.action.startsWith("/")) form.action else "/" + form.action
        if (form.method.equals("get", true)) {
            val q = fields.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
            val r = get("$action?$q") ?: return false
            return r.first in 200..399
        }
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val r = post(action, body) ?: return false
        return r.first in 200..399
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    private fun randomSid(): String {
        val chars = "0123456789abcdef"
        val sb = StringBuilder()
        val r = java.util.Random()
        repeat(8) { sb.append(chars[r.nextInt(chars.length)]) }
        return sb.toString()
    }

    // ------------------------------------------------------------- harvesting

    private val KNOWN_PAGES = listOf(
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=devstatus",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=dhcpclients",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=setup&var:page=lan_config",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=adsl",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=stats",
        "/info.html",
        "/status.html",
        "/dhcpinfo.html",
        "/deviceinfo.html",
        "/lan_dhcp_clients.htm",
        "/DHCPClientList.htm",
        "/home.html",
        "/index.html"
    )

    data class Harvest(val raw: String, val text: String, val pagesOk: Int)

    /** صفحه اصلی و فریم‌هایش و چند صفحه شناخته‌شده را می‌خواند */
    suspend fun harvest(deep: Boolean = true): Harvest {
        val sbRaw = StringBuilder()
        var ok = 0
        val home = get("/")
        if (home != null && home.first in 200..399) {
            ok++
            sbRaw.append(home.second).append('\n')
            val frames = Html.findFrameSrcs(home.second)
            for (f in frames.take(6)) {
                if (f.isBlank() || f.startsWith("javascript")) continue
                val path = if (f.startsWith("/")) f else "/" + f
                val r = get(path, referer = true) ?: continue
                if (r.first in 200..399) {
                    ok++
                    sbRaw.append(r.second).append('\n')
                }
            }
        }
        if (deep) {
            for (p in KNOWN_PAGES) {
                val r = get(p, referer = true) ?: continue
                if (r.first in 200..399 && r.second.isNotBlank()) {
                    ok++
                    sbRaw.append(r.second).append('\n')
                }
            }
        }
        val raw = sbRaw.toString()
        val text = Html.toText(raw)
        return Harvest(raw, text, ok)
    }

    // ------------------------------------------------------------------ KPI

    suspend fun status(deep: Boolean = true): RouterStatus {
        configure(Prefs.routerUrl)
        val h = harvest(deep)
        if (h.pagesOk == 0 || h.raw.isBlank()) {
            return RouterStatus(reachable = false, loggedIn = false, message = "Modem is unreachable")
        }
        val loggedOut = looksLoggedOut(h.raw)
        val st = RouterStatus(
            reachable = true,
            loggedIn = !loggedOut,
            message = if (loggedOut) "Login required" else "Connected",
            model = Html.grab(h.text, "Model Name", "Product Page", "Device Model", "Model"),
            firmware = Html.grab(h.text, "Firmware Version", "Software Version", "Firmware"),
            wanIp = Html.grab(h.text, "WAN IP", "Public IP", "Internet IP", "IP Address (WAN)"),
            lanIp = Html.grab(h.text, "LAN IP", "IP Address", "Gateway", "Default Gateway"),
            uptime = Html.grab(h.text, "System Up Time", "Uptime", "System Uptime", "Elapsed Time"),
            downRate = Html.grab(h.text, "Downstream Rate", "Downstream Speed", "Rate (Kbps)", "DSL Rate"),
            upRate = Html.grab(h.text, "Upstream Rate", "Upstream Speed", "Upstream"),
            snr = Html.grab(h.text, "SNR Margin", "Noise Margin", "SNR"),
            attenuation = Html.grab(h.text, "Line Attenuation", "Attenuation"),
            ssid = Html.grab(h.text, "SSID", "Wireless Network Name", "Network Name"),
            connection = Html.grab(h.text, "Connection Status", "DSL Status", "Status"),
            lanClients = Html.grab(h.text, "LAN Clients", "Number of Clients", "DHCP Clients")
        )
        if (!routerMac.isNullOrEmpty()) {
            // MAC مودم از جدول رابط LAN (در صورت وجود)
        }
        return st
    }

    // -------------------------------------------------------------- devices

    private val DEVICE_PAGES = listOf(
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=dhcpclients",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=lanstats",
        "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=setup&var:page=lan_config",
        "/dhcpinfo.html",
        "/DHCPClientList.htm",
        "/lan_dhcp_clients.htm",
        "/cgi-bin/webproc?getpage=html/dhcpinfo.html"
    )

    suspend fun devices(): List<Device> {
        configure(Prefs.routerUrl)
        val all = LinkedHashMap<String, Device>()
        for (p in DEVICE_PAGES) {
            val r = get(p, referer = true) ?: continue
            if (r.first !in 200..399) continue
            val found = Html.parseDevices(r.second)
            for (d in found) {
                val key = if (d.mac.isNotEmpty()) d.mac else d.ip
                if (key.isNotEmpty() && !all.containsKey(key)) all[key] = d
            }
            if (all.size > 0) break
        }
        return all.values.toList()
    }

    // --------------------------------------------------------------- actions

    /** تلاش برای بلاک کردن MAC در فیلتر MAC مودم */
    /** تلاش برای ری‌استارت مودم از طریق رابط وب */
    /** اجرای یک فرم واقعی پنل (اکشن + فیلدها) بدون باز کردن مرورگر */
    suspend fun submit(action: String, fields: Map<String, String>): Pair<Int, String>? =
        withContext(Dispatchers.IO) {
            val url = normalise(action)
            val builder = FormBody.Builder()
            fields.forEach { (k, v) -> builder.add(k, v) }
            val b = Request.Builder()
                .url(url)
                .post(builder.build())
                .header("User-Agent", UA)
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", url)
                .header("Origin", baseUrl)
            withAuth(b)
            exec(b.build())
        }

    suspend fun submitForm(path: String, body: RequestBody): Pair<Int, String>? =
        post(path, body)

    suspend fun reboot(): Boolean {
        val bodies = listOf(
            "getpage=html/index.html&errorpage=html/main.html&var:menu=tools&var:page=reboot&obj-action=reboot",
            "getpage=html/index.html&errorpage=html/main.html&var:menu=system&var:page=reboot&obj-action=reboot",
            "agetpage=html/index.html&var:menu=tools&var:page=reboot"
        )
        for (b in bodies) {
            val body = b.toRequestBody("application/x-www-form-urlencoded".toMediaTypeOrNull())
            val r = post("/cgi-bin/webproc", body) ?: continue
            if (r.first in 200..399) return true
        }
        return false
    }


    // --------------------------------------------------------- router backup

    /**
     * گرفتن فایل بکاپ مستقیم از پنل.
     *
     * روی فریم‌ور DSL-2640U دکمهٔ «Backup» یک POST به ‎/cgi-bin/webproc‎ می‌فرستد و
     * پاسخ با ‎Content-Disposition: attachment‎ برمی‌گردد. همان درخواست‌ها اینجا
     * امتحان می‌شوند و هر پاسخی که «صفحهٔ HTML» نباشد به‌عنوان فایل بکاپ ذخیره
     * می‌شود. اگر مدل/فریم‌ور جواب ندهد، مسیر WebView (دانلود از خود صفحه) کار را
     * انجام می‌دهد.
     */
    suspend fun backupConfig(context: android.content.Context): BackupEntry? = withContext(Dispatchers.IO) {
        configure(Prefs.routerUrl)
        try {
            login()
        } catch (_: Throwable) {
        }
        val candidates = listOf(
            listOf("getpage" to "html/index.html", "errorpage" to "html/main.html", "var:menu" to "maintenance", "var:page" to "backup", "obj-action" to "backup"),
            listOf("getpage" to "html/index.html", "errorpage" to "html/main.html", "var:menu" to "tools", "var:page" to "backup", "obj-action" to "backup"),
            listOf("getpage" to "html/index.html", "errorpage" to "html/main.html", "var:menu" to "system", "var:page" to "config", "obj-action" to "backup"),
            listOf("getpage" to "html/backup.html", "errorpage" to "html/main.html", "var:menu" to "maintenance", "var:page" to "backup"),
            listOf("var:menu" to "maintenance", "var:page" to "backup", "obj-action" to "backup"),
        )
        for (fields in candidates) {
            val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
            val url = baseUrl + "/cgi-bin/webproc"
            val request = Request.Builder()
                .url(url)
                .post(body)
                .header("User-Agent", UA)
                .header("Referer", baseUrl + "/cgi-bin/webproc")
                .header("Origin", baseUrl)
                .header("Accept", "*/*")
                .build()
            try {
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val type = resp.header("Content-Type") ?: ""
                    val disp = resp.header("Content-Disposition")
                    val looksFile = disp?.contains("attachment", true) == true ||
                        !type.contains("html", true)
                    if (!looksFile) return@use
                    val bytes = resp.body?.bytes() ?: return@use
                    if (bytes.size < 64 || bytes.size > Backup_MAX) return@use
                    val name = PanelDownload.nameFrom(disp) ?: "config.xml"
                    val entry = Backups.saveStream(
                        context, name, "router", bytes.inputStream()
                    )
                    if (entry != null) return@withContext entry
                }
            } catch (_: Throwable) {
            }
        }
        null
    }

    private const val Backup_MAX = 25 * 1024 * 1024

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}

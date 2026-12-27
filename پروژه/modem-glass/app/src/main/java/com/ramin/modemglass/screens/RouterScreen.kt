package com.ramin.modemglass.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.Backups
import com.ramin.modemglass.data.Gateway
import com.ramin.modemglass.data.PanelDownload
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.SwitchView
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dot
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.pageHeader
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

/**
 * پنل وب مودم، داخل قاب شیشه‌ای.
 *
 *  • آدرس پنل از gateway واقعیِ شبکه خوانده می‌شود (نه ۱۹۲٫۱۶۸٫۱٫۱ِ ثابت) و همان
 *    لحظه با انیمیشن نشان داده می‌شود: هر مرحله از تشخیص روی نوار دیده می‌شود.
 *  • گوشه‌های خودِ سایت گرد می‌شوند (clipToOutline روی خود WebView).
 *  • هر فایلی که از این صفحه دانلود شود، همان لحظه به‌عنوان فایل بکاپ ذخیره می‌شود.
 *  • شیفت رنگ تیره کاملاً حذف شده است؛ پنل با رنگ واقعی خودش نمایش داده می‌شود.
 */
class RouterScreen(context: Context) : Screen(context) {

    private lateinit var web: WebView
    private lateinit var urlLabel: TextView
    private lateinit var gatewayLabel: TextView
    private lateinit var gatewayDot: View
    private lateinit var bar: ProgressLineView
    private var injectedCount = 0
    private val retryHandler = Handler(Looper.getMainLooper())
    private var retries = 0
    private var pageReady = false
    private var targetUrl = ""
    private lateinit var stopBtn: View
    private var stopRequested = false
    private var detecting = false

    init {
        build()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build() {
        val openBtn = iconCircle(R.drawable.ic_globe, 38f, Palette.INK, Palette.ACCENT_2)
        openBtn.setOnClickOnce {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Prefs.routerUrl)))
            } catch (_: Throwable) {
                toast("مرورگری پیدا نشد")
            }
        }
        val reloadBtn = iconCircle(R.drawable.ic_refresh, 38f, Palette.INK, Palette.ACCENT)
        reloadBtn.setOnClickOnce {
            stopRequested = false
            detectThenLoad(force = true)
        }
        stopBtn = iconCircle(R.drawable.ic_close, 38f, Palette.INK, Palette.AMBER)
        stopBtn.alpha = 0f
        stopBtn.visibility = View.GONE
        stopBtn.setOnClickOnce { stopRefreshing() }

        val actions = row { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
        actions.addView(openBtn)
        actions.addView(hspace(8))
        actions.addView(reloadBtn)
        actions.addView(hspace(8))
        actions.addView(stopBtn)

        content.addView(pageHeader("پنل مودم", "تشخیص خودکار دروازهٔ شبکه", action = actions))
        content.addView(vspace(10))

        // ---- نوار تشخیص gateway، همان چیزی که با انیمیشن نشان داده می‌شود
        val strip = glassCard(radiusDp = 20f, padDp = 13f, accent = Palette.GREEN, vertical = false)
        strip.gravity = Gravity.CENTER_VERTICAL
        gatewayDot = dot(Palette.AMBER, 9f)
        strip.addView(gatewayDot)
        strip.addView(hspace(10))
        strip.addView(column {
            gatewayLabel = label("در حال تشخیص دروازهٔ شبکه…", 11.5f, Palette.INK, medium = true)
            addView(gatewayLabel)
            addView(vspace(3))
            addView(label("مسیر پیش‌فرض اندروید → DHCP → جدول مسیرها → تست پورت", 9.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(strip)
        content.addView(vspace(10))

        urlLabel = label("", 10.5f, Palette.INK2)
        content.addView(urlLabel)
        content.addView(vspace(8))

        bar = progressLine(0f, Palette.ACCENT)
        bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(4f))
        content.addView(bar)
        content.addView(vspace(8))

        val shell = FrameLayout(context)
        shell.background = GlassDrawable(context, 24f, Palette.ACCENT)
        shell.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(560f))
        shell.setPadding(context.dp(4f), context.dp(4f), context.dp(4f), context.dp(4f))
        // گوشه‌های گردِ خودِ سایت: خود ویو بریده می‌شود، نه فقط قابِ دور آن
        shell.clipToOutline = true
        shell.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, context.dp(22f).toFloat())
            }
        }

        web = WebView(context)
        web.setBackgroundColor(Color.WHITE)
        web.clipToOutline = true
        web.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, context.dp(20f).toFloat())
            }
        }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Mobile Safari/537.36"
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                bar.setProgress(1f)
                urlLabel.text = url ?: targetUrl
                if (view == null) return
                view.evaluateJavascript(
                    "(function(){var d=document, h=d.documentElement?d.documentElement.outerHTML:'';" +
                        "return (d.body?(d.body.innerHTML||'').length:0)+'|'+h.length})()"
                ) { value ->
                    val raw = value?.replace("\"", "") ?: ""
                    val htmlLength = raw.substringAfter("|").toIntOrNull() ?: 0
                    if (htmlLength < 400 && !pageReady) {
                        scheduleRetry("منتظر HTML پنل…")
                    } else {
                        markLoaded(url)
                    }
                }
                if (Prefs.autoLogin && injectedCount < 6) {
                    injectedCount++
                    injectLogin(view)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && !pageReady) {
                    scheduleRetry("مودم جواب نداد")
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?, handler: HttpAuthHandler?, host: String?, realm: String?
            ) {
                if (handler == null) return
                if (Prefs.autoLogin) handler.proceed(Prefs.username, Prefs.password) else handler.cancel()
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                handler?.proceed()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                bar.setProgress(newProgress / 100f)
            }
        }
        // هر دانلودی از پنل = فایل بکاپ
        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            urlLabel.text = "فایلی از پنل در حال ذخیره به‌عنوان بکاپ…"
            launchJob {
                val name = PanelDownload.nameFrom(contentDisposition)
                val entry = PanelDownload.capture(context, url, userAgent, mimeType, name)
                if (entry != null) {
                    urlLabel.text = "بکاپ ذخیره شد: ${entry.name} (${entry.prettySize})"
                    toast("در بخش بکاپ ذخیره شد: ${entry.name}")
                } else {
                    urlLabel.text = "دانلود پنل ذخیره نشد — دوباره تلاش کن"
                }
            }
        }
        shell.addView(web, FrameLayout.LayoutParams(-1, -1))
        content.addView(shell)
        content.addView(vspace(8))
        content.addView(label(
            "هر فایلی که از این صفحه دانلود شود، خودکار در بخش «بکاپ» ذخیره می‌شود.",
            10f, Palette.INK3
        ))
        content.addView(vspace(14))

        content.addView(sectionHeader("ورود خودکار"))
        content.addView(vspace(9))
        val creds = glassCard(24f, 14f, Palette.AMBER)
        val urlInput = textInput("آدرس پنل (خالی = تشخیص خودکار)", Prefs.routerUrlOverride.ifEmpty { "" })
        val userInput = textInput("نام کاربری", Prefs.username)
        val passInput = textInput("رمز عبور", Prefs.password, password = true)
        creds.addView(urlInput)
        creds.addView(vspace(8))
        creds.addView(userInput)
        creds.addView(vspace(8))
        creds.addView(passInput)
        creds.addView(vspace(10))
        val autoRow = row { }
        autoRow.addView(label("ورود خودکار", 13f, Palette.INK, medium = true))
        autoRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val sw = SwitchView(context, Prefs.autoLogin)
        autoRow.addView(sw)
        creds.addView(autoRow)
        creds.addView(vspace(6))
        creds.addView(label(
            "کارخانه‌ای admin / admin است. اگر عوض کرده‌ای، رمز واقعی را همین‌جا بگذار. " +
                "رمز با کلید سخت‌افزاری Android Keystore رمزنگاری می‌شود.",
            10.5f, Palette.INK3
        ))
        creds.addView(vspace(10))
        creds.addView(fullButton("ذخیره و بارگذاری دوبارهٔ پنل", R.drawable.ic_lock) {
            Prefs.routerUrl = urlInput.text.toString()
            Prefs.username = userInput.text.toString().ifEmpty { "admin" }
            Prefs.password = passInput.text.toString().ifEmpty { "admin" }
            Prefs.autoLogin = sw.isOn()
            RouterApi.configure(Prefs.routerUrl)
            urlLabel.text = Prefs.routerUrl
            injectedCount = 0
            toast("ذخیره شد — پنل دوباره بارگذاری می‌شود")
            detectThenLoad(force = true)
        })
        content.addView(creds)
        content.addView(vspace(14))

        content.addView(sectionHeader("میان‌بُرهای پنل"))
        content.addView(vspace(9))
        val shortcuts = glassCard(24f, 14f, Palette.ACCENT)
        val pages = listOf(
            "وضعیت دستگاه" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=devstatus",
            "کلاینت‌های DHCP" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=dhcpclients",
            "تنظیمات بی‌سیم" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=setup&var:page=wlan_config",
            "خط DSL" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=adslstatus"
        )
        for ((title, path) in pages) {
            val r = row { }
            r.setPadding(0, context.dp(7f), 0, context.dp(7f))
            r.addView(label(title, 12.5f, Palette.INK, medium = true))
            r.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            val go = label("باز کن", 11.5f, Palette.ACCENT, medium = true, gravity = Gravity.END or Gravity.CENTER_VERTICAL)
            go.setPadding(context.dp(8f), 0, 0, 0)
            go.setOnClickOnce {
                injectedCount = 0
                load(targetUrl.ifEmpty { Prefs.routerUrl } + path)
            }
            r.addView(go)
            shortcuts.addView(r)
            shortcuts.addView(hairline())
        }
        content.addView(shortcuts)
        content.addView(vspace(14))
        content.addView(label(
            "این مدل (D-Link DSL-2640U) پنلش را با فرم ‎/cgi-bin/webproc‎ و کوکی ‎sessionid‎ سرو می‌کند؛ " +
                "همان درخواستی که خود مرورگر می‌فرستد. فایل بکاپ هم دقیقاً همان چیزی است که دکمهٔ Backup پنل می‌دهد.",
            10f, Palette.INK3
        ))
    }

    /** تشخیص دروازهٔ واقعی با نمایش مرحله‌به‌مرحله، بعد باز کردن سایت. */
    private fun detectThenLoad(force: Boolean) {
        if (detecting) return
        detecting = true
        pageReady = false
        gatewayDot.setBackgroundColor(Palette.AMBER)
        animateStep(0)
        launchJob {
            val info = Gateway.detect(context, force = true)
            applyGateway(info)
            detecting = false
            if (!force) load(info.url)
            else load(Prefs.routerUrl)
        }
    }

    private fun animateStep(index: Int) {
        val steps = Gateway.steps.value
        if (steps.isEmpty() || index >= steps.size) return
        val text = steps[index]
        gatewayLabel.animate().cancel()
        gatewayLabel.alpha = 0.15f
        gatewayLabel.text = text
        gatewayLabel.animate().alpha(1f).setDuration(220).start()
        retryHandler.postDelayed({ animateStep(index + 1) }, 420)
    }

    private fun applyGateway(info: Gateway.Info) {
        gatewayLabel.text = if (info.reachable)
            "دروازهٔ شبکه: ${info.ip} · ${info.source}"
        else
            "دروازهٔ شبکه: ${info.ip} — به پورت‌های ۸۰/۴۴۳ جواب نداد"
        gatewayLabel.setTextColor(if (info.reachable) Palette.GREEN else Palette.AMBER)
        gatewayDot.setBackgroundColor(if (info.reachable) Palette.GREEN else Palette.AMBER)
        urlLabel.text = info.url
    }

    override fun onShow() {
        if (pageReady || detecting) return
        if (web.url.isNullOrEmpty()) detectThenLoad(force = false) else pageReady = true
    }

    private fun load(url: String) {
        targetUrl = url
        retries = 0
        pageReady = false
        injectedCount = 0
        retryHandler.removeCallbacksAndMessages(null)
        stopRequested = false
        urlLabel.text = url
        setBusy(true)
        try {
            web.loadUrl(url)
        } catch (_: Throwable) {
        }
    }

    private fun scheduleRetry(reason: String) {
        if (retries >= 20 || pageReady) {
            if (retries >= 20 && !pageReady) {
                urlLabel.text = "بعد از ۲۰ تلاش صفحه‌ای نیامد — دکمهٔ تازه‌سازی را بزن یا آدرس را بررسی کن"
            }
            return
        }
        retries++
        urlLabel.text = "$reason · تلاش $retries از ۲۰…"
        setBusy(true)
        retryHandler.removeCallbacksAndMessages(null)
        retryHandler.postDelayed({
            if (isAttachedToWindow && !stopRequested && !pageReady) {
                try {
                    web.loadUrl(targetUrl.ifEmpty { Prefs.routerUrl })
                } catch (_: Throwable) {
                }
            }
        }, 1200L)
    }

    private fun markLoaded(url: String?) {
        pageReady = true
        retries = 0
        retryHandler.removeCallbacksAndMessages(null)
        bar.setProgress(1f)
        urlLabel.text = url ?: targetUrl
        setBusy(false)
    }

    private fun stopRefreshing() {
        stopRequested = true
        pageReady = true
        retryHandler.removeCallbacksAndMessages(null)
        try {
            web.stopLoading()
            bar.setProgress(1f)
        } catch (_: Throwable) {
        }
        urlLabel.text = "تازه‌سازی متوقف شد — صفحه همان‌طور می‌ماند"
        setBusy(false)
        toast("تازه‌سازی خودکار متوقف شد")
    }

    private fun setBusy(busy: Boolean) {
        if (!::stopBtn.isInitialized) return
        stopBtn.visibility = if (busy) View.VISIBLE else View.GONE
        stopBtn.alpha = if (busy) 1f else 0f
    }

    fun release() {
        try {
            retryHandler.removeCallbacksAndMessages(null)
            web.stopLoading()
            web.destroy()
        } catch (_: Throwable) {
        }
    }

    private fun injectLogin(view: WebView) {
        val user = esc(Prefs.username)
        val pass = esc(Prefs.password)
        val js = """
            (function(){
              var u='$user', p='$pass';
              function setv(el,v){
                if(!el) return;
                el.value=v;
                try{ el.dispatchEvent(new Event('input',{bubbles:true})); }catch(e){}
                try{ el.dispatchEvent(new Event('change',{bubbles:true})); }catch(e){}
              }
              var pw=document.querySelector('input[type=password]');
              if(!pw) return;
              var un=document.querySelector('input[name*=user i],input[id*=user i],input[name*=login i],input[name*=name i],input[type=text]');
              var sel=document.querySelector('select[name*=user i],select[name*=User]');
              if(sel && sel.options.length>0){ sel.selectedIndex=0; }
              setv(un,u); setv(pw,p);
              var f=pw.form;
              if(f){
                var btn=f.querySelector('input[type=submit],button[type=submit],input[type=button],button');
                if(btn){ btn.click(); } else { try{ f.submit(); }catch(e){} }
              }
            })();
        """.trimIndent()
        try {
            view.evaluateJavascript(js, null)
        } catch (_: Throwable) {
        }
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
}

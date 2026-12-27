package com.ramin.modemglass.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.RouterApi
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.setOnClickOnce
import com.ramin.modemglass.ui.SwitchView
import com.ramin.modemglass.ui.column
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
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

/** The modem web panel inside the glass frame, with auto-login and a dark color-shift. */
class RouterScreen(context: Context) : Screen(context) {

    private lateinit var web: WebView
    private lateinit var urlLabel: TextView
    private lateinit var bar: ProgressLineView
    private var injectedCount = 0
    private val retryHandler = Handler(Looper.getMainLooper())
    private var retries = 0
    private var pageReady = false
    private var targetUrl = ""
    private lateinit var stopBtn: View
    private var stopRequested = false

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
                toast("No browser available")
            }
        }
        val reloadBtn = iconCircle(R.drawable.ic_refresh, 38f, Palette.INK, Palette.ACCENT)
        reloadBtn.setOnClickOnce {
            stopRequested = false
            load(Prefs.routerUrl)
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

        content.addView(pageHeader("Modem panel", Prefs.routerUrl, action = actions))
        content.addView(vspace(8))
        urlLabel = label("Loading the panel…", 10.5f, Palette.INK2)
        content.addView(urlLabel)
        content.addView(vspace(8))

        bar = progressLine(0f, Palette.ACCENT)
        bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(4f))
        content.addView(bar)
        content.addView(vspace(8))

        val shell = FrameLayout(context)
        shell.background = GlassDrawable(context, 24f, Palette.ACCENT)
        shell.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(560f))
        shell.setPadding(context.dp(6f), context.dp(6f), context.dp(6f), context.dp(6f))

        web = WebView(context)
        web.setBackgroundColor(0xFF0B1018.toInt())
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
                urlLabel.text = url ?: Prefs.routerUrl
                if (view == null) return
                // the panel is slow: keep trying until something real is on screen
                // loaded = the site's own HTML is there, not just "onPageFinished"
                view.evaluateJavascript(
                    "(function(){var d=document, h=d.documentElement?d.documentElement.outerHTML:'';" +
                        "return (d.body?(d.body.innerHTML||'').length:0)+'|'+h.length})()"
                ) { value ->
                    val raw = value?.replace("\"", "") ?: ""
                    val bodyLength = raw.substringBefore("|").toIntOrNull() ?: 0
                    val htmlLength = raw.substringAfter("|").toIntOrNull() ?: 0
                    if (htmlLength < 400 && !pageReady) {
                        scheduleRetry("Waiting for the panel's HTML")
                    } else {
                        markLoaded(url)
                    }
                }
                if (Prefs.autoLogin && injectedCount < 6) {
                    injectedCount++
                    injectLogin(view)
                }
                applyTheme(view)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && !pageReady) {
                    scheduleRetry("The modem did not answer")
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
        shell.addView(web, FrameLayout.LayoutParams(-1, -1))
        content.addView(shell)
        content.addView(vspace(14))

        // ---- appearance + login
        content.addView(sectionHeader("Panel appearance"))
        content.addView(vspace(9))
        val look = glassCard(24f, 14f, Palette.ACCENT_2)
        val darkRow = row { }
        darkRow.addView(column {
            addView(label("Dark color shift", 13f, Palette.INK).apply { typeBold() })
            addView(vspace(3))
            addView(label("Inverts the panel's colors and hue so it becomes a full dark theme.", 10.5f, Palette.INK2))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val darkSwitch = SwitchView(context, Prefs.darkPanel)
        darkSwitch.setOnToggle { on ->
            Prefs.darkPanel = on
            applyTheme(web)
        }
        darkRow.addView(darkSwitch)
        look.addView(darkRow)
        content.addView(look)
        content.addView(vspace(14))

        content.addView(sectionHeader("Auto-login credentials"))
        content.addView(vspace(9))
        val creds = glassCard(24f, 14f, Palette.AMBER)
        val urlInput = textInput("Modem address", Prefs.routerUrl)
        val userInput = textInput("Username", Prefs.username)
        val passInput = textInput("Password", Prefs.password, password = true)
        creds.addView(urlInput)
        creds.addView(vspace(8))
        creds.addView(userInput)
        creds.addView(vspace(8))
        creds.addView(passInput)
        creds.addView(vspace(10))
        val autoRow = row { }
        autoRow.addView(label("Sign in automatically", 13f, Palette.INK, medium = true))
        autoRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val sw = SwitchView(context, Prefs.autoLogin)
        autoRow.addView(sw)
        creds.addView(autoRow)
        creds.addView(vspace(6))
        creds.addView(label(
            "Factory default is admin / admin. If you changed it, type the real password here. " +
                "It is stored encrypted in the Android Keystore and survives app updates.",
            10.5f, Palette.INK3
        ))
        creds.addView(vspace(10))
        creds.addView(fullButton("Save and reload the panel", R.drawable.ic_lock) {
            Prefs.routerUrl = urlInput.text.toString()
            Prefs.username = userInput.text.toString().ifEmpty { "admin" }
            Prefs.password = passInput.text.toString().ifEmpty { "admin" }
            Prefs.autoLogin = sw.isOn()
            RouterApi.configure(Prefs.routerUrl)
            urlLabel.text = Prefs.routerUrl
            injectedCount = 0
            toast("Saved — reloading the panel")
            load(Prefs.routerUrl)
        })
        content.addView(creds)
        content.addView(vspace(14))

        content.addView(sectionHeader("Panel shortcuts"))
        content.addView(vspace(9))
        val shortcuts = glassCard(24f, 14f, Palette.ACCENT)
        val pages = listOf(
            "Status page" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=devstatus",
            "DHCP clients" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=dhcpclients",
            "Wireless settings" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=setup&var:page=wlan_config",
            "DSL line" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=adslstatus"
        )
        for ((title, path) in pages) {
            val r = row { }
            r.setPadding(0, context.dp(7f), 0, context.dp(7f))
            r.addView(label(title, 12.5f, Palette.INK, medium = true))
            r.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            val go = label("Open", 11.5f, Palette.ACCENT, medium = true, gravity = Gravity.END or Gravity.CENTER_VERTICAL)
            go.setPadding(context.dp(8f), 0, 0, 0)
            go.setOnClickOnce {
                injectedCount = 0
                load(Prefs.routerUrl + path)
            }
            r.addView(go)
            shortcuts.addView(r)
            shortcuts.addView(hairline())
        }
        content.addView(shortcuts)
    }

    /** افکت معکوس‌سازی رنگ روی صفحه‌ی پنل */
    private fun applyTheme(view: WebView) {
        val css = """
            (function(){
              var id='mg-dark';
              var old=document.getElementById(id);
              if(old){ old.remove(); }
              if(!${Prefs.darkPanel}){ return; }
              var s=document.createElement('style');
              s.id=id;
              s.innerHTML='html{filter:invert(1) hue-rotate(180deg)!important;background:#0b0f16!important}'+
                'body{background:#0b0f16!important;color:#e8eef7!important}'+
                'img,video,canvas,svg,iframe,picture,embed,object{filter:invert(1) hue-rotate(180deg)!important}'+
                'input,select,textarea,button{color-scheme:dark}'+
                '::-webkit-scrollbar{width:0}';
              (document.head||document.documentElement).appendChild(s);
            })();
        """.trimIndent()
        try {
            view.evaluateJavascript(css, null)
        } catch (_: Throwable) {
        }
    }

    override fun onShow() {
        // loaded once is enough: never keep refreshing behind the user's back
        if (pageReady) return
        if (web.url.isNullOrEmpty()) load(Prefs.routerUrl)
    }

    /** Starts a fresh load and resets the retry counter. */
    private fun load(url: String) {
        targetUrl = url
        retries = 0
        pageReady = false
        injectedCount = 0
        retryHandler.removeCallbacksAndMessages(null)
        stopRequested = false
        urlLabel.text = "Loading the panel…"
        setBusy(true)
        try {
            web.loadUrl(url)
        } catch (_: Throwable) {
        }
    }

    /**
     * Up to 20 quiet retries, 1.2 s apart, while the panel wakes up. Everything runs
     * on the WebView's own threads, so the app stays usable the whole time.
     */
    private fun scheduleRetry(reason: String) {
        if (retries >= 20 || pageReady) {
            if (retries >= 20 && !pageReady) {
                urlLabel.text = "No page after 20 tries — tap reload, or check the modem's address"
            }
            return
        }
        retries++
        urlLabel.text = "$reason · retry $retries of 20…"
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

    /** The panel's HTML is on screen: stop every timer, no more refreshing. */
    private fun markLoaded(url: String?) {
        pageReady = true
        retries = 0
        retryHandler.removeCallbacksAndMessages(null)
        bar.setProgress(1f)
        urlLabel.text = url ?: Prefs.routerUrl
        setBusy(false)
    }

    /** Manual stop: cancels the pending retries and the current load. */
    private fun stopRefreshing() {
        stopRequested = true
        pageReady = true
        retryHandler.removeCallbacksAndMessages(null)
        try {
            web.stopLoading()
            bar.setProgress(1f)
        } catch (_: Throwable) {
        }
        urlLabel.text = "Refresh stopped — the page stays as it is"
        setBusy(false)
        toast("Auto refresh stopped")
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

    /** Fills and submits the modem login form inside the WebView. */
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

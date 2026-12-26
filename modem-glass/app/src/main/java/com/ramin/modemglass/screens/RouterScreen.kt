package com.ramin.modemglass.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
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
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.SwitchView
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.vspace

/** پنل وب مودم داخل قاب شیشه‌ای با ورود خودکار */
class RouterScreen(context: Context) : Screen(context) {

    private lateinit var web: WebView
    private lateinit var urlLabel: TextView
    private lateinit var bar: ProgressLineView
    private var injectedCount = 0

    init {
        build()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build() {
        val header = row { }
        val col = LinearLayout(context)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        col.addView(label("پنل مودم", 22f, Palette.INK, true, Gravity.START))
        urlLabel = label(Prefs.routerUrl, 11f, Palette.INK2, false, Gravity.START)
        col.addView(urlLabel)
        header.addView(col)
        val openBtn = iconCircle(R.drawable.ic_globe, 40f, Palette.INK, Palette.ACCENT_2)
        openBtn.setOnClickListener {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Prefs.routerUrl)))
            } catch (_: Throwable) {
                toast("مرورگری پیدا نشد")
            }
        }
        header.addView(openBtn)
        header.addView(hspace(8))
        val reloadBtn = iconCircle(R.drawable.ic_refresh, 40f, Palette.INK, Palette.ACCENT)
        reloadBtn.setOnClickListener { web.reload() }
        header.addView(reloadBtn)
        content.addView(header)
        content.addView(vspace(10))

        bar = progressLine(0f, Palette.ACCENT)
        bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(4f))
        content.addView(bar)
        content.addView(vspace(8))

        val shell = FrameLayout(context)
        shell.background = com.ramin.modemglass.ui.GlassDrawable(context, 24f, Palette.ACCENT)
        shell.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(520f))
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
                if (view != null && Prefs.autoLogin && injectedCount < 6) {
                    injectedCount++
                    injectLogin(view)
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?, handler: HttpAuthHandler?, host: String?, realm: String?
            ) {
                if (handler == null) return
                if (Prefs.autoLogin) {
                    handler.proceed(Prefs.username, Prefs.password)
                } else {
                    handler.cancel()
                }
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

        // ---------------- تنظیمات ورود
        content.addView(sectionHeader("تنظیمات ورود خودکار"))
        val creds = glassCard(24f, 14f, Palette.AMBER)
        val urlInput = textInput("آدرس مودم", Prefs.routerUrl)
        val userInput = textInput("نام کاربری", Prefs.username)
        val passInput = textInput("رمز عبور", Prefs.password, password = true)
        creds.addView(urlInput)
        creds.addView(vspace(8))
        creds.addView(userInput)
        creds.addView(vspace(8))
        creds.addView(passInput)
        creds.addView(vspace(10))
        val autoRow = row { }
        autoRow.addView(label("ورود خودکار به پنل", 13f, Palette.INK, true, Gravity.START))
        autoRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val sw = SwitchView(context, Prefs.autoLogin)
        autoRow.addView(sw)
        creds.addView(autoRow)
        creds.addView(vspace(6))
        creds.addView(
            label(
                "پیش‌فرض کارخانه: admin / admin — اگر رمز را عوض کرده‌اید اینجا وارد کنید. رمز به‌صورت رمزنگاری‌شده در حافظه‌ی امن دستگاه ذخیره می‌شود.",
                10.5f, Palette.INK3, false, Gravity.START
            )
        )
        creds.addView(vspace(10))
        creds.addView(
            fullButton("ذخیره و ورود دوباره", R.drawable.ic_lock, true) {
                Prefs.routerUrl = urlInput.text.toString()
                Prefs.username = userInput.text.toString().ifEmpty { "admin" }
                Prefs.password = passInput.text.toString().ifEmpty { "admin" }
                Prefs.autoLogin = sw.isOn()
                RouterApi.configure(Prefs.routerUrl)
                urlLabel.text = Prefs.routerUrl
                injectedCount = 0
                toast("ذخیره شد — در حال بارگذاری پنل")
                web.loadUrl(Prefs.routerUrl)
            }
        )
        content.addView(creds)
        content.addView(vspace(14))

        content.addView(sectionHeader("دسترسی‌های سریع پنل"))
        val shortcuts = glassCard(24f, 14f, Palette.ACCENT_2)
        val pages = listOf(
            "صفحه وضعیت" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=status&var:page=devstatus",
            "لیست DHCP" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=stats&var:page=dhcpclients",
            "تنظیمات وای‌فای" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=setup&var:page=wlan_config",
            "فیلتر MAC" to "/cgi-bin/webproc?getpage=html/index.html&errorpage=html/main.html&var:menu=advanced&var:page=fwmacfilter"
        )
        for ((title, path) in pages) {
            val r = row { }
            r.setPadding(0, context.dp(7f), 0, context.dp(7f))
            r.addView(label(title, 12.5f, Palette.INK, true, Gravity.START))
            r.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            val go = label("باز کردن", 11.5f, Palette.ACCENT, true, Gravity.END)
            go.setPadding(context.dp(8f), 0, 0, 0)
            go.setOnClickListener {
                injectedCount = 0
                web.loadUrl(Prefs.routerUrl + path)
            }
            r.addView(go)
            shortcuts.addView(r)
            shortcuts.addView(hairline())
        }
        content.addView(shortcuts)
    }

    override fun onShow() {
        if (web.url.isNullOrEmpty()) {
            injectedCount = 0
            web.loadUrl(Prefs.routerUrl)
        }
    }

    fun release() {
        try {
            web.stopLoading()
            web.destroy()
        } catch (_: Throwable) {
        }
    }

    /** پر کردن خودکار فرم لاگین مودم و ارسال آن */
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

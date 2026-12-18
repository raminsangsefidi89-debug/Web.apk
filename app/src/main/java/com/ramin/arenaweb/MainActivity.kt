package com.ramin.arenaweb

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Arena Web — WebView حرفه‌ای و سریع به https://arena.ai
 *
 * سرعت:
 *  - HARDWARE layer + DOMStorage + Cache (LOAD_DEFAULT)
 *  - Preconnect به arena.ai همزمان با انیمیشن (ArenaWebApp + PreconnectHelper)
 *  - blockNetworkImage تا پایان لود اولیه، بعد آزاد می‌شود
 *  - فقط androidx.webkit + core-splashscreen (بدون کتابخانه اضافه)
 *  - R8 + shrinkResources در build.gradle.kts
 *
 * لاگین گوگل (راه ۱ + راه ۲):
 *  - راه ۱: حذف نشانه‌های WebView از User-Agent + پاپ‌آپ onCreateWindow با کوکی مشترک
 *  - راه ۲ (پشتیبان): لینک‌های accounts.google.com در Chrome Custom Tab باز می‌شوند
 *    چون گوگل رسماً WebView را بلاک می‌کند (disallowed_useragent).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var offlineLayout: View
    private lateinit var raminSplash: RaminSplashView

    private var popupWebView: WebView? = null
    private var popupDialog: Dialog? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private var pageFinished = false
    private var splashDone = false

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback ?: return@registerForActivityResult
        filePathCallback = null
        var uris: Array<Uri>? = null
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            uris = when {
                data?.data != null -> arrayOf(data.data!!)
                cameraImageUri != null -> arrayOf(cameraImageUri!!)
                else -> null
            }
        }
        cb.onReceiveValue(uris)
        cameraImageUri = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash API اندروید ۱۲+ (core-splashscreen) — باید قبل از setContentView
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Edge-to-edge + نوار وضعیت شفاف + تم تیره
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.parseColor("#0B0B10")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDrawingMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        offlineLayout = findViewById(R.id.offlineLayout)
        raminSplash = findViewById(R.id.raminSplash)

        // Padding برای نوار وضعیت/ناوبری (edge-to-edge)
        val root = findViewById<View>(R.id.root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        setupWebView()
        setupSwipeRefresh()
        setupBackHandler()
        findViewById<Button>(R.id.retryButton).setOnClickListener {
            offlineLayout.visibility = View.GONE
            webView.reload()
        }

        // Preconnect دوباره (در صورت نیاز) + شروع انیمیشن Ramin
        PreconnectHelper.preconnect()
        raminSplash.startAnimation {
            splashDone = true
            // اگر صفحه زودتر آماده شده بود، همین حالا WebView را نشان بده
            if (pageFinished) {
                raminSplash.visibility = View.GONE
            }
        }

        // ذخیره آخرین صفحه + باز شدن مستقیم روی همان
        val lastUrl = prefs.getString(KEY_LAST_URL, null)?.takeIf { it.isNotBlank() }
        val startUrl = lastUrl ?: HOME_URL
        webView.loadUrl(startUrl)
    }

    // ---------- WebView setup (سرعت + راه ۱) ----------

    private fun setupWebView() {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = true
        s.allowContentAccess = true
        s.allowFileAccessFromFileURLs = false
        s.allowUniversalAccessFromFileURLs = false
        s.setSupportMultipleWindows(true) // راه ۱: پاپ‌آپ لاگین
        s.javaScriptCanOpenWindowsAutomatically = true
        s.loadsImagesAutomatically = true
        s.blockNetworkImage = true // تا پایان لود اولیه عقب می‌افتد
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.safeBrowsingEnabled = true
        s.offscreenPreRaster = true
        s.rendererPriorityPolicy = WebSettings.RENDERER_PRIORITY_BOUND
        s.setGeolocationEnabled(true)

        // راه ۱: حذف نشانه‌های WebView از User-Agent تا گوگل بلاک نکند
        s.userAgentString = s.userAgentString
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s"), "")

        // شتاب سخت‌افزاری
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.setBackgroundColor(Color.parseColor("#0B0B10"))

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
            flush()
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                pageFinished = false
                offlineLayout.visibility = View.GONE
                progressBar.visibility = View.VISIBLE
                progressBar.progress = 10
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pageFinished = true
                swipeRefresh.isRefreshing = false
                progressBar.visibility = View.GONE
                // آزادکردن تصاویر بعد از لود اولیه
                webView.settings.blockNetworkImage = false
                // ذخیره آخرین صفحه
                if (url != null && url.startsWith("https://")) {
                    prefs.edit().putString(KEY_LAST_URL, url).apply()
                }
                // قطع فوری انیمیشن Ramin وقتی صفحه آماده شد
                if (!splashDone) {
                    raminSplash.finishNow()
                } else {
                    raminSplash.visibility = View.GONE
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                // فقط خطای فریم اصلی → صفحه آفلاین
                if (request?.isForMainFrame == true) {
                    swipeRefresh.isRefreshing = false
                    progressBar.visibility = View.GONE
                    offlineLayout.visibility = View.VISIBLE
                }
            }

            @Deprecated("API < 23")
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?
            ) {
                super.onReceivedError(view, errorCode, description, failingUrl)
                if (failingUrl == view?.url) {
                    swipeRefresh.isRefreshing = false
                    progressBar.visibility = View.GONE
                    offlineLayout.visibility = View.VISIBLE
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleUrl(url)
            }

            @Deprecated("API < 24")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url == null) return false
                return handleUrl(url)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int): Boolean {
                if (newProgress < 100) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
                return super.onProgressChanged(view, newProgress)
            }

            // راه ۱: پاپ‌آپ لاگین — WebView دوم داخل Dialog با کوکی مشترک
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                val popup = WebView(this@MainActivity).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.userAgentString = webView.settings.userAgentString
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                }
                popup.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView?) {
                        closePopup()
                    }
                }
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        // اگر پاپ‌آپ به صفحه اصلی برگشت، ببند
                        if (url.contains("arena.ai") && !url.contains("accounts.google.com")) {
                            closePopup()
                            webView.loadUrl(url)
                            return true
                        }
                        return false
                    }
                }

                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = popup
                resultMsg?.sendToTarget()

                val dialog = Dialog(this@MainActivity).apply {
                    setContentView(FrameLayout(this@MainActivity).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        addView(popup, ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        ))
                    })
                    window?.setLayout(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT
                    )
                    setOnDismissListener { popup.destroy() }
                    show()
                }
                popupWebView = popup
                popupDialog = dialog
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                closePopup()
            }

            // آپلود فایل + دوربین
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback = filePathCallback
                val acceptType = fileChooserParams?.acceptType
                val isCapture = fileChooserParams?.isCaptureEnabled == true

                val cameraIntent = if (isCapture || acceptType?.startsWith("image") == true) {
                    createCameraIntent()
                } else null

                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (acceptType.isNullOrBlank() || acceptType == "*/*") "*/*" else acceptType
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }

                val chooser = Intent.createChooser(contentIntent, "انتخاب فایل")
                if (cameraIntent != null) {
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))
                }
                try {
                    fileChooserLauncher.launch(chooser)
                } catch (e: Exception) {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = null
                    return false
                }
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                // اجازه دوربین/میکروفون برای WebView (آپلود/ضبط)
                request?.grant(request.resources)
            }
        }
    }

    private fun handleUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host ?: return false

        // راه ۲ (پشتیبان): لاگین گوگل در Custom Tab — چون گوگل WebView را بلاک می‌کند
        if (host.contains("accounts.google.com") || host == "accounts.google.com") {
            openCustomTab(uri)
            return true
        }

        // لینک‌های داخلی arena.ai داخل WebView می‌مانند
        if (host.endsWith("arena.ai")) return false

        // لینک‌های بیرونی در مرورگر / Custom Tab
        if (uri.scheme == "http" || uri.scheme == "https") {
            openCustomTab(uri)
            return true
        }

        // intent://, tel:, mailto: و...
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            // نادیده بگیر
        }
        return true
    }

    private fun openCustomTab(uri: Uri) {
        try {
            val builder = CustomTabsIntent.Builder()
            builder.setToolbarColor(Color.parseColor("#0B0B10"))
            builder.setSecondaryToolbarColor(Color.parseColor("#0B0B10"))
            builder.build().launchUrl(this, uri)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: Exception) {
            }
        }
    }

    private fun closePopup() {
        try {
            popupDialog?.dismiss()
        } catch (_: Exception) {
        }
        popupDialog = null
        popupWebView = null
    }

    private fun createCameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile(
                "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()),
                ".jpg", dir
            )
            cameraImageUri = FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri)
            }
        } catch (e: IOException) {
            null
        }
    }

    private fun setupSwipeRefresh() {
        swipeRefresh.setColorSchemeColors(
            Color.parseColor("#FFD700"),
            Color.parseColor("#FFE9A8"),
            Color.parseColor("#B8860B")
        )
        swipeRefresh.setOnRefreshListener {
            webView.reload()
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    popupDialog?.isShowing == true -> closePopup()
                    offlineLayout.visibility == View.VISIBLE -> {
                        offlineLayout.visibility = View.GONE
                        webView.reload()
                    }
                    webView.canGoBack() -> webView.goBack()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        closePopup()
        try {
            webView.stopLoading()
            webView.destroy()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "arena_web"
        private const val KEY_LAST_URL = "last_url"
        private const val HOME_URL = "https://arena.ai"
    }
}

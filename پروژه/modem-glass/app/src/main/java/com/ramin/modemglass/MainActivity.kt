package com.ramin.modemglass

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.ramin.modemglass.screens.AboutScreen
import com.ramin.modemglass.screens.DevicesScreen
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.screens.HomeScreen
import com.ramin.modemglass.screens.WifiPickerSheet
import com.ramin.modemglass.screens.RouterScreen
import com.ramin.modemglass.screens.ToolsScreen
import com.ramin.modemglass.ui.AuroraView
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.alpha
import com.ramin.modemglass.ui.tapFx
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.typeMedium

private const val NAV_BAR_TINT = 0xFFF8FAFC.toInt()
private const val NAV_ACTIVE_TINT = 0xFF0C1016.toInt()
private const val NAV_ICON_IDLE = 0xFF3B4450.toInt()

class MainActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private lateinit var navBar: LinearLayout
    private val screens = arrayOfNulls<Screen>(5)
    private var selected = 0
    private val navIcons = intArrayOf(
        R.drawable.ic_home, R.drawable.ic_devices, R.drawable.ic_tools,
        R.drawable.ic_router, R.drawable.ic_info
    )
    private val navTitles = arrayOf("Home", "Devices", "Tools", "Panel", "About")
    private val navViews = ArrayList<LinearLayout>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        val root = FrameLayout(this)
        root.layoutDirection = LinearLayout.LAYOUT_DIRECTION_LTR
        root.setBackgroundColor(Palette.CANVAS)
        root.addView(
            AuroraView(this),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        container = FrameLayout(this)
        container.layoutDirection = LinearLayout.LAYOUT_DIRECTION_LTR
        root.addView(
            container,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        buildNav()
        val navLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        navLp.gravity = Gravity.BOTTOM
        navLp.setMargins(dp(12f), 0, dp(12f), dp(14f))
        root.addView(navBar, navLp)

        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            container.setPadding(0, bars.top, 0, 0)
            val lp = navBar.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = bars.bottom + dp(10f)
            navBar.layoutParams = lp
            insets
        }

        requestNotificationPermission()
        com.ramin.modemglass.data.DeviceWatch.ensureChannels(this)
        com.ramin.modemglass.data.DeviceWatch.applyPreference(this)
        com.ramin.modemglass.data.DeviceWatch.runNow(this)
        select(index = screenFromIntent(intent))
        askForModemOnce()
    }

    /** One-time modem choice from the Wi-Fi list; never asked again once saved. */
    private fun askForModemOnce() {
        if (Prefs.modemSsid.isNotEmpty()) return
        WifiPickerSheet.show(this, cancelable = false) {
            screens.forEach { s -> (s as? HomeScreen)?.onShow() }
        }
    }

    private fun buildNav() {
        navBar = LinearLayout(this)
        navBar.orientation = LinearLayout.HORIZONTAL
        navBar.gravity = Gravity.CENTER
        // fully opaque white glass dock: nothing shows through from underneath
        navBar.background = GlassDrawable(this, 30f, 0, false, NAV_BAR_TINT, solidAlpha = 252)
        navBar.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
        navBar.elevation = dp(8f).toFloat()
        navBar.layoutDirection = LinearLayout.LAYOUT_DIRECTION_LTR
        for (i in navIcons.indices) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            item.setPadding(dp(4f), dp(9f), dp(4f), dp(9f))
            item.isClickable = true
            val iv = ImageView(this)
            iv.setImageResource(navIcons[i])
            val s = dp(20f)
            iv.layoutParams = LinearLayout.LayoutParams(s, s)
            item.addView(iv)
            val tv = TextView(this)
            tv.text = navTitles[i]
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 9.5f)
            tv.typeface = android.graphics.Typeface.DEFAULT_BOLD
            tv.includeFontPadding = false
            tv.gravity = Gravity.CENTER
            tv.setPadding(0, dp(4f), 0, 0)
            item.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(3f), 0, dp(3f), 0)
            navBar.addView(item, lp)
            navViews.add(item)
            item.tapFx(scale = 0.93f)
            val index = i
            item.setOnClickListener { select(index) }
        }
    }

    private fun screenFromIntent(intent: Intent?): Int {
        val key = intent?.getStringExtra("screen") ?: return 0
        return when (key) {
            "router", "panel" -> 3
            "devices" -> 1
            "tools" -> 2
            "about" -> 4
            else -> 0
        }
    }

    private fun createScreen(index: Int): Screen = when (index) {
        0 -> HomeScreen(
            this,
            onOpenRouter = { select(3) },
            onOpenDevices = { select(1) },
            onOpenTools = { select(2) },
            onOpenAbout = { select(4) }
        )
        1 -> DevicesScreen(this, onOpenRouter = { select(3) })
        2 -> ToolsScreen(this)
        3 -> RouterScreen(this)
        else -> AboutScreen(this)
    }

    private fun select(index: Int) {
        val i = index.coerceIn(0, 4)
        if (screens[i] == null) {
            val s = createScreen(i)
            screens[i] = s
            container.addView(
                s,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        if (selected != i) {
            screens[selected]?.onHide()
            screens[selected]?.visibility = android.view.View.GONE
        }
        selected = i
        val s = screens[i] ?: return
        s.visibility = android.view.View.VISIBLE
        s.alpha = 0f
        s.translationY = dp(14f).toFloat()
        s.animate().alpha(1f).translationY(0f).setDuration(260)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        s.onShow()
        updateNav()
    }

    private fun updateNav() {
        for (i in navViews.indices) {
            val item = navViews[i]
            val iv = item.getChildAt(0) as ImageView
            val tv = item.getChildAt(1) as TextView
            val active = i == selected
            if (active) {
                // its own button: solid dark pill on the white dock, centred bold label
                item.background = GlassDrawable(this, 22f, Palette.ACCENT, false, NAV_ACTIVE_TINT, solidAlpha = 255)
                iv.setColorFilter(Palette.INK)
                tv.setTextColor(Palette.INK)
            } else {
                item.background = null
                iv.setColorFilter(NAV_ICON_IDLE)
                tv.setTextColor(NAV_ICON_IDLE)
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ok = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!ok) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        select(screenFromIntent(intent))
    }

    override fun onResume() {
        super.onResume()
        screens[selected]?.onShow()
        // the foreground service is allowed to start here, and keeps the LAN list live
        com.ramin.modemglass.data.DeviceWatch.applyPreference(this)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 42) {
            com.ramin.modemglass.data.DeviceWatch.applyPreference(this)
        }
    }

    override fun onDestroy() {
        for (s in screens) {
            if (s is RouterScreen) s.release()
        }
        super.onDestroy()
    }
}

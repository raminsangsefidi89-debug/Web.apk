package com.ramin.modemglass.screens

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.ramin.modemglass.R
import com.ramin.modemglass.ui.AuroraView
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

/** Base for the secondary glass screens (scanner, backups, actions, settings). */
abstract class GlassActivity : AppCompatActivity() {

    protected val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    protected lateinit var content: LinearLayout
    protected lateinit var headerTitle: TextView
    protected lateinit var headerSub: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var outer: FrameLayout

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

        outer = FrameLayout(this)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))

        val col = column { }
        col.layoutParams = FrameLayout.LayoutParams(-1, -1)

        topBar = row {
            background = GlassDrawable(this@GlassActivity, 22f, Palette.ACCENT)
            setPadding(dp(10f), dp(10f), dp(14f), dp(10f))
        }
        val back = ImageView(this)
        back.setImageResource(R.drawable.ic_chevron)
        back.rotation = 180f
        back.setColorFilter(Palette.INK)
        back.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        back.background = GlassDrawable(this, 16f, Palette.ACCENT)
        back.setOnClickListener { finish() }
        topBar.addView(back, LinearLayout.LayoutParams(dp(34f), dp(34f)))
        topBar.addView(hspace(12))
        val titles = column {
            headerTitle = label(title(), 15f, Palette.INK).apply { typeface = typeBold() }
            addView(headerTitle)
            headerSub = label(subtitle(), 10.5f, Palette.INK2)
            addView(headerSub)
        }
        topBar.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topBar, FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP
            setMargins(dp(14f), 0, dp(14f), 0)
        })

        val scroller = NestedScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        content = column { }
        content.setPadding(dp(16f), dp(14f), dp(16f), dp(40f))
        scroller.addView(content)
        col.addView(scroller)
        outer.addView(col)

        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val lp = topBar.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = bars.top + dp(10f)
            topBar.layoutParams = lp
            content.setPadding(dp(16f), dp(74f), dp(16f), bars.bottom + dp(30f))
            insets
        }

        build()
    }

    protected val context: Context get() = this

    protected fun toast(msg: String) {
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
    }

    protected fun dp(v: Float): Int = dpPx(v)
    protected fun dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun dpPx(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        uiScope.cancel()
        super.onDestroy()
    }

    protected open fun title(): String = "DL2640"
    protected open fun subtitle(): String = ""
    protected abstract fun build()
}

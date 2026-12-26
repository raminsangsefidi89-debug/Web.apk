package com.ramin.modemglass.ui

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.widget.NestedScrollView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** پایه‌ی صفحه‌ها: اسکرول عمودی + مدیریت کوروتین‌ها */
abstract class Screen(context: Context) : FrameLayout(context) {

    protected val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = ArrayList<Job>()

    protected val scroller = NestedScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
    }
    protected val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(context.dp(16f), context.dp(10f), context.dp(16f), context.dp(96f))
    }

    init {
        addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        scroller.addView(content)
    }

    /** density helpers as members so nested lambdas can call them directly */
    protected fun dp(v: Float): Int = context.dp(v)
    protected fun dpf(v: Float): Float = context.dpf(v)

    protected fun launchJob(block: suspend CoroutineScope.() -> Unit) {
        jobs.add(uiScope.launch { block() })
    }

    protected suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    open fun onShow() {}
    open fun onHide() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    protected fun toast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    protected fun copyToClipboard(label: String, value: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, value))
            toast("Copied: $value")
        } catch (_: Throwable) {
            toast("Could not copy")
        }
    }
}

/** برگه‌ی پایین (bottom sheet) بدون نیاز به Material */
object Sheets {

    /**
     * Glass bottom sheet. The window gets a solid dark scrim so nothing behind it
     * (page, bottom bar, 3D view) stays visible or clickable through the sheet.
     */
    fun show(context: Context, content: View): Dialog {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = FrameLayout(context)
        root.setBackgroundColor(0xF205070A.toInt())

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassDrawable(context, 26f, Palette.ACCENT)
            setPadding(context.dp(18f), context.dp(16f), context.dp(18f), context.dp(20f))
        }
        card.addView(content)

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.gravity = Gravity.BOTTOM
        lp.setMargins(context.dp(10f), context.dp(40f), context.dp(10f), context.dp(104f))
        root.addView(card, lp)

        val grabber = View(context).apply {
            background = roundedBg(0x66FFFFFF, 2f)
            layoutParams = FrameLayout.LayoutParams(context.dp(44f), context.dp(4f)).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = context.dp(18f)
            }
        }
        root.addView(grabber)

        root.isClickable = true
        root.setOnClickListener { dialog.dismiss() }
        card.isClickable = true

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.25f)
            attributes?.windowAnimations = 0
        }
        dialog.show()

        // slide up entrance
        card.translationY = context.dpf(80f)
        card.alpha = 0f
        card.animate().translationY(0f).alpha(1f).setDuration(240)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        return dialog
    }
}

/** آواتار دایره‌ای داخل قاب شیشه‌ای */
class AvatarView(context: Context, private val bitmap: Bitmap?) : View(context) {

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(2f)
        color = Color.WHITE.alpha(200)
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(1f)
        color = Palette.ACCENT.alpha(120)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(6f)
        color = Palette.ACCENT.alpha(30)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) / 2f - context.dpf(6f)
        canvas.drawCircle(cx, cy, radius + context.dpf(4f), ringPaint)
        val bmp = bitmap
        if (bmp != null) {
            canvas.save()
            val path = android.graphics.Path().apply { addCircle(cx, cy, radius, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = (radius * 2f) / minOf(bmp.width, bmp.height).toFloat()
            val m = android.graphics.Matrix()
            m.setScale(scale, scale)
            m.postTranslate(cx - bmp.width * scale / 2f, cy - bmp.height * scale / 2f)
            shader.setLocalMatrix(m)
            imagePaint.shader = shader
            canvas.drawCircle(cx, cy, radius, imagePaint)
            canvas.restore()
        } else {
            imagePaint.shader = null
            imagePaint.color = 0x22FFFFFF
            canvas.drawCircle(cx, cy, radius, imagePaint)
        }
        canvas.drawCircle(cx, cy, radius, rimPaint)
        canvas.drawCircle(cx, cy, radius - context.dpf(3f), innerPaint)
    }
}

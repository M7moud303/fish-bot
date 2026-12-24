package com.iosfeel

/**
 * IosFullSystemComplete.kt — الملف الكامل والشامل لكل نظام الآيفون (18 وحدة في ملف واحد)
 * لا يحتاج أي مكتبات خارجية (minSdk 26+).
 *
 * المحتويات:
 *  1. Colors (Dark & Light + Glass + Gold)
 *  2. Typography & Tabular Numbers
 *  3. Motion, Spring Physics & Haptics
 *  4. Edge-to-Edge Transparent System Bars
 *  5. Squircle Continuous-Corner Drawable
 *  6. Gyro / Accelerometer Specular Highlight
 *  7. Dynamic Island Floating Capsule
 *  8. Glass Bottom Sheet Dialog (Grabber + Blur)
 *  9. Floating Glass Context Menu
 *  10. 5-Layer Liquid Glass Engine
 *  11. Floating Water Bubbles View
 *  12. Pro Frosted Blur Glass View
 *  13. iOS Water Blur Controls
 *  14. iOS Liquid Glass Controls
 *  15. Liquid Glass Controls Kit
 *  16. Gesture System 303 — Models
 *  17. Gesture System 303 — Engine
 *  18. Gesture System 303 — Recorder View
 */

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

// ===========================================================================
// 1. Colors (Dark & Light + Glass + Gold)
// ===========================================================================

/**
 * ألوان نظام الآيفون الرسمية (Dark & Light) + طبقات الزجاج المائي + اللمسة الذهبية.
 */
object IosColors {

    // Accents (Dark / Light)
    val BLUE_DARK = Color.parseColor("#0A84FF")
    val BLUE_LIGHT = Color.parseColor("#007AFF")
    val GREEN_DARK = Color.parseColor("#30D158")
    val GREEN_LIGHT = Color.parseColor("#34C759")
    val RED_DARK = Color.parseColor("#FF453A")
    val RED_LIGHT = Color.parseColor("#FF3B30")
    val YELLOW_DARK = Color.parseColor("#FFD60A")
    val YELLOW_LIGHT = Color.parseColor("#FFCC00")
    val ORANGE_DARK = Color.parseColor("#FF9F0A")
    val ORANGE_LIGHT = Color.parseColor("#FF9500")
    val CYAN_DARK = Color.parseColor("#64D2FF")
    val CYAN_LIGHT = Color.parseColor("#32ADE6")
    val PURPLE_DARK = Color.parseColor("#BF5AF2")
    val GOLD_ACCENT = Color.parseColor("#D4AF37")

    // Dark Mode Surfaces & Text
    val BG_DARK = Color.parseColor("#000000")
    val CARD_DARK = Color.parseColor("#1C1C1E")
    val ELEVATED_DARK = Color.parseColor("#2C2C2E")
    val TEXT_PRIMARY_DARK = Color.parseColor("#FFFFFF")
    val TEXT_SECONDARY_DARK = Color.parseColor("#99EBEBF5")
    val TEXT_TERTIARY_DARK = Color.parseColor("#4DEBEBF5")
    val SEPARATOR_DARK = Color.parseColor("#3DFFFFFF")

    // Light Mode Surfaces & Text
    val BG_LIGHT = Color.parseColor("#F2F2F7")
    val CARD_LIGHT = Color.parseColor("#FFFFFF")
    val ELEVATED_LIGHT = Color.parseColor("#E5E5EA")
    val TEXT_PRIMARY_LIGHT = Color.parseColor("#000000")
    val TEXT_SECONDARY_LIGHT = Color.parseColor("#993C3C43")
    val TEXT_TERTIARY_LIGHT = Color.parseColor("#4D3C3C43")
    val SEPARATOR_LIGHT = Color.parseColor("#263C3C43")

    // Liquid Glass Tints & Specular Highlights
    val GLASS_ULTRA_THIN = Color.parseColor("#1F1C202A")
    val GLASS_REGULAR = Color.parseColor("#781C202A")
    val GLASS_THICK = Color.parseColor("#B81C202A")
    val GLASS_LIGHT_FROST = Color.parseColor("#99FFFFFF")
    val GLASS_STROKE_TOP = Color.parseColor("#8FFFFFFF")
    val GLASS_STROKE_BOTTOM = Color.parseColor("#24FFFFFF")

    fun isDarkMode(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun background(context: Context) = if (isDarkMode(context)) BG_DARK else BG_LIGHT
    fun card(context: Context) = if (isDarkMode(context)) CARD_DARK else CARD_LIGHT
    fun elevated(context: Context) = if (isDarkMode(context)) ELEVATED_DARK else ELEVATED_LIGHT
    fun textPrimary(context: Context) = if (isDarkMode(context)) TEXT_PRIMARY_DARK else TEXT_PRIMARY_LIGHT
    fun textSecondary(context: Context) = if (isDarkMode(context)) TEXT_SECONDARY_DARK else TEXT_SECONDARY_LIGHT
    fun blue(context: Context) = if (isDarkMode(context)) BLUE_DARK else BLUE_LIGHT
    fun green(context: Context) = if (isDarkMode(context)) GREEN_DARK else GREEN_LIGHT
    fun red(context: Context) = if (isDarkMode(context)) RED_DARK else RED_LIGHT
}

// ===========================================================================
// 2. Typography & Tabular Numbers
// ===========================================================================

/**
 * تنسيق نصوص قريب من SF Pro في الآيفون:
 * - Tracking مضيّق للعناوين الكبيرة
 * - أرقام ثابتة العرض (Tabular Nums) للعدادات والـ FPS عشان ما ترقصش
 */
object IosTypography {

    /**
     * Spec §5, verbatim: six styles and nothing else. Every text in the app is one of these, so a
     * screen can never drift into a seventh size that nobody chose.
     */
    enum class Style(
        val sp: Float,
        val lineHeightSp: Float,
        val weight: Int,
        val letterSpacing: Float,
        val tabular: Boolean = false
    ) {
        LARGE_TITLE(30f, 36f, 700, -0.03f),
        TITLE(20f, 26f, 600, -0.02f),
        KPI_NUMBER(24f, 28f, 700, -0.02f, tabular = true),
        HEADLINE(16f, 21f, 600, -0.01f),
        BODY(15f, 20f, 400, -0.005f),
        CAPTION(12f, 16f, 500, 0.01f)
    }

    private val faces = HashMap<Int, Typeface>()

    /**
     * 700 is Roboto Bold, 600 is Roboto Medium: two distinct faces, so a Title is visibly lighter
     * than a Large Title. The numeric-weight overload is not in the stub this project compiles
     * against, so the two named families stand in for it.
     */
    private fun face(weight: Int): Typeface = faces.getOrPut(weight) {
        when {
            weight >= 700 -> Typeface.create("sans-serif", Typeface.BOLD)
            weight >= 500 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }

    /** Size, weight, tracking and line height in one call: a text view is styled once, here. */
    fun apply(tv: TextView, style: Style, tabularNumbers: Boolean = false) {
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.sp)
        tv.letterSpacing = style.letterSpacing
        tv.typeface = face(style.weight)
        if (Build.VERSION.SDK_INT >= 28) {
            val d = tv.resources.displayMetrics.scaledDensity
            tv.lineHeight = (style.lineHeightSp * d).toInt()
        }
        if (tabularNumbers || style.tabular) {
            tv.fontFeatureSettings = "tnum"
        }
    }

    /** A styled text view, so a caller never has to remember to call apply(). */
    fun view(context: android.content.Context, style: Style, text: CharSequence = ""): TextView =
        TextView(context).apply {
            setText(text)
            apply(this, style)
        }

    /** دالة سريعة لأرقام الـ FPS والمؤقتات والعدادات الحية */
    fun enableTabularNumbers(vararg views: TextView) {
        views.forEach { it.fontFeatureSettings = "tnum" }
    }
}

// ===========================================================================
// 3. Motion, Spring Physics & Haptics
// ===========================================================================

/**
 * اهتزازات ناعمة زي Taptic Engine في الآيفون (آمنة من API 26 لحد 34+).
 */
object IosHaptics {
    fun tick(view: View) {
        view.performHapticFeedback(
            HapticFeedbackConstants.CLOCK_TICK,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
    }

    fun confirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    fun reject(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }

    fun softImpact(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}

/**
 * تأثيرات الحركة الفيزيائية (Spring Scale بدون Ripple + Overscroll Bounce).
 */
object IosMotion {

    /**
     * يحوّل أي زرار أو كارت لإحساس ضغطة الآيفون:
     * يصغر سنة ناعمة عند اللمس ويرتد بسبرينج عند الإفلات.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun applyPressEffect(
        view: View,
        pressedScale: Float = 0.97f,
        pressedAlpha: Float = 0.90f,
        enableHaptic: Boolean = true,
        onTap: (() -> Unit)? = null
    ) {
        val springBack = OvershootInterpolator(1.25f)
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .alpha(pressedAlpha)
                        .setDuration(90L)
                        .setInterpolator(null)
                        .start()
                    if (enableHaptic) IosHaptics.softImpact(v)
                    // Observe only: returning true here eats the gesture, and the long-press menu
                    // never fires. The view keeps its own click and long-press handling.
                    false
                }
                MotionEvent.ACTION_UP -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(230L)
                        .setInterpolator(springBack)
                        .start()
                    val inside = event.x in 0f..v.width.toFloat() && event.y in 0f..v.height.toFloat()
                    if (inside) onTap?.invoke()
                    false
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(200L)
                        .setInterpolator(springBack)
                        .start()
                    false
                }
                else -> false
            }
        }
    }

    /**
     * مطاطية (Rubber-Band Bounce) في أعلى وأسفل أي ScrollView زي الآيفون.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun applyBounceOverscroll(
        scrollView: ScrollView,
        maxPullPx: Float = 140f,
        resistance: Float = 0.36f
    ) {
        scrollView.overScrollMode = View.OVER_SCROLL_NEVER
        var startY = 0f
        var dragging = false

        scrollView.setOnTouchListener { v, event ->
            val sv = v as ScrollView
            val content = sv.getChildAt(0) ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val atTop = !sv.canScrollVertically(-1)
                    val atBottom = !sv.canScrollVertically(1)
                    if (!dragging && (atTop || atBottom)) {
                        startY = event.rawY
                        dragging = true
                    }
                    if (dragging) {
                        val delta = event.rawY - startY
                        val pull = (delta * resistance).coerceIn(-maxPullPx, maxPullPx)
                        if ((atTop && delta > 0f) || (atBottom && delta < 0f)) {
                            content.translationY = pull
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    if (abs(content.translationY) > 0.5f) {
                        content.animate()
                            .translationY(0f)
                            .setDuration(320L)
                            .setInterpolator(OvershootInterpolator(0.9f))
                            .start()
                    }
                }
            }
            false
        }
    }
}

// ===========================================================================
// 4. Edge-to-Edge Transparent System Bars
// ===========================================================================

/**
 * تفعيل Edge-to-Edge زي الآيفون (المحتوى يعدّي ورا الـ Status/Nav Bar بشفافية).
 * مهم: لازم تتنادى بعد setContentView() مش قبلها لتجنّب كراش أندرويد!
 */
object IosEdgeToEdge {

    fun enable(
        activity: Activity,
        rootView: View,
        darkStatusIcons: Boolean = false,
        applyTopBottomPadding: Boolean = true
    ) {
        val window = activity.window
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                val flag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (darkStatusIcons) flag else 0, flag)
            }
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
            )
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (darkStatusIcons) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }

        if (applyTopBottomPadding) {
            rootView.setOnApplyWindowInsetsListener { v, insets ->
                val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(android.view.WindowInsets.Type.systemBars()).top
                } else {
                    @Suppress("DEPRECATION") insets.systemWindowInsetTop
                }
                val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom
                } else {
                    @Suppress("DEPRECATION") insets.systemWindowInsetBottom
                }
                v.setPadding(v.paddingLeft, top, v.paddingRight, bottom)
                insets
            }
            rootView.requestApplyInsets()
        }
    }
}

// ===========================================================================
// 5. Squircle Continuous-Corner Drawable
// ===========================================================================

/**
 * Drawable بانحناءات متصلة زي الآيفون (Superellipse / Squircle)
 * مع طبقة إزاز شفاف + لمعة حواف قابلة للتحريك (Gyro / Touch).
 */
class SquircleDrawable(
    var fillColor: Int = Color.argb(120, 28, 32, 42),
    var strokeTopColor: Int = Color.argb(145, 255, 255, 255),
    var strokeBottomColor: Int = Color.argb(35, 255, 255, 255),
    var strokeWidthPx: Float = 2f,
    /** نسبة الانحناء: 2f = بيضاوي، 4f–5f = Squircle آيفون ناعم */
    var curvature: Float = 4.6f,
    /** مكان اللمعة النسبي (-1..1) بيتغير من الـ Gyro أو اللمس */
    var highlightBiasX: Float = -0.35f,
    var highlightBiasY: Float = -0.65f,
    var highlightColor: Int = Color.argb(72, 255, 255, 255)
) : Drawable() {

    private val path = Path()
    private val rectF = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(
            bounds.left + strokeWidthPx,
            bounds.top + strokeWidthPx,
            bounds.right - strokeWidthPx,
            bounds.bottom - strokeWidthPx
        )
        rebuildSquirclePath()
        rebuildShaders()
    }

    fun setHighlightBias(x: Float, y: Float) {
        val nx = x.coerceIn(-1f, 1f)
        val ny = y.coerceIn(-1f, 1f)
        if (abs(nx - highlightBiasX) < 0.005f && abs(ny - highlightBiasY) < 0.005f) return
        highlightBiasX = nx
        highlightBiasY = ny
        rebuildShaders()
        invalidateSelf()
    }

    private fun rebuildSquirclePath() {
        path.reset()
        val w = rectF.width()
        val h = rectF.height()
        if (w <= 0f || h <= 0f) return

        val cx = rectF.centerX()
        val cy = rectF.centerY()
        val rx = w / 2f
        val ry = h / 2f
        val n = curvature.coerceIn(2f, 8f)
        val exp = 2.0 / n
        val steps = 96

        for (i in 0..steps) {
            val theta = (i.toDouble() / steps) * (Math.PI * 2.0)
            val ct = cos(theta)
            val st = sin(theta)
            val x = cx + (Math.signum(ct) * abs(ct).pow(exp) * rx).toFloat()
            val y = cy + (Math.signum(st) * abs(st).pow(exp) * ry).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun rebuildShaders() {
        val w = rectF.width()
        val h = rectF.height()
        if (w <= 0f || h <= 0f) return

        val hx = rectF.centerX() + highlightBiasX * (w * 0.42f)
        val hy = rectF.centerY() + highlightBiasY * (h * 0.42f)
        val radius = min(w, h) * 0.95f

        specularPaint.shader = RadialGradient(
            hx, hy, radius.coerceAtLeast(1f),
            intArrayOf(highlightColor, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )

        strokePaint.strokeWidth = strokeWidthPx
        strokePaint.shader = LinearGradient(
            rectF.left, rectF.top,
            rectF.right, rectF.bottom,
            intArrayOf(strokeTopColor, strokeBottomColor, strokeTopColor and 0x55FFFFFF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        fillPaint.color = fillColor
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, specularPaint)
        if (strokeWidthPx > 0f) {
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        specularPaint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        specularPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// ===========================================================================
// 6. Gyro / Accelerometer Specular Highlight
// ===========================================================================

/**
 * يحرّك لمعة الزجاج (Specular Highlight) على كل SquircleDrawable
 * لما تميّل الموبايل يمين/شمال أو فوق/تحت.
 */
class GyroSpecularController(context: Context) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val targets = ArrayList<SquircleDrawable>()
    private var smoothX = -0.35f
    private var smoothY = -0.65f
    private var running = false

    fun attach(vararg drawables: SquircleDrawable) {
        drawables.forEach { if (!targets.contains(it)) targets.add(it) }
    }

    fun start() {
        if (running || accelerometer == null) return
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        running = true
    }

    fun stop() {
        if (!running) return
        sensorManager.unregisterListener(this)
        running = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || targets.isEmpty()) return
        val rawX = (-event.values[0] / 6.5f).coerceIn(-1f, 1f)
        val rawY = ((event.values[1] - 4.5f) / 6.5f).coerceIn(-1f, 1f)
        // Low-pass filter لحركة ناعمة زي المية
        smoothX += (rawX - smoothX) * 0.14f
        smoothY += (rawY - smoothY) * 0.14f
        for (d in targets) {
            d.setHighlightBias(smoothX, smoothY)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

// ===========================================================================
// 7. Dynamic Island Floating Capsule
// ===========================================================================

/**
 * كبسولة Dynamic Island عائمة أعلى الشاشة.
 * تتحول بسلاسة بين وضع مدمج (نقطة + نص قصير) ووضع موسّع لعرض تفاصيل الحالة.
 */
class DynamicIslandView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val bgDrawable = SquircleDrawable(
        fillColor = Color.argb(232, 12, 14, 18),
        strokeTopColor = Color.argb(120, 255, 255, 255),
        strokeBottomColor = Color.argb(35, 255, 255, 255),
        strokeWidthPx = dp(1).toFloat(),
        curvature = 4.8f,
        highlightColor = Color.argb(50, 255, 255, 255)
    )

    private val dotView = View(context)
    private val titleView = TextView(context)
    private val detailView = TextView(context)
    private var expanded = false

    init {
        background = bgDrawable
        elevation = dp(10).toFloat()
        setPadding(dp(14), dp(8), dp(14), dp(8))

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dotView.layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
            marginEnd = dp(8)
        }
        dotView.background = SquircleDrawable(
            fillColor = Color.parseColor("#34C759"),
            strokeWidthPx = 0f,
            curvature = 2f,
            highlightColor = Color.TRANSPARENT
        )

        titleView.setTextColor(Color.WHITE)
        titleView.text = "جاهز"
        IosTypography.apply(titleView, IosTypography.Style.CAPTION, tabularNumbers = true)

        detailView.setTextColor(Color.argb(190, 255, 255, 255))
        detailView.visibility = View.GONE
        detailView.setPadding(0, dp(4), 0, 0)
        IosTypography.apply(detailView, IosTypography.Style.CAPTION, tabularNumbers = true)

        topRow.addView(dotView)
        topRow.addView(titleView)
        container.addView(topRow)
        container.addView(detailView)

        addView(container, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        IosMotion.applyPressEffect(this, pressedScale = 0.94f) {
            toggleExpanded()
        }
    }

    fun updateStatus(title: String, detail: String = "", dotColor: Int = Color.parseColor("#34C759")) {
        titleView.text = title
        detailView.text = detail
        (dotView.background as? SquircleDrawable)?.let {
            it.fillColor = dotColor
            it.invalidateSelf()
        }
    }

    fun toggleExpanded(forceState: Boolean? = null) {
        expanded = forceState ?: !expanded
        detailView.visibility = if (expanded && detailView.text.isNotEmpty()) View.VISIBLE else View.GONE
        val scale = if (expanded) 1.08f else 1f
        animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(260L)
            .setInterpolator(OvershootInterpolator(1.15f))
            .start()
        IosHaptics.tick(this)
    }

    fun getGlassDrawable(): SquircleDrawable = bgDrawable

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

// ===========================================================================
// 8. Glass Bottom Sheet Dialog (Grabber + Blur)
// ===========================================================================

/**
 * Bottom Sheet زجاجي بطابع الآيفون مع مقبض سحب (Grabber) + سحب لإغلاقه
 * + Blur للخلفية على Android 12+.
 */
class IosBottomSheetDialog(context: Context) : Dialog(context) {

    private val card = LinearLayout(context)
    private val sheetBg = SquircleDrawable(
        fillColor = Color.argb(215, 22, 26, 34),
        strokeTopColor = Color.argb(130, 255, 255, 255),
        strokeBottomColor = Color.argb(30, 255, 255, 255),
        strokeWidthPx = dp(1).toFloat(),
        curvature = 5.0f
    )

    init {
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.BOTTOM)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.45f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.apply { blurBehindRadius = 42 }
            }
        }

        card.orientation = LinearLayout.VERTICAL
        card.background = sheetBg
        card.setPadding(dp(18), dp(10), dp(18), dp(22))

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(dp(10), 0, dp(10), dp(10))
        }
        card.layoutParams = params

        // Grabber Handle
        val grabber = View(context).apply {
            background = SquircleDrawable(
                fillColor = Color.argb(120, 255, 255, 255),
                strokeWidthPx = 0f,
                curvature = 2f,
                highlightColor = Color.TRANSPARENT
            )
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        }
        card.addView(grabber)
        setupDragToDismiss(card)
        super.setContentView(card)
    }

    override fun setContentView(view: View) {
        card.addView(view)
    }

    override fun show() {
        super.show()
        card.translationY = dp(260).toFloat()
        card.alpha = 0f
        card.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(300L)
            .setInterpolator(OvershootInterpolator(0.8f))
            .start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragToDismiss(target: View) {
        var downY = 0f
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - downY).coerceAtLeast(0f)
                    v.translationY = dy
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (v.translationY > dp(110)) {
                        IosHaptics.tick(v)
                        dismiss()
                    } else {
                        v.animate()
                            .translationY(0f)
                            .setDuration(240L)
                            .setInterpolator(OvershootInterpolator(1.0f))
                            .start()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}

// ===========================================================================
// 9. Floating Glass Context Menu
// ===========================================================================

/**
 * قائمة Context Menu زجاجية عائمة بالضغط المطوّل زي الآيفون.
 */
object IosContextMenu {

    data class Item(
        val label: String,
        val destructive: Boolean = false,
        val onClick: () -> Unit
    )

    fun attach(anchor: View, items: List<Item>) {
        anchor.setOnLongClickListener {
            IosHaptics.confirm(anchor)
            show(anchor, items)
            true
        }
    }

    fun show(anchor: View, items: List<Item>) {
        val ctx = anchor.context
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val menu = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = SquircleDrawable(
                fillColor = Color.argb(228, 28, 32, 42),
                strokeTopColor = Color.argb(140, 255, 255, 255),
                strokeBottomColor = Color.argb(35, 255, 255, 255),
                strokeWidthPx = d,
                curvature = 4.6f
            )
            setPadding(dp(6), dp(6), dp(6), dp(6))
            elevation = dp(14).toFloat()
        }

        val popup = PopupWindow(
            menu,
            dp(205),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(null)
            isOutsideTouchable = true
        }

        items.forEachIndexed { idx, item ->
            val row = TextView(ctx).apply {
                text = item.label
                setTextColor(if (item.destructive) Color.parseColor("#FF453A") else Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(11))
                IosTypography.apply(this, IosTypography.Style.BODY)
            }
            IosMotion.applyPressEffect(row, pressedScale = 0.96f) {
                popup.dismiss()
                item.onClick()
            }
            menu.addView(row)
            if (idx < items.lastIndex) {
                val divider = View(ctx).apply {
                    setBackgroundColor(Color.argb(40, 255, 255, 255))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1
                    ).apply {
                        setMargins(dp(10), 0, dp(10), 0)
                    }
                }
                menu.addView(divider)
            }
        }

        // Lift effect on anchor
        anchor.animate().scaleX(1.04f).scaleY(1.04f).setDuration(160L).start()
        popup.setOnDismissListener {
            anchor.animate().scaleX(1f).scaleY(1f).setDuration(200L).start()
        }

        menu.scaleX = 0.85f
        menu.scaleY = 0.85f
        menu.alpha = 0f
        popup.showAsDropDown(anchor, 0, dp(8))
        menu.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.2f))
            .start()
    }
}

// ===========================================================================
// 10. 5-Layer Liquid Glass Engine
// ===========================================================================

/**
 * Complete 5-Layer iPhone Liquid Glass Engine (zero external libraries):
 *  1. Glassmorphism  - sculpted translucent frosted glass body
 *  2. Blur           - real RenderEffect blur + vibrancy saturation (API 31+)
 *  3. Refraction     - chromatic aqua/gold prismatic inner edge bend
 *  4. Highlights     - crisp top specular arc + bottom caustic bounce light
 *  5. Transparency   - smart alpha so underlying colors tint the glass naturally
 */
class IosLiquidGlassCard(
    context: Context,
    private val cornerRadiusPx: Float = 72f,
    private val tintColor: Int = Color.WHITE,
    private val tintAlpha: Int = 34
) : FrameLayout(context) {

    private val surface = FiveLayerGlassOverlay(context, cornerRadiusPx, tintColor, tintAlpha)

    init {
        clipChildren = false
        clipToPadding = false
        addView(surface, LayoutParams(-1, -1))
    }

    /**
     * Moves the specular highlight softly toward the user's finger for real optical depth.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                surface.setLightSpot(event.x / width.coerceAtLeast(1), event.y / height.coerceAtLeast(1))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                surface.setLightSpot(0.28f, 0.14f)
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        /**
         * Layer 2: Applies real hardware Gaussian Blur + 1.4x vibrancy saturation boost
         * to any backdrop View behind the glass cards (Android 12+ / API 31+).
         */
        fun applyBackdropBlur(backdropView: View, blurRadiusPx: Float = 28f, saturation: Float = 1.4f) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val r = renderBlurRadius(blurRadiusPx)
                val blur = RenderEffect.createBlurEffect(r, r, Shader.TileMode.MIRROR)
                val sat = ColorMatrix().apply { setSaturation(saturation) }
                val vibrancy = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(sat))
                backdropView.setRenderEffect(RenderEffect.createChainEffect(blur, vibrancy))
            }
        }
    }
}

private class FiveLayerGlassOverlay(
    context: Context,
    private val radius: Float,
    private val tintColor: Int,
    private val tintAlpha: Int
) : View(context) {

    private var lightX = 0.28f
    private var lightY = 0.14f

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val refractionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
    }

    fun setLightSpot(nx: Float, ny: Float) {
        lightX = nx.coerceIn(0.05f, 0.95f)
        lightY = ny.coerceIn(0.05f, 0.95f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val rect = RectF(1.5f, 1.5f, w - 1.5f, h - 1.5f)

        val r = Color.red(tintColor)
        val g = Color.green(tintColor)
        val b = Color.blue(tintColor)

        // Layer 1 & 5: Transparent Glassmorphism body
        bodyPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb((tintAlpha + 22).coerceAtMost(130), r, g, b),
                Color.argb((tintAlpha / 2 + 6).coerceAtMost(90), r, g, b),
                Color.argb((tintAlpha + 12).coerceAtMost(115), r, g, b)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, bodyPaint)

        // Layer 3: Subtle Chromatic Refraction Ring (Aqua -> Transparent -> Soft Gold)
        val innerRect = RectF(3.5f, 3.5f, w - 3.5f, h - 3.5f)
        refractionPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(120, 125, 211, 252), // cool aqua bend
                Color.argb(18, 255, 255, 255),
                Color.argb(115, 232, 196, 124)  // warm 303 gold bend
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, (radius - 2f).coerceAtLeast(8f), (radius - 2f).coerceAtLeast(8f), refractionPaint)

        // Layer 4: Dynamic Specular Highlight + Bottom Caustic Bounce
        highlightPaint.shader = RadialGradient(
            w * lightX, h * lightY, maxOf(w, h) * 0.58f,
            intArrayOf(Color.argb(118, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, highlightPaint)

        // Razor-sharp outer specular edge highlight
        rimPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(215, 255, 255, 255),
                Color.argb(58, 255, 255, 255),
                Color.argb(135, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, rimPaint)

        bodyPaint.shader = null
        refractionPaint.shader = null
        highlightPaint.shader = null
        rimPaint.shader = null
    }
}

// ===========================================================================
// 11. Floating Water Bubbles View
// ===========================================================================

/**
 * Lightweight 60fps floating watery-bubble backdrop for iPhone Liquid Glass UI.
 * Automatically pauses when invisible/detached to keep battery usage near zero.
 */
class FloatingWaterBubblesView(context: Context) : View(context) {

    private data class Bubble(
        var xFrac: Float,
        var yFrac: Float,
        val radiusPx: Float,
        val speedY: Float,
        val driftAmp: Float,
        val phase: Float,
        val tint: Int
    )

    private val bubbles = mutableListOf<Bubble>()
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 255, 255, 255)
    }

    private var lastFrameMs = 0L
    private var animating = false

    init {
        val rnd = Random(303)
        val tints = intArrayOf(
            Color.argb(54, 125, 211, 252), // watery aqua
            Color.argb(46, 232, 196, 124), // 303 soft gold
            Color.argb(42, 255, 255, 255), // clear pearl
            Color.argb(44, 52, 211, 153)   // soft mint
        )
        repeat(10) { i ->
            bubbles.add(
                Bubble(
                    xFrac = rnd.nextFloat(),
                    yFrac = rnd.nextFloat(),
                    radiusPx = rnd.nextFloat() * 68f + 26f,
                    speedY = rnd.nextFloat() * 0.018f + 0.008f,
                    driftAmp = rnd.nextFloat() * 0.03f + 0.01f,
                    phase = rnd.nextFloat() * 6.28f,
                    tint = tints[i % tints.size]
                )
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        animating = false
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) startLoop() else animating = false
    }

    private fun startLoop() {
        if (animating) return
        animating = true
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 64L)) / 1000f
        lastFrameMs = now
        val t = now / 1000f

        for (b in bubbles) {
            b.yFrac -= b.speedY * dt
            if (b.yFrac < -0.15f) {
                b.yFrac = 1.15f
                b.xFrac = Random.nextFloat()
            }
            val cx = (b.xFrac + sin(t + b.phase) * b.driftAmp) * w
            val cy = b.yFrac * h
            val r = b.radiusPx

            // Translucent bubble sphere fill
            bodyPaint.shader = RadialGradient(
                cx - r * 0.30f, cy - r * 0.30f, r * 1.1f,
                intArrayOf(Color.argb(90, 255, 255, 255), b.tint, Color.argb(12, 255, 255, 255)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r, bodyPaint)

            // Delicate liquid rim
            rimPaint.color = Color.argb(105, 255, 255, 255)
            canvas.drawCircle(cx, cy, r, rimPaint)

            // Specular glossy dot near top-left
            canvas.drawCircle(cx - r * 0.36f, cy - r * 0.36f, r * 0.14f, highlightPaint)
        }
        bodyPaint.shader = null

        if (animating) postInvalidateOnAnimation()
    }

    companion object {
        private val bounce = OvershootInterpolator(1.6f)

        /**
         * Attaches playful iPhone bubble spring physics to any floating card or button.
         */
        fun attachBubbleBounce(view: View) {
            view.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN ->
                        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(260L).setInterpolator(bounce).start()
                }
                false
            }
        }
    }
}

// ===========================================================================
// 12. Pro Frosted Blur Glass View
// ===========================================================================

/**
 * Professional Apple-grade Frosted Mist & Blur helper for Android (zero external libs).
 *
 * Features:
 *  - True hardware Gaussian blur via RenderEffect (Android 12+ / API 31+)
 *  - Subtle saturation boost (1.35x) so background colors glow softly through the fog
 *  - Lightweight cached 64x64 anti-banding frosted grain overlay (nearly 0 MB RAM)
 *  - Specular top-edge liquid rim + graceful translucent fallback on Android 8-11
 */
enum class FrostLevel(val blurPx: Float, val tintAlpha: Int, val saturation: Float) {
    ULTRA_THIN(blurPx = 10f, tintAlpha = 28, saturation = 1.25f),
    REGULAR(blurPx = 22f, tintAlpha = 42, saturation = 1.35f),
    THICK(blurPx = 36f, tintAlpha = 60, saturation = 1.45f),
    HEAVY_MIST(blurPx = 52f, tintAlpha = 76, saturation = 1.50f)
}

object ProBlurGlass {

    /**
     * Applies real blurred frosted mist with saturation boost to any background View.
     * Keep text/buttons in a sibling layer ABOVE this view so text stays razor sharp!
     */
    fun applyHardwareFrost(
        targetBackdropView: View,
        level: FrostLevel = FrostLevel.REGULAR
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val r = renderBlurRadius(level.blurPx)
            val blur = RenderEffect.createBlurEffect(r, r, Shader.TileMode.MIRROR)
            val satMatrix = ColorMatrix().apply { setSaturation(level.saturation) }
            val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
            targetBackdropView.setRenderEffect(RenderEffect.createChainEffect(blur, sat))
        }
    }

    /**
     * Wraps crisp foreground content inside a frosted mist glass card with
     * anti-banding micro-grain and double-layered specular rim.
     */
    fun createFrostedCard(
        context: Context,
        level: FrostLevel = FrostLevel.REGULAR,
        cornerRadiusPx: Float = 56f,
        tintRgb: Int = Color.WHITE
    ): FrameLayout {
        val card = FrameLayout(context)
        val surface = FrostSurfaceOverlay(context, level, cornerRadiusPx, tintRgb)
        card.addView(surface, FrameLayout.LayoutParams(-1, -1))
        return card
    }
}

private class FrostSurfaceOverlay(
    context: Context,
    private val level: FrostLevel,
    private val radius: Float,
    private val tintRgb: Int
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = getSharedGrainShader()
        alpha = 18 // ultra-subtle anti-banding frost texture
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val rect = RectF(1f, 1f, w - 1f, h - 1f)

        val r = Color.red(tintRgb)
        val g = Color.green(tintRgb)
        val b = Color.blue(tintRgb)
        val aTop = (level.tintAlpha + 18).coerceIn(0, 140)
        val aBot = (level.tintAlpha + 6).coerceIn(0, 120)

        // 1. Frosted mist vertical gradient
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(aTop, r, g, b),
                Color.argb(level.tintAlpha / 2 + 8, r, g, b),
                Color.argb(aBot, r, g, b)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        // 2. Micro-grain frosted glass overlay (prevents gradient banding)
        canvas.drawRoundRect(rect, radius, radius, grainPaint)

        // 3. Double-tone specular rim (bright liquid top, soft fading bottom)
        rimPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(175, 255, 255, 255),
                Color.argb(42, 255, 255, 255),
                Color.argb(85, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, rimPaint)
        fillPaint.shader = null
        rimPaint.shader = null
    }

    companion object {
        @Volatile
        private var cachedShader: BitmapShader? = null

        private fun getSharedGrainShader(): BitmapShader {
            cachedShader?.let { return it }
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val rnd = Random(303)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val v = rnd.nextInt(180, 256)
                    val a = rnd.nextInt(25, 110)
                    bmp.setPixel(x, y, Color.argb(a, v, v, v))
                }
            }
            return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
                cachedShader = it
            }
        }
    }
}

// ===========================================================================
// 13. iOS Water Blur Controls
// ===========================================================================

/**
 * Watery blurred iPhone-style Liquid Glass controls.
 * Uses native Android 12+ RenderEffect blur for the frosted glass layer
 * while keeping crisp unblurred Arabic text on top (zero external libs).
 */
enum class GestureKind(val key: String, val labelAr: String) {
    TAP("tap", "ضغطة"),
    DOUBLE_TAP("double_tap", "ضغطة مزدوجة"),
    LONG_PRESS("long_press", "ضغطة مطوّلة"),
    SWIPE("swipe", "سحب"),
    DRAG_PATH("drag_path", "مسار متعدد النقاط"),
    PINCH_IN("pinch_in", "تصغير بإصبعين"),
    PINCH_OUT("pinch_out", "تكبير بإصبعين"),
    WAIT("wait", "انتظار");

    companion object {
        /**
         * The kind a stored key names, or null when it names none.
         *
         * This used to fall back to TAP, so a file written by an older version, or a file with one
         * bad key in it, quietly became a stray tap on his account. An unknown kind is now a
         * refusal the caller has to deal with, and the command it came from is dropped.
         */
        fun fromKey(k: String?): GestureKind? = values().firstOrNull { it.key == k }
    }
}

data class GesturePoint(val normX: Float, val normY: Float) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("x", normX.coerceIn(0.01f, 0.99f).toDouble())
        put("y", normY.coerceIn(0.01f, 0.99f).toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject): GesturePoint = GesturePoint(
            normX = o.optDouble("x", 0.5).toFloat().coerceIn(0.01f, 0.99f),
            normY = o.optDouble("y", 0.5).toFloat().coerceIn(0.01f, 0.99f)
        )
    }
}

/**
 * Self-contained, JSON-serializable gesture command saved inside each account's flow.
 */
data class GestureCommand(
    val id: String = "g_" + UUID.randomUUID().toString().take(8),
    val kind: GestureKind,
    val points: List<GesturePoint>,
    val durationMs: Long = 80L,
    val waitAfterMs: Long = 450L,
    val pinchSpan: Float = 0.18f,
    val label: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind.key)
        put("durationMs", durationMs)
        put("waitAfterMs", waitAfterMs)
        put("pinchSpan", pinchSpan.toDouble())
        put("label", label)
        val arr = JSONArray()
        points.forEach { arr.put(it.toJson()) }
        put("points", arr)
    }

    companion object {
        /** The command a stored object describes, or null when its kind is not one this build knows. */
        fun fromJson(o: JSONObject): GestureCommand? {
            val pts = mutableListOf<GesturePoint>()
            val arr = o.optJSONArray("points")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { pts.add(GesturePoint.fromJson(it)) }
                }
            }
            // A command whose kind is not a kind this build knows is not a tap and is not anything
            // else: it is dropped, and the caller logs that it was dropped.
            val kind = GestureKind.fromKey(o.optString("kind")) ?: return null
            return GestureCommand(
                id = o.optString("id", "g_" + UUID.randomUUID().toString().take(8)),
                kind = kind,
                points = pts,
                durationMs = o.optLong("durationMs", 80L).coerceIn(18L, 2500L),
                waitAfterMs = o.optLong("waitAfterMs", 450L).coerceIn(50L, 15000L),
                pinchSpan = o.optDouble("pinchSpan", 0.18).toFloat().coerceIn(0.05f, 0.42f),
                label = o.optString("label", "")
            )
        }
    }
}

// ===========================================================================
// 17. Gesture System 303 — Engine
// ===========================================================================

/**
 * Unified, safety-gated Android Gesture Engine (pure SDK, zero external libs).
 * Supports: TAP, DOUBLE_TAP, LONG_PRESS, SWIPE, DRAG_PATH, PINCH_IN, PINCH_OUT, WAIT.
 */
class GestureEngine(
    private val serviceProvider: () -> AccessibilityService?,
    private val safetyCheck: (cmd: GestureCommand, screenW: Int, screenH: Int) -> Pair<Boolean, String>,
    private val onLog: (category: String, msg: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    val lastCompletedAt = AtomicLong(0L)
    val consecutiveFailures = AtomicInteger(0)

    fun execute(
        cmd: GestureCommand,
        screenW: Int,
        screenH: Int,
        onDone: (success: Boolean, reason: String) -> Unit
    ) {
        if (cmd.kind == GestureKind.WAIT) {
            mainHandler.postDelayed({ onDone(true, "تم الانتظار") }, cmd.durationMs.coerceIn(50L, 15000L))
            return
        }

        // The command is checked before anything is built: a gesture with no points, the wrong
        // number of points for its kind, or coordinates outside the screen is refused here with a
        // reason he can read, instead of failing somewhere inside the gesture builder.
        val invalid = validate(cmd, screenW, screenH)
        if (invalid != null) {
            val msg = "إيماءة غير صالحة (${cmd.kind.labelAr}): $invalid"
            onLog("GESTURE_INVALID", msg)
            onDone(false, msg)
            return
        }

        val (allowed, reason) = safetyCheck(cmd, screenW, screenH)
        if (!allowed) {
            onLog("SAFETY_GATE", "منع إيماءة (${cmd.kind.labelAr}): $reason")
            onDone(false, reason)
            return
        }

        val svc = serviceProvider()
        if (svc == null) {
            consecutiveFailures.incrementAndGet()
            val msg = "خدمة إمكانية الوصول غير متصلة"
            onLog("ACCESSIBILITY", msg)
            onDone(false, msg)
            return
        }

        val gesture = try {
            buildGesture(cmd, screenW, screenH)
        } catch (e: Exception) {
            consecutiveFailures.incrementAndGet()
            val msg = "فشل بناء الإيماءة: ${e.message}"
            onLog("GESTURE_ERROR", msg)
            onDone(false, msg)
            return
        }

        val ok = try {
            svc.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        lastCompletedAt.set(SystemClock.uptimeMillis())
                        consecutiveFailures.set(0)
                        onDone(true, "اكتملت ${cmd.kind.labelAr}")
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        consecutiveFailures.incrementAndGet()
                        val msg = "ألغى النظام الإيماءة (${cmd.kind.labelAr})"
                        onLog("GESTURE_CANCEL", msg)
                        onDone(false, msg)
                    }
                },
                mainHandler
            )
        } catch (e: Exception) {
            onLog("GESTURE_ERROR", "استثناء dispatchGesture: ${e.message}")
            false
        }

        if (!ok) {
            consecutiveFailures.incrementAndGet()
            onDone(false, "رفض النظام إرسال الإيماءة")
        }
    }

    /**
     * Why this command cannot be performed, or null when it can. Every answer names the fault, so
     * the log and the screen say which gesture and what was wrong with it.
     */
    private fun validate(cmd: GestureCommand, w: Int, h: Int): String? {
        if (w <= 0 || h <= 0) return "أبعاد الشاشة غير معروفة ($w×$h)"
        if (cmd.durationMs <= 0L) return "مدة غير صالحة (${cmd.durationMs}ms)"
        val need = when (cmd.kind) {
            GestureKind.TAP, GestureKind.DOUBLE_TAP, GestureKind.LONG_PRESS,
            GestureKind.PINCH_IN, GestureKind.PINCH_OUT -> 1
            GestureKind.SWIPE, GestureKind.DRAG_PATH -> 2
            GestureKind.WAIT -> 0
        }
        if (cmd.points.size < need) return "محتاجة $need نقطة على الأقل، فيها ${cmd.points.size}"
        for (p in cmd.points) {
            if (p.normX !in 0f..1f || p.normY !in 0f..1f) {
                return "نقطة خارج الشاشة (${p.normX}, ${p.normY})"
            }
        }
        if ((cmd.kind == GestureKind.PINCH_IN || cmd.kind == GestureKind.PINCH_OUT) &&
            cmd.pinchSpan <= 0f
        ) {
            return "مسافة القرص غير صالحة (${cmd.pinchSpan})"
        }
        return null
    }

    private fun buildGesture(cmd: GestureCommand, w: Int, h: Int): GestureDescription {
        val builder = GestureDescription.Builder()
        require(cmd.points.isNotEmpty()) { "لا توجد نقاط في الإيماءة" }

        fun px(p: GesturePoint): Pair<Float, Float> =
            (p.normX * w).coerceIn(2f, w - 3f) to (p.normY * h).coerceIn(2f, h - 3f)

        val dur = cmd.durationMs.coerceIn(18L, 2500L)

        when (cmd.kind) {
            GestureKind.TAP -> {
                val (x, y) = px(cmd.points.first())
                val path = Path().apply { moveTo(x, y) }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur.coerceIn(25L, 160L)))
            }

            GestureKind.DOUBLE_TAP -> {
                val (x, y) = px(cmd.points.first())
                val p1 = Path().apply { moveTo(x, y) }
                val p2 = Path().apply { moveTo(x, y) }
                builder.addStroke(GestureDescription.StrokeDescription(p1, 0L, 55L))
                builder.addStroke(GestureDescription.StrokeDescription(p2, 130L, 55L))
            }

            GestureKind.LONG_PRESS -> {
                val (x, y) = px(cmd.points.first())
                val path = Path().apply { moveTo(x, y) }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur.coerceIn(380L, 2500L)))
            }

            GestureKind.SWIPE -> {
                require(cmd.points.size >= 2) { "السحب يحتاج نقطتين على الأقل" }
                val (x1, y1) = px(cmd.points.first())
                val (x2, y2) = px(cmd.points.last())
                val path = Path().apply {
                    moveTo(x1, y1)
                    // Subtle natural curve for smoother game input
                    val mx = (x1 + x2) / 2f
                    val my = (y1 + y2) / 2f - 8f
                    quadTo(mx, my, x2, y2)
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur.coerceIn(100L, 2000L)))
            }

            GestureKind.DRAG_PATH -> {
                require(cmd.points.size >= 2) { "المسار يحتاج نقطتين على الأقل" }
                val path = Path()
                val (sx, sy) = px(cmd.points.first())
                path.moveTo(sx, sy)
                for (i in 1 until cmd.points.size) {
                    val (nx, ny) = px(cmd.points[i])
                    path.lineTo(nx, ny)
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur.coerceIn(180L, 2500L)))
            }

            GestureKind.PINCH_IN, GestureKind.PINCH_OUT -> {
                val (cx, cy) = px(cmd.points.first())
                val half = (cmd.pinchSpan * minOf(w, h) * 0.5f).coerceAtLeast(40f)
                val inner = half * 0.28f
                val leftStart = if (cmd.kind == GestureKind.PINCH_IN) cx - half else cx - inner
                val leftEnd = if (cmd.kind == GestureKind.PINCH_IN) cx - inner else cx - half
                val rightStart = if (cmd.kind == GestureKind.PINCH_IN) cx + half else cx + inner
                val rightEnd = if (cmd.kind == GestureKind.PINCH_IN) cx + inner else cx + half

                val pLeft = Path().apply {
                    moveTo(leftStart.coerceIn(4f, w - 5f), cy)
                    lineTo(leftEnd.coerceIn(4f, w - 5f), cy)
                }
                val pRight = Path().apply {
                    moveTo(rightStart.coerceIn(4f, w - 5f), cy)
                    lineTo(rightEnd.coerceIn(4f, w - 5f), cy)
                }
                val pinchDur = dur.coerceIn(220L, 1400L)
                builder.addStroke(GestureDescription.StrokeDescription(pLeft, 0L, pinchDur))
                builder.addStroke(GestureDescription.StrokeDescription(pRight, 0L, pinchDur))
            }

            GestureKind.WAIT -> Unit
        }
        return builder.build()
    }
}

// ===========================================================================
// 18. Gesture System 303 — Recorder View
// ===========================================================================

/**
 * Interactive liquid-glass gesture recorder pad.
 * Automatically classifies user touch into:
 *   TAP, DOUBLE_TAP, LONG_PRESS, SWIPE, or DRAG_PATH
 * and emits normalized (0..1) GestureCommand ready to save into any flow.
 */
class GestureRecorderView(context: Context) : View(context) {

    var onGestureRecorded: ((GestureCommand) -> Unit)? = null

    /**
     * How long a single tap is held before it is recorded. A second tap inside this window turns
     * the pair into one DOUBLE_TAP; a tap that is never followed is recorded once, as a TAP.
     *
     * Without the hold the first tap was recorded the moment it lifted and the second one was
     * recorded as DOUBLE_TAP as well, so replaying a recorded double tap pressed three times.
     */
    companion object {
        const val DOUBLE_TAP_WINDOW_MS = 340L
        private const val DOUBLE_TAP_MIN_MS = 60L
        private const val DOUBLE_TAP_SLOP = 0.06
    }

    private val trailPoints = mutableListOf<GesturePoint>()
    private val drawPath = Path()
    private var downAt = 0L
    private var lastTapAt = 0L
    private var lastTapPt: GesturePoint? = null

    /** A tap waiting out the double-tap window. At most one, and it is always resolved. */
    private var pendingTap: GestureCommand? = null
    private val flushPending = Runnable { emitPending() }
    // Its own handler, not View.postDelayed: a view that is not attached yet queues its runnables
    // until it is, and a held tap must be released on time whatever the view's state is.
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun emitPending() {
        val cmd = pendingTap ?: return
        pendingTap = null
        handler.removeCallbacks(flushPending)
        onGestureRecorded?.invoke(cmd)
    }

    private fun holdTap(cmd: GestureCommand) {
        emitPending()
        pendingTap = cmd
        handler.postDelayed(flushPending, DOUBLE_TAP_WINDOW_MS)
    }

    private fun dropPending() {
        pendingTap = null
        handler.removeCallbacks(flushPending)
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#CC7DD3FC")
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFE8C47C")
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        val nx = (event.x / w).coerceIn(0.01f, 0.99f)
        val ny = (event.y / h).coerceIn(0.01f, 0.99f)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downAt = SystemClock.uptimeMillis()
                trailPoints.clear()
                trailPoints.add(GesturePoint(nx, ny))
                drawPath.reset()
                drawPath.moveTo(event.x, event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val last = trailPoints.lastOrNull()
                if (last == null || hypot((nx - last.normX).toDouble(), (ny - last.normY).toDouble()) > 0.025) {
                    if (trailPoints.size < 24) {
                        trailPoints.add(GesturePoint(nx, ny))
                        drawPath.lineTo(event.x, event.y)
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val endPt = GesturePoint(nx, ny)
                val dur = (SystemClock.uptimeMillis() - downAt).coerceIn(25L, 2500L)
                val startPt = trailPoints.firstOrNull() ?: endPt
                val dist = hypot((endPt.normX - startPt.normX).toDouble(), (endPt.normY - startPt.normY).toDouble())

                when {
                    dist < 0.035 && dur >= 400L -> {
                        // A long press is not a tap: anything waiting to be recorded goes first, so
                        // the order he made the gestures in is the order they replay in.
                        emitPending()
                        onGestureRecorded?.invoke(
                            GestureCommand(kind = GestureKind.LONG_PRESS, points = listOf(startPt), durationMs = dur)
                        )
                    }

                    dist < 0.035 && isDoubleTap(startPt) -> {
                        // The tap waiting out the window and this one are one double tap, not a tap
                        // and a double tap.
                        dropPending()
                        lastTapAt = 0L
                        lastTapPt = null
                        onGestureRecorded?.invoke(
                            GestureCommand(kind = GestureKind.DOUBLE_TAP, points = listOf(startPt), durationMs = 185L)
                        )
                    }

                    dist < 0.035 -> {
                        lastTapAt = SystemClock.uptimeMillis()
                        lastTapPt = startPt
                        holdTap(
                            GestureCommand(
                                kind = GestureKind.TAP,
                                points = listOf(startPt),
                                durationMs = dur.coerceIn(40L, 140L)
                            )
                        )
                    }

                    else -> {
                        emitPending()
                        val cmd = if (trailPoints.size <= 3) {
                            GestureCommand(kind = GestureKind.SWIPE, points = listOf(startPt, endPt), durationMs = dur.coerceIn(120L, 1800L))
                        } else {
                            GestureCommand(kind = GestureKind.DRAG_PATH, points = trailPoints.toList() + endPt, durationMs = dur.coerceIn(200L, 2400L))
                        }
                        onGestureRecorded?.invoke(cmd)
                    }
                }
                postDelayed({
                    drawPath.reset()
                    trailPoints.clear()
                    invalidate()
                }, 380L)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                // A cancelled gesture still owes the tap it was holding.
                emitPending()
                drawPath.reset()
                trailPoints.clear()
                invalidate()
            }
        }
        return super.onTouchEvent(event)
    }

    private fun isDoubleTap(pt: GesturePoint): Boolean {
        val prev = lastTapPt ?: return false
        val dt = SystemClock.uptimeMillis() - lastTapAt
        val d = hypot((pt.normX - prev.normX).toDouble(), (pt.normY - prev.normY).toDouble())
        return dt in DOUBLE_TAP_MIN_MS..DOUBLE_TAP_WINDOW_MS && d < DOUBLE_TAP_SLOP
    }

    override fun onDraw(canvas: Canvas) {
        if (!drawPath.isEmpty) {
            canvas.drawPath(drawPath, strokePaint)
        }
        trailPoints.firstOrNull()?.let { p ->
            canvas.drawCircle(p.normX * width, p.normY * height, 11f, dotPaint)
        }
    }
}

/**
 * The radius RenderEffect actually needs for a design radius.
 *
 * Android's blur radius is not a Gaussian sigma: AOSP converts every RenderEffect blur with
 * sigma = 0.57735 * radius + 0.5 (frameworks/base/libs/hwui/utils/Blur.cpp), so a radius of 24
 * renders as sigma 14.4 - about 1.7x weaker than the number says. A design value of 24 means
 * sigma 24, so what the API wants is (24 - 0.5) / 0.57735. One conversion, in one place, so the
 * radii in the kit keep meaning what they were designed to mean.
 */
private fun renderBlurRadius(designPx: Float): Float =
    ((designPx - 0.5f) / 0.57735f).coerceAtLeast(0.1f)

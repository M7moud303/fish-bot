package com.iosfeel

/**
 * IosFullSystemComplete.kt — الملف الكامل والشامل لكل نظام الآيفون (5 وحدات في ملف واحد)
 * لا يحتاج أي مكتبات خارجية (minSdk 26+).
 *
 * المحتويات:
 *  1. Colors (Dark & Light + Glass + Gold)
 *  2. Typography & Tabular Numbers
 *  3. Motion, Spring Physics & Haptics
 *  4. Edge-to-Edge Transparent System Bars
 *  5. Squircle Continuous-Corner Drawable
 *
 * الوحدات 6-18 (الجايروسكوب، الـDynamic Island، الـBottom Sheet، الـContext Menu، محرك الزجاج
 * الخمس طبقات، فقاعات الماء، البرو بلور، وأدوات التحكم) اتشالت: مفيش أي حاجة في التطبيق بتبنيها.
 * الـView subclasses منها (DynamicIslandView، IosLiquidGlassCard، FloatingWaterBubblesView) كانت
 * بتتبعت في كل apk رغم كده، لأن proguard-rules.pro:34 بيعمل -keep لكل public View عنده
 * constructor بـ(Context) — مش مستني حد يشاور عليه. الباقي كان R8 بيشيله أصلاً. الكود القديم
 * موجود في تاريخ المستودع.
 */

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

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

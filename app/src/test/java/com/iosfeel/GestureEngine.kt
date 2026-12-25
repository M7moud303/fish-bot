package com.iosfeel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import org.json.JSONArray
import org.json.JSONObject

/**
 * The gesture engine, out of the app.
 *
 * This file is in app/src/test on purpose. GestureEngine dispatches a gesture straight to the
 * accessibility service, with its own gate and its own result handling: a second way to touch his
 * screen that TapGate and the safety gate never see. Nothing in app/src/main ever constructed it -
 * the only construction in the repository is GestureValidationTest - so it was never reachable from
 * the app, and it sat in app/src/main as a trap for the next change that wanted a gesture.
 *
 * It is kept rather than deleted: the validation of a command - its points, its coordinates, its
 * kind - is what a real gesture path will need the day someone wires one. And with it out of main,
 * the promise that exactly one file dispatches a gesture holds again, without an exception in the
 * test.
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

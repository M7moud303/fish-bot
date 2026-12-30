package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * One blurred backdrop per page, for every surface on it to sample.
 *
 * This is the real blur. Until now the frost was a bitmap the app captured of the page and blurred
 * in software, which meant it was a photograph of a moment: it went stale the instant anything moved
 * and it was re-taken only when the scroll settled. A RenderNode with a blur effect attached is the
 * page's own content, blurred by the GPU, redrawn on the frame the content changes - live, not
 * remembered.
 *
 * The shape, and why it is one node and not one per surface:
 *
 *  - [dispatchDraw] records the page's children into one node and attaches the blur to it. That
 *    recording happens once per frame for the whole page, whatever the number of surfaces on it.
 *  - A surface asks for [drawBlurred] with its own outline and draws the node under its body,
 *    clipped to itself. Twenty cards are twenty clips of one node, not twenty blurs.
 *
 * The cost is honest: the children are drawn twice per frame - once into the node, once on screen -
 * and the blur is one GPU pass over the page. That is the price of a live blur, and it is the price
 * every platform glass pays.
 *
 * Below API 31 there is no system blur, so the software capture stays the only path there. The
 * branch is [real], and it is the branch the tests exercise on both configurations.
 */
class BackdropHost(context: Context) : FrameLayout(context) {

    /** How far the blur reaches, in dp. One value for the whole app. */
    var blurRadiusDp: Float = 20f

    /**
     * The recording node, held as Any so the class can load on Android 9 and 10.
     *
     * RenderNode does not exist below API 29, and a field of that type is a NoClassDefFoundError at
     * class load on those phones - the harness runs 34 and can never see it. It is cast inside the
     * version checks instead.
     */
    private val nodeAny: Any? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RenderNode("page-backdrop") else null

    private val node: RenderNode? get() = nodeAny as? RenderNode

    /**
     * True while the children are being recorded into [nodeAny].
     *
     * A surface inside the page draws the node back to get its blur, and it is one of the children
     * being recorded - so without this flag the node's own display list contains a reference to
     * itself. The first frame is clean; from the second the render thread replays a list that
     * includes itself, which on a real GPU is a native death with no Java trace to catch.
     */
    @Volatile
    private var recording = false

    /** True while the page's children are being recorded into the node for this frame. */
    val recordingNow: Boolean get() = recording

    private var effectRadius = -1f

    /** True when the last frame was recorded into a blurred node. For the tests, and for the report. */
    var blurredLastFrame: Boolean = false
        private set

    /**
     * Why the last frame could not be recorded, or "" when it could.
     *
     * The surfaces ask this host for a blur and fall back to the software capture when it says no.
     * On a phone that can blur for real, that fallback is a defect, and a defect with no name is the
     * one that costs another day of guessing: this is the name. One of no-node, no-size,
     * software-canvas, record:<Class>.
     */
    private var frameRefusal: String = ""

    /** Why the last [drawBlurred] said no, or "" when it said yes. Read by the surface that fell back. */
    var lastRefusal: String = ""
        private set

    /** True when this device can blur for real. Below 31 the software capture is the only path. */
    val real: Boolean get() = node != null

    /** A method rather than a super call, because a lambda cannot reach super in Kotlin. */
    private fun drawChildren(canvas: Canvas) = super.dispatchDraw(canvas)

    override fun dispatchDraw(canvas: Canvas) {
        val n = node
        // A RenderNode only draws on a hardware canvas. Software rendering - the render harness, a
        // screenshot path, a device with acceleration off - cannot execute it, so the page would go
        // blank rather than lose its blur. Measured: without this guard the merged page rendered as
        // its field alone. The children are drawn normally on that path, and the surfaces take the
        // software capture, so a page is never empty.
        if (n == null || width <= 0 || height <= 0 || !canvas.isHardwareAccelerated) {
            blurredLastFrame = false
            frameRefusal = when {
                n == null -> "no-node"
                width <= 0 || height <= 0 -> "no-size"
                else -> "software-canvas"
            }
            drawChildren(canvas)
            return
        }
        n.setPosition(0, 0, width, height)
        val r = blurRadiusDp * resources.displayMetrics.density
        if (r != effectRadius) {
            n.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            effectRadius = r
        }
        // The page's own content, recorded for this frame. If the recording fails for any reason on
        // a real phone, the frame is marked unblurred and every surface takes the software capture:
        // a stale blur is survivable, an empty page is not. The children are drawn on the real canvas
        // either way, so no path here can leave a page blank.
        blurredLastFrame = try {
            val rec = n.beginRecording()
            recording = true
            try {
                drawChildren(rec)
            } finally {
                recording = false
            }
            n.endRecording()
            frameRefusal = ""
            true
        } catch (t: Throwable) {
            frameRefusal = "record:" + t.javaClass.simpleName
            false
        }
        // And the same content drawn sharp, on top: the surfaces are translucent, so the blurred
        // node underneath is what they stand on.
        drawChildren(canvas)
    }

    /**
     * Draws the page's blurred content clipped to [clip], for a surface to lay under its own body.
     * False when this device has no real blur, or the frame has not been recorded yet - the caller
     * then takes the software capture, so nothing ever drops to no blur at all.
     */
    fun drawBlurred(canvas: Canvas, clip: Path, dx: Float = 0f, dy: Float = 0f): Boolean {
        if (recording) {
            lastRefusal = "inside-record"
            return false
        }
        val n = node
        if (n == null) {
            lastRefusal = "no-node"
            return false
        }
        if (!blurredLastFrame) {
            lastRefusal = frameRefusal.ifBlank { "no-frame" }
            return false
        }
        // A software canvas cannot execute a render node at all: it throws
        // IllegalArgumentException("Software rendering doesn't support drawRenderNode") on every single
        // draw. On a phone that falls back to software rendering that was a fault line per frame - 1462
        // of them in one session on his Samsung - which buried every other line in the log and left the
        // page redrawing into a path that could never work. The answer is known before the call, so the
        // call is not made.
        if (!canvas.isHardwareAccelerated || renderNodeRefused) {
            lastRefusal = if (renderNodeRefused) "software-refused" else "software"
            return false
        }
        val save = canvas.save()
        // A draw call is the one place a throw ends the process with no page to catch it: a node that
        // cannot execute on this canvas, a driver that refuses it, an allocation the device cannot
        // make. It falls back to the software capture and says which class tripped, so the next run
        // names the cause instead of dying silently.
        val ok = runCatching {
            canvas.clipPath(clip)
            // The node's content is in the host's own coordinates, while the surface drawing it has a
            // canvas whose origin is its own corner. Without the offset the node landed at that
            // corner: every card showed the page's top-left pixels instead of the ones behind it.
            if (dx != 0f || dy != 0f) canvas.translate(dx, dy)
            canvas.drawRenderNode(n)
        }.onFailure {
            lastRefusal = "draw:" + it.javaClass.simpleName
            // A canvas that says it is accelerated and then throws the software-rendering refusal is a
            // device that cannot execute a render node at all - his Samsung does exactly that, and it threw
            // once per frame for a whole session before the dedupe, and three times today after it. The
            // answer will not change for the life of the process, so it is remembered and the call is not
            // made again: the page falls back to the software capture it was already using.
            if (it is IllegalArgumentException && it.message?.contains("Software rendering") == true) {
                renderNodeRefused = true
            }
            // One line per kind of fault per minute, with a count of the ones it stood for. A draw that
            // throws throws on every draw, and a fault that repeats at frame rate is one fault, not
            // thousands of lines: the log he copies has to stay readable, and the flood is what made the
            // two real faults in that session impossible to see.
            val key = it.javaClass.simpleName + ": " + it.message
            val now = android.os.SystemClock.elapsedRealtime()
            if (key != lastFaultKey || now - lastFaultAt > 60_000L) {
                val repeats = if (key == lastFaultKey) faultRepeats else 0
                lastFaultKey = key
                lastFaultAt = now
                faultRepeats = 0
                com.fishbot.safety.SafetyLog.write(
                    context,
                    "draw: BackdropHost: $key" + if (repeats > 0) " (×${repeats + 1} في الدقيقة اللي فاتت)" else ""
                )
            } else {
                faultRepeats++
            }
        }.isSuccess
        if (ok) lastRefusal = ""
        canvas.restoreToCount(save)
        return ok
    }

    /** The last fault written to the log, when, and how many of the same were collapsed since. */
    private var lastFaultKey = ""
    private var lastFaultAt = 0L
    private var faultRepeats = 0

    companion object {
        /**
         * True once any canvas on this device has refused a render node for software rendering.
         *
         * Shared, not per host: the refusal is a property of the device's graphics path, and the next host
         * would make the same call and get the same answer.
         */
        @Volatile
        private var renderNodeRefused: Boolean = false

        /** The nearest [BackdropHost] above [v], or null when the page has none yet. */
        fun of(v: View?): BackdropHost? {
            var p: ViewGroup? = v?.parent as? ViewGroup
            while (p != null) {
                if (p is BackdropHost) return p
                p = p.parent as? ViewGroup
            }
            return null
        }
    }
}

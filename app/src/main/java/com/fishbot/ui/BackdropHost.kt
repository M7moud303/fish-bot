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

    private val node: RenderNode? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RenderNode("page-backdrop") else null

    private var effectRadius = -1f

    /** True when the last frame was recorded into a blurred node. For the tests, and for the report. */
    var blurredLastFrame: Boolean = false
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
            drawChildren(rec)
            n.endRecording()
            true
        } catch (t: Throwable) {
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
    fun drawBlurred(canvas: Canvas, clip: Path): Boolean {
        val n = node ?: return false
        if (!blurredLastFrame) return false
        val save = canvas.save()
        // A draw call is the one place a throw ends the process with no page to catch it: a node that
        // cannot execute on this canvas, a driver that refuses it, an allocation the device cannot
        // make. It falls back to the software capture and says which class tripped, so the next run
        // names the cause instead of dying silently.
        val ok = runCatching {
            canvas.clipPath(clip)
            canvas.drawRenderNode(n)
        }.onFailure { com.fishbot.safety.SafetyLog.write(context, "draw: BackdropHost: " + it.javaClass.simpleName + ": " + it.message) }.isSuccess
        canvas.restoreToCount(save)
        return ok
    }

    companion object {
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

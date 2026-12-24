package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/**
 * The bubble in the 5-layer glass, at its real 56dp, over two different busy screens, in every state,
 * plus one enlarged copy so the layers can be seen. This is the sheet he approves the look from.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubblePreviewTest {

    /** A busy dark screen: coloured light, bright bands, a dark shape. */
    private fun gameBackdrop(c: Canvas, w: Int, h: Int, warm: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val top = if (warm) 0xFF2A1420.toInt() else 0xFF141026.toInt()
        val bottom = if (warm) 0xFF120A10.toInt() else 0xFF080C12.toInt()
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(
            w * (if (warm) 0.3f else 0.72f), h * 0.22f, w * 0.62f,
            if (warm) 0x77FB7185 else 0x66A855F7, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(
            w * (if (warm) 0.75f else 0.2f), h * 0.78f, w * 0.55f,
            if (warm) 0x66FBBF24 else 0x5522D3EE, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = 0xFFE8C47C.toInt()
        c.drawRect(w * 0.08f, h * 0.34f, w * 0.5f, h * 0.355f, p)
        p.color = 0xCC7DD3FC.toInt()
        c.drawRect(w * 0.4f, h * 0.62f, w * 0.95f, h * 0.645f, p)
        p.color = 0xFF101820.toInt()
        c.drawCircle(w * 0.8f, h * 0.9f, w * 0.3f, p)
    }

    private fun bubble(
        ctx: android.content.Context,
        state: Int,
        size: Int,
        lightX: Float? = null,
        lightY: Float? = null
    ): View {
        val v = com.fishbot.capture.BubbleView(ctx)
        v.state = state
        v.measure(
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, size, size)
        if (lightX != null && lightY != null) v.lightAt(lightX * size, lightY * size)
        return v
    }

    @Test
    fun sheet() {
        val dm = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val size = (56 * dm.density).toInt()
        val w = 1233
        val bandH = 640
        val bmp = Bitmap.createBitmap(w, bandH * 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        gameBackdrop(c, w, bandH, warm = false)
        c.save(); c.translate(0f, bandH.toFloat()); gameBackdrop(c, w, bandH, warm = true); c.restore()

        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); textSize = 34f; textAlign = Paint.Align.CENTER
        }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt(); textSize = 26f; textAlign = Paint.Align.CENTER
        }
        val states = listOf(
            com.fishbot.capture.BubbleView.IDLE to "rest",
            com.fishbot.capture.BubbleView.CAPTURING to "running",
            com.fishbot.capture.BubbleView.RECORDING to "recording",
            com.fishbot.capture.BubbleView.PAUSED to "paused"
        )

        for (band in 0..1) {
            val top = band * bandH.toFloat()
            var x = w / 8f
            for ((state, name) in states) {
                val v = bubble(ctx, state, size)
                c.save()
                c.translate(x - size / 2f, top + 150f)
                v.draw(c)
                c.restore()
                c.drawText(name, x, top + 150f + size + 46f, label)
                x += w / 4f
            }
            c.drawText(
                if (band == 0) "over a cool screen" else "over a warm screen",
                w / 2f, top + 520f, small
            )
        }

        val top = bandH * 2f
        c.save()
        c.translate(0f, top)
        gameBackdrop(c, w, bandH, warm = false)
        c.restore()
        val big = size * 3
        val atRest = bubble(ctx, com.fishbot.capture.BubbleView.CAPTURING, big)
        c.save(); c.translate(40f, top + 90f); atRest.draw(c); c.restore()
        c.drawText("enlarged 3x - light at rest", 40f + big / 2f, top + 90f + big + 44f, small)

        val lit = bubble(ctx, com.fishbot.capture.BubbleView.CAPTURING, big, 0.78f, 0.72f)
        c.save(); c.translate(w - big - 40f, top + 90f); lit.draw(c); c.restore()
        c.drawText("enlarged 3x - finger lower right", w - big / 2f - 40f, top + 90f + big + 44f, small)

        FileOutputStream(Render.file("bubble-glass-sheet.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

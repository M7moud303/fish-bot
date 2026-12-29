package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The bubble's panel on the kit's squircle, over the same field the app wears. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubblePanelTest {

    @Test
    fun panel() {
        com.fishbot.ui.AppBackdrop.hue = 206f
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        val build = com.fishbot.capture.BubbleService::class.java
            .getDeclaredMethod("buildPanel").apply { isAccessible = true }
        val refresh = com.fishbot.capture.BubbleService::class.java
            .getDeclaredMethod("refreshPanel").apply { isAccessible = true }
        val w = (320 * svc.resources.displayMetrics.density).toInt()

        // Three states, because the panel's whole job is to agree with itself: what it shows while
        // nothing is running, while capture is paused, and while a recording is live. Drawn from the
        // real panel and the real refresh, not from a copy of the rows.
        fun panelFor(running: Boolean, paused: Boolean, recording: Boolean): View {
            com.fishbot.capture.CaptureService.running = running
            com.fishbot.capture.CaptureService.paused = paused
            com.fishbot.capture.CaptureService.recording = recording
            com.fishbot.capture.CaptureService.recordingLabel = if (recording) "صيد" else ""
            val v = build.invoke(svc) as View
            refresh.invoke(svc)
            v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            v.layout(0, 0, w, v.measuredHeight)
            return v
        }

        val panels = listOf(
            panelFor(running = false, paused = false, recording = false) to "nothing running",
            panelFor(running = true, paused = true, recording = false) to "capture paused",
            panelFor(running = true, paused = false, recording = true) to "recording live"
        )

        val pageW = svc.resources.displayMetrics.widthPixels
        val pageH = svc.resources.displayMetrics.heightPixels
        val page = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val field = com.fishbot.ui.AppBackdrop.field()
        field.setBounds(0, 0, pageW, pageH)
        field.draw(Canvas(page))

        val gap = 40
        val total = panels.sumOf { it.first.measuredHeight } + gap * (panels.size + 1)
        val bmp = Bitmap.createBitmap(pageW, total, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawBitmap(page, 0f, 0f, null)
        val label = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt(); textSize = 26f; textAlign = android.graphics.Paint.Align.CENTER
        }
        var y = gap.toFloat()
        for ((panel, name) in panels) {
            // The field again behind each panel: the sample page is one screen tall, and the sheet is
            // taller than one screen, so without this the lower panels sit on bare black.
            canvas.drawBitmap(page, 0f, y - gap, null)
            canvas.save()
            canvas.translate(((pageW - w) / 2).toFloat(), y)
            panel.draw(canvas)
            canvas.restore()
            canvas.drawText(name, pageW / 2f, y - 10f, label)
            y += panel.measuredHeight + gap
        }
        FileOutputStream(Render.file("v157-panel.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        com.fishbot.capture.CaptureService.running = false
        com.fishbot.capture.CaptureService.paused = false
        com.fishbot.capture.CaptureService.recording = false
    }
}

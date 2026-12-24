package com.fishbot

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/**
 * The six converted dialogs, drawn where they actually appear: over the app's own page - the black
 * field with its two glows, dimmed the way the dialog dims it - so the render is what he will see on
 * the phone and not a card floating on a harness colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DialogShotsTest {

    private val app: Context = org.robolectric.RuntimeEnvironment.getApplication()

    private fun save(bmp: Bitmap, name: String) {
        FileOutputStream(Render.file("$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * One dialog, on the real page: the field drawn at full page size, the same 0.62 dim the dialog
     * puts behind itself, the card centred on it. The result is the page cropped to the band the
     * dialog occupies, so the glows sit where they really sit.
     */
    /**
     * One dialog, drawn the way the window draws it: the dialog's own decor fills the screen, and the
     * backdrop inside it is the page itself, blurred and dimmed. Nothing is painted in by the harness.
     */
    private fun onPage(dialog: Dialog, name: String): Bitmap {
        val pw = app.resources.displayMetrics.widthPixels
        val ph = app.resources.displayMetrics.heightPixels
        val decor = dialog.window!!.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, pw, ph)
        val page = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.BLACK)
        decor.draw(canvas)
        save(page, "$name-page")
        // The dialog itself over that backdrop, so one frame shows the card, its buttons and the
        // blurred page behind them - the thing worth looking at.
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView?.let { dv ->
            dv.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY)
            )
            dv.layout(0, 0, pw, ph)
            val canvas2 = Canvas(page)
            dv.draw(canvas2)
            save(page, name)
        }
        return page
    }

    private fun field(hint: String, text: String): android.widget.EditText =
        android.widget.EditText(app).apply {
            this.hint = hint
            setText(text)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF8A8A8A.toInt())
            background = com.fishbot.ui.Surface.row(app)
            setPadding(36, 30, 36, 30)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

    /** Puts a read screen in front of the app so its own row-name dialog has names to offer. */
    private fun seedWindowNames(names: List<String>) {
        val cls = com.fishbot.capture.TreeSnapshot::class.java
        val inst = com.fishbot.capture.TreeSnapshot
        val nodes = names.map {
            com.fishbot.capture.TreeSnapshot.Node(it, "[0,0][100,100]", true, "text")
        }
        for ((name, value) in listOf(
            "packageName" to com.fishbot.record.AutoRecord.gamePackage(app).ifBlank { "com.fishbot.test.game" },
            "takenAt" to System.currentTimeMillis(),
            "nodes" to nodes
        )) {
            cls.getDeclaredField(name).apply { isAccessible = true }.set(inst, value)
        }
    }

    @Test
    fun dialogs() {
        com.fishbot.ui.AppBackdrop.hue = 206f
        val shots = ArrayList<Bitmap>()

        // A populated home page behind the dialogs: rows with names, so the render shows what the
        // blur has to hide and that nothing of it reads through the card.
        val ctx0 = org.robolectric.RuntimeEnvironment.getApplication()
        val crop = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val steps = (0 until 3).map { i ->
            com.fishbot.record.EventRecorder.Step(id = "s$i", crop = crop, taps = 1, stable = 0.94f)
        }
        com.fishbot.store.EventRows.saveSteps(
            ctx0, "row-1", "الصيد بالرمح تحت الماء", com.fishbot.store.EventRows.KIND_PATH, steps
        )
        com.fishbot.store.EventRows.rename(ctx0, "row-2", "أحداث اليوم")
        com.fishbot.ui.HomeActivity.forceList = 1
        val page = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()

        // 1. the settings catch-limit editor: two fields, save keeps its own validation
        val two = android.widget.LinearLayout(app).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(android.widget.TextView(app).apply {
                text = "عدد الترقيات"; setTextColor(0xFFB0B0B0.toInt())
            })
            addView(field("", "3"))
            addView(android.widget.TextView(app).apply {
                text = "حد الالتقاط"; setTextColor(0xFFB0B0B0.toInt())
            })
            addView(field("", "21"))
        }
        com.fishbot.ui.GlassDialog.custom(page, "حد الالتقاط والترقيات", content = two, positiveLabel = "احفظ") { true }
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d1-catch-limit"))

        // 2. the settings value editor: one field
        com.fishbot.ui.GlassDialog.custom(page, "زمن الضغطة (ms)", content = field("", "120"), positiveLabel = "احفظ") { true }
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d2-value"))

        // 3. the motion log
        val log = android.widget.TextView(app).apply {
            text = "swipe 540,1200 -> 540,400 220ms\nwindow ok\nframe 12ms"
            setTextColor(0xFFB0B0B0.toInt()); textSize = 12f
            setPadding(30, 24, 30, 24)
        }
        com.fishbot.ui.GlassDialog.custom(
            page, "سجل الحركة",
            content = android.widget.ScrollView(app).apply { addView(log) },
            positiveLabel = "تمام"
        ) { true }
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d3-log"))

        // 4. the row-name list, through the real page method: the names it read off the last screen
        seedWindowNames(listOf("الأحداث", "المهام", "الجوائز"))
        val home = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        com.fishbot.ui.HomeActivity::class.java
            .getDeclaredMethod("askRowName").apply { isAccessible = true }
            .invoke(home)
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d4-names"))

        // 5. the typed name, through the real page method
        val home2 = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        com.fishbot.ui.HomeActivity::class.java
            .getDeclaredMethod("askRowNameTyped").apply { isAccessible = true }
            .invoke(home2)
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d5-typed"))

        // 6. browse's name dialog, through the real page method
        val browse = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java).setup().get()
        com.fishbot.ui.BrowseActivity::class.java
            .getDeclaredMethod("askRowName", String::class.java).apply { isAccessible = true }
            .invoke(browse, com.fishbot.store.AccountStore.active(app))
        shots.add(onPage(ShadowDialog.getLatestDialog(), "d6-browse-name"))

        // The six pages are saved one by one; no sheet, so each is seen at full size.
    }
}

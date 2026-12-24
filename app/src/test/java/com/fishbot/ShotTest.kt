package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import com.fishbot.render.Render

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotTest {


    @Test
    fun renderPanel() {
        val service = org.robolectric.Robolectric.buildService(BubbleService::class.java).create().get()
        val method = BubbleService::class.java.getDeclaredMethod("buildPanel")
        method.isAccessible = true
        val panel = method.invoke(service) as View
        val refresh = BubbleService::class.java.getDeclaredMethod("refreshPanel")
        refresh.isAccessible = true
        refresh.invoke(service)
        val density = service.resources.displayMetrics.density
        val panelW = (236 * density).toInt()
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val panelH = panel.measuredHeight
        panel.layout(0, 0, panelW, panelH)
        val pad = (24 * density).toInt()
        val w = panelW + pad * 2
        val h = panelH + pad * 2
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF1A1A1A.toInt())
        canvas.translate(pad.toFloat(), pad.toFloat())
        panel.draw(canvas)
        FileOutputStream(Render.file("shot-panel.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }


    @Test
    fun renderPanelBar() {
        val service = org.robolectric.Robolectric.buildService(BubbleService::class.java).create().get()
        val build = BubbleService::class.java.getDeclaredMethod("buildPanel")
        build.isAccessible = true
        val panel = build.invoke(service) as View
        val refresh = BubbleService::class.java.getDeclaredMethod("refreshPanel")
        refresh.isAccessible = true
        refresh.invoke(service)
        val toggle = BubbleService::class.java.getDeclaredMethod("toggleBody")
        toggle.isAccessible = true
        toggle.invoke(service)
        val density = service.resources.displayMetrics.density
        val panelW = (236 * density).toInt()
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val panelH = panel.measuredHeight
        panel.layout(0, 0, panelW, panelH)
        val pad = (24 * density).toInt()
        val bitmap = Bitmap.createBitmap(panelW + pad * 2, panelH + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF1A1A1A.toInt())
        canvas.translate(pad.toFloat(), pad.toFloat())
        panel.draw(canvas)
        FileOutputStream(Render.file("shot-panel-bar.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun renderFloating() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val density = activity.resources.displayMetrics.density
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        decor.draw(canvas)
        // The bubble, drawn where it rests: 14dp from the edge, 62% down the screen.
        val bubble = BubbleView(activity)
        val size = (56 * density).toInt()
        bubble.measure(
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        )
        bubble.layout(0, 0, size, size)
        canvas.save()
        canvas.translate((w - size - 14 * density), (h * 0.62f))
        bubble.draw(canvas)
        canvas.restore()
        FileOutputStream(Render.file("shot-floating.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun renderScreens() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        // Use the real screen size of the configured device, so nothing is clipped.
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        draw(decor, w, h, Render.path("shot-top.png"))

        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
        scroll.scrollTo(0, 1500)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

        draw(decor, w, h, Render.path("shot-scrolled.png"))

        // A card sitting directly under the pill, to judge the fade's tail.
        scroll.scrollTo(0, 1150)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        draw(decor, w, h, Render.path("shot-under-pill.png"))

        // Mid collapse: 303 part-way down its shrink, the pill part-way up.
        scroll.scrollTo(0, 130)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        draw(decor, w, h, Render.path("shot-mid.png"))

        // Bottom of the page: the bubble activation row lives here now.
        scroll.fullScroll(android.view.View.FOCUS_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
        draw(decor, w, h, Render.path("shot-bottom.png"))
    }

    /** The bubble exactly as the service draws it over the game, at the bottom of the screen. */
    @Test
    fun renderBubble() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val container = FrameLayout(activity)
        container.setBackgroundColor(0xFF0A0F19.toInt())
        val density = activity.resources.displayMetrics.density
        val bubble = BubbleView(activity)
        container.addView(
            bubble,
            FrameLayout.LayoutParams(
                (76 * density).toInt(),
                (76 * density).toInt(),
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = (64 * density).toInt() }
        )
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        container.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        draw(container, w, h, Render.path("shot-bubble.png"))
    }




    /**
     * The home screen reads its rows on a background thread now, so a render waits for that thread
     * to land and for the main looper to draw the result, instead of drawing the first frame.
     */
    private fun settle(ms: Long = 1500) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** One account page: one button to teach it from the screen, and no second buried one. */
    @Test
    fun renderAccountPage() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "accounts").deleteRecursively()
        GameProfiles.load(app)
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        val intent = android.content.Intent(app, BrowseActivity::class.java)
            .putExtra(BrowseActivity.EXTRA_LEVEL, BrowseActivity.LEVEL_ACCOUNT)
            .putExtra(BrowseActivity.EXTRA_ACCOUNT, "acc1")
        val activity = Robolectric.buildActivity(BrowseActivity::class.java, intent).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        draw(decor, w, h, Render.path("shot-account.png"))
    }

    /**
     * The new-row name dialog when the app has just read the events window: the names it read are
     * the buttons, and typing is the fallback button underneath.
     */
    @Test
    fun renderNamePicker() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        TreeSnapshot.seedForTest(
            AutoRecord.gamePackage(app),
            listOf(
                TreeSnapshot.Node("مصفوفة الخفافيش", "40,300 640x120", true, "TextView"),
                TreeSnapshot.Node("الصيد بالرمح تحت الماء", "40,440 640x120", true, "TextView")
            )
        )
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle(600)
        val ask = HomeActivity::class.java.getDeclaredMethod("askRowName")
        ask.isAccessible = true
        ask.invoke(activity)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { dialog ->
            cardOf(dialog)?.let {
                drawDialogOver(decor, it, w, h, Render.path("shot-name-picker.png"))
            }
        }
    }

    /** The dialog's own card: the content view we set, not the window frame around it. */
    private fun cardOf(dialog: android.app.Dialog): android.view.View? {
        val decor = dialog.window?.decorView as? android.view.ViewGroup ?: return null
        val content = decor.getChildAt(0) as? android.view.ViewGroup ?: return null
        return if (content.childCount > 0) content.getChildAt(0) else content
    }

    private fun findScroll(view: android.view.View): android.widget.ScrollView? {
        if (view is android.widget.ScrollView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findScroll(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    /** The two dialogs he asked to see in the app's own look. */
    @Test
    fun renderDialogs() {
        val base = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        seedDemo(base)
        val w = base.resources.displayMetrics.widthPixels
        val h = base.resources.displayMetrics.heightPixels
        val intent = android.content.Intent(base, BrowseActivity::class.java)
            .putExtra(BrowseActivity.EXTRA_LEVEL, BrowseActivity.LEVEL_ACCOUNTS)
        val activity = Robolectric.buildActivity(BrowseActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))

        GlassDialog.confirm(
            activity,
            "حذف حساب 3؟",
            "هيتشال معاه كل أحداثه وصوره وتقدمه. مش هينفع ترجع بعد كده.",
            "احذف"
        ) {}
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { dialog ->
            cardOf(dialog)?.let {
                drawDialogOver(activity.window.decorView, it, w, h, Render.path("shot-dialog-confirm.png"))
            }
            dialog.dismiss()
        }

        GlassDialog.prompt(activity, "اسم الحساب", "حساب 3") {}
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { dialog ->
            cardOf(dialog)?.let {
                drawDialogOver(activity.window.decorView, it, w, h, Render.path("shot-dialog-rename.png"))
            }
            dialog.dismiss()
        }
    }

    /** A demo event in app storage, so the browsing levels can be shown with real content. */
    private fun seedDemo(context: android.content.Context) {
        val dir = File(context.filesDir, "accounts/acc1/images")
        dir.mkdirs()
        val eventDir = File(context.filesDir, "accounts/acc1/events")
        eventDir.mkdirs()
        fun crop(name: String, label: String): String {
            val bmp = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(0xFF14161B.toInt())
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFD98A.toInt()
                textSize = 34f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            canvas.drawText(label, 90f, 105f, paint)
            val file = File(dir, name)
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return file.absolutePath
        }
        val entry = crop("event-1-0.png", "ابدأ")
        val step2 = crop("event-1-1.png", "العب")
        val step3 = crop("event-1-2.png", "خلص")
        val steps = org.json.JSONArray()
            .put(org.json.JSONObject().put("id", "step-0").put("image", entry).put("action", "tap").put("timeoutMs", 15000))
            .put(org.json.JSONObject().put("id", "step-1").put("image", step2).put("action", "tap").put("repeat", true).put("timeoutMs", 8000))
            .put(org.json.JSONObject().put("id", "step-2").put("image", step3).put("action", "finished").put("timeoutMs", 20000))
        val event = org.json.JSONObject()
            .put("id", "event-1").put("name", "حدث 1").put("entry", entry)
            .put("state", "review").put("reviewReason", "الخطوة step-2 مش ظهرت")
            .put("steps", steps)
            .put("stats", org.json.JSONObject().put("runs", 6).put("ok", 5).put("failed", 1))
        File(eventDir, "event-1.json").writeText(event.toString(2))
        // Five accounts, each with its own taught icon, which is his real count.
        for (n in 1..5) {
            val dirN = File(context.filesDir, "accounts/acc$n").apply { mkdirs() }
            val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(0xFF14161B.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFD98A.toInt()
                textSize = 52f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            canvas.drawText("$n", 60f, 80f, p)
            FileOutputStream(File(dirN, "identity.png")).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        // A mode taught the way he will teach it: a path in, and steps inside it.
        val modesDirs = listOf("acc1", "acc2").map {
            File(context.filesDir, "accounts/$it/modes").apply { mkdirs() }
        }
        fun modeJson(id: String, name: String, path: Int, play: Int, autoPlay: Boolean) {
            val stepArray = { n: Int, label: String ->
                org.json.JSONArray().also { array ->
                    for (i in 0 until n) {
                        array.put(
                            org.json.JSONObject()
                                .put("id", "step-$i")
                                .put("image", File(dir, "mode-$id-$label-$i.png").also { f ->
                                    if (!f.isFile) f.writeBytes(File(crop("mode-$id-$label-$i.png", "${i + 1}")).readBytes())
                                }.absolutePath)
                                .put("action", if (i == n - 1) "finished" else "tap")
                                .put("timeoutMs", 15000)
                        )
                    }
                }
            }
            for (modesDir in modesDirs) File(modesDir, "$id.json").writeText(
                org.json.JSONObject()
                    .put("id", id).put("name", name)
                    .put("path", stepArray(path, "path"))
                    .put("play", stepArray(play, "play"))
                    .put("autoPlay", autoPlay)
                    .toString(2)
            )
        }
        // One shared base, taught once, plus one mode with its own path on top of it.
        val windowDir = File(context.filesDir, "accounts/acc1/window").apply { mkdirs() }
        val windowDir2 = File(context.filesDir, "accounts/acc2/window").apply { mkdirs() }
        val rowSteps = org.json.JSONArray().also { array ->
            for (i in 0 until 3) {
                array.put(
                    org.json.JSONObject()
                        .put("id", "step-$i")
                        .put("image", crop("row-underwater-path-$i.png", "${i + 1}"))
                        .put("action", if (i == 2) "finished" else "tap")
                        .put("timeoutMs", 15000)
                        .put("stable", 0.9)
                        .put("fragile", false)
                        .put("anchor", "الجزء الثابت: 90% من الصورة")
                )
            }
        }
        val rowJson = org.json.JSONObject()
            .put("id", "underwater-spear")
            .put("name", "الصيد بالرمح تحت الماء")
            .put("autoPlay", false)
            .put("path", rowSteps)
            .put("play", org.json.JSONArray())
        for (dir in listOf(windowDir, windowDir2)) {
            File(dir, "underwater-spear.json").writeText(rowJson.toString(2))
        }
        modeJson("_base", "", 3, 0, false)
        modeJson("raid", "Raid", 2, 4, false)
        context.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putInt("count", 20).putString("active", "acc2").apply()
    }

    /** The three browsing levels: accounts, one account's events, one event's own page. */
    @Test
    fun renderBrowse() {
        val base = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        seedDemo(base)
        val w = base.resources.displayMetrics.widthPixels
        val h = base.resources.displayMetrics.heightPixels

        fun shoot(
            level: String?,
            account: String?,
            event: String?,
            path: String,
            scrollToEnd: Boolean = false,
            mode: String? = null
        ) {
            val intent = android.content.Intent(base, BrowseActivity::class.java)
            if (level != null) intent.putExtra(BrowseActivity.EXTRA_LEVEL, level)
            if (account != null) intent.putExtra(BrowseActivity.EXTRA_ACCOUNT, account)
            if (event != null) intent.putExtra(BrowseActivity.EXTRA_EVENT, event)
            if (mode != null) intent.putExtra(BrowseActivity.EXTRA_MODE, mode)
            val activity = Robolectric.buildActivity(BrowseActivity::class.java, intent).setup().get()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            if (scrollToEnd) {
                findScroll(activity.window.decorView)?.fullScroll(android.view.View.FOCUS_DOWN)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            }
            draw(activity.window.decorView, w, h, path)
        }

        shoot(BrowseActivity.LEVEL_ACCOUNTS, null, null, Render.path("shot-accounts.png"))
        shoot(BrowseActivity.LEVEL_ACCOUNTS, null, null, Render.path("shot-accounts-end.png"), scrollToEnd = true)
        shoot(BrowseActivity.LEVEL_ACCOUNT, "acc1", null, Render.path("shot-account.png"))
        shoot(BrowseActivity.LEVEL_EVENT, "acc1", "event-1", Render.path("shot-event.png"))
        shoot(BrowseActivity.LEVEL_MODES, "acc1", null, Render.path("shot-modes.png"))
        shoot(BrowseActivity.LEVEL_MODE, "acc1", null, Render.path("shot-mode.png"), mode = "raid")
    }

    /** Draws [base] dimmed, with the dialog card centred over it, the way the window shows it. */
    private fun drawDialogOver(base: View, card: View, w: Int, h: Int, path: String) {
        base.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        base.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        base.draw(canvas)
        canvas.drawColor(0x9E000000.toInt())
        val cardWidth = (w * 0.88f).toInt()
        card.measure(
            View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST)
        )
        card.layout(0, 0, cardWidth, card.measuredHeight)
        canvas.save()
        canvas.translate((w - cardWidth) / 2f, (h - card.measuredHeight) / 2f)
        card.draw(canvas)
        canvas.restore()
        File(path).parentFile?.mkdirs()
        FileOutputStream(path).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Draws [base], then [overlay] on top of it, so a dialog is seen over the screen it sits on. */
    private fun drawOver(base: View, overlay: View, w: Int, h: Int, path: String) {
        base.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        base.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        base.draw(canvas)
        overlay.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        overlay.layout(0, 0, w, h)
        overlay.draw(canvas)
        File(path).parentFile?.mkdirs()
        FileOutputStream(path).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(view: View, w: Int, h: Int, path: String) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(path).parentFile?.mkdirs()
        FileOutputStream(path).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The status line while a session runs by itself, and again when capture was refused. */
    @Test
    fun renderRecording() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        // No seeding: the package comes from the game's own profile, as it will on his phone.
        GameProfiles.load(app)
        AutoRecord.setAutoEnabled(app, true)
        LiveStatus.onAccount(app, true, "")
        LiveStatus.onRecordingStarted(withImages = true, automatic = true)
        LiveStatus.onCaptureConsent(true)
        LiveStatus.onFrameSeen()
        LiveStatus.onFrameSeen()
        LiveStatus.onTouch("لمسة")
        LiveStatus.onStepSaved()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
        scrollToStatus(activity, scroll)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1400))
        draw(decor, w, h, Render.path("shot-recording.png"))

        // The same line when he refuses the capture dialog: taps and timing, no pictures. A fresh
        // page, because the line is written when the section binds.
        activity.finish()
        LiveStatus.onRecordingStopped()
        LiveStatus.onRecordingStarted(withImages = false, automatic = true)
        LiveStatus.onTouch("لمسة")
        val blind = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val bdecor = blind.window.decorView
        bdecor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        bdecor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bscroll = blind.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
        scrollToStatus(blind, bscroll)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        draw(bdecor, w, h, Render.path("shot-recording-blind.png"))
    }

    /** Scrolls the page so a given line sits at [offsetDp] from the top, and returns it. */
    private fun scrollToText(
        activity: MainActivity,
        scroll: android.widget.ScrollView,
        needle: String,
        offsetDp: Int = 420
    ): android.widget.TextView? {
        var found: android.widget.TextView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is android.widget.TextView && v.text?.contains(needle) == true) { found = v; return }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(scroll)
        val line = found ?: return null
        var top = 0
        var node: View = line
        while (node !== scroll) {
            top += node.top
            node = node.parent as? View ?: break
        }
        val d = activity.resources.displayMetrics.density
        scroll.scrollTo(0, (top - (offsetDp * d).toInt()).coerceAtLeast(0))
        return line
    }

    /** Scrolls the page so the live status line sits in view, and returns it. */
    private fun scrollToStatus(activity: MainActivity, scroll: android.widget.ScrollView): android.widget.TextView? {
        var found: android.widget.TextView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is android.widget.TextView && v.text?.contains("بسجّل") == true) { found = v; return }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(scroll)
        val line = found ?: return null
        var top = 0
        var node: View = line
        while (node !== scroll) {
            top += node.top
            node = node.parent as? View ?: break
        }
        val d = activity.resources.displayMetrics.density
        // Low in the frame, so the card above the line clears the fade instead of crossing it.
        scroll.scrollTo(0, (top - (420 * d).toInt()).coerceAtLeast(0))
        return line
    }

    /** The same page before any session taught it the game: nothing baked in, and it says so. */
    @Test
    fun renderRecordingUnknown() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        LiveStatus.onAccount(app, true, "")
        LiveStatus.onRecordingStarted(withImages = true, automatic = true)
        LiveStatus.onCaptureConsent(true)
        LiveStatus.onFrameSeen()
        LiveStatus.onFrameSeen()
        LiveStatus.onTouch("لمسة")
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
        scrollToStatus(activity, scroll)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1400))
        draw(decor, w, h, Render.path("shot-recording-unknown.png"))
    }

    /** The switch row that shows automatic recording is on. */
    @Test
    fun renderAutoRow() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AutoRecord.setAutoEnabled(app, true)
        LiveStatus.onRecordingStopped()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
        scrollToText(activity, scroll, "التسجيل التلقائي", 165)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        draw(decor, w, h, Render.path("shot-auto-on.png"))
        scrollToText(activity, scroll, "بتسجل لوحدها", 165)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        draw(decor, w, h, Render.path("shot-auto-on-2.png"))
    }

    /** The one screen: the live line, then the events list. */
    @Test
    fun renderHome() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        draw(decor, w, h, Render.path("shot-home.png"))
    }

    /** The same screen while it records, with one failure line under the status. */
    @Test
    fun renderHomeRecording() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        GameProfiles.load(app)
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onAccount(app, true, "")
        LiveStatus.onRecordingStarted(withImages = true, automatic = true)
        LiveStatus.onCaptureConsent(true)
        LiveStatus.onFrameSeen()
        LiveStatus.onFrameSeen()
        LiveStatus.onTouch("لمسة")
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        draw(decor, w, h, Render.path("shot-home-recording.png"))
    }

    /** Two window rows for the home screen: one taught, one not. */
    private fun seedWindow(context: android.content.Context, account: String) {
        val images = File(context.filesDir, "accounts/$account/images").apply { mkdirs() }
        val dir = File(context.filesDir, "accounts/$account/window").apply { mkdirs() }
        fun crop(name: String, label: String): String {
            val bmp = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(0xFF14161B.toInt())
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFD98A.toInt()
                textSize = 34f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            canvas.drawText(label, 90f, 105f, paint)
            val file = File(images, name)
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return file.absolutePath
        }
        val steps = org.json.JSONArray().also { array ->
            for (i in 0 until 3) {
                array.put(
                    org.json.JSONObject()
                        .put("id", "step-$i")
                        .put("image", crop("home-row-$i.png", "${i + 1}"))
                        .put("action", if (i == 2) "finished" else "tap")
                        .put("timeoutMs", 15000)
                        .put("stable", 0.9)
                        .put("fragile", false)
                        .put("anchor", "الجزء الثابت: 90% من الصورة")
                )
            }
        }
        File(dir, "underwater-spear.json").writeText(
            org.json.JSONObject()
                .put("id", "underwater-spear")
                .put("name", "الصيد بالرمح تحت الماء")
                .put("autoPlay", false)
                .put("path", steps)
                .put("play", org.json.JSONArray())
                .toString(2)
        )
        File(dir, "bats.json").writeText(
            org.json.JSONObject()
                .put("id", "bats")
                .put("name", "مصفوفة الخفافيش")
                .put("autoPlay", false)
                .put("path", org.json.JSONArray())
                .put("play", org.json.JSONArray())
                .toString(2)
        )
    }

    /** A fresh install, exactly as it ships: no rows, and no account claim. */
    /** A row that failed three runs in a row: it says why, and its one button teaches it again. */
    @Test
    fun renderHomeBenched() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        val events = File(app.filesDir, "accounts/acc1/events").apply { mkdirs() }
        val id = File(app.filesDir, "accounts/acc1/window").listFiles()!!
            .filter { it.name.endsWith(".json") }.sortedBy { it.name }.first().nameWithoutExtension
        File(events, "$id.json").writeJsonAtomic(
            org.json.JSONObject().put("id", id).put("state", "review")
                .put("stats", org.json.JSONObject().put("streak", EventStore.FAILS_TO_BENCH)).toString()
        )
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        draw(decor, w, h, Render.path("shot-home-benched.png"))
    }

    /** The home with a warning line under the state: what a failed teach looks like. */
    @Test
    fun renderHomeWarning() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        TeachDiag.report(app, TeachDiag.Cause.NO_FRAMES)
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        draw(decor, w, h, Render.path("shot-home-warning.png"))
    }

    @Test
    fun renderHomeEmpty() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "accounts").deleteRecursively()
        GameProfiles.load(app)
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        draw(decor, w, h, Render.path("shot-home-empty.png"))
    }

    /**
     * The top edge with the status bar area included. On a device the page is drawn behind the
     * transparent bar, so the strip at the top is the field itself; the inset here is the only
     * simulated part, the colour is the real backdrop.
     */
    @Test
    fun renderTopEdge() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()

        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val w = home.resources.displayMetrics.widthPixels
        val h = home.resources.displayMetrics.heightPixels
        val inset = (24 * home.resources.displayMetrics.density).toInt()
        home.findViewById<android.view.ViewGroup>(android.R.id.content)
            .getChildAt(0).setPadding(0, inset, 0, 0)
        draw(home.window.decorView, w, h, Render.path("shot-edge-home.png"))

        val settings = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        settings.findViewById<android.view.ViewGroup>(android.R.id.content)
            .getChildAt(0).setPadding(0, inset, 0, 0)
        draw(settings.window.decorView, w, h, Render.path("shot-edge-settings.png"))

        val browse = Robolectric.buildActivity(BrowseActivity::class.java).setup().get()
        browse.findViewById<android.view.ViewGroup>(android.R.id.content)
            .getChildAt(0).setPadding(0, inset, 0, 0)
        draw(browse.window.decorView, w, h, Render.path("shot-edge-account.png"))
    }

    /**
     * A page opened over the one before it: the page underneath is snapshotted and blurred once,
     * and the new page draws its glass over that. Rendered as the two pages he sees in a row.
     */
    @Test
    fun renderOverBlur() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()

        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val w = home.resources.displayMetrics.widthPixels
        val h = home.resources.displayMetrics.heightPixels
        draw(home.window.decorView, w, h, Render.path("shot-over-home.png"))

        val started = System.nanoTime()
        val captured = PageBackdrop.capture(home)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000.0
        println("backdrop captured: " + captured + " in " + elapsedMs + " ms, blur " + PageBackdrop.lastBlurMs + " ms")

        val settings = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        draw(settings.window.decorView, w, h, Render.path("shot-over-settings.png"))

        PageBackdrop.capture(settings)
        val browse = Robolectric.buildActivity(BrowseActivity::class.java).setup().get()
        draw(browse.window.decorView, w, h, Render.path("shot-over-accounts.png"))

        val gallery = Robolectric.buildActivity(GalleryActivity::class.java).setup().get()
        draw(gallery.window.decorView, w, h, Render.path("shot-gallery.png"))
    }

    /** The events key open: every event inside one key, with its state and its teach action. */
    @Test
    fun renderEventsKeyOpen() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        settle()
        // Open the key by pressing it, as he would.
        val field = HomeActivity::class.java.getDeclaredField("eventsOpen")
        field.isAccessible = true
        field.setBoolean(activity, true)
        val build = HomeActivity::class.java.getDeclaredMethod("build")
        build.isAccessible = true
        build.invoke(activity)
        settle()
        draw(decor, w, h, Render.path("shot-home-events-open.png"))
    }

    /**
     * Three strengths of the glass over real app content. The page behind is the settings screen,
     * not home itself: sampling the same page would draw a blurred copy of the very text that sits
     * on the card, which is the halo, and that is not what a page opened over another looks like.
     */
    @Test
    fun renderGlassSamples() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()

        // The page that ends up behind: settings, rendered once and known good.
        val behind = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val w = behind.resources.displayMetrics.widthPixels
        val h = behind.resources.displayMetrics.heightPixels
        behind.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        behind.window.decorView.layout(0, 0, w, h)
        settle()
        draw(behind.window.decorView, w, h, Render.path("shot-glass-source.png"))
        val page = android.graphics.BitmapFactory.decodeFile(Render.path("shot-glass-source.png"))
        println("glass backdrop adopted: " + PageBackdrop.adopt(page, w))

        for (variant in 0..2) {
            SoftGlass.variantNow = variant
            val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
            activity.window.decorView.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            activity.window.decorView.layout(0, 0, w, h)
            settle()
            draw(activity.window.decorView, w, h, Render.path("shot-glass-") + variant + ".png")
        }
        SoftGlass.variantNow = 1
    }

    /** Home on the new field: middle strength, specular as a corner bloom, nothing behind but depth. */
    @Test
    fun renderGlassField() {
        val app = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        app.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(app)
        AccountStore.dir(app, "acc1").deleteRecursively()
        seedWindow(app, "acc1")
        app.getSharedPreferences("accounts", android.content.Context.MODE_PRIVATE)
            .edit().putString("active", "acc1").apply()
        LiveStatus.onRecordingStopped()
        TeachDiag.clear()
        SoftGlass.variantNow = 1
        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val w = activity.resources.displayMetrics.widthPixels
        val h = activity.resources.displayMetrics.heightPixels
        activity.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        activity.window.decorView.layout(0, 0, w, h)
        settle()
        draw(activity.window.decorView, w, h, Render.path("shot-glass-field.png"))
    }
}

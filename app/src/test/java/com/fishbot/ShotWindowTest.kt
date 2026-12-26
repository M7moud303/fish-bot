package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.fishbot.render.Render
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The settings window in both faces.
 *
 * One container owns the insets, the corner, the emboss, the two fog bands and the day scrim; this
 * draws the page inside it at night and in daylight, from the same code the phone runs. The point of
 * the pair is that the geometry does not move between them - only the material does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotWindowTest {

    private fun findScroll(v: View): android.widget.ScrollView? = when (v) {
        is android.widget.ScrollView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findScroll(v.getChildAt(it)) }
        else -> null
    }

    private fun shot(v: View, name: String) {
        // The view's own size, not the screen's: the window is laid out at the phone's size here,
        // and drawing it into a screen-sized bitmap clipped the bottom off the picture.
        val bmp = Bitmap.createBitmap(
            v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        v.draw(Canvas(bmp))
        FileOutputStream(File(Render.path(name))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT " + Render.path(name))
    }

    @Test
    fun theLogPage() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        com.fishbot.record.RunLedger.append(
            app,
            com.fishbot.record.RunLedger.line(
                at = System.currentTimeMillis() - 30_000,
                event = "حدث كامل", step = "الخطوة ١", attempt = 1, match = null,
                threshold = 0.86, waitedMs = 300, outcome = "اتلاقت"
            )
        )
        var tries = 0
        while (com.fishbot.record.RunLedger.read(app, 5).isEmpty() && tries < 40) {
            Thread.sleep(50); tries++
        }
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        activity.openEventsListPage()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "log-over-home.png")
        activity.finish()
    }

    @Test
    fun theEventsCardScrolled() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        fun seed(id: String, name: String, steps: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                (0 until steps).map { i ->
                    com.fishbot.record.EventRecorder.Step("$id-step-$i", null, 1)
                }
            )
        }
        seed("scroll-a", "حدث كامل", 7)
        seed("scroll-b", "حدث نصفه", 3)
        seed("scroll-c", "حدث من غير مسار", 0)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        // Every scroll view in the tree, the page's own first and the card's list after it.
        val scrolls = ArrayList<android.widget.ScrollView>()
        fun walk(v: View) {
            if (v is android.widget.ScrollView) scrolls.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        println("SCROLLS=" + scrolls.size + " heights=" + scrolls.map { it.height } +
            " ranges=" + scrolls.map { it.getChildAt(0)?.height })
        val cardList = scrolls.lastOrNull { it.height > 0 }
        cardList?.scrollTo(0, 40)
        println("CARD_SCROLL scrollY=" + (cardList?.scrollY ?: -1) +
            " canScroll=" + (cardList?.canScrollVertically(1) ?: false))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-card-scrolled.png")
        activity.finish()
    }

    @Test
    fun theGalleryPage() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        // Frames to look at: the gallery's own page with nothing in it says nothing about its grid.
        com.fishbot.ui.GalleryPage.previewFrames = (0 until 9).map { i ->
            com.fishbot.capture.Frame(
                android.net.Uri.parse("file:///tmp/render/gallery-frame-$i.jpg"),
                "frame$i",
                System.currentTimeMillis() - i * 3_600_000L
            )
        }
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        activity.openGalleryPage()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        // The list is loaded on a post: idle, then measure and lay out again, or the grid is still
        // empty when the frame is drawn.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "gallery-over-home.png")
        com.fishbot.ui.GalleryPage.previewFrames = null
        activity.finish()
    }

    @Test
    fun homeAtNight() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-night.png")
        activity.finish()
    }

    @Test
    fun homeInDaylight() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_DAY)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-day.png")
        activity.finish()
    }

    /**
     * A first install with «متقدم» open: no event rows at all, so this is the page the empty branch
     * builds. The card has to be here, because these are the only writers the six numeric settings
     * have.
     */
    @Test
    fun homeWithAdvancedOnAnEmptyInstall() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("open", true).commit()
        seedScene(app, detailed = false)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = root.measuredHeight.coerceAtLeast(1920)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, h)
        shot(root, "home-empty-advanced.png")
        activity.finish()
        app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("open", false).commit()
    }

    /**
     * Home with «متقدم» open, the whole page in one picture.
     *
     * The row remembers being open in the "home_advanced" preferences, so the frame is made the way
     * the phone makes it: the flag is set, then the page is built. Nothing is clicked and nothing is
     * faked - if the rows are not in the picture, the page did not put them there.
     *
     * Two event rows are seeded first. The card is on the empty path too now, but this frame is the
     * one he judges against a phone that has taught something, and an empty events list would hide
     * half the page behind the «سجّل حدث جديد» row.
     */
    @Test
    fun homeWithAdvancedOpen() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("open", true).commit()
        seedScene(app, detailed = false)
        // Two rows, so the page has its events list: with none it shows «سجّل حدث جديد» instead and
        // the frame would not be the phone he judges. (The card itself is on both paths now.)
        com.fishbot.store.EventRows.rename(app, "adv-one", "حدث كامل")
        com.fishbot.store.EventRows.saveSteps(
            app, "adv-one", "", com.fishbot.store.EventRows.KIND_PATH,
            (0 until 5).map { i ->
                com.fishbot.record.EventRecorder.Step(
                    "adv-step-$i",
                    android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
                    1
                )
            }
        )
        com.fishbot.store.EventRows.rename(app, "adv-two", "حدث نصفه")
        com.fishbot.store.EventRows.saveSteps(
            app, "adv-two", "", com.fishbot.store.EventRows.KIND_PATH,
            (0 until 3).map { i ->
                com.fishbot.record.EventRecorder.Step(
                    "adv2-step-$i",
                    android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
                    1
                )
            }
        )
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        val tall = 1080
        root.measure(
            View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = root.measuredHeight.coerceAtLeast(1920)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, tall, h)
        shot(root, "home-night-advanced.png")
        activity.finish()
        app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("open", false).commit()
    }

    /**
     * Home with events on it: three rows, one fully taught, one half, one with no path at all, and a
     * cover on the first. This is the frame that shows the event list's own layout - the cover, the
     * meta line and the bar - rather than a page with an empty list.
     */
    @Test
    fun homeWithEventsInDaylight() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_DAY)

        fun seed(id: String, name: String, steps: Int, withImage: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            if (steps > 0) {
                com.fishbot.store.EventRows.saveSteps(
                    app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                    (0 until steps).map { i ->
                        com.fishbot.record.EventRecorder.Step(
                            "$id-step-$i",
                            if (i < withImage) {
                                android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
                            } else null,
                            1
                        )
                    }
                )
            }
        }
        seed("shot-full", "حدث كامل", 7, 7)
        seed("shot-half", "حدث نصفه", 6, 3)
        seed("shot-none", "حدث من غير مسار", 0, 0)
        // A cover on the first row only: the frame has to show both a row with a picture and rows
        // with none, which is what the app will actually look like.
        // A cover with something in it: an empty bitmap is transparent and would look like a row
        // with no cover at all, which is the one thing this frame has to be able to tell apart.
        val coverBmp = android.graphics.Bitmap.createBitmap(240, 240, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(coverBmp).apply {
            drawColor(0xFF2E4A3A.toInt())
            drawCircle(120f, 120f, 70f, android.graphics.Paint().apply { color = 0xFFDDB75D.toInt() })
        }
        com.fishbot.record.EventCover.save(app, "shot-full", coverBmp)

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        // The covers decode on a worker: give it the time and drain the posts it makes before the
        // picture is taken, or the frame shows the reserved space and no image - a defect that only
        // exists in the harness.
        Thread.sleep(600)
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(300))
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-day-events.png")
        // The event rows sit below the fold on a 1920 frame, so the same page is shot again with
        // its list scrolled into view: a frame that cannot show the rows cannot show them right.
        val scroll = findScroll(root)
        scroll?.scrollTo(0, 1180)
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-day-events-scrolled.png")
        activity.finish()

        // The same page in night: it is the mode he judges against, and day is settled.
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        // A frame for the backdrop to blur, written where the capture path writes it: without one
        // the backdrop draws nothing and the page sits on the plain field.
        seedScene(app, detailed = false)
        val night = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val nightRoot = night.window.decorView
        nightRoot.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        nightRoot.layout(0, 0, 1080, 1920)
        Thread.sleep(600)
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(300))
        nightRoot.layout(0, 0, 1080, 1920)
        shot(nightRoot, "home-night-events.png")
        findScroll(nightRoot)?.scrollTo(0, 1180)
        nightRoot.layout(0, 0, 1080, 1920)
        shot(nightRoot, "home-night-events-scrolled.png")
        // The whole page in one image, top to bottom: he judges proportions, and a viewport cannot
        // show them. The decor is measured against its content and laid out at that height, so the
        // scroll host expands instead of clipping and one picture carries every block in order.
        run {
            val tall = 1080
            nightRoot.measure(
                View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val h = nightRoot.measuredHeight.coerceAtLeast(1920)
            nightRoot.measure(
                View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            nightRoot.layout(0, 0, tall, h)
            shot(nightRoot, "home-night-full.png")
            nightRoot.measure(
                View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            nightRoot.layout(0, 0, tall, 1920)
        }
        night.finish()

        // The same page at the same scroll, over a frame with detail across its whole height: the
        // only honest test of a translucent card is whether the picture reads through it, and a
        // scene that is dark below the fold cannot show that.
        seedScene(app, detailed = true)
        val detailed = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val detailedRoot = detailed.window.decorView
        detailedRoot.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        detailedRoot.layout(0, 0, 1080, 1920)
        Thread.sleep(600)
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(300))
        detailedRoot.layout(0, 0, 1080, 1920)
        findScroll(detailedRoot)?.scrollTo(0, 1180)
        detailedRoot.layout(0, 0, 1080, 1920)
        shot(detailedRoot, "home-night-detail-scrolled.png")

        // The live feed: the capture service hands its newest frame to LatestFrame while this page
        // is in front, and that - not the settings preview's file - is what the page draws on a
        // phone. A colour that exists nowhere else in the app proves the picture came from there.
        run {
            val live = android.graphics.Bitmap.createBitmap(120, 200, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(live).drawColor(0xFFB040E0.toInt())
            com.fishbot.ui.LatestFrame.publish(live)
            findBackdrop(detailedRoot)?.refresh()
            detailedRoot.layout(0, 0, 1080, 1920)
            shot(detailedRoot, "home-night-live.png")
        }
        detailed.finish()
    }

    /**
     * A frame for the backdrop, at the size and place the capture path writes it. [detailed] draws
     * structure across the whole 480x800 so a translucent card has something to show through it at
     * every height of the page; the plain one is the crude scene the earlier frames used.
     */
    /** The backdrop view, wherever the shell put it. */
    private fun findBackdrop(v: android.view.View): com.fishbot.ui.GameBackdrop? {
        if (v is com.fishbot.ui.GameBackdrop) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findBackdrop(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun seedScene(app: android.app.Application, detailed: Boolean) {
        val scene = android.graphics.Bitmap.createBitmap(480, 800, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(scene)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        if (!detailed) {
            c.drawColor(0xFF20303C.toInt())
            p.color = 0xFF3E6B52.toInt()
            c.drawCircle(240f, 220f, 180f, p)
            p.color = 0xFF6B4E2A.toInt()
            c.drawRect(0f, 560f, 480f, 800f, p)
        } else {
            // A game-like scene, not a test pattern: a lit sky, water, a bright object high up and a
            // busy one low down, so the blur has contrast to carry at the top of the page, in the
            // middle of the list and at the bottom of it.
            p.color = 0xFF1B3A5C.toInt()
            c.drawRect(0f, 0f, 480f, 800f, p)
            p.color = 0xFF2E6E8E.toInt()
            c.drawRect(0f, 120f, 480f, 470f, p)
            p.color = 0xFFF2C46B.toInt()
            c.drawCircle(360f, 96f, 64f, p)
            p.color = 0xFF2E4A2A.toInt()
            c.drawRect(0f, 470f, 480f, 800f, p)
            p.color = 0xFF4FD1C5.toInt()
            c.drawCircle(140f, 300f, 54f, p)
            c.drawRect(250f, 250f, 430f, 330f, p)
            p.color = 0xFFE8833A.toInt()
            c.drawCircle(90f, 560f, 46f, p)
            c.drawRect(180f, 520f, 340f, 610f, p)
            p.color = 0xFFB85CE8.toInt()
            c.drawRect(60f, 660f, 200f, 750f, p)
            c.drawCircle(380f, 700f, 58f, p)
            p.color = 0xFFE8E8F0.toInt()
            c.drawRect(0f, 440f, 480f, 452f, p)
            c.drawRect(300f, 150f, 320f, 430f, p)
        }
        java.io.FileOutputStream(java.io.File(app.filesDir, "last.jpg")).use {
            scene.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it)
        }
    }

    @Test
    fun theGalleryAndTheEventLevelInDaylight() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_DAY)

        // A real catalogue event: the event level reads the shared catalogue, so a row is not
        // enough - the earlier frame said «الحدث مش موجود» because the seed made a row and asked
        // for an event.
        val rowId = "day-check-event"
        val catalogue = File(com.fishbot.store.GlobalEvents.dir(app), "$rowId.json")
        catalogue.writeText(
            """{"name":"الصيد بالرمح تحت الماء","id":"$rowId","path":[],"play":[]}"""
        )
        com.fishbot.store.EventRows.rename(app, rowId, "صف اليوم")
        com.fishbot.store.EventRows.saveSteps(
            app, rowId, "", com.fishbot.store.EventRows.KIND_PATH,
            (0 until 2).map {
                com.fishbot.record.EventRecorder.Step(
                    "step-$it", android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888), 1
                )
            }
        )

        for ((activityClass, extra, name) in listOf(
            Triple(
                com.fishbot.ui.BrowseActivity::class.java,
                android.content.Intent(app, com.fishbot.ui.BrowseActivity::class.java)
                    .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowsePage.LEVEL_EVENT)
                    .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_EVENT, rowId)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                "window-event-day.png"
            )
        )) {
            val controller = if (extra == null) {
                Robolectric.buildActivity(activityClass).create().start()
            } else {
                Robolectric.buildActivity(activityClass, extra).create().start()
            }
            val activity = controller.get()
            val root = activity.window.decorView
            var window: View? = null
            fun find(v: View) {
                if (v.javaClass.simpleName.contains("WindowFrame")) window = v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
            }
            find(root)
            val frame = window ?: root
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            frame.layout(0, 0, 1080, 1920)
            shot(frame, name)
            activity.finish()
        }
    }

    /** «اللي البوت شايفه»: the live frame and the reads, as the page builds them. */
    @Test
    fun theBotViewPage() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        // One real read in the ledger, so the list is not empty in the frame: a line is what the
        // runner writes, and the page's job is to show it with its time.
        com.fishbot.record.RunLedger.append(
            app,
            com.fishbot.record.RunLedger.line(
                at = System.currentTimeMillis() - 65_000,
                event = "حدث كامل",
                step = "الخطوة ٣",
                attempt = 1,
                match = null,
                threshold = 0.86,
                waitedMs = 420,
                outcome = "اتلاقت"
            )
        )
        // The ledger writes on its own thread: wait for the line to be readable before the page
        // builds, or the frame shows an empty list and proves nothing.
        var tries = 0
        while (com.fishbot.record.RunLedger.read(app, 5).isEmpty() && tries < 40) {
            Thread.sleep(50); tries++
        }
        println("LEDGER_LINES=" + com.fishbot.record.RunLedger.read(app, 5).size)

        // The page is an overlay that stands on Home, so the frame is Home first and the page laid
        // over it. Rendering the page alone on black gave the glass nothing to show behind it, and
        // that is the one thing he is judging in these shots.
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        val host = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            ?: error("no content view to stand the page on")
        val page = com.fishbot.ui.BotViewPage(activity) { }
        page.standOn(host.getChildAt(0))
        host.addView(page, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // refresh() rebuilds the rows, and a rebuild needs a measure before it needs a layout:
        // laying out without measuring left every new row at 0x0, which is exactly the "rows never
        // paint" this frame kept showing.
        page.refresh()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        page.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        page.layout(0, 0, 1080, 1920)
        // Z-order and placement, child by child: a page whose measurements are all fine and shows
        // nothing is a layer problem until proven otherwise.
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i)
            println(
                "BOTVIEW child " + i + " " + c.javaClass.simpleName +
                    " vis=" + c.visibility + " alpha=" + c.alpha +
                    " l=" + c.left + " t=" + c.top + " w=" + c.width + " h=" + c.height +
                    (if (c is android.widget.TextView) " text=" + c.text else "")
            )
        }
        println("BOTVIEW ledger=" + com.fishbot.record.RunLedger.read(app, 5).size)
        shot(root, "window-botview.png")
        activity.finish()
    }

    @Test
    fun theTreeWindowAtNightAndInDaylight() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false

        for ((theme, name) in listOf(
            BotConfig.THEME_NIGHT to "window-tree-night.png",
            BotConfig.THEME_DAY to "window-tree-day.png"
        )) {
            BotConfigLoader.setTheme(app, theme)
            val intent = android.content.Intent(app, com.fishbot.ui.BrowseActivity::class.java)
                .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowsePage.LEVEL_TREE)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, intent)
                .create().start().get()
            val root = activity.window.decorView
            var window: View? = null
            fun find(v: View) {
                if (v.javaClass.simpleName.contains("WindowFrame")) window = v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
            }
            find(root)
            val frame = window ?: error("no WindowFrame in the tree page")
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            frame.layout(0, 0, 1080, 1920)
            shot(frame, name)
            activity.finish()
        }
    }
}

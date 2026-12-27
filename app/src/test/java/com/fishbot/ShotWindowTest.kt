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
        // A bright field behind home, for this frame only: glass over black is black, so a still of a
        // page over the black home cannot show that the page is transparent at all.
        com.fishbot.ui.HomeActivity.forceShellColor = 0xFFF2F3F5.toInt()
        com.fishbot.ui.AppBackdrop.forceColor = 0xFFF2F3F5.toInt()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        com.fishbot.record.RunLedger.append(
            app,
            com.fishbot.record.RunLedger.line(
                // A fixed instant: the log row prints HH:mm:ss from this value, so a line stamped
                // from the wall clock is a different picture every second of the day.
                at = 1798286370000L,
                event = "حدث كامل", step = "الخطوة ١", attempt = 1, match = null,
                threshold = 0.86, waitedMs = 300, outcome = "اتلاقت"
            )
        )
        var tries = 0
        while (com.fishbot.record.RunLedger.read(app, 5).isEmpty() && tries < 40) {
            Thread.sleep(50); tries++
        }
        // Rows, not the empty state: the page he is judging is the page with his events on it.
        fun seed(id: String, name: String, steps: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                (0 until steps).map { i ->
                    com.fishbot.record.EventRecorder.Step("$id-step-$i", null, 1)
                }
            )
        }
        seed("log-a", "حدث كامل", 7)
        seed("log-b", "حدث نصفه", 3)
        seed("log-c", "حدث من غير مسار", 0)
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


    /** The gallery's corner with a real blurred backdrop behind the glass, at 3x. */

    /**
     * One frame with the page, a card and a button in it, so the three can be compared as material
     * and not by eye across two pictures.
     *
     * Home at night with «متقدم» unfolded: the page itself, the advanced card, its rows and the
     * «الكل» pill on the events card are all in the one picture. No event names are seeded on
     * purpose - a name nobody has is a placeholder, and a placeholder is what he rejects.
     */
    @Test
    fun oneMaterialPageCardAndButton() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("open", true).commit()
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        val scroll = findScroll(root)
        println("ONEMATERIAL scroll=" + (scroll != null) + " h=" + (scroll?.height ?: 0))
        scroll?.scrollTo(0, scroll.getChildAt(0).height)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "one-material.png")
        activity.finish()
    }


    /**
     * The event's own page, in his frame's shape.
     *
     * The row is built here rather than taught, because a harness has no taught events; what it
     * carries is the app's own data shape - step ids, actions, one fragile step, a last run that
     * happened today - and the name is the ordinal the game itself shows («حدث 1»), which is what
     * his own frame calls it. No invented descriptive name.
     */
    @Test
    fun theEventDetailPage() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)

        // Real pictures for the step thumbnails: a small bitmap each, written where a taught crop
        // would be. A step row with no picture draws the placeholder, which is not what he is judging.
        fun crop(name: String, tint: Int): String {
            val f = File("/tmp/render/$name.png")
            val b = Bitmap.createBitmap(100, 78, Bitmap.Config.ARGB_8888)
            Canvas(b).drawColor(tint)
            FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return f.absolutePath
        }
        fun step(id: String, action: com.fishbot.record.StepAction, image: String?) =
            com.fishbot.record.FlowStep(
                id = id,
                image = image,
                action = action,
                timeoutMs = 8000L,
                fallback = com.fishbot.record.StepFallback.RETRY
            )
        val path = listOf(
            step("p1", com.fishbot.record.StepAction.TAP, crop("step-p1", 0xFF3A4048.toInt())),
            step("p2", com.fishbot.record.StepAction.TAP, crop("step-p2", 0xFF444B54.toInt())),
            step("p3", com.fishbot.record.StepAction.WAIT, crop("step-p3", 0xFF4E5560.toInt()))
        )
        val play = (1..5).map {
            step("g$it", com.fishbot.record.StepAction.TAP, crop("step-g$it", 0xFF3F464E.toInt()))
        }
        val row = com.fishbot.store.EventRow(
            id = "ev-1",
            name = "حدث 1",
            names = listOf("حدث 1"),
            path = path,
            play = play,
            pathNotes = listOf(
                com.fishbot.record.StepNote("p2", "", true, 0.71f),
                com.fishbot.record.StepNote("p3", "", false, 0.93f)
            ),
            updatedAt = System.currentTimeMillis(),
            stopNote = ""
        )
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        // His phone runs Arabic, so the frame is laid out right to left: the back button is on the
        // right and the page's own control on the left, which is the rule he set. Without this the
        // harness lays the page out left to right and the picture says the opposite of the app.
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        activity.openEventDetailPage(row)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "event-detail.png")
        activity.finish()
    }


    /**
     * The gallery with nothing in it - the page he screenshotted from his own phone.
     *
     * It is what a first run shows, so it gets the same header rhythm as the event page and a card
     * in the page's own material, not a line floating in a blurred field.
     */
    @Test
    fun theEmptyGallery() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        com.fishbot.ui.GalleryPage.previewFrames = emptyList()
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        activity.openGalleryPage()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "gallery-empty.png")
        activity.finish()
    }

    @Test
    fun theGalleryCornerWithGlass() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        com.fishbot.ui.GalleryPage.previewFrames = (0 until 9).map { i ->
            com.fishbot.capture.Frame(
                android.net.Uri.parse("file:///tmp/render/gallery-frame-$i.jpg"),
                "frame$i",
                1798286400000L - i * 3_600_000L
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
        // Home, photographed and blurred the way the app does it, so the ring has something real to
        // bend. Without this a corner frame shows a panel and proves nothing.
        val backdrop = com.fishbot.ui.CardBlur.captureSource(
            activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0),
            16,
            0.5f
        )
        println("GLASSCORNER backdrop=" + (backdrop?.width ?: 0) + "x" + (backdrop?.height ?: 0))
        com.fishbot.ui.WindowFrame.backdropForTest = backdrop
        activity.openGalleryPage()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "gallery-glass-corner.png")
        com.fishbot.ui.WindowFrame.backdropForTest = null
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
        com.fishbot.ui.GalleryPage.clock = { 1798286400000L }
        com.fishbot.ui.GalleryPage.previewFrames = (0 until 9).map { i ->
            com.fishbot.capture.Frame(
                android.net.Uri.parse("file:///tmp/render/gallery-frame-$i.jpg"),
                "frame$i",
                1798286400000L - i * 3_600_000L
            )
        }

        // The same page at two washes, so he picks a number rather than a description. Everything
        // else - band, tiles, bar - is identical between the two frames.
        fun renderWash(wash: Float, file: String) {
            com.fishbot.ui.HomeActivity.pageWash = wash
            val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
                .create().start().resume().get()
            val root = activity.window.decorView
            fun lay() {
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, 1080, 1920)
            }
            lay()
            activity.openGalleryPage()
            lay()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            lay()
            shot(root, file)
            activity.finish()
        }

        renderWash(0.04f, "gallery-wash-4.png")
        renderWash(0.06f, "gallery-wash-6.png")
        renderWash(0.08f, "gallery-wash-8.png")
        com.fishbot.ui.HomeActivity.pageWash = 0.06f
        com.fishbot.ui.GalleryPage.previewFrames = null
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
        com.fishbot.record.EventCover.save(app, com.fishbot.store.AccountStore.active(app), "shot-full", coverBmp)

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        // The covers decode on a worker: wait until the page has stopped changing before the
        // picture is taken, or the frame shows the reserved space and no image - a defect that only
        // exists in the harness. A fixed sleep here was the harness's guess at how long.
        ShotWait.forCovers(root)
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
        val night = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val nightRoot = night.window.decorView
        nightRoot.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        nightRoot.layout(0, 0, 1080, 1920)
        ShotWait.forCovers(nightRoot)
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
        val detailed = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val detailedRoot = detailed.window.decorView
        detailedRoot.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        detailedRoot.layout(0, 0, 1080, 1920)
        ShotWait.forCovers(detailedRoot)
        detailedRoot.layout(0, 0, 1080, 1920)
        findScroll(detailedRoot)?.scrollTo(0, 1180)
        detailedRoot.layout(0, 0, 1080, 1920)
        shot(detailedRoot, "home-night-detail-scrolled.png")

        detailed.finish()
    }

    /**
     * A frame for the backdrop, at the size and place the capture path writes it. [detailed] draws
     * structure across the whole 480x800 so a translucent card has something to show through it at
     * every height of the page; the plain one is the crude scene the earlier frames used.
     */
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
    /** Browse, the one page that is its own Activity: the same chrome, no frost behind it. */
    @Test
    fun theBrowseTree() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        val intent = android.content.Intent(app, com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(
                com.fishbot.ui.BrowseActivity.EXTRA_LEVEL,
                com.fishbot.ui.BrowseActivity.LEVEL_TREE
            )
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val controller = org.robolectric.Robolectric.buildActivity(
            com.fishbot.ui.BrowseActivity::class.java, intent
        )
        val activity = controller.create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shot(root, "browse-tree.png")
        activity.finish()
    }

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
                // A fixed instant: the row prints HH:mm:ss from it.
                at = 1798286335000L,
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
        // Through the activity's own door, not built by hand: the shell that welds the glass and the
        // back button into every page is part of what he is judging, and a page built straight onto
        // the content view showed neither.
        activity.showBotView()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        fun findBotView(v: android.view.View): com.fishbot.ui.BotViewPage? = when (v) {
            is com.fishbot.ui.BotViewPage -> v
            is android.view.ViewGroup -> (0 until v.childCount)
                .firstNotNullOfOrNull { findBotView(v.getChildAt(it)) }
            else -> null
        }
        val page = findBotView(root)
            ?: error("the door did not put the bot page on the window")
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

    /**
     * Home as one image: the whole scrollable page, from the top band to the last row of the
     * advanced card.
     *
     * A viewport still leaves the rest of the page out of the picture, and what he is checking is
     * the page, not the window it opens in. The decor is laid out at the content's own height
     * instead of the phone's, so nothing is below the fold.
     *
     * The page is seeded through the real row path first - two taught events with pictures - so the
     * counters and the tiles carry real numbers rather than an empty install's.
     */
    @Test
    fun homeFullPage() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)

        fun seed(id: String, name: String, pathSteps: Int, playSteps: Int, withImage: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                (0 until pathSteps).map { i ->
                    com.fishbot.record.EventRecorder.Step(
                        "$id-p$i",
                        if (i < withImage) android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888) else null,
                        1
                    )
                }
            )
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PLAY,
                (0 until playSteps).map { i ->
                    com.fishbot.record.EventRecorder.Step(
                        "$id-g$i",
                        if (i < withImage) android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888) else null,
                        1
                    )
                }
            )
        }
        seed("full-one", "حدث كامل", 7, 5, 7)
        seed("full-two", "حدث نصه", 6, 3, 3)
        val coverBmp = android.graphics.Bitmap.createBitmap(240, 240, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(coverBmp).apply {
            drawColor(0xFF2E4A3A.toInt())
            drawCircle(120f, 120f, 70f, android.graphics.Paint().apply { color = 0xFFDDB75D.toInt() })
        }
        com.fishbot.record.EventCover.save(app, com.fishbot.store.AccountStore.active(app), "full-one", coverBmp)

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        ShotWait.forCovers(root)
        var scroll: android.widget.ScrollView? = null
        fun find(v: View) {
            if (scroll != null) return
            if (v is android.widget.ScrollView) {
                scroll = v
                return
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(root)
        val content = scroll?.getChildAt(0)?.height ?: 0
        val full = (content + 240).coerceAtLeast(1920)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(full, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, full)
        ShotWait.forCovers(root)
        // The cards' frost comes from the page's own capture. Without forcing it here the harness
        // draws every card flat, which is not the app - the phone captures on settle.
        scroll?.let { com.fishbot.ui.PageGlass.of(it)?.captureNow(force = true) }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.layout(0, 0, 1080, full)
        shot(root, "home-full.png")
        activity.finish()
    }

    /**
     * Home scrolled, so the three things that are invisible on a black page at rest can be seen.
     *
     * The band, the bottom fog zone and the 303 card's blur all need something passing under them:
     * over empty black they are black on black, which is why he could not find them. This scrolls
     * the page until a card is under the band and another sits in the bottom zone, with the pinned
     * card over the moving list.
     */
    @Test
    fun homeScrolled() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)

        fun seed(id: String, name: String, pathSteps: Int, withImage: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                (0 until pathSteps).map { i ->
                    com.fishbot.record.EventRecorder.Step(
                        "$id-p$i",
                        if (i < withImage) android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888) else null,
                        1
                    )
                }
            )
        }
        seed("scroll-one", "حدث كامل", 7, 7)
        seed("scroll-two", "حدث نصه", 6, 3)

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        ShotWait.forCovers(root)
        var scroll: android.widget.ScrollView? = null
        fun find(v: View) {
            if (scroll != null) return
            if (v is android.widget.ScrollView) {
                scroll = v
                return
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(root)
        // The card is hoisted into its floating overlay from a posted runnable: without draining the
        // looper the harness photographs a page where the card was never hoisted, which is not the
        // app - the real one pins it on the first frame. Called directly as well, because the post
        // runs before the page has been laid out and the hoist needs the card's real height.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        activity.pinCard()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        scroll?.scrollTo(0, 620)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        ShotWait.forCovers(root)
        // The card's gold glass photographs the page under it, and a page that was never captured
        // shows the flat fallback - which is what a frame without these two lines looks like. The
        // capture is taken here, after the scroll, so the card shows the rows that are behind it.
        scroll?.let { com.fishbot.ui.PageGlass.of(it)?.captureNow(force = true) }
        com.fishbot.ui.CardBlur.forceCapture(activity)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.layout(0, 0, 1080, 1920)
        shot(root, "home-scrolled.png")
        activity.finish()
    }

    /**
     * The events page over home, on the app's own black field.
     *
     * theLogPage paints a bright field behind home so a still can show that the page is
     * transparent. That is the right frame for the glass and the wrong one for judging the page he
     * actually sees: this one keeps the real black field, with rows on the page.
     */
    @Test
    fun theEventsPageOnBlack() {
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
        seed("ev-a", "حدث كامل", 7)
        seed("ev-b", "حدث نصفه", 3)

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
        shot(root, "events-page-black.png")
        activity.finish()
    }

    /**
     * A real spread of events, so the floating things can be judged over content instead of over
     * empty black: the events page at its top, the same page scrolled with the bar over rows, and
     * home scrolled a little with the 303 card over the list.
     */
    @Test
    fun manyEventsFloating() {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)

        fun seed(id: String, name: String, pathSteps: Int, playSteps: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                (0 until pathSteps).map { i ->
                    com.fishbot.record.EventRecorder.Step(
                        "$id-p$i",
                        android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
                        1
                    )
                }
            )
            com.fishbot.store.EventRows.saveSteps(
                app, id, "", com.fishbot.store.EventRows.KIND_PLAY,
                (0 until playSteps).map { i ->
                    com.fishbot.record.EventRecorder.Step(
                        "$id-g$i",
                        android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
                        1
                    )
                }
            )
        }
        val names = listOf(
            "حدث كامل", "حدث نصفه", "حدث الصبح", "حدث الليل", "حدث سريع",
            "حدث طويل", "حدث تاني", "حدث تالت", "حدث رابع", "حدث خامس"
        )
        names.forEachIndexed { i, n -> seed("many-$i", n, 5 + (i % 4), 3 + (i % 3)) }
        val cover = android.graphics.Bitmap.createBitmap(240, 240, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(cover).apply {
            drawColor(0xFF2E4A3A.toInt())
            drawCircle(120f, 120f, 70f, android.graphics.Paint().apply { color = 0xFFDDB75D.toInt() })
        }
        com.fishbot.record.EventCover.save(app, com.fishbot.store.AccountStore.active(app), "many-0", cover)

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        fun lay() {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 1920)
        }
        lay()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        ShotWait.forCovers(root)

        var scroll: android.widget.ScrollView? = null
        fun find(v: View) {
            if (scroll != null) return
            if (v is android.widget.ScrollView) {
                scroll = v
                return
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(root)
        scroll?.scrollTo(0, 260)
        lay()
        scroll?.let { com.fishbot.ui.PageGlass.of(it)?.captureNow(force = true) }
        com.fishbot.ui.CardBlur.forceCapture(activity)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        lay()
        shot(root, "many-home-scrolled.png")

        activity.openEventsListPage()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        lay()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        lay()
        shot(root, "many-events-top.png")

        // The last scroll view in the tree is the page's: home's own scroll is still under it, so the
        // first one found was home and the "scrolled" frame came out identical to the top one.
        val allScrolls = ArrayList<android.widget.ScrollView>()
        fun collect(v: View) {
            if (v is android.widget.ScrollView) allScrolls.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
        }
        collect(root)
        val pageScroll = allScrolls.lastOrNull()
        println("MANY scrolls=" + allScrolls.size + " pageScrollY=" + (pageScroll?.scrollY ?: -1))
        pageScroll?.scrollTo(0, 420)
        println("MANY after scrollY=" + (pageScroll?.scrollY ?: -1))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        lay()
        shot(root, "many-events-scrolled.png")
        activity.finish()
    }
}

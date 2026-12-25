package com.fishbot

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Writes the home page's real layout numbers - position, size, corner where the view carries one -
 * to /tmp/render/layout.tsv, in dp, top to bottom in the order the page stacks them. The diagram he
 * reads is drawn from this file, not from a screenshot, so every number on it is the layout's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class LayoutDumpTest {

    @Test
    fun dumpTheHomePageLayout() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        // The same three events the render harness teaches, so the page this dump measures is the
        // page he is looking at and not the empty state, which has three blocks and no events.
        fun seed(id: String, name: String, steps: Int) {
            com.fishbot.store.EventRows.rename(app, id, name)
            if (steps > 0) {
                com.fishbot.store.EventRows.saveSteps(
                    app, id, "", com.fishbot.store.EventRows.KIND_PATH,
                    (0 until steps).map { i ->
                        com.fishbot.record.EventRecorder.Step("$id-step-$i", null, 1)
                    }
                )
            }
        }
        seed("shot-full", "حدث كامل", 7)
        seed("shot-half", "حدث نصفه", 6)
        seed("shot-none", "حدث من غير مسار", 0)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 1920)
        Thread.sleep(800)
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(400))
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 1920)
        val d = app.resources.displayMetrics.density
        val out = StringBuilder()
        out.append("density\t$d\n")
        out.append("screen\t${decor.width / d}\t${decor.height / d}\n")
        val scroll = findScroll(decor)
        val column = (scroll?.getChildAt(0) as? ViewGroup)
        if (column != null) {
            out.append("column\t${column.paddingLeft / d}\t${column.paddingTop / d}\t${column.paddingRight / d}\t${column.paddingBottom / d}\n")
            for (i in 0 until column.childCount) {
                val v = column.getChildAt(i)
                if (v.visibility != View.VISIBLE) continue
                // top/left are the laid-out offsets inside the column; getLocationInWindow is 0 in
                // the harness because nothing is attached to a real window.
                val loc = intArrayOf(v.left, v.top)
                out.append(
                    "block\t$i\t${v.javaClass.simpleName}\t" +
                        "${fmt(loc[0] / d)}\t${fmt(loc[1] / d)}\t${fmt(v.width / d)}\t${fmt(v.height / d)}\t" +
                        "${fmt(v.measuredWidth / d)}\t${fmt(v.measuredHeight / d)}\n"
                )
                // A block's own rows: one line each, so a card holding rows is not one opaque box.
                if (v is ViewGroup) {
                    for (j in 0 until v.childCount) {
                        val c = v.getChildAt(j)
                        if (c.visibility != View.VISIBLE || c.height == 0) continue
                        val l2 = intArrayOf(v.left + c.left, v.top + c.top)
                        out.append(
                            "child\t$i.$j\t${c.javaClass.simpleName}\t" +
                                "${fmt(l2[0] / d)}\t${fmt(l2[1] / d)}\t${fmt(c.width / d)}\t${fmt(c.height / d)}\n"
                        )
                    }
                }
            }
        }
        File("/tmp/render").mkdirs()
        File("/tmp/render/layout-home.tsv").writeText(out.toString())
        // Every element, not every block: the diagram is drawn from this file, so each switch cell,
        // each event row and each label is in it with the Arabic text it draws.
        val deep = StringBuilder()
        deep.append("page\tdepth\tpath\tclass\ttext\tx\ty\tw\th\tradius\tpadL\tpadT\tpadR\tpadB\tmarginTop\n")
        if (column != null) walkDeep(deep, column, "home", 0, "", d, column.left, column.top)
        File("/tmp/render/layout-home-deep.tsv").writeText(deep.toString())

        // The same page with «متقدم» open, so the card's contents are measured rather than described.
        run {
            app.getSharedPreferences("home_advanced", android.content.Context.MODE_PRIVATE)
                .edit().putBoolean("open", true).commit()
            val open = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
                .create().start().get()
            val openDecor = open.window.decorView
            openDecor.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            openDecor.layout(0, 0, 1080, 1920)
            org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
                .idleFor(java.time.Duration.ofMillis(400))
            val openColumn = findScroll(openDecor)?.getChildAt(0) as? ViewGroup
            val adv = StringBuilder()
            adv.append("page\tdepth\tpath\tclass\ttext\tx\ty\tw\th\tradius\tpadL\tpadT\tpadR\tpadB\tmarginTop\n")
            if (openColumn != null) {
                walkDeep(adv, openColumn, "home-advanced", 0, "", d, openColumn.left, openColumn.top)
            }
            File("/tmp/render/layout-home-advanced.tsv").writeText(adv.toString())
            open.finish()
        }

        // The two sub-screens, through the calls a finger makes: the deck builds them, then the same
        // walk reads their trees.
        dumpDeckPage(activity, "events", 1, d)
        dumpDeckPage(activity, "eventsmodes", 2, d)
        dumpDeckPage(activity, "gallery", 3, d)
        activity.finish()
    }

    /** Opens a deck page and writes the same element-level dump for it. */
    private fun dumpDeckPage(activity: com.fishbot.ui.HomeActivity, name: String, index: Int, d: Float) {
        if (index >= 3) {
            activity.openGalleryPage()
            org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
                .idleFor(java.time.Duration.ofMillis(1200))
        }
        // The deck builds its second page from a post that the harness never drains, so ask for it
        // directly before reading: an empty slot is why the first attempts wrote home's tree.
        activity.buildEventsPageForTest()
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(400))
        val root = activity.deckPageForTest(index) ?: error("the deck is not holding page $index")
        // A layout pass of its own: a deck page the harness never showed has no positions, which is
        // why the first two files had every x, y, w and h at zero. Height is unspecified so a
        // scroll host expands to its content instead of clipping at the viewport.
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, 1080, root.measuredHeight.coerceAtLeast(1920))
        val out = StringBuilder()
        out.append("page\tdepth\tpath\tclass\ttext\tx\ty\tw\th\tradius\tpadL\tpadT\tpadR\tpadB\tmarginTop\n")
        walkDeep(out, root, name, 0, "", d, 0, 0)
        val texts = out.toString().lines().drop(1).map { it.split("\t").getOrNull(4) ?: "" }.toSet()
        // Home's own words: if they are here, the walk read the wrong page and the file is a lie.
        // Home's own words, and only ones the sub-page does not also draw: the events page's own
        // header is «الأحداث (3)», so that cannot be in the list.
        val homeOnly = listOf("أوتوبايليت", "اللي البوت شايفه", "الصور المسجلة")
        check(homeOnly.none { it in texts }) { "$name read the home page, not the $name screen" }
        File("/tmp/render/layout-$name-deep.tsv").writeText(out.toString())
    }

    /**
     * One row per element, depth first, with the text it draws and its place in dp. Coordinates are
     * absolute inside the page, so a row reads without adding its parents up.
     */
    private fun walkDeep(
        out: StringBuilder,
        v: View,
        page: String,
        depth: Int,
        path: String,
        d: Float,
        ox: Int,
        oy: Int
    ) {
        if (v.visibility != View.VISIBLE) return
        val x = (ox + v.left) / d
        val y = (oy + v.top) / d
        val text = when (v) {
            is android.widget.TextView -> v.text?.toString()?.replace("\t", " ")?.replace("\n", " ") ?: ""
            else -> ""
        }
        val radius = runCatching {
            val bg = v.background
            if (bg is android.graphics.drawable.GradientDrawable) fmt(bg.cornerRadius / d) else "-"
        }.getOrDefault("-")
        val lp = v.layoutParams as? android.view.ViewGroup.MarginLayoutParams
        out.append(
            "$page\t$depth\t$path\t${v.javaClass.simpleName}\t$text\t" +
                "${fmt(x)}\t${fmt(y)}\t${fmt(v.width / d)}\t${fmt(v.height / d)}\t$radius\t" +
                "${fmt(v.paddingLeft / d)}\t${fmt(v.paddingTop / d)}\t${fmt(v.paddingRight / d)}\t" +
                "${fmt(v.paddingBottom / d)}\t${fmt((lp?.topMargin ?: 0) / d)}\n"
        )
        if (depth >= 8) return
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val c = v.getChildAt(i)
                walkDeep(out, c, page, depth + 1, if (path.isEmpty()) "$i" else "$path.$i", d, ox + v.left, oy + v.top)
            }
        }
    }

    private fun fmt(v: Float): String = String.format("%.1f", v)

    private fun findScroll(v: View): android.widget.ScrollView? = when (v) {
        is android.widget.ScrollView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findScroll(v.getChildAt(it)) }
        else -> null
    }
}

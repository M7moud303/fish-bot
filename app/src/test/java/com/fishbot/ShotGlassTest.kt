package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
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
import com.fishbot.render.Render

/**
 * The card's glass with rows behind it.
 *
 * He asked for the list to run under the card and for the card to be see-through, so the rows go by
 * blurred behind it. That cannot be argued: the picture has to show the card's interior carrying the
 * shape of the rows instead of a flat field. This draws home at rest and then scrolled so two rows
 * sit behind the card, from the same code the phone runs.
 *
 * The two pictures are only worth looking at if the list really holds rows and really scrolled, so
 * both are asserted: a seed in the wrong directory used to produce two identical pictures and no way
 * to tell why.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotGlassTest {

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        }
        return null
    }


    /**
     * The page capture's own row profile: mean, min and max luminance every 16 bitmap rows.
     *
     * A flat card interior can come from a crop in the wrong place or from a capture with nothing in
     * it, and the two look identical in the finished frame. This prints where the structure actually
     * is inside the bitmap, so the crop rect can be checked against the data instead of against a
     * theory about which space the capture is in.
     */
    private fun dumpPage(page: android.graphics.Bitmap?, tag: String) {
        if (page == null || page.isRecycled) {
            println("PAGE $tag null")
            return
        }
        val w = page.width
        val h = page.height
        val px = IntArray(w * h)
        page.getPixels(px, 0, w, 0, 0, w, h)
        val sb = StringBuilder()
        var y = 0
        while (y < h) {
            var sum = 0
            var min = 255
            var max = 0
            var n = 0
            var x = 0
            while (x < w) {
                val c = px[y * w + x]
                val v = (android.graphics.Color.red(c) + android.graphics.Color.green(c) +
                    android.graphics.Color.blue(c)) / 3
                sum += v
                if (v < min) min = v
                if (v > max) max = v
                n++
                x += 4
            }
            sb.append("y").append(y).append("=").append(sum / n).append("[").append(min)
                .append("-").append(max).append("] ")
            y += 16
        }
        println("PAGE $tag ${w}x${h} $sb")
    }

    private fun shot(v: View, name: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(Render.path(name))).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SHOT " + Render.path(name))
    }

    private fun seedEvents(count: Int) {
        val app = RuntimeEnvironment.getApplication()
        // An account has to exist before there is an active one to seed under.
        if (com.fishbot.store.AccountStore.count(app) == 0) com.fishbot.store.AccountStore.add(app)
        // The rows go where EventRows reads them - the active account's own window directory
        // (EventRows.dir, EventRows.kt:466) - and not into the app's files directory, where nothing
        // reads them and the list comes out empty.
        val dir = File(
            com.fishbot.store.AccountStore.dir(app, com.fishbot.store.AccountStore.active(app)),
            "window"
        ).apply { mkdirs() }
        for (i in 1..count) {
            File(dir, "ev$i.json").writeText("""{"name":"حدث $i"}""")
        }
        println("GLASS seeded $count rows in " + dir.absolutePath)
    }

    /**
     * The recycled-bitmap race, made deterministic: capture, draw, capture again, draw again. A
     * bitmap freed while a Canvas still holds it shows up on the second draw, and the two forced
     * captures guarantee a recycle happens between them instead of waiting for a settle that a
     * single-threaded harness may never schedule.
     */
    @Test
    fun captureThenDrawTwice() {
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        val list = findScroll(decor) ?: error("no scroll view in the page")
        for (pass in 0 until 3) {
            com.fishbot.ui.PageGlass.hostFor(list)?.captureNow(true)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
            val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(bmp))
            println("TWICE pass=" + pass + " ok")
        }
    }

    @Test
    fun rowsBehindTheCard() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        // The glass is the thing being photographed, so the capture path stays on: this is the one
        // render where the harness must not fall back to the flat plate.
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)

        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val d = dm.density
        val cardBottomDp = 24 + 12 + 28 + 84
        val list = findScroll(decor) ?: error("no scroll view in the page")
        val columnHeight = list.getChildAt(0)?.height ?: 0
        println(
            "GLASS column=$columnHeight height=${list.height} scrollY=${list.scrollY} " +
                "canScroll=${list.canScrollVertically(1)} cardBottom=${cardBottomDp}dp rows=" +
                ((list.getChildAt(0) as? android.view.ViewGroup)?.childCount)
        )
        assertTrue(
            "the list cannot scroll: the seeded rows are not in the directory EventRows reads",
            list.canScrollVertically(1)
        )

        com.fishbot.ui.PageGlass.of(list)?.captureNow(force = true)
        com.fishbot.ui.CardBlur.forceCapture(a)
        println("REST crop=" + com.fishbot.ui.CardBlur.lastCrop)
        shot(decor, "glass-rest.png")

        // Two rows behind the card: a row is 84dp with a 12dp gap, so 240dp of scroll puts one row
        // across the card's upper half and the next across its lower half.
        list.scrollTo(0, (240 * d).toInt())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        println("GLASS scrolled to=" + list.scrollY)
        assertTrue("the list did not scroll, so no row can be behind the card", list.scrollY > 0)
        com.fishbot.ui.PageGlass.of(list)?.captureNow(force = true)
        com.fishbot.ui.CardBlur.forceCapture(a)
        println("SCROLLED crop=" + com.fishbot.ui.CardBlur.lastCrop)
        shot(decor, "glass-rows-behind-card.png")
    }

    /**
     * The gold, stepped down. At 0x26 the gold is 85% of what the eye sees over the capture, so the
     * rows cannot read through it however strong the capture is. This draws the same scrolled frame
     * at five gold alphas so the frame where the rows first read through the card can be picked by
     * looking, not by arithmetic.
     *
     * If all five frames come out identical the card is not showing a capture at all - it is the
     * solid plate, which is what a capture that returned null falls back to, and the number printed
     * below says how many captures happened.
     */

    /**
     * His test: one card, alpha 255, on a black canvas. If the pale glow in the bottom-left corner
     * survives, it was the card's own paint; if it goes, it was the field behind the card.
     */
    /**
     * Which bitmap is the card actually showing? The card's own capture and the page's shared one
     * are two different images; the render agent dumped the page's and it looked fine, while the
     * card's face had no structure at all. This prints both, and the card's child order, so the
     * answer comes from the harness rather than from an assumption.
     */
    @Test
    fun whichCapture() {
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val list = findScroll(decor)
        list?.let { lv ->
            com.fishbot.ui.PageGlass.hostFor(lv)?.captureNow(true)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val page = list?.let { com.fishbot.ui.PageGlass.hostFor(it)?.bitmap }
        println("CAP page " + com.fishbot.ui.CardBlur.describe("page", page))
        println("CAP card " + com.fishbot.ui.CardBlur.lastCaptureInfo)

        // The card's child order, and what each child is.
        var badge: View? = null
        fun walk(v: View) {
            val g = v as? android.view.ViewGroup
            if (g != null && g.childCount >= 2) {
                var hasPlate = false
                for (i in 0 until g.childCount) {
                    if (g.getChildAt(i).javaClass.name.contains("Sheen")) hasPlate = true
                }
                if (hasPlate) badge = g
            }
            if (g != null) for (i in 0 until g.childCount) walk(g.getChildAt(i))
        }
        walk(decor)
        val card = badge as? android.view.ViewGroup
        if (card == null) {
            println("CAP card children NOT FOUND")
        } else {
            val names = StringBuilder()
            for (i in 0 until card.childCount) {
                names.append(i).append("=").append(card.getChildAt(i).javaClass.simpleName).append(" ")
            }
            println("CAP card ${card.width}x${card.height} children: $names")
        }
    }

    @Test
    fun cardOnBlack() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)

        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        // Any view in the tree whose background is the card material: the rows are not always
        // direct children of the column, and a row is a container with the drawable on it, not a
        // TextView with one. Walk the whole tree rather than guess a depth.
        val found = ArrayList<View>()
        fun walk(v: View) {
            if (v.background is com.fishbot.ui.RowDrawable) found.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)
        if (found.isEmpty()) {
            val seen = ArrayList<String>()
            fun dump(v: View, depth: Int) {
                if (seen.size < 40) {
                    seen.add(
                        " ".repeat(depth) + v.javaClass.simpleName + " bg=" +
                            (v.background?.javaClass?.simpleName ?: "none") +
                            " " + v.width + "x" + v.height
                    )
                }
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) dump(v.getChildAt(i), depth + 1)
            }
            dump(decor, 0)
            println("BLACKTEST tree " + seen.joinToString(" | "))
            error("no view in the page carries a RowDrawable")
        }
        println("BLACKTEST rows=" + found.size)
        val v = found.first { it.width > 0 && it.height > 0 }
        val w = v.width.coerceAtLeast(1)
        val h = v.height.coerceAtLeast(1)

        val alone = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(alone)
        c.drawColor(android.graphics.Color.BLACK)
        v.draw(c)
        FileOutputStream(File(Render.path("glass-card-on-black.png"))).use {
            alone.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        // The same row inside the page, for a side-by-side of the two bottom-left corners.
        val inPage = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c2 = Canvas(inPage)
        val loc = IntArray(2)
        v.getLocationInWindow(loc)
        c2.translate(-loc[0].toFloat(), -loc[1].toFloat())
        decor.draw(c2)
        FileOutputStream(File(Render.path("glass-card-in-page.png"))).use {
            inPage.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        fun corner(b: Bitmap): String {
            val x = (w * 0.10f).toInt().coerceIn(0, w - 1)
            val y = (h * 0.82f).toInt().coerceIn(0, h - 1)
            val p = b.getPixel(x, y)
            return String.format(
                "#%02X%02X%02X r=%d g=%d b=%d", android.graphics.Color.red(p),
                android.graphics.Color.green(p), android.graphics.Color.blue(p),
                android.graphics.Color.red(p), android.graphics.Color.green(p),
                android.graphics.Color.blue(p)
            )
        }
        println("BLACKTEST row=${w}x${h} alone=${corner(alone)} inPage=${corner(inPage)}")
        println("BLACKTEST shots " + Render.path("glass-card-on-black.png") + " " +
            Render.path("glass-card-in-page.png"))
    }


    /**
     * His bisection: one card, on black, with each layer of the draw order switched off in turn.
     * Six frames and a number per frame, so the layer that draws the bright left end is named
     * rather than argued about. Left is the left fifth of the card, middle the middle fifth.
     */
    @Test
    fun cardBisect() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)

        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val found = ArrayList<View>()
        fun walk(v: View) {
            if (v.background is com.fishbot.ui.RowDrawable) found.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)
        val v = found.firstOrNull { it.width > 0 && it.height > 0 }
            ?: error("no view in the page carries a RowDrawable")
        val w = v.width
        val h = v.height

        fun frame(name: String) {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(android.graphics.Color.BLACK)
            v.draw(c)
            FileOutputStream(File(Render.path("bisect-$name.png"))).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            fun mean(x0: Int, x1: Int): Double {
                var sum = 0.0
                var n = 0
                for (y in (h * 0.2f).toInt() until (h * 0.8f).toInt()) {
                    for (x in x0 until x1) {
                        val p = bmp.getPixel(x, y)
                        sum += (android.graphics.Color.red(p) + android.graphics.Color.green(p) +
                            android.graphics.Color.blue(p)) / 3.0
                        n++
                    }
                }
                return if (n == 0) 0.0 else sum / n
            }
            val left = mean((w * 0.05f).toInt(), (w * 0.25f).toInt())
            val mid = mean((w * 0.40f).toInt(), (w * 0.60f).toInt())
            println(
                "BISECT " + name.padEnd(10) + " left=" + String.format("%.1f", left) +
                    " middle=" + String.format("%.1f", mid) +
                    " delta=" + String.format("%+.1f", left - mid)
            )
        }

        val dc = com.fishbot.ui.DrawCost
        val keep = booleanArrayOf(dc.bake, dc.fill, dc.rim, dc.shine, dc.depth, dc.glass)
        // The baked bitmap is shared per size and colour, so every frame after the first would be
        // the first frame again. The bisection draws the layers live.
        dc.bake = false
        frame("all")
        dc.fill = false; frame("no-fill"); dc.fill = keep[1]
        dc.rim = false; frame("no-rim"); dc.rim = keep[2]
        dc.shine = true; frame("shine-on"); dc.shine = keep[3]
        dc.depth = false; frame("no-depth"); dc.depth = keep[4]
        dc.glass = false; frame("no-glass"); dc.glass = keep[5]
        dc.bake = keep[0]
        println("BISECT shots " + Render.path("bisect-all.png"))
    }


    /**
     * The 303 card, twice: once with nothing behind it and once with the list scrolled under it.
     * The second is the one that proves the glass - the face has to stay his olive-gold while the
     * rows show through it blurred.
     *
     * It also sweeps the gold: four alphas, each printing the face at five points across the card,
     * against the pre-glass frame's own measurement of (50, 46, 26). The number is then picked from
     * the table rather than from an eye.
     */
    @Test
    fun bannerMatch() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(8)

        // He wants gold now, not the pre-glass olive, so there is no target to match: the frames
        // are for him to judge and the numbers are so the sweep is comparable between renders.
        val target = intArrayOf(0, 0, 0)
        println("BANNER gold sweep - numeral #F7E3AE, rim #F5D77A, tint #F5D77A")

        fun faceMean(bmp: Bitmap, box: android.graphics.Rect): String {
            val xs = doubleArrayOf(0.15, 0.35, 0.5, 0.65, 0.85)
            val out = StringBuilder()
            var tr = 0.0; var tg = 0.0; var tb = 0.0; var n = 0
            for (f in xs) {
                val x = box.left + (box.width() * f).toInt()
                val y = box.centerY()
                val p = bmp.getPixel(x.coerceIn(0, bmp.width - 1), y.coerceIn(0, bmp.height - 1))
                val r = android.graphics.Color.red(p)
                val g = android.graphics.Color.green(p)
                val b = android.graphics.Color.blue(p)
                out.append(String.format(" %d,%d,%d", r, g, b))
                tr += r; tg += g; tb += b; n++
            }
            val mr = tr / n; val mg = tg / n; val mb = tb / n
            val delta = ((mr - target[0]) + (mg - target[1]) + (mb - target[2])) / 3.0
            return out.toString() + String.format(
                "  mean=(%.1f,%.1f,%.1f) delta=%+.1f", mr, mg, mb, delta
            )
        }

        for (alpha in intArrayOf(0x4D, 0x66, 0x80)) {
            com.fishbot.ui.GoldPlate.goldAlpha = alpha
            for (scrolled in booleanArrayOf(false, true)) {
                val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val dm = a.resources.displayMetrics
                val decor = a.window.decorView
                decor.measure(
                    View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
                )
                decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val list = findScroll(decor)
                if (scrolled && list != null) {
                    list.scrollTo(0, (list.getChildAt(0)?.height ?: 0) / 3)
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    decor.measure(
                        View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
                    )
                    decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                }
                // Is the band in the tree at all, and where? A missing layer cannot be tuned.
                val bands = ArrayList<String>()
                fun scan(v: View) {
                    val n = v.javaClass.simpleName
                    if (n.contains("Scrim") || n.contains("Top")) {
                        bands.add(n + "@" + v.left + "," + v.top + " " + v.width + "x" + v.height +
                            " vis=" + v.visibility + " alpha=" + v.alpha)
                    }
                    if (v is android.view.ViewGroup) for (i in 0 until v.childCount) scan(v.getChildAt(i))
                }
                scan(decor)
                println("BAND   " + (if (bands.isEmpty()) "NOT IN THE TREE" else bands.joinToString(" | ")))
                // Force the page capture, so the strip has a picture to frost with: the harness has
                // no scroll events, and without this the strip can only be the 30% black.
                list?.let { lv ->
                    com.fishbot.ui.PageGlass.hostFor(lv)?.let { g ->
                        g.captureNow(true)
                        org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    }
                }
                val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
                decor.draw(Canvas(bmp))
                run {
                    var band: com.fishbot.ui.HomeActivity.TopScrim? = null
                    fun find(v: View) {
                        if (v is com.fishbot.ui.HomeActivity.TopScrim) band = v
                        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
                    }
                    find(decor)
                    val b = band
                    println(
                        "BAND   " + if (b == null) "NOT IN THE TREE" else
                            "top=" + b.topPx + " bottom=" + b.bottomPx +
                                " size=" + b.width + "x" + b.height +
                                " frosted=" + b.lastFrosted +
                                " vis=" + b.visibility + " alpha=" + b.alpha
                    )
                }
                val name = "banner-" + Integer.toHexString(alpha) + if (scrolled) "-scrolled" else "-empty"
                FileOutputStream(File(Render.path(name + ".png"))).use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                // The banner's own rectangle: full width, inset, at the card's place on the page.
                val box = android.graphics.Rect(
                    (dm.widthPixels * 0.10f).toInt(), (dm.heightPixels * 0.06f).toInt(),
                    (dm.widthPixels * 0.90f).toInt(), (dm.heightPixels * 0.14f).toInt()
                )
                val line = faceMean(bmp, box)
                println("BANNER aa=0x" + Integer.toHexString(alpha) + (if (scrolled) " scrolled" else " empty   ") + line)
                // The check that would have caught the gold going dark in the same pass: a gold face
                // reads around 110,99,62 and a charcoal one around 22-30. Anything under 60 is not
                // gold, and the render fails rather than handing back a frame that looks wrong.
                val lum = line.substringAfter("mean=(").substringBefore(")").split(",")
                    .map { it.trim().toDouble() }.let { (it[0] * 0.299 + it[1] * 0.587 + it[2] * 0.114) }
                println(String.format("GOLDCHECK aa=0x%02X %s lum=%.1f", alpha, if (scrolled) "scrolled" else "empty", lum))
                assertTrue(
                    String.format("the banner's face is not gold: lum=%.1f at aa=0x%02X", lum, alpha),
                    lum > 60.0
                )
                // The strip he keeps circling, on its own: a full frame hides it.
                val stripH = (dm.heightPixels * 0.16f).toInt()
                if (stripH > 8) {
                    val strip = Bitmap.createBitmap(bmp, 0, 0, bmp.width, stripH)
                    FileOutputStream(File(Render.path("strip-" + Integer.toHexString(alpha) + (if (scrolled) "-scrolled" else "-empty") + ".png"))).use {
                        strip.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    var sum = 0.0
                    var n = 0
                    for (yy in 0 until stripH) for (xx in 0 until bmp.width) {
                        val p = bmp.getPixel(xx, yy)
                        sum += (android.graphics.Color.red(p) + android.graphics.Color.green(p) + android.graphics.Color.blue(p)) / 3.0
                        n++
                    }
                    println("STRIP  aa=0x" + Integer.toHexString(alpha) + (if (scrolled) " scrolled" else " empty   ") +
                        String.format(" mean=%.1f", sum / n))
                }
                a.finish()
            }
        }
        com.fishbot.ui.GoldPlate.goldAlpha = 0x66
    }

    @Test
    fun goldSteps() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)

        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val list = findScroll(decor) ?: error("no scroll view in the page")
        list.scrollTo(0, (240 * dm.density).toInt())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue("the list did not scroll, so no row is behind the card", list.scrollY > 0)

        com.fishbot.ui.PageGlass.of(list)?.captureNow(force = true)
        val page = com.fishbot.ui.PageGlass.of(list)?.bitmap
        dumpPage(page, "scrolled")
        println(
            "GOLD pageGlass=" + (page?.let { it.width.toString() + "x" + it.height } ?: "null") +
                " pageCaptures=" + com.fishbot.ui.PageGlass.captures +
                " cardCaptures=" + com.fishbot.ui.CardBlur.captures +
                " scrollY=" + list.scrollY + " blur=" + com.fishbot.ui.PageGlass.BLUR
        )
        for (gold in intArrayOf(0x26, 0x1C, 0x14, 0x0C, 0x00)) {
            com.fishbot.ui.GoldPlate.goldAlpha = gold
            com.fishbot.ui.PageGlass.of(list)?.captureNow(force = true)
            com.fishbot.ui.CardBlur.forceCapture(a)
            // Printed after the capture, never before it: this line reported the previous test's
            // rect for two rounds because it ran above the loop.
            println(
                "GOLD %02x scrollY=%d crop=%s".format(gold, list.scrollY, com.fishbot.ui.CardBlur.lastCrop)
            )
            decor.invalidate()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            shot(decor, "glass-gold-%02x.png".format(gold))
        }
    }
}

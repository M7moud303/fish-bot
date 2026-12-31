package com.fishbot

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.fishbot.store.AccountStore
import com.fishbot.ui.HomeActivity
import com.fishbot.ui.PageBar
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * «الحدث» does not close the page it cannot open.
 *
 * The word is drawn once, when the bar is built, on whether the row it remembers exists then. The
 * row can be deleted while the page carrying that bar is open - «امسح الصف» on the row's own page is
 * one way - and the word stays. A press then closed the page first and opened nothing, so the press
 * that promised a row landed him on home with nothing said about it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PageBarStaleRowTest {

    private fun home(): HomeActivity {
        val a = Robolectric.buildActivity(HomeActivity::class.java).create().start().get()
        val v: View = a.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return a
    }

    private fun rowFile(a: HomeActivity, id: String): File =
        File(AccountStore.eventsDir(a), "$id.json")

    private fun findBar(v: View): PageBar? = when (v) {
        is PageBar -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findBar(v.getChildAt(it)) }
        else -> null
    }

    private fun findWord(bar: PageBar, label: String): TextView? =
        (0 until bar.childCount)
            .map { bar.getChildAt(it) }
            .filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == label }

    @Test
    fun theRowWordDoesNotCloseThePageItCannotOpen() {
        val a = home()
        val id = "row-a"
        rowFile(a, id).writeText("{\"id\":\"$id\",\"name\":\"صف\",\"steps\":[]}")
        PageBar.rememberRow(a, id)

        a.openGalleryPage()
        assertNotNull("the gallery is standing over home", a.pageOverHomeForTest())
        val bar = findBar(a.window.decorView)
        assertNotNull("the page carries the bar", bar)
        val word = findWord(bar!!, PageBar.Slot.ROW.label)
        assertNotNull("«الحدث» is drawn while the row it remembers is there", word)
        assertTrue("and it is drawn, not hidden", word!!.visibility == View.VISIBLE)

        // The row goes while the page it is drawn on stays open.
        rowFile(a, id).delete()

        word.performClick()

        assertNotNull(
            "a word that cannot open its row leaves him where he was reading",
            a.pageOverHomeForTest()
        )
    }
}

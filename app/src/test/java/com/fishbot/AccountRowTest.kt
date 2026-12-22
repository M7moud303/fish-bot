package com.fishbot

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The account card is rebuilt on every press. It must rebuild the section, never itself: rebuilding
 * itself nested one more glass card inside the last one on every tap, which is the stack of grey
 * rectangles he sees, and it is why the count on the card appeared to climb by itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AccountRowTest {

    private fun countViews(v: View): Int {
        var total = 1
        if (v is ViewGroup) for (i in 0 until v.childCount) total += countViews(v.getChildAt(i))
        return total
    }

    private fun depth(v: View): Int {
        var d = 1
        var cur: View? = v
        while (cur != null) {
            d++
            cur = cur.parent as? View
        }
        return d
    }

    private fun findButton(root: View, label: String): Button? {
        if (root is Button && root.text.toString() == label) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findButton(root.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    @Test
    fun `pressing the account buttons does not nest cards or add accounts`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val section = activity.findViewById<LinearLayout>(R.id.eventsSection)
        val report = StringBuilder()

        val viewsAtStart = countViews(section)
        val accountsAtStart = AccountStore.count(activity)
        report.append("start views=$viewsAtStart accounts=$accountsAtStart")

        // Ten presses of the switch button, each one rebuilding the section.
        repeat(10) {
            val swap = findButton(section, "بدّل")
            assertNotNull("the switch button must exist", swap)
            swap!!.performClick()
        }
        val viewsAfterSwitch = countViews(section)
        val accountsAfterSwitch = AccountStore.count(activity)
        report.append(" after 10 switch presses: views=$viewsAfterSwitch accounts=$accountsAfterSwitch")

        // The confirm button, same rebuild path.
        repeat(10) {
            val confirm = findButton(section, "أكّد")
            confirm?.performClick()
        }
        val viewsAfterConfirm = countViews(section)
        report.append(" after 10 confirm presses: views=$viewsAfterConfirm")

        java.io.File("/tmp/render/accountrow.txt").writeText(report.toString())

        assertEquals("the section grew on the switch button: $report", viewsAtStart, viewsAfterSwitch)
        assertEquals("the section grew on the confirm button: $report", viewsAtStart, viewsAfterConfirm)
        assertEquals("accounts changed on their own: $report", accountsAtStart, accountsAfterSwitch)
    }
}

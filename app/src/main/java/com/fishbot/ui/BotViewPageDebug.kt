package com.fishbot.ui

import android.view.View
import android.view.ViewGroup

/**
 * Test-only peeks at the page's list.
 *
 * It finds the read list by walking the page and taking the first vertical LinearLayout that holds
 * children - not by looking for a ScrollView, which this page no longer has. A probe that searches
 * for a view the page does not contain reports a false negative, which is worse than no probe.
 */
object BotViewPageDebug {

    private fun list(page: View): ViewGroup? {
        if (page is ViewGroup) {
            for (i in 0 until page.childCount) {
                val child = page.getChildAt(i)
                if (child is android.widget.LinearLayout && child.orientation == android.widget.LinearLayout.VERTICAL) {
                    return child
                }
                list(child)?.let { return it }
            }
        }
        return null
    }

    fun rowCount(page: View): Int = list(page)?.childCount ?: -1

    fun firstRowHeight(page: View): Int {
        val l = list(page) ?: return -1
        return if (l.childCount > 0) l.getChildAt(0).height else -1
    }

    fun listHeight(page: View): Int = list(page)?.height ?: -1
}

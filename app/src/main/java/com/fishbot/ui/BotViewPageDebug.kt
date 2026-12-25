package com.fishbot.ui

import android.view.View
import android.view.ViewGroup

/** Test-only peeks at the page's list, so a frame that shows nothing can say why. */
object BotViewPageDebug {
    private fun find(v: View): View? {
        if (v is android.widget.ScrollView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }
    fun rowCount(page: View): Int {
        val scroll = find(page) ?: return -1
        val list = (scroll as ViewGroup).getChildAt(0) as? ViewGroup ?: return -1
        return list.childCount
    }
    fun firstRowHeight(page: View): Int {
        val scroll = find(page) ?: return -1
        val list = (scroll as ViewGroup).getChildAt(0) as? ViewGroup ?: return -1
        return if (list.childCount > 0) list.getChildAt(0).height else -1
    }
}

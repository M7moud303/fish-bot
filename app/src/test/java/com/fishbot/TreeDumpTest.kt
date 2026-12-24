package com.fishbot

import android.view.View
import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.fishbot.render.Render

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TreeDumpTest {
    @Test
    fun dump() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().get()
        val sb = StringBuilder()
        fun walk(v: View, d: Int) {
            if (d > 3) return
            sb.append("  ".repeat(d)).append(v.javaClass.simpleName)
                .append(" ").append(v.left).append(",").append(v.top)
                .append(" ").append(v.width).append("x").append(v.height)
                .append(" vis=").append(v.visibility)
                .append(" a=").append(v.alpha)
                .append("\n")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), d + 1)
        }
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val content = a.findViewById<ViewGroup>(android.R.id.content)
        walk(content, 0)
        Render.file("tree.txt").writeText(sb.toString())
    }
}

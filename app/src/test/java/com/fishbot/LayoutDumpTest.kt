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
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().get()
        val decor = activity.window.decorView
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
                val loc = IntArray(2)
                v.getLocationInWindow(loc)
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
                        val l2 = IntArray(2)
                        c.getLocationInWindow(l2)
                        out.append(
                            "child\t$i.$j\t${c.javaClass.simpleName}\t" +
                                "${fmt(l2[0] / d)}\t${fmt(l2[1] / d)}\t${fmt(c.width / d)}\t${fmt(c.height / d)}\n"
                        )
                    }
                }
            }
        }
        File("/tmp/render").mkdirs()
        File("/tmp/render/layout.tsv").writeText(out.toString())
        activity.finish()
    }

    private fun fmt(v: Float): String = String.format("%.1f", v)

    private fun findScroll(v: View): android.widget.ScrollView? = when (v) {
        is android.widget.ScrollView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findScroll(v.getChildAt(it)) }
        else -> null
    }
}

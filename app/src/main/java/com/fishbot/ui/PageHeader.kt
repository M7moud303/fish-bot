package com.fishbot.ui

import android.content.Context
import com.iosfeel.IosTypography
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The header a page over home wears: the back button on the physical right, the page's own control
 * on the physical left at the same height, the title centred with the black glow hugging the letters,
 * and one grey line under it.
 *
 * No band, no card and no colour: «الشغل دا جلاس شفاف كامل مفيهوش اي لون» - whatever shows behind the
 * page is what the page shows, so nothing here paints anything. It is not the refraction ring either;
 * that is a 2.4dp chromatic edge inside the glass and lives in [GlassBody].
 */

object PageHeader {

    /** The title's top edge: on the back button's row, not under it. */
    const val TITLE_TOP_DP = FloatingBack.MARGIN_TOP_DP

    /** The section label above every block: neutral, small, on the right. */
    fun section(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        IosTypography.apply(this, IosTypography.Style.CAPTION)
        setTextColor(LABEL_TEXT)
        // His frames put the label on the right edge. Gravity alone did not: the column it is added
        // to is laid out left to right, so END was the left edge. The label says its own direction.
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.START
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, (14 * context.resources.displayMetrics.density).toInt(), 0, 0)
    }

    /**
     * A section label is neutral now: white, a little held back. Any colour here would be a colour
     * the glass does not have, which is what he ruled out.
     */
    const val LABEL_TEXT = 0xFFEDEFF2.toInt()
}

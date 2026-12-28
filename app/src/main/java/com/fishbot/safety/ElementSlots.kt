package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap

/**
 * The four element slots under «استخدام العناصر», read from the screen.
 *
 * His rule is that a gold ticket is spent only when the bot is using elements, and the row has four
 * slots: a conch, a lantern, a purple device and a harpoon, each with its own count. The four
 * pictures ship with the app, cropped out of his own screenshot.
 *
 * They live in their own asset folder, not beside the gold-ticket pictures: the guard turns every
 * picture it is given into something that refuses a tap, and a slot picture is the opposite - it is
 * how the row is found, and the tap on it is one the bot is allowed to make.
 *
 * What is built here is the finding: which of the four are on the screen at all. What is not built,
 * and must not be guessed, is which of them are in play: the row shows a count per slot (his
 * screenshot reads 0/1 in red on the conch and 5/1, 5/1, 6/1 on the others), and reading those
 * numbers needs digit recognition the app does not have. Until a screenshot shows the row in both
 * states - elements in use and not - this answers unknown, and unknown refuses the ticket button.
 */
object ElementSlots {

    /** The four slot pictures, in the order they are drawn from the right of the row to the left. */
    val SLOTS = listOf(
        "element-1-conch",
        "element-2-lantern",
        "element-3-device",
        "element-4-harpoon"
    )

    private const val MATCH = 0.80

    /** Which of the four slots were found on this screen. */
    data class Seen(val found: List<String>, val looked: Int) {
        val any: Boolean get() = found.isNotEmpty()
    }

    /**
     * Looks for the four slot pictures on the screen.
     *
     * The templates come from a full-resolution screenshot, so a capture that is scaled down will
     * miss them until they are resized to the capture's scale. That is not a problem today - the
     * reading below refuses either way - and it is the first thing to fix when the state reading is
     * built.
     */
    fun seen(context: Context, screen: Bitmap?): Seen {
        if (screen == null) return Seen(emptyList(), 0)
        val found = ArrayList<String>()
        var looked = 0
        for (name in SLOTS) {
            val template = templateOf(context, name) ?: continue
            looked++
            if (TemplateMatcher.findTolerant(screen, template, MATCH) != null) found.add(name)
        }
        return Seen(found, looked)
    }

    /**
     * The four pictures, decoded once per process.
     *
     * They used to be decoded on every call, and nothing recycled them: four 128 by 128 bitmaps per
     * tap, sixty-four kilobytes each, thrown away every time the guard was asked - which is every
     * tap of a run.
     */
    private val templates = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    /**
     * Lets go of the four slot pictures, for a phone that is short of memory.
     *
     * Dropped, not recycled: a press may be matching one of them on the capture thread at the moment the
     * trim arrives on the main thread, and recycling a bitmap that is being read is a native crash. The
     * collector frees them; they are decoded again on the next look, which is one file read.
     */
    fun release() {
        templates.clear()
    }

    private fun templateOf(context: Context, name: String): Bitmap? {
        templates[name]?.let { return it }
        val bitmap = try {
            FlowLoader.openImage(context, "elements/$name.png")
        } catch (e: Throwable) {
            null
        } ?: return null
        templates[name] = bitmap
        return bitmap
    }

    /**
     * How many slots are in use, and whether that is known. Unknown until the in-use state can be
     * read: four slots seen is not four slots in use.
     */
    fun read(context: Context, screen: Bitmap?, exception: Boolean): TicketRule.Slots {
        // Nothing here is read unless he has turned the exception on himself. It answers UNKNOWN
        // either way today, so with the switch off every tap would pay four decodes and four
        // full-screen searches for a value nobody reads.
        //
        // The switch is not enough on its own, and this is the line that must change when the reader
        // works: today the reading below is thrown away, so turning the switch on would look broken
        // rather than doing nothing. The three belong together - a reader that returns a real count,
        // his switch, and no constant in the source.
        if (!exception) return TicketRule.Slots.UNKNOWN
        // The reading used to be called here and its answer thrown away, because this function returned UNKNOWN in
        // both branches: turning his switch on bought four full-screen searches on the capture thread and the same
        // verdict. It is not called until there is a reader whose answer is used - that is the one line that must
        // change when the reader works, and calling it before then is a cost with no effect.
        return TicketRule.Slots.UNKNOWN
    }
}

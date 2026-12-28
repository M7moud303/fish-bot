package com.fishbot.ui

/**
 * How much of an events screen the game's own accessibility tree gives us.
 *
 * The app can read the game's tree, and if the rows are nodes with text then a hub needs no pixel
 * detection, no OCR and no constants: the entries come with their words and their rectangles. This
 * measures whether that is true on the screen he is looking at, from one dump, so the answer is a
 * number on a page rather than a judgement call later.
 *
 * The trap it is built around: the window's tabs are text too, and they sit outside the row column on
 * purpose. A line that only asked "does the tree have text" would call the tab labels a win, so the
 * count is taken inside the column's band and nowhere else - x between 18% and 38% of the width, y
 * between 15% and 80% of the height, both measured from his own frames.
 *
 * Three or more rows means the rows are readable from the tree. Zero means a marking screen where he
 * taps each row once. One or two is the middle case: the tree tells the app which tab it is on and
 * nothing more.
 */
object TreeBand {

    /** A node the reader saw: its words and its rectangle, in the frame's own pixels. */
    data class Node(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** What the count means for the page that will read it. */
    enum class Reading { ROWS, TAB_ONLY, NOTHING }

    /** The line to print, and what it means. [count] is the rows found inside the column. */
    data class Result(val count: Int, val reading: Reading, val line: String)

    private const val LEFT = 0.18
    private const val RIGHT = 0.38
    private const val TOP = 0.15
    private const val BOTTOM = 0.80

    fun of(nodes: List<Node>, frameWidth: Int, frameHeight: Int): Result {
        if (frameWidth <= 0 || frameHeight <= 0) {
            return Result(0, Reading.NOTHING, line(0))
        }
        val bandLeft = (frameWidth * LEFT).toInt()
        val bandRight = (frameWidth * RIGHT).toInt()
        val bandTop = (frameHeight * TOP).toInt()
        val bandBottom = (frameHeight * BOTTOM).toInt()
        val count = nodes.count { node ->
            node.text.isNotBlank() &&
                node.right > bandLeft && node.left < bandRight &&
                node.bottom > bandTop && node.top < bandBottom
        }
        val reading = when {
            count >= 3 -> Reading.ROWS
            count == 0 -> Reading.NOTHING
            else -> Reading.TAB_ONLY
        }
        return Result(count, reading, line(count))
    }

    /**
     * The sentence, with the count in the same digits every other number on these pages uses.
     *
     * Arabic counts a dual, so one row and two rows are their own words and three or more take the
     * plural: «صف واحد», «صفين», «5 صفوف», and «مفيش» for none.
     */
    private fun line(count: Int): String = "النص اللي اللعبة بتسلّمه في خانة الأحداث: " + when (count) {
        0 -> "مفيش"
        1 -> "صف واحد"
        2 -> "صفين"
        else -> "$count صفوف"
    }
}

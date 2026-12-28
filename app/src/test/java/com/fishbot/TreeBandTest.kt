package com.fishbot

import com.fishbot.ui.TreeBand
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Whether an events screen can be read from the game's tree, counted inside the column and nowhere
 * else.
 *
 * The tab labels are text and sit above the column on purpose, so every fixture here is about the
 * band as much as the count.
 */
class TreeBandTest {

    private val width = 2400
    private val height = 1080

    private fun node(text: String, x: Int, y: Int) =
        TreeBand.Node(text = text, left = x, top = y, right = x + 300, bottom = y + 60)

    @Test
    fun rowsInsideTheColumnAreCounted() {
        // The column is x 432..912 and y 162..864 at this frame size.
        val nodes = listOf(
            node("معركة الثلج المنصهر", 500, 300),
            node("مغامرة الثلج", 500, 420),
            node("الهدايا الثلجية", 500, 540),
            node("كرنفال مهرجان الثلج", 500, 660)
        )
        val result = TreeBand.of(nodes, width, height)
        assertEquals(4, result.count)
        assertEquals(TreeBand.Reading.ROWS, result.reading)
        assertEquals("النص اللي اللعبة بتسلّمه في خانة الأحداث: 4 صفوف", result.line)
    }

    @Test
    fun theTabLabelsAreNotRows() {
        // Four tabs across the top, above the band: text, and none of it a row.
        val nodes = listOf(
            node("أحداث", 600, 40),
            node("الأحداث", 900, 40),
            node("الإعلانات", 1200, 40),
            node("أحداث الصفحة", 1500, 40)
        )
        val result = TreeBand.of(nodes, width, height)
        assertEquals(0, result.count)
        assertEquals(TreeBand.Reading.NOTHING, result.reading)
        assertEquals("النص اللي اللعبة بتسلّمه في خانة الأحداث: مفيش", result.line)
    }

    @Test
    fun oneOrTwoRowsIsTheMiddleCase() {
        // The tree names the window and its tab and nothing else: rows have to be marked by hand.
        val one = TreeBand.of(listOf(node("معركة الثلج المنصهر", 500, 300)), width, height)
        assertEquals(TreeBand.Reading.TAB_ONLY, one.reading)
        assertEquals("النص اللي اللعبة بتسلّمه في خانة الأحداث: صف واحد", one.line)

        val two = TreeBand.of(
            listOf(node("معركة الثلج المنصهر", 500, 300), node("مغامرة الثلج", 500, 420)),
            width, height
        )
        assertEquals(TreeBand.Reading.TAB_ONLY, two.reading)
        assertEquals("النص اللي اللعبة بتسلّمه في خانة الأحداث: صفين", two.line)
    }

    @Test
    fun aBlankNodeIsNotText() {
        val result = TreeBand.of(
            listOf(node("   ", 500, 300), node("", 500, 420), node("مغامرة الثلج", 500, 540)),
            width, height
        )
        assertEquals(1, result.count)
    }

    @Test
    fun aFrameWithNoSizeSaysNothingRatherThanEverything() {
        val result = TreeBand.of(listOf(node("مغامرة الثلج", 500, 300)), 0, 0)
        assertEquals(TreeBand.Reading.NOTHING, result.reading)
        assertEquals(0, result.count)
    }
}

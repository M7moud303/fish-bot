package com.fishbot

import com.fishbot.record.TeachWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The teach sentence names a control that exists.
 *
 * The word and the place come from one answer - is the bubble on - and the word is the notification's own
 * action label when the bubble is not. The page that prints it is not covered here.
 */
class TeachWordsTest {

    private val bubbleStop = "خلصت — اقفل الالتقاط"
    private val noticeAction = "إيقاف التشغيل"

    @Test
    fun withNoBubbleTheSentenceNamesTheNotificationAndItsWord() {
        val line = TeachWords.hint(hasBubble = false, bubbleStop, noticeAction, opensGame = true)
        assertFalse("no bubble to point at", line.contains("الفقاعة"))
        assertTrue("the notification's own word", line.contains(noticeAction))
        assertTrue(line.contains("إشعار 303"))
    }

    @Test
    fun withABubbleItNamesTheBubblesRow() {
        val line = TeachWords.hint(hasBubble = true, bubbleStop, noticeAction, opensGame = true)
        assertTrue(line.contains(bubbleStop))
        assertTrue(line.contains("الفقاعة"))
        assertFalse(line.contains(noticeAction))
    }

    @Test
    fun theAppDoesNotTellHimToDoWhatItIsAboutToDo() {
        // The teach press opens the game itself, so «افتح اللعبة» would be a step he cannot take.
        assertFalse(TeachWords.hint(true, bubbleStop, noticeAction, opensGame = true).contains("افتح اللعبة"))
        assertTrue(TeachWords.hint(true, bubbleStop, noticeAction, opensGame = false).contains("افتح اللعبة"))
    }
}

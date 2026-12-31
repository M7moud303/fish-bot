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

    @Test
    fun theBuyGuardLineIsSaidOnlyWhenSomethingIsTaught() {
        // A phone with nothing taught must not carry a sentence about the pictures he taught: it would land in the one
        // moment he is learning the app. With something taught the sentence is there, in his words.
        assertEquals("", TeachWords.buyGuardLine(hasTaught = false))
        val said = TeachWords.buyGuardLine(hasTaught = true)
        assertTrue(said, said.contains("بتمنع الشراء"))
        assertTrue(said, said.contains("علّم زرار الشراء"))
    }

    @Test
    fun theStopPhraseTakesItsWordAndItsPlaceFromTheSameAnswer() {
        val onBubble = TeachWords.stopPhrase(hasBubble = true, bubbleStop = bubbleStop, noticeAction = noticeAction)
        assertEquals("«" + bubbleStop + "» من الفقاعة", onBubble)
        val onNotice = TeachWords.stopPhrase(hasBubble = false, bubbleStop = bubbleStop, noticeAction = noticeAction)
        assertEquals("«" + noticeAction + "» من إشعار 303", onNotice)
    }

    @Test
    fun noStopPhraseSendsHimToABubbleThatIsNotOnTheScreen() {
        // A fresh install: the bubble's switch is off and the notification is the only control there is.
        val line = TeachWords.stopPhrase(hasBubble = false, bubbleStop = bubbleStop, noticeAction = noticeAction)
        assertFalse(line.contains("الفقاعة"))
        assertFalse("the bubble's row is not on the screen either", line.contains(bubbleStop))
    }
}

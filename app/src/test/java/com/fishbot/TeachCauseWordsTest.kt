package com.fishbot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The words a refused capture is named with, at both doors that report it.
 *
 * One cause serves two outcomes: a finished session that ran without images, where a taps-only recording really did
 * happen, and a press whose consent was denied, where nothing started at all. The sentence promised «هسجل لمسات بس»,
 * so a denied press produced two toasts back to back - one promising a recording, the next saying no recording starts
 * without pictures.
 */
class TeachCauseWordsTest {

    private fun sentence(): String {
        val xml = java.io.File("src/main/res/values/strings.xml").readText()
        val line = Regex("<string name=\"cause_capture_refused\">(.*?)</string>").find(xml)
        assertNotNull("the cause has a sentence of its own", line)
        return line!!.groupValues[1]
    }

    @Test
    fun theSharedCauseNamesTheCauseAndPromisesNoRecording() {
        val s = sentence()
        assertTrue("it names the refusal", s.contains("اترفض"))
        assertFalse("it promises no recording at either door", s.contains("هسجل"))
    }
}

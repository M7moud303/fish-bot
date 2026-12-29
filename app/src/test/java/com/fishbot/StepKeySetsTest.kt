package com.fishbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two halves of a step's file name the same keys, and this fails the day either side changes one.
 *
 * A step is written by one function and read by another, and the pairs have drifted three times in one
 * night: the row writer wrote `waitedMs` while the row reader never asked for it, the row reader asked
 * for `pressFx`/`pressFy` while no row writer wrote them, and the mode writer named fourteen keys
 * against a reader asking for twenty-eight. Each was found by hand, hours apart, and each one cost a run
 * that forgot a number he had set or pressed the middle of the picture instead of his finger.
 *
 * The key sets are read out of the two functions' own source, so this needs no Android, no phone and no
 * Robolectric: it fails on the text that decides the behaviour, which is what the next person has to
 * edit. A key that is on one side only is named in the failure message, so the reader of it knows which
 * half to open.
 *
 * A few keys are legitimately on one side only, and they are listed below with the reason. Anything
 * else appearing on one side only is exactly the defect this exists for.
 */
class StepKeySetsTest {

    /** Keys a teach writes that another reader owns - the draft flag, the fragility note, its words. */
    private val MODE_WRITTEN_ELSEWHERE = setOf("draft", "fragile", "anchor")

    /**
     * Keys the mode reader asks for that a recording cannot know.
     *
     * `effect`, `effectDefault`, `ref`, `repeatChosen`, `threshold`, `timeoutOverrideMs` and `waitMs`
     * are set on the step after it is taught, or carried from the step that pressed the same control;
     * `loopStart`, `loopTimes`, `loopEnd` and the `times` inside the loop object come from the step
     * page's own writer, not from the teach. The mode teach writes no effect at all, so a mode's press
     * is an observation - which is the same reading a row taught before the app started filling the
     * default in gets, and it is deliberate: nothing declared it.
     */
    private val MODE_READ_ELSEWHERE = setOf(
        "effect", "effectDefault", "ref", "repeatChosen", "threshold", "timeoutOverrideMs", "waitMs",
        "loopStart", "loopTimes", "loopEnd", "times"
    )

    /** Keys the row writer writes that another reader owns, plus the picture it passes in by hand. */
    private val ROW_WRITTEN_ELSEWHERE = setOf("draft", "fragile", "image", "proof", "proofRunnerUp", "stopWhen")

    /** Keys the row reader asks for that a recording cannot know: the same six, and the loop object. */
    private val ROW_READ_ELSEWHERE = setOf("loopStart", "repeatChosen", "threshold", "waitMs")

    @Test
    fun theModeWriterAndTheModeReaderNameTheSameKeys() {
        val text = source("src/main/java/com/fishbot/record/ModeCatalogue.kt")
        val writer = body(text, "fun saveSteps(")
        val written = written(between(writer, "val fresh =", "array.put(fresh)"))
        val read = read(body(text, "private fun steps(array: JSONArray?)"))
        assertSameKeys("mode step", written, read, MODE_WRITTEN_ELSEWHERE, MODE_READ_ELSEWHERE)
    }

    @Test
    fun theRowWriterAndTheRowReaderNameTheSameKeys() {
        val text = source("src/main/java/com/fishbot/store/EventRows.kt")
        val writer = body(text, "fun saveSteps(")
        val written = written(between(writer, "val fresh = JSONObject()", "array.put(fresh)"))
        val read = read(body(text, "private fun readStep("))
        assertSameKeys("row step", written, read, ROW_WRITTEN_ELSEWHERE, ROW_READ_ELSEWHERE)
    }

    /**
     * The step's record: the learning a threshold is argued from.
     *
     * It is written by recordJson and read by recordOf, and a key that goes missing on one side is not a
     * cosmetic loss - the scores are what AdaptiveThreshold measures a bar from, and the attempts and
     * fails are what the ten-failure diagnosis counts. A record that reads back as empty is a step that
     * starts learning from nothing on every run.
     */
    @Test
    fun theRecordWriterAndTheRecordReaderNameTheSameKeys() {
        val text = source("src/main/java/com/fishbot/store/EventRows.kt")
        val written = written(body(text, "private fun recordJson("))
        val read = read(body(text, "private fun recordOf("))
        // The key the record lives under on the step is written and read by the caller, not by these two.
        assertSameKeys("step record", written, read, emptySet(), setOf("record"), minKeys = 5)
    }

    private fun assertSameKeys(
        what: String,
        written: Set<String>,
        read: Set<String>,
        writtenElsewhere: Set<String>,
        readElsewhere: Set<String>,
        minKeys: Int = 10
    ) {
        assertTrue("the $what writer was not found - the source moved, and this test has to move with it",
            written.size >= minKeys)
        assertTrue("the $what reader was not found - the source moved, and this test has to move with it",
            read.size >= minKeys)
        val neverRead = (written - read - writtenElsewhere).sorted()
        assertTrue(
            "the $what writer writes keys nothing reads: $neverRead - either read them back or name " +
                "them in the written-elsewhere list",
            neverRead.isEmpty()
        )
        val neverWritten = (read - written - readElsewhere).sorted()
        assertTrue(
            "the $what reader asks for keys no writer writes: $neverWritten - either write them or " +
                "name them in the read-elsewhere list",
            neverWritten.isEmpty()
        )
    }

    /** The source of a file, found from the module directory a unit test runs in. */
    private fun source(relative: String): String {
        val roots = listOf(
            File("."), File("app"), File(".."), File("../app")
        )
        val found = roots.map { File(it, relative) }.firstOrNull { it.isFile }
            ?: error("cannot find $relative from ${File(".").absolutePath}")
        return found.readText()
    }

    /** One function's body, from its declaration to the next private function. */
    private fun body(text: String, declaration: String): String {
        val at = text.indexOf(declaration)
        check(at >= 0) { "no $declaration in the source" }
        val rest = text.substring(at)
        val end = rest.indexOf("\n    private fun ", 10)
        return if (end > 0) rest.substring(0, end) else rest
    }

    /** The text between two markers, which is the object literal one function builds. */
    private fun between(text: String, from: String, to: String): String {
        val at = text.indexOf(from)
        check(at >= 0) { "no $from in the source" }
        val end = text.indexOf(to, at + from.length)
        check(end > at) { "no $to after $from in the source" }
        return text.substring(at, end)
    }

    private val PUT = Regex("\\.put\\(\"([A-Za-z0-9_]+)\"")
    private val OPT = Regex("opt[A-Za-z]*\\(\"([A-Za-z0-9_]+)\"")

    private fun written(block: String): Set<String> =
        PUT.findAll(block).map { it.groupValues[1] }.toSet()

    private fun read(block: String): Set<String> =
        OPT.findAll(block).map { it.groupValues[1] }.toSet()
}

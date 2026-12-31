package com.fishbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every field of a step has a line in the row reader.
 *
 * The reader builds a FlowStep by hand, field by field, and three rebuilds came from one field being added to the
 * step and to the writers while the reader kept no line for it: the crop age, the mode draft, and the near share all
 * read as zero on every step on his phone while the writer had put a real number in the file. The key-set test beside
 * this one compares the two sides of a pair, so a key missing from both passes it; this asks the other question - a
 * field with no reader at all.
 *
 * The field names are read out of FlowStep's own declaration and the reader's named arguments out of its own body, so
 * this fails on the text that decides the behaviour, with no Android and no phone.
 */
class FlowStepFieldsTest {

    private fun source(relative: String): String {
        val roots = listOf(File("."), File("app"), File(".."), File("../app"))
        val found = roots.map { File(it, relative) }.firstOrNull { it.isFile }
            ?: error("cannot find $relative from ${File(".").absolutePath}")
        return found.readText()
    }

    /** The `val name:` declarations of FlowStep's primary constructor. */
    private fun declaredFields(text: String): List<String> {
        val at = text.indexOf("data class FlowStep(")
        check(at >= 0) { "no FlowStep in Flow.kt" }
        val end = text.indexOf("\n)", at)
        check(end > at) { "FlowStep's declaration does not close" }
        return Regex("^ {4}val ([A-Za-z0-9_]+):", RegexOption.MULTILINE)
            .findAll(text.substring(at, end))
            .map { it.groupValues[1] }
            .toList()
    }

    /** The `name =` arguments the row reader passes, which is how it states every field it fills. */
    private fun readArguments(text: String): Set<String> {
        val at = text.indexOf("private fun readStep(")
        check(at >= 0) { "no readStep in EventRows.kt" }
        val end = text.indexOf("\n    )", at)
        check(end > at) { "readStep's constructor call does not close" }
        return Regex("^ {8}([A-Za-z0-9_]+) =", RegexOption.MULTILINE)
            .findAll(text.substring(at, end))
            .map { it.groupValues[1] }
            .toSet()
    }

    @Test
    fun everyStepFieldIsFilledByTheRowReader() {
        val fields = declaredFields(source("src/main/java/com/fishbot/record/Flow.kt"))
        // A parse that found nothing would pass every assertion below, which is the one way this test could lie.
        assertTrue("the step's declaration was not parsed", fields.size > 20)
        val filled = readArguments(source("src/main/java/com/fishbot/store/EventRows.kt"))
        val missing = fields.filter { it !in filled }
        assertTrue(
            "these fields of FlowStep have no line in EventRows.readStep, so they read as their default on " +
                "every step on his phone: $missing",
            missing.isEmpty()
        )
    }
}

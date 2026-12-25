package com.fishbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Two rules about the test suite itself, checked rather than remembered.
 *
 * The suite grew to 451 tests in two days, and a test that asserts nothing looks exactly like one
 * that does: it runs, it passes, and it reports green whatever the app did. Sixteen files were like
 * that before anyone counted. This is the floor against the next one.
 *
 * It is a textual scan, not a compiler: a class that mentions the word assert in a message counts
 * as asserting, and a test that asserts something trivial passes it. That is the honest limit of a
 * cheap guard, and it still catches the case that actually happened, which is a file with no
 * assertion at all.
 *
 * The second rule is the same shape: the render folder has one name, Render, and a test that
 * hardcodes /tmp/render works only because something else happened to create the folder first.
 */
class SuiteHygieneTest {

    private val testRoot = File("src/test/java")

    /** In two pieces on purpose: a single literal here would match this file's own source. */
    private val renderFolder = "/tmp/" + "render"
    private val baseline = File("src/test/vacuous-baseline.txt")

    private fun testFiles(): List<File> =
        testRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    /** The lines that are code, not prose about the code. */
    private fun code(f: File): List<String> = f.readLines().filter {
        val t = it.trimStart()
        !t.startsWith("//") && !t.startsWith("*") && !t.startsWith("/*")
    }

    private fun declaresTests(f: File): Boolean = code(f).any { it.trimStart().startsWith("@Test") }

    /**
     * Anything that ends a test early on failure counts: JUnit's assert, Kotlin's check and require,
     * and a bare fail(. A class with none of them cannot fail, so it proves nothing.
     */
    private fun canFail(f: File): Boolean = code(f).any { l ->
        l.contains("assert") || l.contains("fail(") || l.contains("check(") || l.contains("require(")
    }

    private fun baselineNames(): List<String> =
        if (!baseline.isFile) emptyList()
        else baseline.readLines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }

    @Test
    fun aTestThatCannotFailCannotLand() {
        val known = baselineNames().toSet()
        val offenders = testFiles()
            .filter { declaresTests(it) && !canFail(it) && it.nameWithoutExtension !in known }
            .map { it.name }
            .sorted()
        assertTrue(
            "These test classes declare @Test and cannot fail, so they pass whatever the app does: " +
                "$offenders. Give them an assertion. Do not add them to src/test/vacuous-baseline.txt: " +
                "that file is a record of what was already there, and nothing may be added to it.",
            offenders.isEmpty()
        )
    }

    @Test
    fun theBaselineOnlyShrinks() {
        val known = baselineNames()
        val files = testFiles()
        val gone = known.filter { name -> files.none { it.nameWithoutExtension == name } }.sorted()
        val asserting = known.filter { name ->
            files.firstOrNull { it.nameWithoutExtension == name }?.let { canFail(it) } == true
        }.sorted()
        assertTrue(
            "These classes are in src/test/vacuous-baseline.txt but no longer exist: $gone. " +
                "Delete their lines.",
            gone.isEmpty()
        )
        assertTrue(
            "These classes are in src/test/vacuous-baseline.txt and now assert something: $asserting. " +
                "Delete their lines, so the record stays true and the list only shrinks.",
            asserting.isEmpty()
        )
    }

    @Test
    fun onlyRenderNamesTheRenderFolder() {
        val offenders = testFiles()
            .filter { it.name != "Render.kt" }
            // The quote matters: it matches a path written as a string, not a mention in prose.
            .filter { f -> code(f).any { it.contains("\"" + renderFolder) } }
            .map { it.name }
            .sorted()
        assertTrue(
            "A test that names /tmp/render works only if something else created the folder first, " +
                "so the suite's result depends on which class runs first: $offenders. Use " +
                "Render.file(name) or Render.path(name).",
            offenders.isEmpty()
        )
    }
}

package com.fishbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every tunable in BotConfig, against the code that reads it.
 *
 * BotConfig calls itself every tunable number of the event, and a key that is parsed, range-checked and written back
 * but read by nobody is worse than dead: a write is accepted, validated and persisted, and changes nothing. One such
 * key (ignoreFirstMeters) sat there until it was deleted, while the page's own note about maxDepth and seats being
 * unread made a reader conclude the rest were live.
 *
 * Comments do not count as readers. Both keys this leaves are already declared dead in a comment, and a KDoc that
 * names a field is exactly how a dead one keeps looking alive.
 */
class BotConfigFieldsTest {

    /** The unread ones, each already said out loud where it is declared. */
    private val knownDead = setOf("matchThreshold", "dailyBudgetMinutes")

    private fun strip(text: String): String =
        text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("//[^\n]*"), " ")

    @Test
    fun theOnlyUnreadTunablesAreTheTwoAlreadyDeclaredDead() {
        val root = java.io.File("src/main/java")
        val bot = java.io.File(root, "com/fishbot/store/BotConfig.kt")
        val body = bot.readText().substringAfter("data class BotConfig(").substringBefore("\n)")
        val fields = Regex("^\\s*val (\\w+):", RegexOption.MULTILINE)
            .findAll(body).map { it.groupValues[1] }.toList()
        assertTrue("the fields were found: $fields", fields.size >= 8)

        val readers = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it != bot }
            .joinToString("\n") { strip(it.readText()) }
        val unread = fields.filter { !Regex("\\b" + it + "\\b").containsMatchIn(readers) }.toSet()

        assertEquals(
            "a new unread tunable is a key that writes and changes nothing",
            knownDead,
            unread
        )
    }
}

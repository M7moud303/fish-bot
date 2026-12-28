package com.fishbot

import com.fishbot.store.ConfigMerge
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The shipped config merged into the one on the phone: his choices stay, everything else follows the
 * build.
 *
 * The file used to be a snapshot taken at his first edit, so a default corrected in a later build, and
 * every key added to it, stopped at that edit and never reached him again.
 */
class ConfigMergeTest {

    private fun map(vararg pairs: Pair<String, Any?>): Map<String, Any?> = linkedMapOf(*pairs)

    @Test
    fun theCaseThatStartedThis() {
        val asset = map("a" to 1, "b" to 2)
        val file = map("b" to 9, "_userEdited" to map("b" to true))
        val merged = ConfigMerge.merge(asset, file, ConfigMerge.editedKeys(file))
        assertEquals(1, merged["a"])
        assertEquals("his own value stays", 9, merged["b"])
    }

    @Test
    fun aKeyHeNeverTouchedFollowsTheBuild() {
        val asset = map("tapDurationMs" to 500, "frameSaveEveryMs" to 900)
        val file = map("tapDurationMs" to 300, "frameSaveEveryMs" to 900)
        val merged = ConfigMerge.merge(asset, file, emptySet())
        assertEquals(500, merged["tapDurationMs"])
        assertEquals(900, merged["frameSaveEveryMs"])
    }

    @Test
    fun aKeyTheBuildAddedIsAdded() {
        val merged = ConfigMerge.merge(map("newKey" to true), map("old" to 1), emptySet())
        assertEquals(true, merged["newKey"])
        assertEquals(1, merged["old"])
    }

    @Test
    fun aKeyOnlyHisFileHasSurvives() {
        val merged = ConfigMerge.merge(map("a" to 1), map("runEvent" to "row-7"), emptySet())
        assertEquals("row-7", merged["runEvent"])
    }

    @Test
    fun theBooksAreNotTakenFromTheBuild() {
        val asset = map("_schemaVersion" to 1, "_userEdited" to map("a" to true), "a" to 5)
        val file = map("_schemaVersion" to 2, "_userEdited" to map("b" to true), "a" to 1, "b" to 7)
        val merged = ConfigMerge.merge(asset, file, ConfigMerge.editedKeys(file))
        assertEquals(2, merged["_schemaVersion"])
        assertEquals(map("b" to true), merged["_userEdited"])
        assertEquals(5, merged["a"])
        assertEquals(7, merged["b"])
    }

    @Test
    fun onlyTrueMarksCount() {
        val file = map("a" to 1, "_userEdited" to map("a" to true, "b" to false, "c" to "yes"))
        assertEquals(setOf("a"), ConfigMerge.editedKeys(file))
    }
}

package com.fishbot

import com.fishbot.store.RowHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * The three places a row can live, in the order the store resolves them.
 *
 * The shared window is where a row taught now lands, the account's window is one not yet moved, and the catalogue is a
 * row another account taught - which the list unions in, so it plays like any other. A writer that resolved only the
 * first two did nothing at all for the third, and said nothing about it.
 */
class RowHomeTest {

    private fun home(): File =
        File(System.getProperty("java.io.tmpdir"), "rowhome-" + System.nanoTime()).also { it.mkdirs() }

    private fun file(root: File, name: String, exists: Boolean = true): File =
        File(root, name).also { if (exists) it.writeText("{}") }

    @Test
    fun theSharedRowWins() {
        val root = home()
        val shared = file(root, "shared.json")
        val own = file(root, "own.json")
        val catalogue = file(root, "catalogue.json")
        assertEquals(shared, RowHome.of(shared, own, catalogue))
        root.deleteRecursively()
    }

    @Test
    fun theAccountsOwnRowIsNext() {
        val root = home()
        val shared = file(root, "shared.json", exists = false)
        val own = file(root, "own.json")
        val catalogue = file(root, "catalogue.json")
        assertEquals(own, RowHome.of(shared, own, catalogue))
        root.deleteRecursively()
    }

    @Test
    fun aCatalogueRowIsFoundLast() {
        val root = home()
        val shared = file(root, "shared.json", exists = false)
        val own = file(root, "own.json", exists = false)
        val catalogue = file(root, "catalogue.json")
        assertEquals(catalogue, RowHome.of(shared, own, catalogue))
        root.deleteRecursively()
    }

    @Test
    fun aRowOnlyInTheCatalogueIsCopiedBeforeItIsEdited() {
        // Shared between accounts: a step edit on one must not move the other account's row.
        assertTrue(RowHome.needsCopyOnWrite(shared = false, own = false, catalogue = true))
        assertFalse("a window copy is already the row the edit belongs to", RowHome.needsCopyOnWrite(false, true, true))
        assertFalse(RowHome.needsCopyOnWrite(true, false, true))
        assertFalse("nothing to copy", RowHome.needsCopyOnWrite(false, false, false))
    }

    @Test
    fun aRowInNoneOfThemAnswersNothing() {
        val root = home()
        val shared = file(root, "shared.json", exists = false)
        val own = file(root, "own.json", exists = false)
        val catalogue = file(root, "catalogue.json", exists = false)
        assertNull("a writer must not invent a name nothing reads", RowHome.of(shared, own, catalogue))
        root.deleteRecursively()
    }
}

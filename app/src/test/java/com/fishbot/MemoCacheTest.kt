package com.fishbot

import com.fishbot.record.MemoCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A path that could not be loaded is asked about once, not once per look.
 *
 * The step pictures are decoded on the thread that produces the frames, and a broken picture used to be
 * stored as a null that `getOrPut` read back as a miss: one file read and one decode per frame, for the
 * rest of the run, for the one step whose picture is broken. The rule is here rather than in the runner
 * so it can be counted.
 */
class MemoCacheTest {

    @Test
    fun aFailureIsRememberedAndNotRetried() {
        var loads = 0
        val cache = MemoCache<String> { loads++; null }
        assertNull(cache.get("row-1/path-1.png"))
        assertNull(cache.get("row-1/path-1.png"))
        assertNull(cache.get("row-1/path-1.png"))
        assertEquals("the loader ran once, not once per look", 1, loads)
        assertEquals(1, cache.failedCount())
    }

    @Test
    fun aSuccessIsLoadedOnce() {
        var loads = 0
        val cache = MemoCache<String> { loads++; "picture" }
        assertEquals("picture", cache.get("a"))
        assertEquals("picture", cache.get("a"))
        assertEquals(1, loads)
    }

    @Test
    fun clearingLetsTheFileBeTriedAgain() {
        var loads = 0
        var answer: String? = null
        val cache = MemoCache<String> { loads++; answer }
        assertNull(cache.get("a"))
        answer = "repaired"
        assertNull("still the remembered failure, not a second read", cache.get("a"))
        assertEquals(1, loads)
        cache.clear()
        assertEquals("repaired", cache.get("a"))
        assertEquals(2, loads)
    }
}

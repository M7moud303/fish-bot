package com.fishbot

import com.fishbot.safety.SafetyGuard
import com.fishbot.safety.deathKindOf
import com.fishbot.safety.isOutOfMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A native abort from a failed allocation is a memory death, not the bot misbehaving.
 *
 * On a 2GB phone that is the ordinary way this process dies: the frame listener catches Throwable and checks for
 * OutOfMemoryError itself, so what kills the process is ART aborting a large allocation - and that arrives as
 * REASON_CRASH_NATIVE. Read only on REASON_CRASH, two of those counted as crashes and put him in safe mode with
 * «وده كان كراش في التطبيق نفسه», which sends him re-teaching rows that are fine.
 */
class SafetyDeathTest {

    @Test
    fun aJavaOutOfMemoryIsAMemoryDeath() {
        assertEquals(
            SafetyGuard.DEATH_MEMORY,
            deathKindOf(SafetyGuard.EXIT_CRASH, "java.lang.OutOfMemoryError: Failed to allocate")
        )
    }

    @Test
    fun aNativeAbortForAnAllocationIsAMemoryDeathToo() {
        assertEquals(
            SafetyGuard.DEATH_MEMORY,
            deathKindOf(
                SafetyGuard.EXIT_CRASH_NATIVE,
                "Abort message: 'Failed to allocate a 26214412 byte allocation with 25165824 free bytes'"
            )
        )
        assertEquals(
            SafetyGuard.DEATH_MEMORY,
            deathKindOf(SafetyGuard.EXIT_CRASH_NATIVE, "out of memory")
        )
    }

    @Test
    fun aNativeSegfaultIsStillACrash() {
        assertEquals(
            SafetyGuard.DEATH_CRASH,
            deathKindOf(SafetyGuard.EXIT_CRASH_NATIVE, "signal 11 (SIGSEGV), code 1 (SEGV_MAPERR)")
        )
        // And a record with no description at all stays a crash: unreadable is not evidence of memory.
        assertEquals(SafetyGuard.DEATH_CRASH, deathKindOf(SafetyGuard.EXIT_CRASH_NATIVE, null))
    }

    @Test
    fun anAnrIsACrashAndEverythingElseIsTheSystem() {
        assertEquals(SafetyGuard.DEATH_CRASH, deathKindOf(SafetyGuard.EXIT_ANR, "anr"))
        assertEquals(
            SafetyGuard.DEATH_SYSTEM,
            deathKindOf(SafetyGuard.EXIT_LOW_MEMORY, null)
        )
    }

    @Test
    fun theReadingIsCaseInsensitiveAndNarrow() {
        assertTrue(isOutOfMemory("FAILED TO ALLOCATE 100 byte allocation"))
        assertTrue(isOutOfMemory("OutOfMemoryError"))
        assertFalse(isOutOfMemory("signal 11 (SIGSEGV)"))
        assertFalse(isOutOfMemory(null))
        assertFalse(isOutOfMemory(""))
    }
}

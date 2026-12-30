package com.fishbot

import com.fishbot.record.AutoRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which account a recovered teach draft lands on.
 *
 * The draft is the one path that writes a row without him asking, so the account it writes into is the
 * whole question: a teach on account 2 killed before it saved used to come back into whichever account
 * was active at the next launch. The file read and the store write need a Context; this decision does not.
 */
class DraftAccountTest {

    private val exists2: (String) -> Boolean = { it == "acc2" }

    @Test
    fun aDraftThatNamesItsAccountGoesThere() {
        assertEquals("acc2", AutoRecord.draftAccount("acc2", "acc1", exists2))
    }

    @Test
    fun anOrdinaryDraftOnTheSameAccountLandsWhereItAlwaysDid() {
        // The regression that matters: same account active, same account written - nothing moves.
        assertEquals("acc2", AutoRecord.draftAccount("acc2", "acc2", exists2))
    }

    @Test
    fun aDraftFromBeforeTheFieldFallsBackToTheActiveAccount() {
        assertEquals("acc1", AutoRecord.draftAccount("", "acc1", exists2))
    }

    @Test
    fun aDraftWhoseAccountIsGoneWritesNothing() {
        assertNull(AutoRecord.draftAccount("acc7", "acc1", exists2))
    }

    @Test
    fun aDraftWhoseAccountIsGoneIsNotMovedToTheActiveOne() {
        // The defect this exists for: acc1 was the answer before, and it was wrong.
        assertNull(AutoRecord.draftAccount("acc7", "acc1") { false })
    }
}

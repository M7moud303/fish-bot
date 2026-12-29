package com.fishbot

import com.fishbot.store.AccountResolver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence a stop wears when the screen is on another account and this one was confirmed by hand.
 *
 * It is here rather than in AccountResolverTest because it needs no frame and no Context: the line is
 * built from two labels, and the defect was in the words, not in the reading. A generic «الحساب مش
 * متأكد» sent him to teach an account that was already confirmed, and the teach changed nothing.
 */
class AccountNoteTest {

    @Test
    fun `the stop names the account on the screen and the one in force`() {
        val line = AccountResolver.mismatchNote("حساب 2", "حساب 1")
        assertTrue("the account on the screen must be named: $line", line.contains("حساب 2"))
        assertTrue("the account in force must be named: $line", line.contains("حساب 1"))
    }

    @Test
    fun `the stop does not claim the account is unconfirmed`() {
        val line = AccountResolver.mismatchNote("حساب 2", "حساب 1")
        assertFalse(
            "a confirmed account must not be reported as unconfirmed: $line",
            line.contains("مش متأكد")
        )
        assertTrue("it must say why nothing changed: $line", line.contains("متأكد يدويًا"))
    }

    @Test
    fun `two different labels produce two different sentences`() {
        val a = AccountResolver.mismatchNote("حساب 2", "حساب 1")
        val b = AccountResolver.mismatchNote("حساب 3", "حساب 1")
        assertFalse("the line must follow the screen, not be a constant: $a / $b", a == b)
    }
}

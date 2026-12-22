package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rules the account resolver must never break: one key per account however it is written, no
 * key from volatile text, no account from a single sighting, and never a guess when the reading is
 * unclear.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AccountResolverTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AccountResolver.reset()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `spacing and digit style cannot fork one account`() {
        assertEquals(AccountResolver.normalise("  حساب   19 "), AccountResolver.normalise("حساب 19"))
        assertEquals(AccountResolver.normalise("حساب ١٢٣"), AccountResolver.normalise("حساب 123"))
        assertEquals(AccountResolver.normalise("Player#7"), AccountResolver.normalise("player#7"))
    }

    @Test
    fun `timers and counters are never keys`() {
        assertTrue(AccountResolver.isVolatile("12:34"))
        assertTrue(AccountResolver.isVolatile("0.0"))
        assertTrue(AccountResolver.isVolatile("4,350"))
        assertFalse(AccountResolver.isVolatile("حساب 19"))
        assertFalse(AccountResolver.isVolatile("player_7"))
    }

    @Test
    fun `one sighting never creates an account and never guesses`() {
        val active = AccountStore.active(context)
        val first = AccountResolver.observe(context, listOf("حساب 19", "12:34"))
        assertEquals("a single sighting must not create anything", 1, AccountStore.count(context))
        assertEquals(active, first.accountId)
        assertFalse(first.certain)
        assertTrue(first.note.contains("مش متأكد"))
    }

    @Test
    fun `the second sighting creates one named account and binds the key`() {
        AccountResolver.observe(context, listOf("حساب 19"))
        val second = AccountResolver.observe(context, listOf("حساب 19"))
        assertTrue(second.certain)
        assertEquals(2, AccountStore.count(context))
        assertEquals("حساب 19", AccountStore.label(context, second.accountId!!))
        assertEquals(second.accountId, AccountStore.byKey(context, "حساب 19"))
        assertFalse(
            "a new account must start unconfirmed",
            AccountStore.isConfirmed(context, second.accountId!!)
        )
    }

    @Test
    fun `a bound key moves the active account, and a manual choice outranks it`() {
        AccountResolver.observe(context, listOf("حساب 19"))
        val named = AccountResolver.observe(context, listOf("حساب 19")).accountId!!
        AccountStore.setActive(context, "acc1")

        val moved = AccountResolver.observe(context, listOf("حساب 19"))
        assertEquals(named, moved.accountId)
        assertEquals(named, AccountStore.active(context))

        // He picks acc1 by hand and confirms it: the screen must no longer move him off it.
        AccountStore.setActive(context, "acc1")
        AccountStore.confirm(context)
        val kept = AccountResolver.observe(context, listOf("حساب 19"))
        assertEquals("acc1", kept.accountId)
        assertEquals("acc1", AccountStore.active(context))
        assertNotEquals(named, AccountStore.active(context))
    }

    @Test
    fun `an empty screen keeps the active account and says why`() {
        val active = AccountStore.active(context)
        val outcome = AccountResolver.observe(context, listOf("", "12:34", "0.0"))
        assertEquals(active, outcome.accountId)
        assertFalse(outcome.certain)
        assertTrue(outcome.note.isNotEmpty())
    }
}

package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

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
    fun `the second sighting binds the key to the account that is already active`() {
        val active = AccountStore.active(context)
        AccountResolver.observe(context, listOf("حساب 19"))
        val second = AccountResolver.observe(context, listOf("حساب 19"))
        assertTrue(second.certain)
        assertEquals("no twin account may appear beside the existing one", 1, AccountStore.count(context))
        assertEquals(active, second.accountId)
        assertEquals(active, AccountStore.byKey(context, "حساب 19"))
    }

    @Test
    fun `an id shaped string is preferred over a heading`() {
        AccountResolver.observe(context, listOf("الإعدادات", "player_7412"))
        val second = AccountResolver.observe(context, listOf("الإعدادات", "player_7412"))
        assertEquals("player_7412", AccountStore.key(context, second.accountId!!))
        assertTrue(AccountResolver.idShaped("player_7412"))
        assertFalse(AccountResolver.idShaped("الإعدادات"))
    }

    @Test
    fun `no account is created beside one that already holds events`() {
        val active = AccountStore.active(context)
        AccountStore.bindKey(context, active, "old_key")
        AccountStore.eventsDir(context, active).resolve("event-1.json").writeText("{}")
        AccountResolver.observe(context, listOf("new_key_9"))
        val second = AccountResolver.observe(context, listOf("new_key_9"))
        assertEquals(1, AccountStore.count(context))
        assertEquals(active, second.accountId)
        assertFalse(second.certain)
    }

    @Test
    fun `a bound key moves the active account, and a manual choice outranks it`() {
        val first = AccountStore.active(context)
        AccountResolver.observe(context, listOf("حساب 19"))
        val bound = AccountResolver.observe(context, listOf("حساب 19")).accountId!!
        assertEquals("the key binds to the account that was active", first, bound)

        // A second account, bound to another key, becomes active when that key is on screen.
        val second = AccountStore.add(context)
        AccountStore.bindKey(context, second, "player_7")
        val moved = AccountResolver.observe(context, listOf("player_7"))
        assertEquals(second, moved.accountId)
        assertEquals(second, AccountStore.active(context))

        // He picks the first account by hand and confirms it: the screen must not move him off it.
        AccountStore.setActive(context, first)
        AccountStore.confirm(context)
        val kept = AccountResolver.observe(context, listOf("player_7"))
        assertEquals(first, kept.accountId)
        assertEquals(first, AccountStore.active(context))
    }

    @Test
    fun `a busy screen with no id never becomes a key`() {
        val menu = listOf("الإعدادات", "الصوت", "اللغة", "الحساب", "الخروج")
        repeat(4) { AccountResolver.observe(context, menu) }
        assertEquals("a menu heading must never bind an account", 1, AccountStore.count(context))
        assertTrue(AccountStore.key(context, AccountStore.active(context)) == null)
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

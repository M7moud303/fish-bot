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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Deleting an account has to take its own files with it and leave every other account exactly as it
 * was, under its own number. This checks that without a phone.
 */
@RunWith(RobolectricTestRunner::class)
class AccountStoreTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun reset(count: Int) {
        val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)
        prefs.edit().clear().putInt("count", count).putString("active", "acc1").apply()
        File(context.filesDir, "accounts").deleteRecursively()
    }

    private fun seedAccount(id: String, name: String) {
        AccountStore.setLabel(context, id, name)
        val dir = AccountStore.dir(context, id)
        File(dir, "identity.png").writeBytes(byteArrayOf(1, 2, 3))
    }

    @Test
    fun deletingAnAccountTakesItsFilesAndKeepsTheRest() {
        reset(3)
        seedAccount("acc1", "الأول")
        seedAccount("acc2", "التاني")
        seedAccount("acc3", "التالت")
        AccountStore.setActive(context, "acc3")

        AccountStore.remove(context, "acc2")

        assertEquals(2, AccountStore.count(context))
        assertEquals("الأول", AccountStore.label(context, "acc1"))
        assertEquals("التالت", AccountStore.label(context, "acc2"))
        assertTrue(File(AccountStore.dir(context, "acc2"), "identity.png").isFile)
        assertFalse(File(context.filesDir, "accounts/acc3").exists())
        // The active account followed its data down one slot.
        assertEquals("acc2", AccountStore.active(context))
    }

    /**
     * A substitution is a switch he did not make.
     *
     * setActive clears the target account's confirmation on every switch, and active() used to move
     * him to account 1 when the saved id was not in range and leave that account's flag standing - so
     * identityKnown answered true for an account whose identity was never read off the screen. The
     * state is reachable from a restore, a partial write, or a kill in the middle of a removal.
     */
    @Test
    fun aSubstitutedAccountIsNotAConfirmedOne() {
        reset(2)
        AccountStore.confirm(context, "acc1")
        assertTrue(AccountStore.identityKnown(context, "acc1"))
        // The saved active id points at an account that is no longer in range.
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE)
            .edit().putString("active", "acc9").apply()

        assertEquals("acc1", AccountStore.active(context))
        assertFalse(AccountStore.identityKnown(context, "acc1"))
    }

    @Test
    fun theLastAccountCannotBeDeleted() {
        reset(1)
        seedAccount("acc1", "الوحيد")
        AccountStore.remove(context, "acc1")
        assertEquals(1, AccountStore.count(context))
        assertTrue(AccountStore.hasIdentity(context, "acc1"))
    }
}

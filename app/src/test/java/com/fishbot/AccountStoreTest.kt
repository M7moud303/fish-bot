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

    @Test
    fun theLastAccountCannotBeDeleted() {
        reset(1)
        seedAccount("acc1", "الوحيد")
        AccountStore.remove(context, "acc1")
        assertEquals(1, AccountStore.count(context))
        assertTrue(AccountStore.hasIdentity(context, "acc1"))
    }
}

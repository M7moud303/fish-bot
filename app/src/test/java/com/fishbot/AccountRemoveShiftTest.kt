package com.fishbot

import com.fishbot.store.AccountStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Removing an account moves the ones above it down without mixing their state.
 *
 * The slot a moved account lands in used to keep whatever the removed account had left there - the
 * folder was deleted, but the run state was copied over the top of the removed account's, so the
 * newcomer inherited keys it never had. And the folder move deleted the target before it knew the
 * rename would work.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountRemoveShiftTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun seed(count: Int) {
        while (AccountStore.count(context) < count) AccountStore.add(context)
        for (i in 1..count) {
            File(AccountStore.dir(context, "acc$i"), "who.txt").writeText("acc$i")
            context.getSharedPreferences("flow_state_acc$i", 0).edit()
                .putString("owner", "acc$i")
                .putString("only$i", "x")
                .apply()
        }
    }

    @Test
    fun theSlotTakesTheMovedAccountsStateAndNotTheRemovedOnes() {
        seed(3)
        AccountStore.remove(context, "acc2")
        assertEquals(2, AccountStore.count(context))
        assertEquals("acc3", File(AccountStore.dir(context, "acc2"), "who.txt").readText())
        val slot = context.getSharedPreferences("flow_state_acc2", 0)
        assertEquals("acc3", slot.getString("owner", null))
        assertNull("the removed account's own state does not stay behind", slot.getString("only2", null))
        assertEquals("and the newcomer's own keys came with it", "x", slot.getString("only3", null))
        assertFalse("nothing is left under the old number", File(context.filesDir, "accounts/acc3").exists())
        assertTrue("no staged folder is left behind", File(context.filesDir, "accounts").listFiles()!!.none {
            it.name.endsWith(".moving")
        })
    }

    @Test
    fun removingTheLastAccountLeavesTheOnesBelowAlone() {
        seed(2)
        AccountStore.remove(context, "acc2")
        assertEquals(1, AccountStore.count(context))
        assertEquals("acc1", File(AccountStore.dir(context, "acc1"), "who.txt").readText())
        assertEquals("acc1", context.getSharedPreferences("flow_state_acc1", 0).getString("owner", null))
    }

    @Test
    fun theOnlyAccountCannotBeRemoved() {
        seed(1)
        AccountStore.remove(context, "acc1")
        assertEquals("a run always has an account to act on", 1, AccountStore.count(context))
        assertEquals("acc1", File(AccountStore.dir(context, "acc1"), "who.txt").readText())
    }
}

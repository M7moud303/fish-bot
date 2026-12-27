package com.fishbot

import com.fishbot.store.AccountStore
import org.json.JSONObject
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

    private val journal get() = File(context.filesDir, "accounts.removing.json")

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

    /**
     * The screen key and the alias are how the resolver decides which account is on screen. They
     * were never moved with the account, so after a removal the slot kept the removed account's key
     * and the account that moved down kept its own under a number that no longer exists - the bot
     * could match the screen to one account and run the other's steps.
     */
    @Test
    fun theScreenKeyAndTheAliasMoveWithTheAccount() {
        seed(3)
        val p = context.getSharedPreferences("accounts", 0)
        for (i in 1..3) {
            p.edit().putString("key.acc$i", "مفتاح $i").putString("alias.acc$i", "alias $i").commit()
        }

        AccountStore.remove(context, "acc2")

        assertEquals("مفتاح 1", p.getString("key.acc1", null))
        assertEquals("مفتاح 3", p.getString("key.acc2", null))
        assertEquals("alias 3", p.getString("alias.acc2", null))
        assertEquals(null, p.getString("key.acc3", null))
        assertEquals(null, p.getString("alias.acc3", null))
    }

    /**
     * A removal is written down before anything moves, so a process killed in the middle of it is
     * finished on the next read of the accounts instead of leaving the folders shifted and the
     * numbers not - which is the state where one account's name, confirmation and screen key are
     * read as another's.
     */
    @Test
    fun aRemovalKilledBeforeTheFirstMoveIsFinishedOnTheNextRead() {
        seed(3)
        assertTrue(AccountStore.planRemoval(context, 2, 3))
        assertTrue(journal.isFile)

        assertEquals(2, AccountStore.count(context))

        assertEquals("acc3", File(AccountStore.dir(context, "acc2"), "who.txt").readText())
        assertFalse(File(context.filesDir, "accounts/acc3").exists())
        assertFalse("the journal is finished with", journal.exists())
        assertEquals(2, context.getSharedPreferences("accounts", 0).getInt("count", 0))
    }

    /**
     * The other half of the window: the run state has moved into the slot and the folder has not.
     *
     * That is the order the finisher works in, so this is the state a kill can actually leave. The
     * next read has to finish it without taking the account that is still staged for the one being
     * removed, and without moving the state a second time.
     */
    @Test
    fun aRemovalKilledBetweenTheStateMoveAndTheFolderMoveIsFinished() {
        seed(3)
        assertTrue(AccountStore.planRemoval(context, 2, 3))
        // Exactly what the finisher does, and in the order it does it, before it can write numbers.
        journal.writeText(JSONObject(journal.readText()).put("staged", true).toString(2))
        File(context.filesDir, "accounts/acc2").deleteRecursively()
        File(context.filesDir, "accounts/acc3").renameTo(File(context.filesDir, "accounts/acc3.moving"))
        val slot = context.getSharedPreferences("flow_state_acc2", 0).edit()
        slot.putString("owner", "acc3").putString("only3", "x").commit()
        context.getSharedPreferences("flow_state_acc3", 0).edit().clear().commit()

        assertEquals(2, AccountStore.count(context))

        assertEquals("the account that moved down was not taken for the one being removed",
            "acc3", File(AccountStore.dir(context, "acc2"), "who.txt").readText())
        assertFalse("the stage is gone", File(context.filesDir, "accounts/acc3.moving").exists())
        assertEquals("the state was not lost by moving it twice",
            "acc3", context.getSharedPreferences("flow_state_acc2", 0).getString("owner", null))
        assertEquals("x", context.getSharedPreferences("flow_state_acc2", 0).getString("only3", null))
    }

    @Test
    fun finishingTheSameRemovalTwiceChangesNothing() {
        seed(3)
        assertTrue(AccountStore.planRemoval(context, 2, 3))
        AccountStore.finishPendingRemoval(context)
        AccountStore.finishPendingRemoval(context)

        assertEquals(2, AccountStore.count(context))
        assertEquals("acc3", File(AccountStore.dir(context, "acc2"), "who.txt").readText())
        assertEquals("acc1", File(AccountStore.dir(context, "acc1"), "who.txt").readText())
    }

    @Test
    fun theOnlyAccountCannotBeRemoved() {
        seed(1)
        AccountStore.remove(context, "acc1")
        assertEquals("a run always has an account to act on", 1, AccountStore.count(context))
        assertEquals("acc1", File(AccountStore.dir(context, "acc1"), "who.txt").readText())
    }
}

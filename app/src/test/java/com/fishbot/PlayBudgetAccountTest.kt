package com.fishbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two doors that close a run's play minutes name the account the run played for.
 *
 * PlayBudget credits whatever account it is handed, and falls back to the account active at the moment it
 * counts - which is the wrong one in both of these cases: the resolver can switch the active account while
 * a run is playing, and the killed door runs at the next launch, where the active account is whatever was
 * picked by then. So the fact has to come from the caller, and this pins the two callers rather than adding
 * a field to the budget: a second writer on a fact the caller already states is a second thing to disagree.
 *
 * The call sites are read out of the source, like StepKeySetsTest reads a step's keys: this fails on the
 * text that decides the behaviour, which is what the next person has to edit, and it needs no phone.
 *
 * Written and not run: there is no kotlinc in the environment this was written in, and CI compiles without
 * running tests.
 */
class PlayBudgetAccountTest {

    private val capture = File("src/main/java/com/fishbot/capture/CaptureService.kt").readText()

    @Test
    fun theLiveDoorPassesTheRunsOwnAccount() {
        assertTrue(
            "countRun no longer names the run's account, so the minutes fall back to whatever account is " +
                "active when the run ends",
            capture.contains("PlayBudget.countRun(this, SystemClock.elapsedRealtime(), away, runAccountId)")
        )
    }

    @Test
    fun theKilledDoorPassesTheRecordsAccount() {
        assertTrue(
            "the killed door no longer names the record's account, so a run the phone ended is credited to " +
                "the account active at the next launch",
            capture.contains("account = killed.accountId")
        )
    }
}

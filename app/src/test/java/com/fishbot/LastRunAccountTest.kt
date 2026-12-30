package com.fishbot

import com.fishbot.store.LastRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The run's record carries the account it played for, by id, so the minutes land where they were earned.
 *
 * The play minutes are stored under an account id, and the record only carried the label he reads. So a run
 * the process did not outlive - counted at the next launch, by the one door that runs after an account may
 * have been switched - added its minutes to whichever account was active by then. The label cannot stand in
 * for the id: it is a name.
 */
class LastRunAccountTest {

    private fun record(accountId: String = "2") = LastRun.Record(
        id = "run-1", startedAt = 1000L, account = "أحمد", accountId = accountId,
        eventId = "rowpath:r1", eventName = "الحدث", step = 1, steps = 4, stepId = "path-1",
        endedAt = 0L, reason = ""
    )

    @Test
    fun theAccountIdSurvivesTheFile() {
        val back = LastRun.Record.fromJson(record().toJson())
        assertEquals("the id the minutes are keyed by", "2", back?.accountId)
        assertEquals("and the label the sentence reads", "أحمد", back?.account)
    }

    @Test
    fun aRecordMovedOrEndedKeepsIt() {
        val moved = record().copy(step = 3, stepId = "path-3")
        assertEquals("a step move copies the record", "2", moved.accountId)
        val closed = moved.copy(endedAt = 2000L, reason = "خلص")
        assertEquals("and so does the ending", "2", LastRun.Record.fromJson(closed.toJson())?.accountId)
    }

    @Test
    fun aRecordFromBeforeThisFieldReadsEmpty() {
        val old = """{"id":"run-0","startedAt":5,"account":"أحمد","eventId":"e","eventName":"n",""" +
            """"step":0,"steps":2,"stepId":"path-0","endedAt":9,"reason":"خلص","detectedAt":0,""" +
            """"away":0,"teach":0}"""
        val parsed = LastRun.Record.fromJson(old)
        assertNotNull("an old record still parses", parsed)
        assertEquals("with no id, and the active account is used as before", "", parsed?.accountId)
        assertEquals("the label it carried is untouched", "أحمد", parsed?.account)
    }
}

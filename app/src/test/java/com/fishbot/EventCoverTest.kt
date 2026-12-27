package com.fishbot

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.EventCover
import com.fishbot.store.AccountStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A cover is one file, whatever id it was asked for.
 *
 * The bug this pins: a cover is saved under the flow event's own id, `rowpath:<row>`, and was read
 * and pruned under the bare row id. So it was written, never found, and then deleted by the next
 * run's prune as an orphan - every run deleted every cover it had.
 */
@RunWith(RobolectricTestRunner::class)
class EventCoverTest {

    private fun app() = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun bitmap(): Bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)

    @Test
    fun aCoverSavedUnderTheFlowIdIsFoundByTheBareId() {
        val app = app()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        val account = AccountStore.active(app)
        assertTrue(EventCover.save(app, account, "rowpath:ev-1", bitmap()))
        assertTrue("the row asks with the bare id", EventCover.has(app, account, "ev-1"))
        assertTrue(EventCover.load(app, account, "ev-1") != null)
        // And the other way round: the caller may hand either form.
        assertTrue(EventCover.has(app, account, "rowpath:ev-1"))
    }

    @Test
    fun thePruneKeepsTheCoverOfALiveRow() {
        val app = app()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        val account = AccountStore.active(app)
        assertTrue(EventCover.save(app, account, "rowpath:ev-2", bitmap()))
        // The row list carries the flow id; the prune used to compare it against a bare-id file name
        // and delete the cover it had just written.
        EventCover.prune(app, account, setOf("rowpath:ev-2"))
        assertTrue("the live row keeps its cover", EventCover.has(app, account, "ev-2"))
        // And a row that is gone loses it.
        EventCover.prune(app, account, setOf("rowpath:someone-else"))
        assertFalse(EventCover.has(app, account, "ev-2"))
    }
}

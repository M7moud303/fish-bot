package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.Knowledge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Knowledge survives between sessions, one entry per item, and an unreadable value is not guessed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KnowledgeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "knowledge").deleteRecursively()
    }

    @Test
    fun anItemIsRememberedBetweenReads() {
        Knowledge.upsert(context, "سمك القرش", 5, 1000, "collection")
        val entry = Knowledge.get(context, "سمك القرش")!!
        assertEquals(5, entry.stars)
        assertFalse(entry.unknown)
    }

    @Test
    fun seeingItAgainUpdatesInPlaceInsteadOfAddingASecond() {
        Knowledge.upsert(context, "سمك القرش", 5, 1000, "collection")
        Knowledge.upsert(context, "سمك القرش", 4, 2000, "shop")
        assertEquals(1, Knowledge.all(context).size)
        val entry = Knowledge.get(context, "سمك القرش")!!
        assertEquals(4, entry.stars)
        assertEquals(2000L, entry.lastSeenAt)
        assertEquals("shop", entry.source)
    }

    @Test
    fun aKnownValueIsNotLostWhenOneScreenDoesNotShowIt() {
        Knowledge.upsert(context, "محار", 3, 1000, "collection")
        Knowledge.upsert(context, "محار", null, 2000, "field")
        assertEquals(3, Knowledge.get(context, "محار")!!.stars)
    }

    @Test
    fun anItemNobodyHasSeenAValueForIsRecordedAsUnknownAndNamed() {
        Knowledge.upsert(context, "سمك جديد", null, 1000, "collection")
        val entry = Knowledge.get(context, "سمك جديد")!!
        assertTrue(entry.unknown)
        assertNull(entry.stars)
        assertTrue(Knowledge.unknownNames(context).contains("سمك جديد"))
    }

    @Test
    fun theSameNameTypedTwoWaysIsOneEntry() {
        Knowledge.upsert(context, "سمك القرش", 5, 1000, "collection")
        Knowledge.upsert(context, "سمك  القرش", 5, 2000, "collection")
        assertEquals(1, Knowledge.all(context).size)
    }
}

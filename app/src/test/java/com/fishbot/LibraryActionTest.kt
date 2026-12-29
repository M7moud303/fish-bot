package com.fishbot

import com.fishbot.store.libraryAction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The word a library entry is read with.
 *
 * A library entry has no notion of a last step: it is a picture with a meaning, borrowed by any row
 * that wants it. So "finished" in an entry can only be a legacy last step - learned before the
 * candidate guard existed, or written into an entry already on his phone from before it. It reads as
 * the press it was, which is what the row reader does with its own last step.
 *
 * The harm is bounded and worth stating: withSharedPicture does not take the action from the library,
 * so the owning row plays its own word. The library's action only plays when the row's own picture is
 * missing - and then an entry still saying "finished" closes the event instead of pressing the last
 * thing he taught.
 */
class LibraryActionTest {

    @Test
    fun `an old last step is read as the press it was`() {
        assertEquals("tap", libraryAction("finished"))
        assertEquals("tap", libraryAction("FINISHED"))
        assertEquals("tap", libraryAction("Finished"))
    }

    @Test
    fun `every other word is kept as it is`() {
        assertEquals("tap", libraryAction("tap"))
        assertEquals("wait", libraryAction("wait"))
        assertEquals("swipe", libraryAction("swipe"))
    }

    @Test
    fun `a blank word is a tap`() {
        // The default every other reader uses, so an entry written without a word still presses.
        assertEquals("tap", libraryAction(""))
    }
}

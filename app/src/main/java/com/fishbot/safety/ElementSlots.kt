package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap

/**
 * How many of the element slots are in use, read from the screen.
 *
 * His rule is that a gold ticket is spent only when the bot is using three elements, so the ticket
 * guard has to be able to see that row of slots and say how many are lit. It cannot yet: the row is
 * a picture the app has never been taught to read, and answering "three" from a picture it cannot
 * read is exactly the guess that would spend a ticket.
 *
 * So this answers unknown, and unknown refuses. The seam exists now so that the reading is a piece
 * of its own: when the row can be read, it returns a confident count, and turning the exception on
 * is the one constant in [TicketRule] and nothing else.
 */
object ElementSlots {

    fun read(screen: Bitmap?): TicketRule.Slots = TicketRule.Slots.UNKNOWN
}

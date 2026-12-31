package com.fishbot.store

import java.io.File

/**
 * Where a row's own file lives, in the one order the store resolves it.
 *
 * EventStore.file answers shared window, account window, shared catalogue, then the account's events folder - the
 * catalogue because a catalogue row's runs went unrecorded while updateJsonAtomic refused a file that did not exist.
 * EventRows.list unions the catalogue into the rows he sees, so those rows are played like any other.
 *
 * Two writers were left with two answers. ScoreNotes resolved only the two window folders, so a catalogue row's step
 * was never scored, never marked fragile and never demoted - silently, with nothing logged. FailedFrame resolved the
 * two and then fell back to a name that is not the row's file, so a catalogue row's repair card never appeared. Same
 * run, same event: the stats and the bench landed, the notes and the card did not.
 *
 * Null when the row is in none of the three. That is the honest answer - a caller that needs a path anyway says so
 * itself, and one that writes must not invent a name nothing reads.
 */
object RowHome {

    /** The row's file, or null when none of the three holds it. */
    fun of(shared: File, own: File, catalogue: File): File? = when {
        shared.isFile -> shared
        own.isFile -> own
        catalogue.isFile -> catalogue
        else -> null
    }
}

package com.fishbot.store

import java.io.File

/**
 * The one answer to "can the bot see this picture", for every surface that asks.
 *
 * Two pages ask it and they disagreed. The row's rule is hardened and says why in its own comment: «can see» is the
 * picture being on disk, not its name being in the record, because a step whose file was deleted - the gallery
 * cleaned, the app's files pruned - kept its path, read as taught, kept the pill lit and stopped the run at
 * STEP_IMAGE_GONE. The mode catalogue answered "the path list is not empty", so a mode whose pictures were pruned
 * read taught, the modes page counted it and offered it, and the run stopped at the first gone picture - the weaker
 * rule sitting on the page he picks a mode from.
 *
 * A rule that two files have to remember is a rule that drifts, so it lives here once and both read it.
 */
object Pictures {

    /**
     * True when there is a path and a file behind it.
     *
     * One stat per call, on the app's own storage: cheap. A blank path is no picture, and an unreadable one answers
     * false rather than throwing - a picture that cannot be opened is not one the bot can look for.
     */
    fun canSee(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching { File(path).isFile }.getOrDefault(false)
    }
}

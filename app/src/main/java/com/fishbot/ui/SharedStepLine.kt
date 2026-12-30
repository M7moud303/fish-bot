package com.fishbot.ui

/**
 * The line under a step that comes from the shared library.
 *
 * A step with a `ref` is not this row's own picture: it is an entry in the library, and every row that
 * carries the same ref presses the same control from the same image. He cannot see that from the row - it
 * looks exactly like a step he taught here - so a repair on one row silently leaves the others on the old
 * picture, and a picture that works here is refused there.
 *
 * Two sentences, both only when they are true:
 *  - how many rows use the entry, and only when it is more than one: «مستخدمة في صف واحد» is the row he is
 *    looking at, which says nothing.
 *  - that a repair from this row does not travel, when the step has a ref at all.
 *
 * Pure and here, so the two rules can be run on their own: the page that draws them needs a Context.
 * The count is [Counts.rows], the app's one home for how Arabic says a number of rows: this file kept
 * its own copy of the rule, and the shared-step card on home wrote the number by hand and said «2 صفوف».
 */
object SharedStepLine {

    /** How many rows use the library entry, or null when there is nothing worth saying. */
    fun uses(ref: String?, rows: Int): String? {
        if (ref.isNullOrBlank() || rows <= 1) return null
        return "خطوة من المكتبة — مستخدمة في " + Counts.rows(rows)
    }

    /** That a repair on this row does not reach the others, or null for a step of its own. */
    fun repair(ref: String?): String? {
        if (ref.isNullOrBlank()) return null
        return "التصليح ده للصف ده بس — الصفوف التانية لسه على الصورة القديمة"
    }
}

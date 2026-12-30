package com.fishbot.ui

/**
 * Why this event cannot be ticked for a run, said out loud.
 *
 * The control it answers for is the selection now: the row page's pill and the list's box. «شغل الحدث»
 * has not existed since the pill became a tick, and a header naming a control the app no longer has is
 * the same drift as a sentence naming a button that is not on the screen.
 *
 * The pill dims to 45% when the row has no taught step and the press does nothing at all - a control
 * that looks half off and answers nothing is the worst state this page can be in, because he has no
 * way to tell a row that is not ready from a press that did not land. The dim stays; the press now
 * says which of the three states it is in.
 */
object RunRefusal {

    /**
     * The line for a row that cannot run, or null when it can.
     *
     * [pathTaught] is the page's own gate: at least one path step carries a picture, which is how the
     * bot finds the event on screen. A row can also be taught and still carry no picture - a session
     * that saved its taps without frames - and that row cannot be run either, which is the state this
     * sentence exists for.
     *
     * [benched] is the queue's own decision about the row, and it is answered last: a row that is both
     * benched and missing pictures is still told about the pictures, because that is the work.
     */
    fun of(
        pathSteps: Int,
        pathTaught: Boolean,
        playSteps: Int,
        playTaught: Boolean,
        benched: Boolean = false
    ): String? {
        // The path first, because it is what fails first: without it the bot never reaches the event.
        if (pathSteps == 0 && playSteps == 0) return "الحدث ده لسه من غير خطوات — علّمه الأول"
        if (pathSteps == 0) return "مفيش خطوات مسار — البوت مش هيعرف يدخل الحدث. علّمه من الأول"
        if (!pathTaught) return "خطوات المسار من غير صور — البوت مش هيشوف حاجة. علّمها تاني والشاشة قدامه"
        // The play side is not skipped when a step has no picture: the runner stops there and says so.
        // A run that would stop in the middle is one this pill should have refused at the start.
        if (playSteps > 0 && !playTaught) {
            return "خطوات اللعب من غير صور — البوت هيوصل ومش هيشوف حاجة. علّمها تاني والشاشة قدامه"
        }
        // The bench last, and it is the one case that is a decision about the row rather than a hole
        // in what it holds: a benched row has its steps and its pictures and the runner refuses it
        // anyway, so a row that is also missing pictures is still told about the pictures first -
        // that is the work. Without this the pill was the brightest thing on the page for the one row
        // the queue would not start, and the press closed the page and refused him in a bubble.
        if (benched) return "الحدث موقوف — اعتمده قبل ما تشغّله"
        return null
    }
}

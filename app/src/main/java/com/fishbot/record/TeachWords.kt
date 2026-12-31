package com.fishbot.record

/**
 * The sentence that tells him how to teach, and the word its control actually carries.
 *
 * Two things were wrong with it and both are here now. The word: the bubble's stop row is «خلصت — اقفل
 * الالتقاط» and the notification's only action is «إيقاف التشغيل», and the sentence always took the
 * bubble's word - on a fresh install, where the bubble's switch is off and nothing starts it, it sent him
 * to a row that was not on the screen. The place: it was chosen by whether the overlay permission was
 * granted, which on a fresh install is the one combination where the bubble is off and the permission is
 * on. Both come from one answer now - is the bubble actually on - and the word the sentence names is the
 * label the notification really carries.
 *
 * Pure, so the word and the place can be pinned without a screen or a service.
 */
object TeachWords {

    /**
     * What stops a purchase here, in one sentence, or nothing when nothing is taught.
     *
     * On this game the only automatic defence is one bundled image: the text layer reads node.text on screens drawn
     * with no nodes and no words, and the "did the screen change after the press" check runs only after a press. So
     * the pictures he teaches are the protection, and nothing said so. It is shown only once something is taught -
     * a sentence about taught pictures on a phone that has none is confusing in the one moment he is learning the
     * app - which is the condition this function exists to pin.
     */
    fun buyGuardLine(hasTaught: Boolean): String =
        if (hasTaught) "الصور اللي بتعلّمها هي اللي بتمنع الشراء — علّم زرار الشراء وأي حاجة بتصرف" else ""

    /** Where the stop lives, in his words. */
    fun place(hasBubble: Boolean): String = if (hasBubble) "الفقاعة" else "إشعار 303"

    /** The control the sentence names: the bubble's own row, or the notification's action. */
    fun controlWord(hasBubble: Boolean, bubbleStop: String, noticeAction: String): String =
        if (hasBubble) bubbleStop else noticeAction

    /**
     * The one phrase every sentence about ending a teach uses: the control's own word and the place it
     * is in, from the same two answers [controlWord] and [place] already take.
     *
     * Written once because five sentences were building it by hand and every one of them said
     * «من الفقاعة» - on a fresh install, where the bubble's switch is off and the notification is the
     * only control there is, he went looking for a row that was not on the screen.
     */
    fun stopPhrase(hasBubble: Boolean, bubbleStop: String, noticeAction: String): String =
        "«" + controlWord(hasBubble, bubbleStop, noticeAction) + "» من " + place(hasBubble)

    /**
     * The whole line.
     *
     * [opensGame] is false when the app opens the game itself on that same press, because telling him to
     * do what is about to happen reads as a step he has to take.
     */
    fun hint(
        hasBubble: Boolean,
        bubbleStop: String,
        noticeAction: String,
        opensGame: Boolean
    ): String {
        val word = controlWord(hasBubble, bubbleStop, noticeAction)
        val path = "الصندوق، بعدين الحدث، بعدين متابعة، وبعدين «$word» من " + place(hasBubble)
        return if (opensGame) path else "افتح اللعبة: $path"
    }
}

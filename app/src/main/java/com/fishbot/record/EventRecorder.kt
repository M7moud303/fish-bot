package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.ArrayDeque

/**
 * Turns one played event into a profile entry. While it is armed it keeps a short ring of small
 * frames and every tap he makes; when it stops it cuts a small crop around each distinct tap point,
 * groups repeated taps into one repeating step, and writes the whole thing in the format the flow
 * engine already reads.
 */
/**
 * Which signal reported a press.
 *
 * Two sources end on [EventRecorder.onTap]: the clicked node the accessibility service hears (`TYPE_VIEW_CLICKED`)
 * and the screen diff after the finger lifts. They are different by nature, so one press of each within the dedupe
 * window is one press seen twice - the case the merge exists for. Two presses from the same source are two presses
 * of the same button: merged, a double press was taught as one step, and the run then pressed once into a place
 * that needs two - the game did not advance, the next step failed, and the row was benched with the fault in the
 * teaching rather than in the picture.
 */
enum class TapSource { CLICK, DIFF }

object EventRecorder {

    /**
     * One press, and everything about it that can only be learned while the screen he pressed on is
     * still in front of him.
     *
     * The picture used to be cut at stop, from a ring of four frames spanning about a second: for a
     * press older than that the ring held nothing at or before it and the crop came from the newest
     * frame - the screen at the moment he pressed stop. Every step but the last one or two carried
     * the wrong screen, and the proof scored it against that same wrong frame, so the teach called
     * it perfect and the run could never match it.
     *
     * The crop is cut at press time from the frame stamped at or before the press, and only when a
     * frame arrived since the previous press: with nothing moving between two presses the newest
     * frame is the previous press's screen, and a step with no picture is honest where a step with
     * the wrong picture breaks the run.
     *
     * The rest of what a step needs is kept here for the same reason. [before] is the same rectangle
     * cut from the frames just before the press - the only frames that can say which part of the
     * picture was still - and [label] is the words on the control under the finger, read from the
     * tree while he is still touching it. Both used to be worked out at stop, where the ring had
     * long since rolled over: the "frames before the press" were then the screen he stopped on, so
     * the anchor came out moving (fragile) and its mask excluded the pixels of another screen, and
     * the label was whatever sat under that point minutes later.
     *
     * [scale] travels with the crop because the two capture sources feed the ring at two different
     * scales, and the single global was whichever wrote last.
     */
    /**
     * A rectangle cut from an earlier frame, with the stamp of the frame it came from.
     *
     * The stamp is the point. The stillness reading compares the crop at the press with one of these and
     * had no idea how far apart in time the two pictures were: `before` was built from a deque of
     * (stamp, bitmap, scale) triples and the stamps were thrown away one line before the bitmaps were
     * kept. On a phone capturing a frame a second, a periodic animation - a coin, a shimmer, a ticking
     * counter - is at about the same phase a second later, so the pair read as still and the step was
     * never asked for the second look. The number that says whether the reading means anything is the
     * spacing, and it was in hand.
     */
    data class Earlier(val at: Long, val bitmap: Bitmap)

    data class Tap(
        val ts: Long,
        val x: Float,
        val y: Float,
        val crop: Bitmap? = null,
        val scale: Float = 1f,
        /** The same rectangle cut from the frames just before the press, newest first. */
        val before: List<Earlier> = emptyList(),
        /** The stamp of the frame [crop] was cut from, so the proof can find that frame again. */
        val frameTs: Long = 0L,
        /**
         * How old that frame was when he pressed, in milliseconds.
         *
         * Travels on the press for the same reason [frameTs] does: by the time the step is written the
         * ring has rolled past it. A crop cut from a frame a second old is a picture of a screen that may
         * no longer exist, which is the cause behind a step that never matches at run time.
         */
        val frameAgeMs: Int = 0,
        /**
         * The size of the frame [crop] was cut from, in its own pixels, or 0 when there was no
         * frame. It travels on the press because by stop the ring has rolled past most of the
         * teach, and the one number a run needs is the width it was taught at: the right scale is
         * exactly runCaptureWidth / teachCaptureWidth, and a step taught at 1280 and run at 1080
         * needs 0.844, which is not one of the sizes the matcher tries.
         */
        val frameW: Int = 0,
        val frameH: Int = 0,
        /** The words on the control under the finger, read at the moment of the press. */
        val label: String = "",
        /**
         * Where the press fell inside [crop], in the crop's own pixels, or -1 when there was no crop.
         *
         * Carried on the press because that is the only moment the scales are in hand: the crop is
         * the screen divided by them, and by stop the field may belong to a later teach. From this
         * and the box the anchor keeps, a step's press fraction is arithmetic rather than a guess.
         */
        val pressCropX: Float = -1f,
        val pressCropY: Float = -1f,
        /**
         * The screen he pressed on, as a signature: 1152 bits saying where the structure is, not
         * what colour it is, so a reskin moves it little.
         *
         * Taken at the press because that is when the frame is in hand. It is what lets a later
         * failure tell "this step's screen, its picture changed" from "a different screen
         * altogether" - and a candidate cut from a different screen is worse than no candidate.
         */
        val screen: String = "",
        /** How many presses this one stands for: one press seen by two signals counts once. */
        var presses: Int = 1,
        /**
         * The app's own bubble where it sat at the press, in the coordinates of [crop], or null when
         * there was no bubble.
         *
         * The bubble is the stillest thing on the screen, so the anchor search would find it and keep
         * it as the part of the picture that never moved - and a run moves the bubble out of the press
         * before it looks, so a step whose picture holds it can never match. Read at the press because
         * that is when the frame and the window are both in front of him; by stop the bubble may have
         * been dragged somewhere else.
         */
        val bubble: Rect? = null,
        /**
         * Why the picture was not kept, when it was not: our own window sat inside the crop.
         * [StepPicture.OWN_BUBBLE] or [StepPicture.OWN_PANEL], and empty when a picture was kept.
         */
        val pictureRefused: String = "",
        /**
         * Which signal reported this press. Two presses of one source are two presses; a press of each is one press
         * seen twice - [samePress] is the rule.
         */
        val source: TapSource = TapSource.CLICK
    )

    /**
     * What one press gives a step: the picture, the share of it that stayed still, and the mask of
     * the pixels that did not.
     */
    data class Anchor(
        val picture: Bitmap,
        val stable: Float,
        val mask: Bitmap?,
        /**
         * Where the press fell inside [picture], as fractions of its width and height, or -1 when it
         * cannot be said - no crop, no frame, or a press from before this was measured.
         *
         * The runner's tapPointFor reads these and falls back to the centre of the match when they
         * are negative, which is what every step taught before this does.
         */
        val pressFx: Float = -1f,
        val pressFy: Float = -1f,
        /**
         * How far apart in time the two pictures behind [stable] were, in milliseconds; 0 when nothing
         * was measured.
         *
         * [stable] is a reading of two pictures, and a reading of two pictures taken a second apart on a
         * phone that captures a frame a second is a reading that a periodic animation can fool: the same
         * phase twice reads as still. The number travels with the reading so his own rows can say how
         * often the stillness was judged across a gap where that can happen.
         */
        val gapMs: Int = 0,
        /**
         * The share of the picture that held still against the NEAREST frame, which is the pair the fragile
         * rule and therefore the press are judged on.
         *
         * Two questions, two pairs. «Was this picture moving when he taught it» is about a slow sway and wants
         * the wide pair - that is the sentence on the page. «May this step press on one clear look» is about a
         * fast flinch and was tuned on a pair one frame apart, so it keeps that pair: a fragile step waits for
         * an agreeing look before it presses, and a button in a fishing game is not on screen for two seconds.
         * -1f when nothing was measured.
         */
        val stableNear: Float = -1f,
        /**
         * Why [stable] is [AnchorReading.UNMEASURED], when the recorder knows:
         * [AnchorReading.NO_EARLIER_FRAME] or [AnchorReading.NOTHING_OF_HIS], or empty when the reading
         * was taken.
         */
        val unmeasured: String = ""
    )

    /**
     * Where a press falls inside a picture, as a fraction of one axis, or -1 when it cannot be said.
     *
     * [origin] is where the kept picture starts inside the crop the press was measured in, and 0 when
     * the whole crop is the picture. A fraction outside 0..1 is left as it is: the anchor keeps the
     * part of the picture that held still, and on a control that moved that box can be beside his
     * finger rather than under it - which is worth seeing, not worth rounding.
     */
    internal fun pressFraction(pressInCrop: Float, origin: Int, size: Int): Float {
        if (pressInCrop < 0f || size <= 0) return -1f
        return (pressInCrop - origin) / size
    }

    data class Step(
        val id: String,
        /** The screen around the tap, or null when capture was refused and only the tap is known. */
        val crop: Bitmap?,
        val taps: Int,
        val action: StepAction = StepAction.TAP,
        /** How much of what he pressed stayed still across the frames before the tap, 0..1. */
        val stable: Float = 0f,
        /** True when too little of it stayed still: this step is likely to miss on a run. */
        val fragile: Boolean = false,
        /**
         * The share that held still against the nearest frame, which is what [fragile] and the press are
         * judged on; [stable] stays the wide reading the page's sentence is about. -1f when not measured.
         */
        val stableNear: Float = -1f,
        /** Which part of what he pressed the anchor came from, in words he can read. */
        val anchorNote: String = "",
        /** Where he pressed, in screen pixels. The crop is centred on it. */
        val pressX: Float = 0f,
        val pressY: Float = 0f,
        /**
         * The words on the control he pressed, read from the accessibility tree at teach time, or
         * empty when the game draws its own text and the tree has nothing there.
         *
         * It is the third route of the matcher: when the picture does not match on a run, the label
         * can still find the control, and a step taught on a screen the game later reskins stops
         * being a coin flip. Empty is the normal case for a game that draws into its own surface.
         */
        val label: String = "",
        /**
         * How well this step's own crop was found on the frame it was cut from, and where. A taught
         * step that cannot find itself on its own frame can never match on a run, and saying so at
         * teach time is the difference between "the teach is bad" and a mystery.
         */
        val proofScore: Double = -1.0,
        val proofX: Int = -1,
        val proofY: Int = -1,
        /**
         * The best score anywhere else on that frame, beside [proofScore]. The pair is what tells a
         * step that is unique on its screen from one with a twin: a high score with a high runner-up
         * is a control that appears twice, and the press point is all that separates them.
         */
        val proofRunnerUp: Double = -1.0,
        /**
         * Where the picture found itself on the frame it was taught on, as a fraction of that frame
         * (0..1), never a pixel: the same event taught on a phone of another size lands at the same
         * fraction. 0 means no prior - the step was taught before this was measured, or its frame
         * was gone by stop - and a run then searches the whole screen, as it did before.
         *
         * It exists because a screen can show the same control twice: the search region starts from
         * where he pressed, so the second copy is not a match.
         */
        val matchFx: Float = 0f,
        val matchFy: Float = 0f,
        /** The frame the step was taught on, in its own pixels; 0 when it was not measured. */
        val frameW: Int = 0,
        val frameH: Int = 0,
        /**
         * How many times the block that starts at this step is to be played, or 0 when no block
         * starts here. It is what he showed - he played the block twice, so it is 2 - and the mode's
         * own sweep rule raises it to the game's limit when there is one.
         */
        val loopTimes: Int = 0,
        /** True on the last step of a block that repeats. See [loopTimes]. */
        val loopEnd: Boolean = false,
        /**
         * How long he waited after the previous press before making this one, in milliseconds,
         * clamped to a minute, and 0 for the first step of a teach.
         *
         * It is the step's own clock. Every taught step used to be given the same fifteen seconds,
         * so a step behind a slow load could never be replayed however well its picture matched,
         * and a run that started on the wrong screen burned fifteen seconds a step before giving up.
         */
        val waitedMs: Int = 0,
        /**
         * How old the frame was that this step's picture was cut from, in milliseconds.
         *
         * Recorded, not acted on: a picture cut from a frame a second old is a picture of a screen that
         * may no longer exist, and that is the cause behind a row he calls "never matches". The number is
         * said on the step's page; the gate that would refuse such a crop waits until the distribution of
         * real teaches says where to put it.
         */
        val cropAgeMs: Int = 0,
        /**
         * How far apart the two frames behind [stable] were, in milliseconds; 0 when nothing was
         * measured.
         *
         * [stable] is a comparison of two pictures and says nothing about the spacing between them. Two
         * pictures a second apart on a phone capturing a frame a second can both show the same phase of
         * an animation moving over the button, and then the step reads as perfectly still and takes the
         * one-frame fast path. Recorded, not acted on, like [cropAgeMs] above: the page says it when the
         * gap is wide, and the rule that would ask for a second look waits for the distribution.
         */
        val stableGapMs: Int = 0,
        /**
         * Where inside the stored picture he pressed, as fractions of its width and height, or -1
         * when it was not measured.
         *
         * The picture is cut around the press, but the anchor then keeps only the part of it that
         * held still - and that box can sit anywhere in the crop - so the press is not the picture's
         * centre, and on a control that moved it can even fall outside the box. The runner presses
         * the centre of whatever it matches when this is negative, which is up to about 110 screen
         * pixels from where his finger was.
         */
        val pressFx: Float = -1f,
        val pressFy: Float = -1f,
        /** The screen this step was taught on, as a signature. Empty when it could not be read. */
        val screen: String = "",
        /**
         * The pixels of [crop] that stayed still before he pressed, white kept and black ignored,
         * or null when nothing moved or there was only one frame to judge by. The matcher leaves
         * the black ones out, so a count or a timer on the button cannot fail the step.
         */
        val mask: Bitmap? = null
    )

    /** How long a recording may run before it stops itself. */
    const val MAX_MS = 6 * 60 * 1000L

    /**
     * Said once when a press arrives while a run is driving the screen.
     *
     * His presses are the steps of a teach. The bot's are not, and nothing before this could tell
     * them apart: both end up in [onTap], and a session can be recording while a run is live.
     */
    const val PANEL_PRESS_LINE =
        "دوسة على البانل — مش هتتسجل كخطوة"

    const val RUN_PRESS_LINE =
        "فيه رن شغال — الدوسة دي مش هتتسجل كخطوة، اقفله الأول لو عايز تعلّم"

    // Four frames is still enough to see what moved just before a press, and it halves the ring's
    // memory: at full resolution each stored frame is about 5 MB.
    private const val RING = 4

    /**
     * How many frames before the press are kept with it, for the still part and its mask.
     *
     * Three, not one. The pair that decides what stayed still is the press's own frame and the oldest
     * frame kept with it, so this number is the width of the gap the stillness is judged across. At one
     * earlier frame his phone measured 675 ms between the two - under a second, which is exactly the gap
     * a periodic animation fools: a plant that sways over three seconds is in the same place twice 675 ms
     * apart, reads as perfectly still, and the step keeps a picture of the moving thing. Three earlier
     * frames of a phone capturing about a frame a second is a pair roughly two seconds apart, wide enough
     * to catch a slow sway and still one screen (the runner's own frame-gap ceiling is 1500 ms, and the
     * ring holds four frames, so this is the widest pair the ring can give).
     */
    private const val BEFORE = 4
    private const val FRAME_SCALE = 3
    private const val CROP_PX = 220f
    private const val SAME_POINT_PX = 60f

    /** The longest pause between two presses that is still a step's clock: one minute. */
    private const val MAX_WAITED_MS = 60_000L

    /** Below this share of still pixels, a step is called fragile the moment it is taught. */
    private const val STABLE_MIN = 0.45f
    private const val CELL_DIFF = 42
    private const val MIN_ANCHOR_PX = 24

    /**
     * How far past the bubble's own rectangle the picture is cleared, in the crop's pixels.
     *
     * The window's edge is antialiased and the bubble casts a little shadow, so a clear exactly on the
     * rectangle leaves a rim of its colour behind - which is still the bubble, and still the same
     * everywhere on the screen.
     */
    private const val BUBBLE_EDGE_PX = 2

    /** The same press seen by two signals inside this window and this distance is one press. */
    /**
     * Whether two reports are one press seen twice.
     *
     * Time and distance alone were not enough: they are the same for a press of each signal - which is one press -
     * and for two presses of the same signal, which are two presses of one button. A double press merged into one
     * step taught a path that presses once where the game needs two.
     *
     * And a differing source is not enough on its own either: a fast double tap arrives CLICK, DIFF, CLICK, DIFF
     * inside one window, so the second CLICK differs from the DIFF before it and merged into the first step. One
     * press absorbs one report - `lastPresses < 2` - which is what the merge is for.
     */
    fun samePress(
        lastTs: Long,
        lastX: Float,
        lastY: Float,
        lastSource: TapSource,
        lastPresses: Int,
        now: Long,
        x: Float,
        y: Float,
        source: TapSource
    ): Boolean = lastPresses < 2 && lastSource != source && now - lastTs < DEDUPE_MS &&
        kotlin.math.abs(lastX - x) < DEDUPE_PX && kotlin.math.abs(lastY - y) < DEDUPE_PX

    private const val DEDUPE_MS = 250L
    private const val DEDUPE_PX = 60f

    /** Written from the accessibility thread and the frame thread, read by the stop. Guarded. */
    private val taps = ArrayList<Tap>()
    private val tapsLock = Any()

    /** Which session is live. A stop worker only ever finishes the session it was started for. */
    @Volatile
    private var session = 0

    private val STOP_WORKER = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "fishbot-teach-stop").apply { isDaemon = true }
    }
    private val frames = ArrayDeque<Triple<Long, Bitmap, Float>>()

    /** The frame the last press took its picture from, so one frame cannot serve two presses. */
    private var lastCropFrame: Triple<Long, Bitmap, Float>? = null

    /** True when the session ended on its own at the time limit rather than by his stop. */
    @Volatile
    var autoStopped = false

    /** True once he has been told that a press during a live run is not a step of his teach. */
    @Volatile
    private var runPressSaid = false

    @Volatile
    var active = false
        private set

    /**
     * Drops a teaching session that cannot be live any more.
     *
     * Called once at process start. A teach is a live recording, and nothing survives the process that
     * was making it - but the flag did, so every new event was refused with a sentence about a session
     * that was not running, and the name he typed was lost to a message behind the dialog.
     */
    fun forgetSession() {
        active = false
    }

    /** Identity capture: the next tap marks the account name/ID on screen, cropped and saved. */
    @Volatile
    private var identityTarget: String? = null

    /**
     * When this session began, on the uptime clock.
     *
     * Its one reader is the ceiling below, which asks how long the teach has been going - a duration, not a date.
     * Stamped and compared on the wall clock, the answer moved when he or the network moved the clock: a correction
     * during a teach either made the new sentence say the ceiling had been reached after a minute, or made a runaway
     * teach never reach it at all. If a wall stamp is ever needed it is a second field, not this one.
     */
    @Volatile
    var startedAt = 0L
        private set

    @Volatile
    var frameScale: Float = FRAME_SCALE.toFloat()

    /**
     * The vertical factor from the frame to the screen, when it is not [frameScale].
     *
     * The capture's width is rounded down to a multiple of 16 and its height is not, so a 1080x2400
     * screen gives a 528x1200 frame: 2.0455 across, 2.0 down. Zero means "the same as [frameScale]".
     */
    var frameScaleY: Float = 0f
        private set

    fun startIdentity(accountId: String) {
        dropTaps()
        clearFrames()
        identityTarget = accountId
        startedAt = SystemClock.elapsedRealtime()
        // A session starts the same way whichever door it comes through, and this door was missing the
        // two things below that are not about the taps and the ring.
        //
        // The ceiling's flag: a teach that ran past six minutes left autoStopped set, and onTap answers
        // that flag at its first line - so the press he made on the account name was never recorded,
        // finishIdentity found no taps and returned false, and the account was never identified. Nothing
        // said so: the log line «account identity not saved» was the whole of it, and the page went on
        // asking for the identity.
        autoStopped = false
        // And the session number: a stop worker still draining the previous teach stands down on a
        // session that is not the one it was started for, and without this the identity teach counted as
        // the same session - so the old drain took the press he had just made and cleared the ring under
        // it. That is the same race start() was given the counter for, on the one door that skipped it.
        session++
        active = true
    }

    val isIdentityCapture: Boolean get() = identityTarget != null

    fun start() {
        lastCropFrame = null
        dropTaps()
        clearFrames()
        startedAt = SystemClock.elapsedRealtime()
        autoStopped = false
        runPressSaid = false
        active = true
        // A new session. A stop that is still working on the previous one sees this and stands down
        // instead of touching the new session's frames.
        session++
    }

    fun cancel() {
        identityTarget = null
        active = false
        // Stopping the flag alone left the tap capture on and the markers attached.
        runCatching { com.fishbot.capture.FishAccessibilityService.instance?.stopTapCapture() }
        dropTaps()
        clearFrames()
    }

    /**
     * Lets go of the pictures a pending press is holding and forgets the presses.
     *
     * Only the frames cut from before the press are handed back: a step's own picture is the crop,
     * and a picture made from a crop may share its pixels, so the crop is left to the collector.
     */
    private fun dropTaps() {
        val pending = synchronized(tapsLock) { ArrayList(taps).also { taps.clear() } }
        for (t in pending) {
            for (b in t.before) runCatching { b.bitmap.recycle() }
        }
    }

    /**
     * Empties the ring and gives every bitmap in it back. The ring is written from the capture
     * thread and read from the page's thread, so the clear happens under the same lock as the
     * writes, and nothing is left for the collector to find a frame at a time.
     */
    private fun clearFrames() {
        synchronized(frames) {
            for ((_, bitmap, _) in frames) {
                @Suppress("DEPRECATION")
                runCatching { bitmap.recycle() }
            }
            frames.clear()
        }
    }

    /** Called from the capture loop with each processed frame, in screen pixels already scaled. */
    fun onFrame(frame: Bitmap, ts: Long, scale: Float, scaleY: Float = scale) {
        if (!active) return
        frameScale = scale
        frameScaleY = scaleY
        if (SystemClock.elapsedRealtime() - startedAt > MAX_MS) {
            // The session stops taking frames and presses, but it stays stoppable: clearing active
            // here made his stop a no-op - stopAndSaveChecked returns when nothing is active - so a
            // teach that ran long was thrown away with no draft, no line and its markers still on
            // screen. autoStopped is the flag that says why, and the stop that follows saves it.
            //
            // And it said nothing at the moment it happened: from here on every press he made was
            // dropped in silence, and the only trace was a step count at the end that was shorter than
            // what he pressed, with no line saying why. [onCeiling] is the one sentence, said once.
            if (!autoStopped) {
                autoStopped = true
                onCeiling?.invoke()
            }
            return
        }
        // copy() is documented to return null. The result used to be kept and later recycled
        // unchecked, which is the crash on stop after a teach.
        val copy = frame.copy(Bitmap.Config.RGB_565, false) ?: return
        synchronized(frames) {
            // The session can stop between the check above and this line. A frame added to a ring
            // that was just cleared was never owned by anybody: it sat there until the next start,
            // and one added while a session was stopping could be the next session's first picture.
            // The check is repeated here, under the same lock the clear takes, and the copy is
            // handed back instead of being kept.
            if (!active) {
                runCatching { copy.recycle() }
                return
            }
            frames.addLast(Triple(ts, copy, scale))
            while (frames.size > RING) frames.removeFirst()?.second?.recycle()
        }
    }

    /** The newest frame still in the ring, as a copy the caller owns and must recycle. */
    fun latestFrame(): Bitmap? = synchronized(frames) {
        frames.lastOrNull()?.second?.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** One press must never become two steps, whichever signal reported it first. */
    fun onTap(x: Float, y: Float, source: TapSource) {
        if (!active || autoStopped) return
        // A press the bot makes is not a step he taught.
        //
        // Nothing refuses a row's play mark while a session is recording: he teaches a row, comes back
        // to the page, presses play on it to try it, and the session is still armed. From then on every
        // press the run injects arrives here exactly like his finger did - the clicked node and the
        // screen diff both end on this line - and each one was cut into a step with a picture of a
        // screen the bot was driving. The path then looks taught, and the next real run plays the bot's
        // own presses back at a screen that never showed them.
        //
        // The automatic session already refuses to start while a run is live, for the smaller half of
        // this: a second capture path on the same screen. This is the half that costs him a teach, and
        // it is answered where every press already passes, so no caller can skip it. The flag is the
        // safety gate's own answer to "is the bot running" - the same one every press is judged by.
        if (TapGate.runActive) {
            if (!runPressSaid) {
                runPressSaid = true
                RecordDiag.lastRefusal = RUN_PRESS_LINE
                LiveStatus.onRefusal(RUN_PRESS_LINE)
            }
            return
        }
        // A press on our own panel or bubble is not a step he taught, and the guard sits here rather
        // than on one route in: the click path and the screen-diff path both end on this line, and the
        // diff path - which accepts a compact change, exactly what opening the panel looks like - was
        // cutting a step whose picture is our own panel. That step can never match, and on playback it
        // benches a row he taught correctly. Here, a third caller added later cannot skip it either.
        if (TapGate.overlayRefusal(x, y) != null) {
            RecordDiag.lastRefusal = PANEL_PRESS_LINE
            LiveStatus.onRefusal(PANEL_PRESS_LINE)
            return
        }
        val now = System.currentTimeMillis()
        synchronized(tapsLock) {
            val last = taps.lastOrNull()
            if (last != null && samePress(last.ts, last.x, last.y, last.source, last.presses, now, x, y, source)) {
                // One press seen twice by two signals, not two presses: the step keeps a count and
                // says so, so he can see that a press was merged. The count belongs to that press,
                // not to the session: a running total was attached to every later step as well, so
                // a step he pressed once claimed presses it never had.
                last.presses++
                return
            }
        }
        // Cut here, not at stop: this is the only moment the frame he was looking at is still the
        // frame the press belongs to. Both timestamps come from System.currentTimeMillis - onFrame
        // is called by the capture threads with that same clock - so the comparison means something.
        var crop: Bitmap? = null
        var before: List<Earlier> = emptyList()
        var frameTs = 0L
        var frameW = 0
        var frameH = 0
        var screen = ""
        var bubble: Rect? = null
        // Which of our own windows the crop held, when it held one: the picture is refused then, and
        // the step is kept without it. Named rather than flagged, because the bubble and the panel are
        // moved out of the way differently and the sentence he reads has to say which one it was.
        var pictureRefused = ""
        var scale = frameScale
        // Where the press fell inside the crop, in the crop's own pixels. Computed here because this
        // is the only place the two scales are in hand: the crop is the screen divided by them, and
        // the anchor may later keep a box that sits anywhere in it.
        var pressCropX = -1f
        var pressCropY = -1f
        // How old the frame this step's picture was cut from was, in milliseconds. The age is in the
        // same expression the frame is chosen with and used to be thrown away: on a slow phone a crop
        // can be a second old, and if the screen moved in that second the step never matches and the row
        // blames the picture while nothing says the picture was cut from a screen that no longer exists.
        var cropAgeMs = 0
        synchronized(frames) {
            val frame = frames.lastOrNull { it.first <= now }
            if (frame != null) cropAgeMs = (now - frame.first).toInt().coerceAtLeast(0)
            if (frame != null && frame !== lastCropFrame) {
                scale = frame.third
                val box = screenTapBox(frame.second.width, frame.second.height, x, y, frame.third, frameScaleY)
                if (box != null) {
                    crop = runCatching {
                        Bitmap.createBitmap(frame.second, box[0], box[1], box[2], box[3])
                    }.getOrNull()
                    if (crop != null) {
                        // Our own windows, in the crop's own pixels, before the picture is kept. A
                        // picture holding one of our buttons is a picture the matcher finds our button
                        // in: the bubble has moved and the panel is shut by the time a run looks, so
                        // the step could never match while the page called it taught. This is the only
                        // moment the window and the frame it was drawn into are both in hand.
                        val ownBubble = AppOverlay.bubble?.let { b ->
                            CropMap.rectInCrop(
                                b.left, b.top, b.right, b.bottom, box[0], box[1], frame.third, frameScaleY
                            )
                        }
                        val ownPanel = AppOverlay.panel?.let { p ->
                            CropMap.rectInCrop(
                                p.left, p.top, p.right, p.bottom, box[0], box[1], frame.third, frameScaleY
                            )
                        }
                        // A local handle: the field below is set to null in the refusal branch, and a
                        // smart cast cannot follow a variable a closure can change.
                        val cut = crop
                        val own = if (cut == null) null else
                            StepPicture.ownControlsIn(cut.width, cut.height, ownBubble, ownPanel)
                        if (cut != null && own != null) {
                            // The screen's signature is still worth having - it is what a later
                            // failure compares against, and it does not need the picture - and so are
                            // the two numbers that say how old the frame was.
                            frameTs = frame.first
                            frameW = frame.second.width
                            frameH = frame.second.height
                            screen = runCatching { ScreenDiff.signature(frame.second) }.getOrDefault("")
                            runCatching { cut.recycle() }
                            crop = null
                            pictureRefused = own
                            lastCropFrame = frame
                        } else {
                        // The bubble's window, in the crop's own pixels. AppOverlay publishes it in
                        // screen pixels, the same space the press arrives in, and the frame is the
                        // screen divided by the capture scale.
                        bubble = AppOverlay.bubble?.let { b ->
                            // One division per axis: the frame is not shrunk by the same amount on
                            // both, and a single factor left the bottom of the bubble - the strip of
                            // screen he presses the game's buttons on - inside the picture.
                            val r = CropMap.rectInCrop(
                                b.left, b.top, b.right, b.bottom,
                                box[0], box[1], frame.third, frameScaleY, BUBBLE_EDGE_PX
                            )
                            Rect(r[0], r[1], r[2], r[3])
                        }
                        frameTs = frame.first
                        frameW = frame.second.width
                        frameH = frame.second.height
                        val sx = if (frame.third > 0f) frame.third else 1f
                        val sy = if (frameScaleY > 0f) frameScaleY else sx
                        pressCropX = x / sx - box[0]
                        pressCropY = y / sy - box[1]
                        // The screen this press belongs to, read while the frame is here. Cheap: it
                        // samples the same 24x48 cells the capture already uses for a diff.
                        screen = runCatching { ScreenDiff.signature(frame.second) }.getOrDefault("")
                        // The frames before the press, cut to the same rectangle while they are
                        // still here. Two small pictures per press, and the only frames that can
                        // tell the still part of a button from the counter moving on it.
                        before = frames
                            .filter {
                                it.first < frame.first &&
                                    it.second.width == frame.second.width &&
                                    it.second.height == frame.second.height
                            }
                            .takeLast(BEFORE)
                            .mapNotNull { earlier ->
                                runCatching {
                                    Earlier(
                                        earlier.first,
                                        Bitmap.createBitmap(
                                            earlier.second, box[0], box[1], box[2], box[3]
                                        )
                                    )
                                }.getOrNull()
                            }
                            .reversed()
                        lastCropFrame = frame
                        }
                    }
                }
            }
        }
        // Read while his finger is on it: the tree at stop describes the screen he stopped on, so a
        // step taught three minutes earlier carried the label of whatever was under that point then.
        val label = runCatching { TreeSnapshot.labelAt(x, y) }.getOrDefault("")
        synchronized(tapsLock) {
            taps.add(
                Tap(
                    now, x, y, crop, scale, before, frameTs, frameAgeMs = cropAgeMs,
                    frameW = frameW, frameH = frameH, label = label, screen = screen, bubble = bubble,
                    pressCropX = pressCropX, pressCropY = pressCropY, pictureRefused = pictureRefused,
                    source = source
                )
            )
        }
        // A tap that has landed is the only moment a teach has something new worth keeping. The
        // caller checkpoints the draft on it, so a teach that is killed loses the last two seconds
        // instead of the five minutes before them.
        onTapLanded?.invoke()
    }

    /**
     * Called once per tap that actually landed - not for a press that was merged into the one before
     * it, because a merge adds no step.
     */
    @Volatile
    @JvmField
    var onTapLanded: (() -> Unit)? = null

    /**
     * Called once, when the teach hits its own ceiling and stops taking presses.
     *
     * [MAX_MS] is six minutes, and reaching it used to be invisible: the recorder went deaf, the
     * session stayed armed so his stop still saved it, and nothing was said. A long event is taught in
     * more than six minutes, so the presses after the ceiling were dropped with no word, and the toast
     * at the end named a step count that was shorter than what he pressed - the one fact he needed to
     * know was that his last presses were never recorded. Fired from the frame thread, once per
     * session, and the caller puts the sentence on the main thread.
     */
    @Volatile
    @JvmField
    var onCeiling: (() -> Unit)? = null

    /**
     * Turns the last tap into the account's identity image and returns it, or null when nothing was
     * tapped while the ring still had a frame.
     */
    fun finishIdentity(context: android.content.Context): Boolean {
        val account = identityTarget
        identityTarget = null
        active = false
        val tap = takeTaps().lastOrNull() ?: return false
        val ring = ArrayList<Triple<Long, Bitmap, Float>>()
        synchronized(frames) {
            ring.addAll(frames)
            frames.clear()
        }
        try {
            val frame = ring.lastOrNull { it.first <= tap.ts } ?: ring.lastOrNull() ?: return false
            val crop = cropAround(frame.second, tap.x, tap.y, frame.third, frameScaleY) ?: return false
            val out = java.io.ByteArrayOutputStream()
            crop.compress(Bitmap.CompressFormat.PNG, 100, out)
            if (account == null) return false
            return AccountStore.saveIdentityAt(context, account, out, tap.x.toInt(), tap.y.toInt())
        } finally {
            ring.forEach { it.second?.recycle() }
        }
    }

    /** Cuts the crops and returns the steps; the caller shows them for review before saving. */
    /**
     * Stops the recording and hands the steps to [onMain] on the main thread.
     *
     * The flag flips here, on the caller's thread, so the capture stops at once. The cropping, the
     * per-tap anchor search and the matcher runs - seconds of work for a long teach - happen on a
     * worker, because doing them here is what froze the screen when he pressed stop.
     */
    /**
     * The taps, taken and emptied in one step under the lock.
     *
     * The list used to be read at the start of the drain and cleared at its end, seconds later while
     * the crops and the matcher ran. A teach started in that window collected its first presses into
     * a list the old drain then wiped, so the second teach came back empty.
     */
    internal fun takeTaps(): List<Tap> = synchronized(tapsLock) { ArrayList(taps).also { taps.clear() } }

    /** The taps as they stand. A draft is written from this the moment he presses stop. */
    fun tapsSnapshot(): List<Tap> = synchronized(tapsLock) { ArrayList(taps) }

    fun stopAsync(onMain: (List<Step>) -> Unit) {
        val mine = session
        active = false
        STOP_WORKER.execute {
            // He can start a new teach before this worker is done - it takes seconds on a long one.
            // Without this the old worker cleared the new session's frames and left it recording
            // nothing, silently.
            if (session != mine) return@execute
            val steps = try {
                drainSteps()
            } catch (e: Throwable) {
                emptyList()
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onMain(steps) }
        }
    }

    fun stop(): List<Step> {
        active = false
        return drainSteps()
    }

    /** The steps, from what each press kept. No frame is read here: they were read when he pressed. */
    private fun drainSteps(): List<Step> {
        val recorded = takeTaps()
        val ring = ArrayList<Triple<Long, Bitmap, Float>>()
        synchronized(frames) {
            ring.addAll(frames)
            frames.clear()
        }
        val steps = ArrayList<Step>()
        // Presses that were not kept as steps, one line each. The save that follows writes them to the
        // log: a teach that comes back one step short has to say which press it dropped and why, or he
        // looks for a step that was never there.
        val refused = ArrayList<String>()
        try {
            var lastX = Float.NaN
            var lastY = Float.NaN
            // The clock the steps are given: the gap from the press before this one.
            var lastTs = 0L
            var index = 0
            for (tap in recorded) {
                val same = !lastX.isNaN() &&
                    Math.abs(tap.x - lastX) < SAME_POINT_PX && Math.abs(tap.y - lastY) < SAME_POINT_PX
                if (same && steps.isNotEmpty()) {
                    val previous = steps.removeAt(steps.size - 1)
                    steps.add(previous.copy(taps = previous.taps + tap.presses))
                    lastX = tap.x
                    lastY = tap.y
                    lastTs = tap.ts
                    continue
                }
                // How long he waited before this press, from the press before it. Clamped: a pause
                // of five minutes is a pause in his play, not a step that needs five minutes.
                val waited = if (lastTs > 0L) {
                    (tap.ts - lastTs).coerceIn(0L, MAX_WAITED_MS).toInt()
                } else {
                    0
                }
                // The picture and the mask come from the frames that were in front of him when he
                // pressed: they are kept on the press itself (see Tap), because by stop the ring
                // holds the last second of the teach and nothing older.
                val anchor = tap.crop?.let { crop ->
                    anchorFor(
                        crop, tap.before, tap.bubble, tap.pressCropX, tap.pressCropY,
                        cropTs = tap.frameTs
                    )
                }
                // Prove the crop on the frame it was cut from, before it is stored: the matcher that
                // will look for it on a run is the one that looks for it here, so a step that cannot
                // find itself now would never match later, and it is better to know at teach time
                // than to blame the screen afterwards.
                // At the step's own threshold, not at zero: a search that accepts anything always
                // returns something, so the number behind the note could never fail and a step that
                // cannot find itself at the threshold it will run at still read as fine.
                // That frame is only still in the ring for the last second of a teach. For an older
                // press it is gone, and asking the newest frame instead - which is what this did -
                // compared the picture against the screen he stopped on and called every step but the
                // last one broken. No frame, no answer: the proof stays -1, which is "not checked".
                val frame = if (tap.frameTs > 0L) {
                    ring.firstOrNull { it.first == tap.frameTs }
                } else {
                    null
                }
                val proofThreshold = MatchThreshold.STEP
                // Measured at a floor under the step's own bar, so the number behind the note can come
                // back short. A search made at [proofThreshold] can only report scores at or above it,
                // which made `weakProof` impossible and the sentence for a picture that cannot find
                // itself unreachable - the same impossible comparison AccountResolver had.
                // What that costs, and why the prior is separated from the proof: a search at the floor
                // settles on the first scale that clears the floor, not on the best one across scales - the
                // same trade AccountIdentity already makes - so its placement is a measurement and not a
                // place to start a run from. Only a proof that cleared the step's own bar is used as the
                // match prior below.
                val measured = if (frame != null && anchor != null) {
                    runCatching {
                        TemplateMatcher.find(
                            frame.second, anchor.picture, MatchThreshold.PROOF_FLOOR, anchor.mask
                        )
                    }.getOrNull()
                } else {
                    null
                }
                // Only a match at the step's own bar may say where the step found itself: a weaker one
                // is a placement on the wrong thing, and a run that started its search from there would
                // look in the wrong place. The score itself is kept either way - that is the measurement.
                val proof = measured?.takeIf { it.score >= proofThreshold }
                // Only a proof that ran and came back short is a step that cannot find itself.
                val weakProof = measured != null && measured.score < proofThreshold
                // Where it found itself, as a fraction of the frame, for the search region a run
                // starts from. No proof, no prior: 0 is the documented "nothing was measured".
                val frameW = frame?.second?.width ?: 0
                val frameH = frame?.second?.height ?: 0
                val matchFx = if (proof != null && frameW > 0) {
                    (proof.x + proof.width / 2f) / frameW
                } else {
                    0f
                }
                val matchFy = if (proof != null && frameH > 0) {
                    (proof.y + proof.height / 2f) / frameH
                } else {
                    0f
                }
                // Nothing to learn from is not a step. A press with no picture and no words beside it
                // has nothing the matcher can look for on a run: it can only fail, and a step that can
                // only fail is worse than a path one press short, because the row reads as taught and
                // the run presses nothing where he taught. Refused here, at the one place steps are
                // made, so the page and the log can both name it.
                if (anchor == null && tap.label.isBlank()) {
                    refused.add(
                        "press " + (index + 1) + " at " + tap.x.toInt() + "," + tap.y.toInt() +
                            " not kept — " +
                            (if (tap.pictureRefused.isNotEmpty())
                                "picture was our own control (" + tap.pictureRefused + ")"
                            else "no picture") + " and no words to find it by"
                    )
                    lastX = tap.x
                    lastY = tap.y
                    lastTs = tap.ts
                    continue
                }
                // The one number the step's verdict is judged on: the near pair when it was measured, the wide
                // one otherwise. The flag and the sentence read it together now - the flag came from the near
                // share and the sentence from the wide one, and more time between two pictures can only change
                // more pixels, so the wide share is never the higher of the two: every step whose shares straddle
                // the bar got «خطوة هشة» on the page and pressed on its first look in a run. The sentence exists to
                // send him back to a bad teach, and it was being said about good ones.
                val judged = if (anchor == null) {
                    0f
                } else if (anchor.stableNear >= 0f) {
                    anchor.stableNear
                } else {
                    anchor.stable
                }
                steps.add(
                    Step(
                        id = "step-${index++}",
                        crop = anchor?.picture ?: tap.crop,
                        taps = tap.presses,
                        pressX = tap.x,
                        pressY = tap.y,
                        label = tap.label,
                        proofScore = measured?.score ?: -1.0,
                        proofX = proof?.x ?: -1,
                        proofY = proof?.y ?: -1,
                        proofRunnerUp = proof?.runnerUp ?: -1.0,
                        matchFx = matchFx,
                        matchFy = matchFy,
                        // The size it was taught at, from the press rather than from the ring:
                        // see Tap.frameW.
                        frameW = tap.frameW,
                        frameH = tap.frameH,
                        waitedMs = waited,
                        cropAgeMs = tap.frameAgeMs,
                        // Where the press fell inside the picture that was kept. Negative when it was
                        // not measured: no crop, or a press from before this was written - and the
                        // runner then presses the centre, exactly as it did.
                        pressFx = anchor?.pressFx ?: -1f,
                        pressFy = anchor?.pressFy ?: -1f,
                        screen = tap.screen,
                        stable = AnchorReading.stable(anchor?.stable),
                        // How far apart the two pictures behind `stable` were: the reading is only worth
                        // what its spacing allows, and the page says so when the gap is wide.
                        stableGapMs = anchor?.gapMs ?: 0,
                        stableNear = anchor?.stableNear ?: -1f,
                        mask = anchor?.mask,
                        // Not measured is not fragile: the one press of a session with nothing to compare
                        // against is the normal first step, and calling it fragile would distrust a picture
                        // that was never in doubt. Unmeasured is said on its own line instead.
                        //
                        // The anchor is the measurement, so it is required, not excused: with no anchor `judged` is
                        // 0f, and `fragile(0f, min)` is true - a share of 0 is >= 0 and below the bar - so the old
                        // `anchor == null ||` said the same wrong thing twice and every first teach on a fresh setup
                        // was stored fragile. The page reads this flag straight off the row: it drew the «هش» chip
                        // and counted the step in «خطوات هشة» while the line under it said «الجزء الثابت: ماتقاسش».
                        // The near pair, not the wide one: a fragile step waits for an agreeing look before it
                        // presses, and that rule was tuned on a pair one frame apart. The wide share is the
                        // sentence on the page and nothing else.
                        fragile = anchor != null && AnchorReading.fragile(judged, STABLE_MIN),
                        anchorNote = when {
                            // Our own window was in the crop: the picture was refused, and the step
                            // says which window it was, because the two are moved away differently.
                            tap.pictureRefused.isNotEmpty() -> AnchorReading.note(
                                AnchorReading.UNMEASURED, STABLE_MIN, weakProof = false,
                                presses = tap.presses, unmeasured = tap.pictureRefused
                            )
                            anchor == null -> "مفيش صورة للخطوة"
                            else -> AnchorReading.note(
                                // The same share the flag above is judged on, not the wide one: the page's
                                // «خطوة هشة» and the run's hold must be one verdict about one number.
                                judged, STABLE_MIN, weakProof = weakProof, presses = tap.presses,
                                unmeasured = anchor.unmeasured
                            )
                        }
                    )
                )
                lastX = tap.x
                lastY = tap.y
                lastTs = tap.ts
            }
        } finally {
            ring.forEach { it.second?.recycle() }
            for (tap in recorded) for (b in tap.before) runCatching { b.bitmap.recycle() }
        }
        // The last thing a teach does: a block he played twice in a row is a block he wants
        // repeated, and saying so here is what turns twenty hand-recorded sweeps into one.
        teachRefusals = refused
        teachStepLines = steps.mapIndexed { i, step ->
            "step " + (i + 1) + " at " + step.pressX.toInt() + "," + step.pressY.toInt() +
                (if (step.crop != null) " with a picture" else " picture-less") +
                (if (step.label.isNotBlank()) " label=\"" + step.label + "\"" else "")
        }
        markRepeatedBlock(steps)
        return steps
    }

    /**
     * Why presses of the last teach were not kept as steps, one line each; empty when every press became
     * a step. Read by the save that follows, which writes them to the log.
     */
    @Volatile
    var teachRefusals: List<String> = emptyList()
        private set

    /**
     * One line per step the last teach recorded: when it was taken, which step number, and whether it got a
     * picture or went in without one.
     *
     * He asked «هو أصلاً حفظ خطوتين برا اللعبة كلها» after reading «path saved (2 steps)» and neither of us
     * could point at the two steps and say which they were: the log named the count and never the steps. This
     * is the line that answers it without sending a file and waiting.
     */
    @Volatile
    var teachStepLines: List<String> = emptyList()
        private set

    /**
     * Turns the block he played twice in a row into one block that repeats.
     *
     * The sweep is two taps - the button and its confirm - and the game gives it twenty times a day.
     * Without this he would have to record the same two presses twenty times, which is the tedium
     * the app exists to remove; with it he records it twice and the run repeats the block until the
     * control is gone or the mode's limit is reached.
     *
     * Only the tail is considered, only one loop per teach, and only when both copies are the same
     * block by press point and label: a coincidence of two presses that happen to sit near each
     * other is not a loop, and a wrong loop is worse than none - it would play the block on a screen
     * that has moved on. The second copy is dropped because the loop expresses it.
     */
    private fun markRepeatedBlock(steps: MutableList<Step>) {
        // Not while nothing can play the loop. This drops the second copy of the block and sets loopTimes and loopEnd
        // on the first, and the save behind the review writes neither: save() writes repeat = taps > 1 and no
        // loopStart/loopEnd at all, while ModeCatalogue writes them for the mode path. FlowStep reads both fields and
        // the runner reads neither - there is no loopEnd and no loopTimes anywhere in FlowRunner. So a four-press
        // teach that is two sweeps of a two-press block is folded to two steps, saved without the loop, and the row
        // presses twice and stops: half of what he demonstrated, and the half that repeats the stage is the one the
        // fold deleted. A recording that plays what he did beats one that plays a fraction of it and cannot say why.
        //
        // The gate stays false until the loop can be played. When it becomes true, save() has to write loopStart and
        // loopEnd in the same change - folding twice would otherwise repeat a block the loop also replays.
        if (!FOLD_REPEATED_BLOCK) return
        if (steps.size < 4) return
        for (size in (steps.size / 2) downTo 2) {
            val first = steps.subList(steps.size - 2 * size, steps.size - size)
            val second = steps.subList(steps.size - size, steps.size)
            if (!sameBlock(first, second)) continue
            val kept = ArrayList<Step>(steps.size - size)
            kept.addAll(steps.subList(0, steps.size - size))
            val startAt = kept.size - size
            kept[startAt] = kept[startAt].copy(loopTimes = 2)
            kept[kept.size - 1] = kept[kept.size - 1].copy(loopEnd = true)
            steps.clear()
            steps.addAll(kept)
            return
        }
    }

    /**
     * Whether a block played twice is folded into one block that repeats.
     *
     * False, and it is the one switch for this: the fold is right and the save and the runner are not there yet, so
     * a teach is kept whole and played whole. See [markRepeatedBlock].
     */
    private val FOLD_REPEATED_BLOCK = false

    /** Two blocks are the same block when every press in them is the same press. */
    private fun sameBlock(first: List<Step>, second: List<Step>): Boolean {
        if (first.isEmpty() || first.size != second.size) return false
        for (i in first.indices) {
            val a = first[i]
            val b = second[i]
            if (kotlin.math.abs(a.pressX - b.pressX) > SAME_POINT_PX) return false
            if (kotlin.math.abs(a.pressY - b.pressY) > SAME_POINT_PX) return false
            if (a.label != b.label) return false
        }
        return true
    }

    /**
     * The anchor for one press: the part of what he pressed that did not move in the frames just
     * before he pressed it. A fixed button gives a big still area; a button carrying a count or a
     * timer gives a small one, and that step is marked fragile at teach time instead of failing
     * silently on a run.
     *
     * [before] is the same rectangle cut from the frames before the press, newest first, kept on the
     * press because that is when they were in front of him. Both pictures are of the same rectangle,
     * so there is no scale arithmetic here: the old walk divided screen pixels by a capture scale
     * and then indexed a different frame with the result, which is a mask a few pixels off its
     * picture - silent, and every step taught on a moving button then looked like a bad teach.
     *
     * Returns the anchor picture and the share of the original crop that stayed still.
     */
    private fun anchorFor(
        crop: Bitmap,
        before: List<Earlier>,
        bubble: Rect? = null,
        pressX: Float = -1f,
        pressY: Float = -1f,
        /** The stamp of the frame [crop] was cut from, so the pair's spacing can be stated. */
        cropTs: Long = 0L
    ): Anchor {
        // Where the press falls inside the picture this call returns, as fractions of its own width
        // and height. Both are plain arithmetic in their own functions so a test can check the sign
        // and the origin without a Bitmap: the picture is cut around the press, then the anchor keeps
        // a box that can sit anywhere inside it, and getting either origin wrong aims every press a
        // little off without anything failing.
        fun inWhole(axis: Float, size: Int): Float = pressFraction(axis, 0, size)
        fun inKept(axis: Float, origin: Int, size: Int): Float = pressFraction(axis, origin, size)
        // The oldest frame kept with the press, which is the same pair the mask is cut from (maskFor
        // takes takeLast(2) of the same list). It used to be firstOrNull - the nearest frame - so the
        // stillness judgement and the stable part were read across two different spans and the page
        // printed two numbers that described different pairs. One pair now, and it is the wide one:
        // about two seconds on a phone that captures a frame a second.
        //
        // The trade, stated where it is taken: a screen whose slow animation moves over two seconds now
        // reads as unstable where the narrow pair read it as still, so more steps come out fragile at
        // teach time. That is the point - his «النباتات» should be caught while he teaches, not
        // discovered by a run - and if it makes too many steps fragile the answer is the number on the
        // page, not the narrow pair again.
        val previousEarlier =
            before.lastOrNull { it.bitmap.width == crop.width && it.bitmap.height == crop.height }
        val previous = previousEarlier?.bitmap
        // How far apart the two pictures are, which is what decides whether a "still" reading means
        // anything: a periodic animation sampled a second apart is at the same phase twice.
        val gapMs = if (previousEarlier != null && cropTs > 0L && previousEarlier.at > 0L &&
            cropTs >= previousEarlier.at
        ) (cropTs - previousEarlier.at).toInt() else 0
        // Nothing to compare with: this is the first press of the session, so nothing was measured -
        // and a made-up 1f read on the page as «الصورة كلها تقريبًا», the most confident sentence there
        // is, about a picture nobody looked at twice. -1f is the app's word for "not measured", and the
        // page and the fragile rule both read it as such. No mask either: a mask says which part of the
        // picture is known to hold still, and here nothing is known.
        if (previous == null) {
            return Anchor(
                crop, -1f, null,
                inWhole(pressX, crop.width), inWhole(pressY, crop.height),
                unmeasured = AnchorReading.NO_EARLIER_FRAME
            )
        }
        val cells = 6
        val cellW = (crop.width / cells).coerceAtLeast(1)
        val cellH = (crop.height / cells).coerceAtLeast(1)
        // One read of each picture into an int array. The walk below used to call getPixel for every
        // sample it took - thousands of calls into the graphics library for one press - and the same
        // walk now runs on pictures that were taken at the press instead of out of the ring at stop.
        val now = IntArray(crop.width * crop.height)
        crop.getPixels(now, 0, crop.width, 0, 0, crop.width, crop.height)
        val was = IntArray(previous.width * previous.height)
        previous.getPixels(was, 0, previous.width, 0, 0, previous.width, previous.height)
        var stableCells = 0
        var countedCells = 0
        var minX = cells
        var minY = cells
        var maxX = -1
        var maxY = -1
        for (cy in 0 until cells) {
            for (cx in 0 until cells) {
                // A cell of the bubble is not the step's, and it is the stillest thing on the screen:
                // left in, it is what the anchor keeps, and the run moves the bubble away before it
                // looks. Counted out of both sides of the share, so a picture that is half covered by
                // the bubble is still judged on the part that is his.
                if (bubble != null && TeachMask.overlaps(
                        cx * cellW, cy * cellH,
                        ((cx + 1) * cellW).coerceAtMost(crop.width),
                        ((cy + 1) * cellH).coerceAtMost(crop.height),
                        bubble.left, bubble.top, bubble.right, bubble.bottom
                    )
                ) continue
                countedCells++
                var changed = 0
                var samples = 0
                var y = cy * cellH
                while (y < (cy + 1) * cellH && y < crop.height) {
                    var x = cx * cellW
                    while (x < (cx + 1) * cellW && x < crop.width) {
                        val a = now[y * crop.width + x]
                        val b = was[y * previous.width + x]
                        val diff = kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                            kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                            kotlin.math.abs((a and 0xFF) - (b and 0xFF))
                        if (diff > CELL_DIFF) changed++
                        samples++
                        x += 2
                    }
                    y += 2
                }
                if (samples > 0 && changed * 100 / samples < 8) {
                    stableCells++
                    if (cx < minX) minX = cx
                    if (cy < minY) minY = cy
                    if (cx > maxX) maxX = cx
                    if (cy > maxY) maxY = cy
                }
            }
        }
        // -1 is the app's word for "nothing was measured", and a picture that is entirely the bubble
        // has nothing of his in it to measure.
        val fraction = if (countedCells > 0) stableCells.toFloat() / countedCells else -1f
        // And the same reading against the nearest frame, which is the pair the press is judged on. Its own
        // walk, because the wide one is also what decides where the anchor sits and that must not move.
        val nearest = before.firstOrNull { it.bitmap.width == crop.width && it.bitmap.height == crop.height }
        val nearShare = if (nearest == null || nearest === previousEarlier) fraction else
            stillShare(crop, nearest.bitmap, bubble)
        if (maxX < minX || maxY < minY) {
            // fraction, not a hardcoded 0f: with no cell counted at all - a crop entirely under the
            // bubble - the reading is "not measured", and 0f said "measured, and it all moves", which
            // made the step fragile and counted it as a step with no picture. A crop that was measured
            // and genuinely moved still answers 0f here, because that is what fraction is.
            val masked = maskFor(crop, before, null, bubble)
            return Anchor(
                crop, fraction, masked.bitmap,
                inWhole(pressX, crop.width), inWhole(pressY, crop.height),
                gapMs = (if (masked.bitmap == null) gapMs else AnchorReading.maskGapMs(cropTs, masked.oldestAt, gapMs)),
                stableNear = nearShare,
                unmeasured = if (fraction < 0f) AnchorReading.NOTHING_OF_HIS else ""
            )
        }
        val boxLeft = (minX * cellW).coerceIn(0, crop.width - 1)
        val boxTop = (minY * cellH).coerceIn(0, crop.height - 1)
        val boxRight = (((maxX + 1) * cellW).coerceAtMost(crop.width))
        val boxBottom = (((maxY + 1) * cellH).coerceAtMost(crop.height))
        val boxW = boxRight - boxLeft
        val boxH = boxBottom - boxTop
        // A box too small to recognise is worse than the whole crop, so it is not used.
        if (boxW < MIN_ANCHOR_PX || boxH < MIN_ANCHOR_PX) {
            val masked = maskFor(crop, before, null, bubble)
            return Anchor(
                crop, fraction, masked.bitmap,
                inWhole(pressX, crop.width), inWhole(pressY, crop.height),
                gapMs = (if (masked.bitmap == null) gapMs else AnchorReading.maskGapMs(cropTs, masked.oldestAt, gapMs))
            )
        }
        val box = intArrayOf(boxLeft, boxTop, boxW, boxH)
        val picture = runCatching { Bitmap.createBitmap(crop, boxLeft, boxTop, boxW, boxH) }
            .getOrNull() ?: run {
            val masked = maskFor(crop, before, null, bubble)
            return Anchor(
                crop, fraction, masked.bitmap,
                inWhole(pressX, crop.width), inWhole(pressY, crop.height),
                gapMs = (if (masked.bitmap == null) gapMs else AnchorReading.maskGapMs(cropTs, masked.oldestAt, gapMs))
            )
        }
        val masked = maskFor(crop, before, box, bubble)
        return Anchor(
            picture, fraction, masked.bitmap,
            inKept(pressX, boxLeft, boxW), inKept(pressY, boxTop, boxH),
            gapMs = (if (masked.bitmap == null) gapMs else AnchorReading.maskGapMs(cropTs, masked.oldestAt, gapMs))
        )
    }

    /**
     * The mask for the picture the step will carry: white where the pixels stayed still in the
     * frames before he pressed, black where they moved.
     *
     * [box] is the part of the crop the anchor kept, or null when the whole crop is the picture.
     * [before] is those frames, already cut to this rectangle when he pressed - so this costs a read
     * of two small regions per step and no extra capture, and it can no longer describe another
     * screen: the frames it reads used to come out of the ring at stop, which for any press older
     * than a second meant the screen he stopped on.
     *
     * No mask is stored when there is no earlier frame, when the picture is too small to hold one,
     * or when too little of it stayed still for the mask to mean anything.
     */
    /**
     * The pixels of the picture the matcher may ignore, cut from the pair the press was judged on.
     *
     * A wide pair does not remove the mask: it makes it a mask the step says it has. The reading beside it
     * ([AnchorReading.WIDE_GAP_MS]) decides whether the step takes the one-frame path, and there the safe
     * answer is to distrust a wide pair; here taking the mask away costs recall on a phone that captures
     * about a frame a second, which is the failure he reports as the bot not pressing. The step carries the
     * gap ([stableGapMs]) and its page says when the mask was cut across one
     * ([AnchorReading.MASK_WIDE_GAP_MS]).
     */
    /**
     * The mask, and the stamp of the oldest frame it was cut from.
     *
     * Two frames can be behind a press, and the two things cut from them use different ones: the
     * stillness reading uses the nearest earlier frame, while the mask uses up to two and [TeachMask.keep]
     * blacks a pixel that changed in *any* of them - so the oldest frame decides the mask, and it can be a
     * ring slot and a second or two further back than the nearest one. Without its stamp the step carried
     * only the nearest gap, so a press whose nearest frame was 400ms old and whose second was 2400ms old
     * wrote 400, stayed under both of the page's bars, and said nothing about a mask cut across 2.4s.
     */
    private class Masked(val bitmap: Bitmap?, val oldestAt: Long)

    /**
     * The share of [crop] that held still against [other], by the same cells and the same bubble rule as the
     * walk above - and with nothing else: the box the anchor keeps comes from the wide pair only.
     */
    private fun stillShare(crop: Bitmap, other: Bitmap, bubble: Rect?): Float {
        val cells = 6
        val cellW = (crop.width / cells).coerceAtLeast(1)
        val cellH = (crop.height / cells).coerceAtLeast(1)
        val now = IntArray(crop.width * crop.height)
        crop.getPixels(now, 0, crop.width, 0, 0, crop.width, crop.height)
        val was = IntArray(other.width * other.height)
        other.getPixels(was, 0, other.width, 0, 0, other.width, other.height)
        var stableCells = 0
        var countedCells = 0
        for (cy in 0 until cells) {
            for (cx in 0 until cells) {
                if (bubble != null && TeachMask.overlaps(
                        cx * cellW, cy * cellH,
                        ((cx + 1) * cellW).coerceAtMost(crop.width),
                        ((cy + 1) * cellH).coerceAtMost(crop.height),
                        bubble.left, bubble.top, bubble.right, bubble.bottom
                    )
                ) continue
                countedCells++
                var changed = 0
                var samples = 0
                var y = cy * cellH
                while (y < (cy + 1) * cellH && y < crop.height) {
                    var x = cx * cellW
                    while (x < (cx + 1) * cellW && x < crop.width) {
                        val a = now[y * crop.width + x]
                        val b = was[y * other.width + x]
                        val diff = kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                            kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                            kotlin.math.abs((a and 0xFF) - (b and 0xFF))
                        if (diff > CELL_DIFF) changed++
                        samples++
                        x += 2
                    }
                    y += 2
                }
                if (samples > 0 && changed * 100 / samples < 8) stableCells++
            }
        }
        return if (countedCells > 0) stableCells.toFloat() / countedCells else -1f
    }

    private fun maskFor(crop: Bitmap, before: List<Earlier>, box: IntArray?, bubble: Rect? = null): Masked {
        val left = box?.get(0) ?: 0
        val top = box?.get(1) ?: 0
        val w = box?.get(2) ?: crop.width
        val h = box?.get(3) ?: crop.height
        if (w < 8 || h < 8) return Masked(null, 0L)
        if (left + w > crop.width || top + h > crop.height) return Masked(null, 0L)
        // The oldest frames kept with the press, not the newest. `before` is newest first (the ring is
        // oldest first and the list is reversed), so take(2) took the two nearest - the same pair the
        // stillness reading already uses, one capture interval apart. takeLast(2) is the other end of the
        // same list: the widest pair the ring holds, which is what a mask wants, because the further
        // apart two pictures are the less a moving pixel can look still in both.
        val used = before.filter { it.bitmap.width >= left + w && it.bitmap.height >= top + h }.takeLast(2)
        if (used.isEmpty()) return Masked(null, 0L)
        val earlier = used.map { it.bitmap }
        val frames = ArrayList<IntArray>(earlier.size + 1)
        for (f in listOf(crop) + earlier) {
            val px = IntArray(w * h)
            f.getPixels(px, 0, w, left, top, w, h)
            frames.add(px)
        }
        val keep = TeachMask.keep(frames, w, h)
        // The bubble is cleared whatever the frames said about it, in the picture's own coordinates.
        if (bubble != null) {
            TeachMask.ignore(
                keep, w, h,
                bubble.left - left, bubble.top - top,
                bubble.right - left, bubble.bottom - top
            )
        }
        // The oldest frame that went into the mask: the one whose `at` the step has to carry, because it
        // is the one the mask's "still" is measured against. minOf, not maxOf, because `before` is newest
        // first - the ring is oldest first (onFrame appends, latestFrame reads lastOrNull) and the list is
        // reversed - so the largest stamp in it is the nearest frame and the number would never move.
        val oldestAt = AnchorReading.oldestStamp(used.map { it.at })
        if (TeachMask.keptShare(keep) < TeachMask.MIN_KEPT) return Masked(null, oldestAt)
        return Masked(TeachMask.bitmap(keep, w, h), oldestAt)
    }

    private fun cropAround(frame: Bitmap, cx: Float, cy: Float, scale: Float, scaleY: Float = scale): Bitmap? {
        val box = screenTapBox(frame.width, frame.height, cx, cy, scale, scaleY) ?: return null
        return Bitmap.createBitmap(frame, box[0], box[1], box[2], box[3])
    }

    /**
     * The window a step's picture is cut from: the press, centred, clamped to the frame.
     *
     * One function because two callers need the same rectangle - the picture and the mask that goes
     * with it - and two copies of this arithmetic is how a mask ends up a few pixels off the picture
     * it belongs to. That failure is silent: the matcher would leave out the wrong pixels and keep
     * the ones that move, and every step would look like a bad teach.
     */
    /**
     * The window for a tap, in the space the tap arrives in: screen pixels.
     *
     * A tap comes off the touchscreen in screen pixels and the recorder's frames are the screen
     * divided by the capture scale, so every caller has to make the same division before asking
     * cropBox for a rectangle. Two of the three callers used to skip it - the picture and the mask -
     * and on a 3x screen that asked for a box starting at screen x=900 in a frame 360 wide: clamped
     * to a one-pixel crop, cropBox returned null, the anchor came back zero with no mask, and every
     * step he taught was marked fragile. This is the one place the division happens now.
     */
    internal fun screenTapBox(
        frameW: Int,
        frameH: Int,
        screenX: Float,
        screenY: Float,
        scale: Float,
        scaleY: Float = scale
    ): IntArray? {
        val s = if (scale > 0f) scale else 1f
        val sy = if (scaleY > 0f) scaleY else s
        // Each axis by its own factor: the press is divided into the frame's pixels before the box is
        // cut, and one factor for both put the crop's centre below the point he pressed.
        return cropBox(frameW, frameH, screenX / s, screenY / sy, scale)
    }

    fun cropBox(frameW: Int, frameH: Int, cx: Float, cy: Float, scale: Float): IntArray? {
        if (frameW < 16 || frameH < 16) return null
        val s = if (scale > 0f) scale else 1f
        // A whole number of the matcher's cells, then the pixels derived from it: a fractional
        // length is truncated and the template stretched to fit, and the stretch is what made an
        // exact crop of a frame score under the threshold. 220 screen px is 110 capture px, which is
        // 16.5 cells at 180 across; the crop is 17 cells, 114 capture px, and he cannot see the
        // difference.
        val cell = com.fishbot.record.TemplateMatcher.cellPx(frameW)
        val cells = Math.round((CROP_PX / s) / cell).coerceAtLeast(2)
        // The length of that many cells, rounded up. The matcher truncates its own count
        // ((template.width * gridScale).toInt()), so a length that rounded down would land one cell
        // short and stretch by a whole cell instead of by the fraction of one the rounding cost.
        val len = Math.ceil((cells * cell).toDouble()).toInt().coerceAtLeast(MIN_ANCHOR_PX * 2)
        val left = (cx - len / 2f).toInt().coerceIn(0, (frameW - 1).coerceAtLeast(0))
        val top = (cy - len / 2f).toInt().coerceIn(0, (frameH - 1).coerceAtLeast(0))
        val width = len.coerceAtMost(frameW - left)
        val height = len.coerceAtMost(frameH - top)
        if (width < 16 || height < 16) return null
        return intArrayOf(left, top, width, height)
    }

    /**
     * Saves the reviewed steps into the profile folder, in the same shape the loader reads: a
     * profile.json plus one small PNG per step. Replaces an event with the same id.
     */
    fun save(
        context: Context,
        profile: GameProfile,
        eventId: String,
        eventName: String,
        steps: List<Step>,
        entryIndex: Int = 0
    ): Boolean = try {
        saveOrThrow(context, profile, eventId, eventName, steps, entryIndex)
    } catch (e: Throwable) {
        // A full disk or a bad path is a sentence in the log, never a crash in a session.
        SafetyLog.write(context, "event save failed: ${e.message}")
        false
    }

    private fun saveOrThrow(
        context: Context,
        profile: GameProfile,
        eventId: String,
        eventName: String,
        steps: List<Step>,
        entryIndex: Int
    ): Boolean {
        val dir = AccountStore.dir(context)
        val images = AccountStore.imagesDir(context)
        val eventSteps = JSONArray()
        var missing = 0
        for ((i, step) in steps.withIndex()) {
            val name = "$eventId-$i.png"
            val file = File(images, name)
            val crop = step.crop
            if (crop != null) {
                FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } else {
                missing++
            }
            // Beside the picture, never inside it: the mask is what the matcher must ignore, and a
            // picture with holes painted into it would also be a picture of the holes.
            val maskFile = File(images, "$eventId-$i.mask.png")
            val mask = step.mask
            if (crop != null && mask != null) {
                runCatching { FileOutputStream(maskFile).use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            eventSteps.put(
                JSONObject()
                    .put("id", step.id)
                    // An empty image means "this step was never seen": the loader drops it rather
                    // than letting anything tap on a guess.
                    .put("image", if (crop != null) file.absolutePath else "")
                    // The last step keeps its real action, exactly as the row writer does now. It
                    // used to be written as "finished", which the runner reads as «seen it, end the
                    // event» with no tap - so the last thing he pressed was never pressed.
                    .put("action", "tap")
                    .put("repeat", step.taps > 1)
                    .put("stable", step.stable.toDouble())
                    .put("stableNear", step.stableNear.toDouble())
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchorNote)
                    // Where he pressed, and how well the crop found itself on its own frame.
                    .put("x", step.pressX.toDouble())
                    .put("y", step.pressY.toDouble())
                    .put("label", step.label)
                    // The screen this step was taught on, as a signature. Empty when it could not
                    // be read, and a step with none is never offered a candidate from a screen it
                    // cannot be checked against.
                    .put("screen", step.screen)
                    // Where the picture was found on its own frame, as a fraction of that frame;
                    // 0 is "no prior". The reader has always taken these two and nothing wrote them.
                    .put("matchX", step.matchFx.toDouble())
                    .put("matchY", step.matchFy.toDouble())
                    // The capture size the step was taught at, in its own pixels; 0 is "not
                    // measured", which is every step taught before this and keeps today's search.
                    .put("fw", step.frameW)
                    .put("fh", step.frameH)
                    .put("proof", step.proofScore)
                    .put("mask", if (crop != null && step.mask != null) maskFile.absolutePath else "")
                    .put("timeoutMs", com.fishbot.store.EventRows.timeoutFor(step.waitedMs))
                    // The pause he left before this press, which the loader has always read (Flow.kt:374)
                    // and this writer never wrote - so every step saved by the recorder came back with
                    // its taught pause at zero, and StepClock started the step's clock on the first
                    // frame instead of after the measured pause. A step behind a slow load then spent
                    // its whole budget during the load. The row writer has always written this key in
                    // both places; this is the third writer, and the one whose own comment says its
                    // output must be what the loader reads.
                    .put("waitedMs", step.waitedMs)
                    // The age of the frame the picture was cut from: the number behind "this step never
                    // matches" when the screen had moved. Written beside the wait because both are the
                    // step's own clock at the moment he pressed.
                    .put("cropAgeMs", step.cropAgeMs)
                    // Beside it, for the same reason: both are facts about the frame the picture came
                    // from, and a reader that has one without the other cannot say whether the
                    // stillness it was judged on means anything.
                    .put("stableGapMs", step.stableGapMs)
                    // Where inside the stored picture he pressed, as fractions of it. The runner
                    // presses the centre of whatever it matches when these are missing, and the
                    // picture is cut around the press but the anchor keeps a box that can sit
                    // anywhere in it - so on a control that moved, the centre is not where he
                    // pressed, and this is the only number that says where it was.
                    .put("pressFx", step.pressFx.toDouble())
                    .put("pressFy", step.pressFy.toDouble())
                    .put("fallback", if (i == steps.size - 1) "stop" else "retry")
                    // What the press is expected to do. A teach records a picture and a tap and cannot
                    // know, so the writer fills in the one thing it can honestly expect of any press -
                    // that it does something - and marks it as filled rather than taught, so the ledger
                    // still reports a defaulted declaration as an observation and not as a broken
                    // promise.
                    .put("effect", StepEffect.CHANGED_WORD)
                    .put("effectDefault", true)
            )
        }
        val entry = JSONObject()
            .put("id", eventId)
            .put("name", eventName)
            .put("state", if (missing > 0) "review" else "ok")
            .put("stats", JSONObject())
            .put(
                "entry",
                if (steps.isEmpty()) ""
                else File(images, "$eventId-${entryIndex.coerceIn(0, steps.size - 1)}.png").absolutePath
            )
            .put("steps", eventSteps)

        // One file per event, so an event can never overwrite another one's steps.
        val eventsDir = AccountStore.eventsDir(context)
        File(eventsDir, "$eventId.json").writeJsonAtomic(entry.toString(2))
        // And into the shared set, so a recorded event belongs to every account rather than being
        // trapped inside the one it was taught on. The account file stays the source of truth until
        // the read paths move; this is the write path moving first.
        runCatching {
            com.fishbot.store.GlobalEvents.put(
                context, eventName, entry, com.fishbot.store.AccountStore.active(context)
            )
        }
        return true
    }
}

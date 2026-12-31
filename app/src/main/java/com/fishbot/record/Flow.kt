package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONObject

/** What to do when a step's reference image is on screen. */
enum class StepAction { TAP, WAIT, FINISHED }

/** What to do when a step never shows up in time. */
enum class StepFallback { RETRY, SKIP, STOP }

/**
 * One step of an event flow: a reference image to look for, and the action to take when it is
 * found. Everything here comes from the game profile, so the engine never names a game or an event.
 */
data class FlowStep(
    val id: String,
    val image: String?,
    val action: StepAction,
    val timeoutMs: Long,
    val fallback: StepFallback,
    val repeat: Boolean = false,
    /**
     * Whether he confirmed that this step repeats, as opposed to the recorder noticing a second press.
     *
     * `repeat` started life as a merge marker: two presses on the same place within the recording window were one
     * step with a count, not an instruction. The runner read the count as an instruction, so a finger that bounced
     * once became twelve presses at 250ms. A step now repeats only when he says so on the step; an unconfirmed one
     * plays a single press.
     */
    val repeatChosen: Boolean = false,
    val threshold: Double = MatchThreshold.STEP,
    /**
     * The shared step this one is, when it is one. The picture and the timing above are the
     * library's, not the row's own copy; the ref says which entry it came from so the log can name
     * it and so the library can be updated in one place. Null on a step only this event has.
     */
    val ref: String? = null,
    /**
     * Where the step's picture was found, as a fraction of the frame it was cut from, and where he pressed
     * inside it, in that frame's own pixels at teach time.
     *
     * The two are in different units and this doc used to say both were pixels, which is where a real defect came
     * from: TouchPoint read the fraction as pixels, so every offset looked like it fell outside the box and every
     * press went to the geometric centre. The fraction is what EventRecorder writes (proof centre over frame width)
     * and what the runner compares against match.centerX / screen.width.
     */
    val matchX: Float = 0f,
    val matchY: Float = 0f,
    val pressX: Float = 0f,
    val pressY: Float = 0f,
    /**
     * The pause he left between the previous tap landing and this step's own press, in
     * milliseconds, as it was recorded when he taught the step.
     *
     * It is the screen's own loading time, measured once: a step behind a slow load cannot be held
     * to a flat fifteen seconds, and a run started on the wrong screen must not idle through a
     * constant it never earned. The runner waits this out after the previous tap before the step's
     * own timeout starts counting, and a miss inside the pause is not a miss against the step.
     */
    val waitedMs: Int = 0,
    /** How old the frame was that this step's picture was cut from, in milliseconds; 0 when unknown. */
    val cropAgeMs: Int = 0,
    /**
     * How far apart in time the two frames behind [stable] were, in milliseconds; 0 when unknown.
     *
     * [stable] is the share of the picture that held still between the crop at the press and the same
     * rectangle cut from a frame just before it, and it decides whether a step takes the one-frame fast
     * path. Two pictures a second apart on a phone capturing a frame a second can both show the same
     * phase of an animation moving over the button, and then the step reads as perfectly still. The
     * spacing is what says whether the reading is worth anything; the page says it when it is wide.
     *
     * It decides nothing yet, deliberately: unmeasured already reads as not fragile, which is the fast
     * path, so writing a wide gap as unmeasured would change nothing today - and the version that would
     * make a wide gap ask for the agreement look changes the first press of every session. That needs a
     * distribution from his own rows first.
     */
    val stableGapMs: Int = 0,
    /**
     * The budget this step gets to appear, in milliseconds, or 0 to use [timeoutMs].
     *
     * Every step used to get a flat fifteen seconds, written at teach time and never argued with. That is
     * a guess about the game, and a game update that adds a loading animation - or a phone running hot -
     * turns every step into «الخطوة مش ظهرت في وقتها», calls noteFailure, and benches a working event
     * whose picture is fine. This is the step's own budget: grown from what its hits actually measured,
     * inside SelfTuning's bounds, and 0 on every step that has not earned a different one, so a step
     * taught before this runs exactly as it did.
     */
    val waitMs: Long = 0L,
    /**
     * The base [waitMs] is measured on, or empty when it was learned before the base moved.
     *
     * "tap" is written by [com.fishbot.store.WaitRebase] on every step it moves onto the budget clock, and it is the
     * only record of that move: the rebased numbers cannot be told apart from numbers learned on the new base, so
     * without a marker a second pass would add the pause twice - and a flag in prefs cannot say which rows, which
     * account or which backup it covered.
     */
    val waitBase: String = "",
    /**
     * A timeout he set by hand, or 0 when the step's own is the one in force.
     *
     * Separate from [timeoutMs] on purpose: the taught value is derived from the wait he left before
     * the press, and a teach rewrites it. Stored in the same field, a re-teach would silently undo a
     * number he set for a real reason - a row that keeps timing out on real art - and he would never
     * know it happened. Cleared rather than reset, so the derived value takes over again with no
     * re-teach and nothing to remember.
     */
    val timeoutOverrideMs: Long = 0L,
    /**
     * Where inside the stored picture he actually pressed, as fractions of its width and height, or -1
     * when the step was taught before this was recorded.
     *
     * The picture is not centred on the point he pressed: the crop is a window around the tap clamped at
     * the frame edge, and the anchor replaces the window with the bounding box of the still cells, which
     * can sit anywhere inside it. So the centre of the picture can be up to about 110 screen pixels from
     * where his finger was - he pressed the fish and the art that stayed still was the water beside it.
     * A fraction is the only thing that transfers: the stored pixels are in the teach frame's units and
     * the run frame is a different size.
     */
    val pressFx: Float = -1f,
    val pressFy: Float = -1f,
    /**
     * How many times the block this step opens is to be run, or 0 when the step opens no block.
     *
     * A beaten stage is not re-fought tap by tap: it is swept in two taps, so a taught path needs a
     * way to say "this stretch again". Only the step that opens the block carries it; the runner
     * counts the rounds and stops on the mode's own rule or on its ceiling. It is a floor, not a
     * promise: the run may sweep fewer times than this when the screen says the stage is clean.
     */
    val loopTimes: Int = 0,
    /**
     * True on the step that closes a block opened by an earlier step's [loopTimes]. The runner
     * returns to that step while the count is under the ceiling, and stops cleanly when the block's
     * own opening step is no longer on screen.
     */
    val loopEnd: Boolean = false,
    /**
     * The signature of the frame this step was taught on, or empty when the step was taught before
     * signatures existed.
     *
     * The picture says what to press; this says what the screen behind it looked like, so a later
     * reader can tell "this step has not appeared yet" from "this is a different screen altogether".
     * The teaching side writes it; nothing in the runner reads it yet.
     */
    val screen: String = "",
    /**
     * The pixels of [image] the matcher must ignore, white kept and black ignored, or null when the
     * whole picture is worth looking at. It is what lets a step be taught on a button that carries a
     * count or a timer: the number is different on every run, the button is not.
     */
    val mask: String? = null,
    /**
     * The size of the frame this step's picture was cut from, in capture pixels, or 0 when the step
     * was taught before this existed.
     *
     * Without it the matcher guesses the picture's size from a list of six multiples. With it, the
     * size is known exactly: the run's capture width divided by this is the multiple of the picture's
     * own pixels. That is the difference between a step taught on one phone still matching on another
     * and the event being blamed for the phone change. The teaching track writes them; a 0 keeps the
     * old chain, so a step taught before this runs exactly as it did.
     */
    val frameWidth: Int = 0,
    /**
     * How much of what he pressed stayed still across the frames before his tap, as the teach measured
     * it. 1 is a control that never moved; below EventRecorder's own line the step was taught on
     * something moving.
     *
     * Every writer of the taught files already stores it and three of the four readers already read it;
     * this parser dropped it, so the runner never knew which of its steps was taught on a sliding
     * control - and a confident score on a control that has slid away is confidently wrong.
     */
    val stable: Float = 0f,
    /**
     * The share that held still against the nearest frame at teach time, which is the pair the fragile rule
     * was tuned on. -1 when the row was taught before this was kept, and the runner then reads [stable].
     *
     * -1 is the recorder's own word for "no reading" ([com.fishbot.record.AnchorReading.UNMEASURED]) and 0 is a
     * measured zero, so the two are not the same fact: a crop that genuinely moved answers 0 on purpose. The
     * parser hands -1 back for a row written before the key existed, which is what makes "a reading exists" a
     * question with an answer.
     */
    val stableNear: Float = -1f,
    val frameHeight: Int = 0,
    /**
     * The words on the control this step presses, recorded at teach time, or empty when the tree had
     * nothing there. The matcher's text route uses it when the picture does not match.
     */
    val label: String = "",
    /**
     * What the press is declared to do to the screen, or [StepEffect.NONE] when nothing was declared.
     *
     * Every press is watched; the declaration decides the word the ledger writes. A step that says its
     * press changes the screen is judged against its own picture's region, and comes out «changed» or
     * «unchanged» - a promise kept or broken. A step that declares nothing comes out «saw-change» or
     * «saw-same», which is the same reading said as an observation.
     */
    val effect: StepEffect = StepEffect.NONE,
    /**
     * True when [effect] is this app's default for a taught tap, not something he said about the game.
     *
     * A teach records a picture and a tap; it cannot know whether the press repaints its own control, so
     * the writer fills [StepEffect.CHANGED] in and marks it as filled. The distinction is kept because it
     * decides the word: a defaulted declaration is reported as an observation, so a control that
     * legitimately does not repaint under the finger never reads as a row that has stopped working.
     */
    val effectDefaulted: Boolean = false,
    /**
     * The recorder's own verdict on this picture, from the teach that measured it.
     *
     * It is not the same fact as [stable]: a measured zero is fragile - a crop that genuinely moved answers 0 on
     * purpose - and [MatchThreshold.taughtFragile] reads zero as "not measured", because a step written before
     * stability was kept, or one whose anchor came back null, carries the same zero. The runner had no flag to tell
     * the two apart at all until now; the store wrote it and no reader asked.
     */
    val fragile: Boolean = false
)

/**
 * One known event type: the image that identifies it on the events screen, and the short flow that
 * plays it. An event that is not on screen today is simply not queued.
 */
data class FlowEvent(
    val id: String,
    val name: String,
    val entry: String?,
    val steps: List<FlowStep>,
    /**
     * Index of a step whose picture must be GONE before the next step runs. The events window uses
     * it: a tapped row turns dark red, so the cream row it was taught from must no longer be there.
     * If it still is, the tap did not select it, and the run stops before متابعة on a wrong event.
     */
    val confirmGoneAfter: Int? = null,
    /**
     * True when this event is a stage being played, not the doorway that opens it.
     *
     * A stage has to be seen to its end before the next one may start - that is the game's rule,
     * not a preference - because a stage left half-played holds the game and it refuses the next
     * entry until it is let go. This flag is what the runner reads for that, and it is the whole
     * reason it exists: it was written by [com.fishbot.store.EventRows] and read by nothing.
     *
     * It no longer means "teaches a شاشة النهاية step". The last step of a stage is pressed now, so
     * the end is what the screen does after that press: the run waits for the game to leave the
     * stage's last screen and stops if it does not. A path event is a doorway: it ends where the
     * stage begins, and it is not expected to finish anything.
     */
    val mustFinish: Boolean = false,
    /**
     * Why this event cannot be played as it stands, or null when it can. A shared step it references
     * that is neither in the library nor beside the ref leaves a hole in the path, and a path with a
     * hole in it is never played: the event is named in the log instead of tapping on a guess.
     */
    val broken: String? = null
)

/** Every event type the profile knows about. */
data class Flow(val events: List<FlowEvent>) {
    val isEmpty: Boolean get() = events.isEmpty()
}

/**
 * Reads the `events` array out of a game profile: the known event types, each with the image that
 * identifies it and a short ordered list of steps.
 *
 * ```json
 * "events": [
 *   { "id": "event-1", "name": "الحدث", "entry": "games/x/events/event-1.png",
 *     "steps": [
 *       { "image": "games/x/steps/start.png", "action": "tap", "timeoutMs": 15000 },
 *       { "image": "games/x/steps/play.png",  "action": "tap", "repeat": true },
 *       { "image": "games/x/steps/done.png",  "action": "finished", "timeoutMs": 20000 }
 *     ]}
 * ]
 * ```
 */
object FlowLoader {

    fun load(context: Context, profile: GameProfile): Flow {
        val roots = ArrayList<JSONObject>()
        for (text in listOf(assetText(context, profile.id), recordedText(context, profile.id))) {
            if (text == null) continue
            try {
                roots.add(JSONObject(text))
            } catch (e: Exception) {
                // ignore a malformed source, the other one still loads
            }
        }
        if (roots.isEmpty()) return Flow(emptyList())
        val events = ArrayList<FlowEvent>()
        val seen = HashSet<String>()
        for (root in roots.asReversed()) {
            val array = root.optJSONArray("events") ?: root.optJSONArray("flow") ?: continue
            loadEvents(context, array, events, seen)
        }
        return Flow(events)
    }

    private fun assetText(context: Context, profileId: String): String? = try {
        context.assets.open("games/$profileId/profile.json").bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        null
    }

    /** Events he recorded himself live in app storage, so they never have to be rebuilt into the APK. */
    /**
     * The active account's learned events. Each event is its own file; older single-file profiles are
     * still read so nothing learned earlier disappears.
     */
    private fun recordedText(context: Context, profileId: String): String? = try {
        val events = org.json.JSONArray()
        val dir = AccountStore.eventsDir(context)
        dir.listFiles()?.sortedBy { it.name }?.forEach { file ->
            try {
                events.put(JSONObject(file.readText()))
            } catch (e: Exception) {
                // skip a broken file, the rest still load
            }
        }
        val legacy = AccountStore.profileFile(context)
        if (events.length() == 0 && legacy.isFile) legacy.readText() else JSONObject().put("events", events).toString()
    } catch (e: Exception) {
        null
    }

    private fun loadEvents(
        context: Context,
        array: org.json.JSONArray,
        events: MutableList<FlowEvent>,
        seen: MutableSet<String>
    ) {
        for (i in 0 until array.length()) {
            val event = array.optJSONObject(i) ?: continue
            val stepsJson = event.optJSONArray("steps") ?: continue
            val steps = ArrayList<FlowStep>()
            var broken: String? = null
            for (j in 0 until stepsJson.length()) {
                val step = stepsJson.optJSONObject(j) ?: continue
                val ref = step.optString("ref").takeIf { it.isNotBlank() }
                // A shared step is the library's, not a copy: the ref decides the picture, the
                // action and the timing. The row's own image stays beside the ref as the fallback
                // for the day the library entry is gone.
                if (ref != null) {
                    val shared = StepLibrary.resolve(context, ref)
                    val own = step.optString("image").takeIf { it.isNotBlank() }
                    if (shared != null) {
                        // The library owns the picture and how well it has to score; the row owns
                        // what the step DOES. Taking the whole shared step turned a row's last
                        // step - the one that says the stage finished - into a tap whenever the
                        // library's entry was a tap, and a stage that never finishes stops the
                        // next one from starting.
                        // The row's side is built even when its own copy of the picture is gone: the
                        // library supplies the picture, threshold and mask, and the row supplies what
                        // the step does and where he pressed. Using the entry whole dropped the press
                        // point and the row's action on exactly the path the library exists for - the
                        // row whose own picture was lost. Unreachable today, because no profile in
                        // assets carries a ref, and closed anyway: the day one does, this reader and
                        // the row reader cannot disagree about the same step.
                        val picture = own?.takeIf { exists(context, it) } ?: shared.image ?: ""
                        val ownStep = stepOf(step, j, picture, ref, maskOf(context, step))
                        steps.add(
                            ownStep.withSharedPicture(shared).copy(id = step.optString("id", shared.id))
                        )
                        continue
                    }
                    if (own != null && exists(context, own)) {
                        steps.add(stepOf(step, j, own, ref, maskOf(context, step)))
                        continue
                    }
                    broken = "الخطوة المشتركة $ref مش موجودة"
                    continue
                }
                val image = step.optString("image").takeIf { it.isNotBlank() }
                // A step with no image, or one whose image is not in the APK, cannot be played: it
                // is dropped, and the event is named as broken rather than played without it.
                // Dropping it quietly left the rest of the steps to run in a different order than
                // he taught - and if the dropped one was the step that finishes the stage, the
                // event could never finish and nothing said why.
                if (image == null || !exists(context, image)) {
                    if (broken == null) {
                        broken = "صورة الخطوة ${step.optString("id", "step-$j")} مش موجودة"
                    }
                    continue
                }
                steps.add(stepOf(step, j, image, null, maskOf(context, step)))
            }
            // An event whose every step was a broken reference still comes through, so the queue
            // can name it instead of it disappearing from the list without a word.
            if (steps.isEmpty() && broken == null) continue
            val id = event.optString("id", "event-$i")
            if (seen.contains(id)) continue
            val named = event.optString("entry")
            val entry = named.takeIf { it.isNotBlank() && exists(context, it) }
            // A named entry whose picture is gone is not «nothing taught»: the row can never appear on
            // screen, and the two cases collapsed into the same null, so the one row that can never
            // play was the one the app never named - the status said «مفيش أحداث ظاهرة» and a resume
            // pointer sent him to continue a row the game was not holding. The reason this file
            // already writes for a missing step picture says it in the same words.
            if (broken == null && named.isNotBlank() && entry == null) {
                broken = "صورة الحدث مش موجودة"
            }
            seen.add(id)
            events.add(
                FlowEvent(
                    id = id,
                    name = event.optString("name", id),
                    entry = entry,
                    steps = steps,
                    broken = broken
                )
            )
        }
    }

    /** One step as it was stored, with the picture that was chosen for it. */
    /** Internal so a flow step's numbers can be read without a phone: the same parse the loader runs. */
    internal fun stepOf(step: JSONObject, index: Int, image: String, ref: String?, mask: String? = null): FlowStep {
        val action = when (step.optString("action", "tap").lowercase()) {
            "wait" -> StepAction.WAIT
            "finished" -> StepAction.FINISHED
            else -> StepAction.TAP
        }
        val fallback = when (step.optString("fallback", "retry").lowercase()) {
            "skip" -> StepFallback.SKIP
            "stop" -> StepFallback.STOP
            else -> StepFallback.RETRY
        }
        return FlowStep(
            id = step.optString("id", "step-$index"),
            image = image,
            action = action,
            // Resolved through the store's own rule, not read raw: a timeout he set by hand is what the run uses,
            // and it is in force only inside the window the store keeps. Read raw, a flow step kept the taught
            // number here while WaitBudget handed the run his override - so the runner's late-timeout test compared
            // his own number against the taught one, was true by construction, and stopped a step that ran past its
            // deadline as STEP_OUTGREW_WAIT («الوقت اللي اتعلمته بقى قصير») about a wait that was not stale.
            timeoutMs = com.fishbot.store.EventRows.timeoutInForce(
                step.optLong("timeoutOverrideMs", 0L),
                step.optLong("timeoutMs", 12000L)
            ),
            fallback = fallback,
            repeat = step.optBoolean("repeat", false),
            repeatChosen = step.optBoolean("repeatChosen", false),
            threshold = MatchThreshold.taught(step.optDouble("threshold", MatchThreshold.STEP)),
            ref = ref,
            // A mask whose file is gone is no mask: the picture is searched whole, as before.
            mask = mask,
            // How long he waited before this step's press. Bounded so a teach that recorded an idle
            // afternoon cannot make a step wait a minute before it even starts looking.
            waitedMs = step.optInt("waitedMs", 0).coerceIn(0, 60_000),
            cropAgeMs = step.optInt("cropAgeMs", 0).coerceIn(0, 60_000),
            stableGapMs = step.optInt("stableGapMs", 0).coerceIn(0, 60_000),
            // Bounded like every other number read from a file: a budget of an hour is a typo, not a
            // decision, and 0 keeps the step on its taught timeout.
            waitMs = step.optLong("waitMs", 0L).coerceIn(0L, 120_000L),
            // Clamped to the picture: a fraction outside it would aim a press outside the box that was
            // found, and the runner clamps again at the point of use.
            pressFx = step.optDouble("pressFx", -1.0).toFloat().coerceIn(-1f, 1f),
            pressFy = step.optDouble("pressFy", -1.0).toFloat().coerceIn(-1f, 1f),
            stable = step.optDouble("stable", 0.0).toFloat(),
            // -1, the writer's own sentinel, not 0: a row taught before the near share was kept has no reading,
            // and 0 there would claim a measured zero - which the fragile rule treats as a picture that moved.
            stableNear = step.optDouble("stableNear", -1.0).toFloat(),
            // The block a sweep runs again. Read here as well as in the row's own reader, so a path
            // loaded from the flow file and one loaded from a row mean the same thing - including
            // the shape the writer uses, which is an object at "loopStart" holding its count, not a
            // bare number.
            loopTimes = (step.optJSONObject("loopStart")?.optInt("times", 0) ?: 0).coerceIn(0, 99),
            loopEnd = step.optBoolean("loopEnd", false),
            screen = step.optString("screen"),
            // The frame the step's picture was cut from, in capture pixels, written as "fw"/"fh" -
            // the same two keys the row's own reader uses. The runner divides the run's own capture
            // width by this to get the multiple the picture really is, instead of guessing from a
            // list of six: a step taught on one phone then still matches on another, and a picture
            // cropped from a full-width frame says so instead of needing the 2x guess to find it.
            // The long names are read too, for anything written before the two readers agreed.
            frameWidth = if (step.has("fw")) step.optInt("fw", 0) else step.optInt("frameWidth", 0),
            frameHeight = if (step.has("fh")) step.optInt("fh", 0) else step.optInt("frameHeight", 0),
            // A word this build does not know is no declared effect: nothing to check, which is recorded as
            // unchecked rather than assumed to have passed.
            effect = StepEffect.of(step.optString("effect")),
            // A declaration the app filled in at teach time, not one the step was taught with.
            effectDefaulted = step.optBoolean("effectDefault", false),
            // The keys the recorder writes and this reader dropped. The row's own reader keeps every one
            // of them (EventRows.readStep), and the runner resolves a recognised event with
            // `flow.events.firstOrNull { it.id == ... }` over the list this loader fills first, so a step
            // that came from a recorded file ran without them: no press point, so the failed-frame offer
            // was refused (Recut refuses a press outside the box it would crop); no taught position, so
            // the near-evidence that tunes the bar was never collected; no label, so the text route had
            // nothing to look for; and no timeout he set by hand, so WaitBudget fell back to the taught
            // number and a step he lengthened for a slow screen timed out on the old one.
            pressX = step.optDouble("x", 0.0).toFloat(),
            pressY = step.optDouble("y", 0.0).toFloat(),
            matchX = step.optDouble("matchX", 0.0).toFloat(),
            matchY = step.optDouble("matchY", 0.0).toFloat(),
            label = step.optString("label"),
            // Windowed the way the row's own reader windows it (EventRows.readStep): a number outside it is not in
            // force, and kept raw it reached the step page - which pre-filled the timeout dialog with it while the
            // title beside it said the taught number and the save refused anything out of bounds.
            timeoutOverrideMs = step.optLong("timeoutOverrideMs", 0L)
                .takeIf { it in com.fishbot.store.EventRows.MIN_TIMEOUT_MS..com.fishbot.store.EventRows.MAX_TIMEOUT_MS }
                ?: 0L
        )
    }

    /** An image is either a recorded file in app storage or a file inside the APK. */
    /** The step's mask, when it names a file that is really there. */
    private fun maskOf(context: Context, step: JSONObject): String? =
        step.optString("mask").takeIf { it.isNotBlank() && exists(context, it) }

    fun exists(context: Context, path: String): Boolean = try {
        if (path.startsWith("/")) java.io.File(path).isFile else context.assets.open(path).close().let { true }
    } catch (e: Exception) {
        false
    }

    fun openImage(context: Context, path: String): android.graphics.Bitmap? = try {
        if (path.startsWith("/")) {
            android.graphics.BitmapFactory.decodeFile(path)
        } else {
            context.assets.open(path).use { android.graphics.BitmapFactory.decodeStream(it) }
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * The same step, with the picture and the scoring the shared library holds for it.
 *
 * Sharing exists so that fixing one entry fixes every event that uses it. It is not permission to
 * change what a step does: the row still decides whether this step taps, waits or finishes the
 * stage, how it falls back, whether it repeats, and where he pressed. Only the picture, the
 * threshold that picture was measured at, and a longer timeout come from the library.
 */
fun FlowStep.withSharedPicture(shared: FlowStep): FlowStep = copy(
    image = shared.image ?: image,
    ref = shared.ref ?: ref,
    threshold = shared.threshold,
    timeoutMs = maxOf(timeoutMs, shared.timeoutMs),
    // The mask belongs to the picture it was taught on, so a library mask would win if the library
    // had one - and it does not: LibraryStep has no mask field at all, so shared.mask is always null.
    // The condition that stood here read `if (shared.image != null) shared.mask else mask`, and image
    // is a non-null String on every entry with a picture, so it was always true and always wrote
    // null: the row's own mask, which the reader had just taken off the row, was thrown away by the
    // merge on both readers' paths. A step whose button carries a count or a timer then matched with
    // the numbers in its picture, timed out when they changed, benched the row, and sent him to
    // re-teach a step that was fine.
    mask = shared.mask ?: mask,
    // The readings belong to the picture, and the picture is now the library's: the stillness of the crop it was
    // taught on, the near share beside it, and the verdict those two produce. Left as the row's own, the repair that
    // clears them on the entry (`StepLibrary.repair` writes -1/-1 and not fragile) never reached the rows that
    // borrow it - so a step taught on something still whose shared picture was replaced by a crop that moves still
    // pressed on the first match with no agreeing shot, and an entry cleared to -1/-1 kept its rows fragile, waiting
    // for a settle on every press and wearing «هش» until a run re-judged them.
    stable = shared.stable,
    stableNear = shared.stableNear,
    fragile = shared.fragile
    // frameWidth and frameHeight stay the row's, and that is a trap rather than a decision: Step has
    // no field for either, so a picture borrowed from an entry taught at another capture width would
    // be searched at this row's scale. Nothing writes a shared entry from another width today, so it
    // is not live - but the first person who fixes a shared entry on another phone meets it here.
)

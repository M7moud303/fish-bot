package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * The rows of the game's events window, taught as he finds them. Each row has a name he read off
 * the screen, one path that opens it, and the steps that play inside it.
 *
 * Rows come and go with the season. A row that is gone is not an error: it is simply not on the
 * screen today, and it says so. Nothing here invents a row, and nothing is renamed by guesswork.
 */
/**
 * One rectangle of the screen, in the pixels of the capture it was measured at.
 *
 * Pixels of one capture size, never fractions: the numbers come from frames, and a rect converted
 * back and forth between fractions and pixels loses the edges it was measured on.
 */
data class HubRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * Where one entry sits in a hub window, as the game track measured it on his frames.
 *
 * [column] is the window's own list, measured once; [rect] is this entry's row inside it, with its
 * left already in the column's gutter, which is where the dot sits. [dot] is whether one was there
 * when the entry was taught.
 *
 * [width] is what keeps the rest honest: every rect here is in pixels of one capture size, and the
 * app does not promise that size forever - the matcher works at 180 wide, the panel shows a crop, and
 * a different density or a game update that letterboxes differently moves every number. Stored with
 * its width the reader scales; stored without it, a rect taught on his phone silently points at the
 * wrong place on another and the failure reads as the row having moved.
 *
 * Two facts worth keeping with it. The banner is found by colour inside the entry's own rect, never by
 * the label, because a dark-text scan skips the selected row and reports a gap where a row exists.
 * And [dot] only means anything on a rect [column] produced: the same disc sits on a chest button in
 * the treasure mini-game, so a dot anywhere else says nothing about a row.
 *
 * The rect is a viewport, not content: it is only valid at the scroll position it was taught at. And
 * it excludes a partial row at the bottom of a scrolled column, because a half-drawn row's rect is
 * not where that entry sits when it is fully drawn.
 */
data class HubBlock(
    /** The window's own words. */
    val title: String,
    /** Which tab of the hub it is. */
    val tab: String,
    /** The row's own words. */
    val entry: String,
    /** The column's own rect, once per window. */
    val column: HubRect,
    /** This entry's rect inside the column, left already in the gutter. */
    val rect: HubRect,
    /** Whether a dot was there when the entry was taught. */
    val dot: Boolean,
    /** The frame width every rect above was measured at. */
    val width: Int,
    val taughtAt: Long
)

data class EventRow(
    val id: String,
    val name: String,
    /**
     * Every name this event has been taught under, newest first. The same event comes back each
     * season under a new name; the newest label is [name], and the older ones stay here so he can
     * still recognise the row he taught before.
     */
    val names: List<String> = emptyList(),
    val path: List<FlowStep> = emptyList(),
    val play: List<FlowStep> = emptyList(),
    /**
     * Whether the bot may run this row on its own. On unless he turned it off.
     *
     * His words were «و اربطهم كلهم بالبوت الاوتو عشان مش كل حدث يقف لوحده» - connect them all to
     * the auto bot so each event does not sit on its own - so teaching a row switches it on. The
     * switch is still there for him to turn one off, and [autoPlayChosen] is what tells a deliberate
     * off apart from a value nobody ever set.
     */
    val autoPlay: Boolean = true,
    val pathNotes: List<StepNote> = emptyList(),
    val playNotes: List<StepNote> = emptyList(),
    val updatedAt: Long = 0L,
    /** True once he has set the switch himself; until then the switch follows the default. */
    val autoPlayChosen: Boolean = false,
    /** Failed [EventStore.FAILS_TO_BENCH] runs in a row: it needs a fresh teach before it runs again. */
    val benched: Boolean = false,
    /**
     * What the last run did, as the event's own file recorded it: when it ended, how long it took,
     * how many steps it completed out of how many, how many touches it needed and how many steps
     * were found on the first try. Zero and empty on a row that has never run.
     */
    val lastRunAt: Long = 0L,
    val lastRunMs: Long = 0L,
    /** How much of [lastRunMs] the world was away for. 0 when it was never measured. */
    val lastRunAway: Long = 0L,
    /**
     * How much of [lastRunMs] a teach held the screen for.
     *
     * Beside [lastRunAway], not inside it: there was one counter for both, so a teach with
     * the game in front printed on the card as minutes the phone was away. 0 when unmeasured.
     */
    val lastRunTeach: Long = 0L,
    val lastRunDone: Int = 0,
    val lastRunOf: Int = 0,
    val lastRunTries: Int = 0,
    val lastRunFirst: Int = 0,
    /** Steps that run passed over instead of playing: any of them means it did not finish cleanly. */
    val lastRunSkipped: Int = 0,
    /**
     * That run played and the stage never confirmed it closed, so nothing was credited.
     *
     * Carried on the row because the card rebuilds its LastRun from these fields: without it the
     * flag was false by default there, and the card said «تمام» about the same run the home row
     * called «النهاية مش متأكدة».
     */
    val lastRunUnconfirmed: Boolean = false,
    /** Why that run stopped, in his words, or empty when it finished. */
    val lastRunWhy: String = "",
    /**
     * When the runner last recorded that a run was interrupted at a step, and where.
     *
     * A separate block from lastRun, and read by nothing until now: after a kill the card showed the
     * run that ended before the killed one - «تمام» with the old date - which is the exact sentence
     * the cut-off work exists to stop. Zero means no block; the card compares this with [lastRunAt] so
     * a marker older than the next clean run cannot outlive it.
     */
    val interruptedAt: Long = 0L,
    val interruptedStep: Int = 0,
    val interruptedNote: String = "",
    /** What the last run stopped on, in his words, or empty when the last run was fine. */
    val stopNote: String = "",
    /**
     * The picture that says the game has no attempts left for this row, or null when he has not given one.
     *
     * The same proof a catalogue mode has had all along, on the row he taught himself: without it every row farm
     * could only end with «اللعبة مش رجعت», which is the app saying it does not know why the game stopped. With
     * it, the entry picture going off the screen ends the row as «مفيش صورة الدخول» - the app naming what it saw
     * rather than guessing why. «المحاولات خلصت» is no longer one of the endings it can claim.
     */
    val drainedFrame: String? = null,
    /**
     * How this row repeats, or null when it runs once.
     *
     * A row could not farm at all: the rule lived on the catalogue mode, and a row is not a mode, so every event he
     * taught from the game's own window ran once per press while the same event reached through the app's list
     * farmed until the game said no. Nothing here inherits a rule by being listed under a mode - the row carries its
     * own block or it has none, and a row with none still runs once.
     */
    val runs: RunsRule? = null,
    /**
     * When the stop note was written, or [NOT_KNOWN] on a row that never stopped.
     *
     * The note stays until a run succeeds, so without this a stop from three days ago reads as the
     * last thing that happened. [NOT_KNOWN] rather than 0 on purpose: a row written before the key
     * existed has no date at all, and the card prints the note undated instead of printing 1970.
     * Same three states as a step's stability - not measured, measured, and the value itself.
     */
    val reviewedAt: Long = NOT_KNOWN,
    /**
     * Where this row sits in its hub window, when the game track taught one, or null on every row
     * without it - which is every row taught before this existed. A row without it parses and
     * behaves exactly as it did.
     */
    val hub: HubBlock? = null
) {
    companion object {
        /** No date is known: a row that never stopped, or one written before the date was kept. */
        const val NOT_KNOWN = -1L

        /**
         * True when this step carries a picture the bot can open: a name, and a file behind it.
         *
         * The cost is one stat per step per call, and pathTaught is read from seven places over a list of ten
         * to twenty rows. It is a local file on the app's own storage, so it is cheap; if a slow phone shows
         * it, the count moves into [EventRows.list] as a field read once per row - not before.
         */
        fun hasPicture(step: FlowStep): Boolean = Pictures.canSee(step.image)
    }

    // Taught means a step the bot can actually see: a recovered draft has steps with no pictures,
    // and running one would press nothing while the log called it a success.
    //
    // «Can see» is the picture being on disk, not only its name being in the record. A step whose file
    // was deleted - the gallery cleaned, the app's files pruned - kept its path and its name, so this
    // read as taught, the pill stayed lit and the run stopped at STEP_IMAGE_GONE. The page and the
    // runner disagreed about «جاهز» and he learned which was right by losing a run.
    val pathTaught: Boolean get() = path.any { hasPicture(it) }
    val playTaught: Boolean get() = play.any { hasPicture(it) }

    /** True when the only steps this side has are recovered draft steps. */
    val pathDraftOnly: Boolean get() = path.isNotEmpty() && path.none { hasPicture(it) }
    val playDraftOnly: Boolean get() = play.isNotEmpty() && play.none { hasPicture(it) }
    /**
     * Steps whose picture is there and unstable - and steps with no picture at all, counted apart.
     *
     * Both were written fragile, so the card said «هشة» about a step that has nothing to match: «هشة»
     * means a picture that is there and unstable, and its advice is a better crop, while a step with no
     * picture needs a teach and cannot be recut. The rest of the app already separates them («بدون
     * صورة», «من غير صور — علّمها تاني»); the card, which is where the row is summarised before a run,
     * was the one place that merged them. The split is [StepNote.draft], which is what the writers wrote -
     * a draft carries no image and says `draft` - and not `stable <= 0`, because a crop that was measured
     * and genuinely moved also answers 0: that step has its picture, and it was counted here as one with
     * no picture, so the card sent him to re-teach a step whose repair is a tighter crop.
     */
    val fragileCount: Int get() =
        pathNotes.count { it.fragile && !it.draft } + playNotes.count { it.fragile && !it.draft }
    val draftCount: Int get() =
        pathNotes.count { it.draft } + playNotes.count { it.draft }
    /**
     * The way in to this row, or null when he has not switched the row on.
     *
     * The switch used to govern only the steps inside the event, so a row that was switched off
     * still had its door opened: the bot tapped through the list, pressed متابعة, and stopped -
     * leaving the game sitting inside an event it was never going to play. That is what "the bot
     * does nothing" looks like from his side, and it is worse than not touching the row at all.
     *
     * So both halves now respect the one switch he has: off means the bot does not touch this row.
     * Running it by hand is a different path and is not affected.
     */
    /**
     * The way in, for the autopilot's flow and for nothing else.
     *
     * It answers null when he switched the row off, so the bot does not open a door it is not going
     * to walk through. Any hand-started path must use [forcedPathEvent] instead: he asked for that
     * run himself, and a switch about what the bot does on its own has no business refusing him.
     */
    val autoPathEvent: FlowEvent?
        get() = if (!autoPlay) null else forcedPathEvent

    /**
     * The way in, whether or not the row is switched on: used when he picks the row himself.
     *
     * The entry is the first step with a picture, not simply the first step: a press that came
     * before the first frame has no screen to look for, and the runner passes over it - so the
     * event is recognised by the first screen the bot can actually see, which is what it did when
     * such a press used to be dropped instead of kept.
     */
    val forcedPathEvent: FlowEvent?
        // The first picture that is on disk, not the first whose name is in the record: this entry becomes
        // event.entry, the runner loads its start template from it, and a name with no file behind it drops the
        // whole event from the queue with «صورة الحدث مش موجودة» - after the card said «4 من 5» and the press went
        // through. The same predicate the other five readers use; a null here is the null the runner already
        // handles, and pathTaught reads false, so the page refuses in its own words.
        get() = path.firstOrNull { hasPicture(it) }?.image?.let { entry ->
            FlowEvent(
                id = "rowpath:$id",
                name = "المسار إلى $name",
                entry = entry,
                steps = path,
                // The step before the last one is the row itself: it must have gone dark red
                // before متابعة is pressed.
                confirmGoneAfter = if (path.size >= 3) path.size - 2 else null
            )
        }
    /** The steps inside, for the autopilot's flow only. See [autoPathEvent]. */
    val autoPlayEvent: FlowEvent?
        get() = if (!autoPlay) null else forcedPlayEvent

    /** The steps inside, whether or not the row is switched on. See [forcedPathEvent] for the entry. */
    val forcedPlayEvent: FlowEvent?
        get() = play.firstOrNull { hasPicture(it) }?.image?.let { entry ->
            FlowEvent(
                id = "rowplay:$id",
                name = "جوه $name",
                entry = entry,
                steps = play,
                // A stage he plays has to be seen to its end screen; the doorway that opens it does not.
                mustFinish = true
            )
        }
}

/**
 * What one step has actually done on real screens: how many times it was looked at, how many of
 * those found it, how many found it on the first frame, the best score it has ever scored, and its
 * last few scores.
 *
 * Small and bounded on purpose: [scores] holds the last [EventRows.MAX_RECORDED_SCORES] and nothing
 * else, because this is written into the row on every attempt and read to answer one question -
 * has this step been working, or is it the one that keeps failing.
 *
 * It belongs to the step, not to the picture: a re-teach of the same path keeps it by step id, and
 * a repaired step starts from zero, because the scores were about a picture that no longer exists.
 */
data class StepRecord(
    val attempts: Int = 0,
    val hits: Int = 0,
    val firstTryHits: Int = 0,
    val bestScore: Double = -1.0,
    val scores: List<Double> = emptyList(),
    /**
     * Visits in a row that ended without finding this step. A visit that found it puts it back to zero.
     *
     * It is kept across runs on purpose. The runner used to count failures in a map of its own, and a
     * runner lives for one run - which gives a step at most four attempts before the event fails - so
     * the line that says "ten failures is a defect in the learning, not missing experience" could
     * never be reached. The count belongs to the step, and the step is what the row stores.
     */
    val fails: Int = 0
) {
    /** The share of looks that found the step, or -1 before it has been looked at at all. */
    val hitRate: Double get() = if (attempts <= 0) -1.0 else hits.toDouble() / attempts

    /** The share of looks that found it on the first frame, or -1 before any look. */
    val firstTryRate: Double get() = if (attempts <= 0) -1.0 else firstTryHits.toDouble() / attempts
}

/**
 * A screen a run met that is no taught step at all: a panel it has never seen, an event with no
 * path, a screen the game changed.
 *
 * It is a different animal from a failed step. It is never counted against a step, it cannot lower
 * a step's bar, and it does not become a step by itself: it is a picture kept beside the row and
 * offered to him, and the store does not claim to know what is on it.
 */
data class UnknownScreen(
    /** The picture, kept at the width a row's cover is kept at: enough to recognise, cheap to keep. */
    val image: String,
    /** When the run met it, so a proposal from a run he does not remember can be ignored. */
    val at: Long,
    /** The step the run was waiting for when this screen appeared, or "" when it was waiting for none. */
    val expectedStepId: String,
    /** Which side of the row was running: "path" or "play". */
    val kind: String
)

object EventRows {

    const val KIND_PATH = "path"
    const val KIND_PLAY = "play"

    /**
     * Where a side's previous generation is kept, one per side.
     *
     * A re-teach writes a whole side and replaces what was there, and a cleared side is emptied. The
     * steps that were replaced are the only account of what the row used to do, and their pictures
     * become files no document names the moment the side stops naming them - which is exactly what
     * the sweep counts, and what it would delete. These slots are that account: one generation,
     * overwritten by the next rewrite, never appended, so they cannot grow with the install.
     *
     * Nothing reads them as steps. [RowPictures] reads them so the pictures they name stay named.
     */
    const val PREVIOUS_PATH = "previousPath"
    const val PREVIOUS_PLAY = "previousPlay"

    /** The previous slot that belongs to [kind]. */
    fun previousSlot(kind: String): String = if (kind == KIND_PATH) PREVIOUS_PATH else PREVIOUS_PLAY

    /** How many of a step's recent scores are kept. Enough to see a slide, small enough to write. */
    const val MAX_RECORDED_SCORES = 10

    /**
     * What a step keeps when the row is taught again, by step id.
     *
     * A re-teach rebuilds every step out of the fresh recording, which used to wipe everything he
     * had set on a step - and the constant that was meant to prevent that, NOTE_KEYS, was declared
     * here and read by nothing at all.
     *
     * Only what the fresh recording does not state is carried: whether the step is required or
     * optional, how well it has held up on real runs, and how long he told the bot to wait for it.
     * The wait is here because the recording cannot state it - he sets it on the page, after the teach -
     * and without it a re-teach silently put the taught number back, which the app itself encourages
     * since a fresh teach is what clears a bench. What the recording does state - how still
     * its anchor was, whether it came out fragile, what it was called, where the picture was found -
     * is measured again from the new picture, and the old answer would be a claim about a picture
     * that no longer exists.
     */
    // The list itself lives in StepCarry, beside the mode writer's copy of it: two lists of "what a re-teach keeps"
    // drifted apart, and the row's said four where the mode's said nine - with repeatChosen and waitMs, the two the
    // page and the run write and the recording cannot state, missing from the row's. See StepCarry.KEYS.
    private val CARRIED_KEYS = StepCarry.KEYS

    /**
     * The field that names the control a step presses, beside the id that names its position.
     *
     * A step's id is its slot ("path-3"), and a re-teach is exactly what he does when the sequence
     * changed: nothing is inserted or deleted, he simply records it again. Carrying a step's
     * learning by slot therefore hands the old slot 3's scores and attempts to whatever control now
     * sits at slot 3, which is a bar measured on a button that is no longer there. This key is the
     * picture's own hash and its action, so the same control keeps its learning wherever it has
     * moved to, an inserted step brings nothing with it, and a control taught on a new picture
     * starts clean.
     */
    private const val CONTROL = "control"

    fun list(context: Context, accountId: String = AccountStore.active(context)): List<EventRow> {
        // The steps every row shares are learned from what he already taught, on a worker: this is
        // file and picture work and it must never be in the way of a draw or of a run.
        runCatching { StepLibrary.ensureMigrated(context) }
        // And the waits learned on the old ledger base, moved onto the one the run measures on now. Once, behind its
        // own flag, and on the same worker: it rewrites numbers on his phone, so it never runs in the way of a draw.
        runCatching { WaitRebase.ensureRebased(context, accountId) }
        val dir = dir(context, accountId)
        // A missing account folder is not an empty list. Rows land in the shared folder now, and
        // returning here meant that on a device where the account's own window folder does not
        // exist every row he taught was dropped without a word - the list came back empty and the
        // log said nothing. The account folder is still read, as a fallback, when it is there.
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
        // The bench flag comes with the row, read here on the caller's background thread, so the
        // screen never opens a second file per row to find out.
        // The one shared folder first: it is where a newly taught row lands, and where every row
        // ends up once the account folders stop being read. The account folder is still read for
        // anything not yet migrated, so nothing he taught disappears in the move.
        val shared = SharedStore.rows(context)
        val own = (shared + files.filter { f -> shared.none { it.name == f.name } })
            .distinctBy { it.name }
            .sortedBy { it.name }.mapNotNull { file ->
            read(context, file, file.nameWithoutExtension)?.let { row ->
                // The bench flag is a second read, on the row's own stats, so it can fail on its
                // own. The row is still a row he taught: it loads, without its bench, and says so.
                row.copy(benched = isBenched(context, file, row.id))
            }
        }
        // The shared catalogue is a superset: an event taught on another account is still an event
        // here. Anything the account already shows is not repeated, so this is a union and never a
        // duplicate list.
        // Two things say an event is already on the list: the name it shows under, and the event's
        // own id. The id is what a rename leaves behind - the row takes the new name, the catalogue
        // entry it was taught under keeps the old one - so matching on the name alone listed one
        // event twice, once with its steps and once as a name with nothing behind it.
        val seen = own.map { com.fishbot.record.ScreenFingerprint.normalise(it.name) }.toSet()
        val seenIds = own.map { it.id }.toSet()
        val fromCatalogue = GlobalEvents.files(context).mapNotNull { file ->
            try {
                val json = GlobalEvents.read(context, file.nameWithoutExtension) ?: return@mapNotNull null
                val name = json.optString("name")
                val key = com.fishbot.record.ScreenFingerprint.normalise(name)
                if (name.isBlank() || key in seen || json.optString("id") in seenIds) null
                else {
                    // Its own file is where a run of it records itself (EventStore.file finds the
                    // catalogue copy), so the row can say how it went and whether it is benched.
                    val id = file.nameWithoutExtension
                    val last = EventStore.lastRunOf(json)
                    EventRow(
                        id = id,
                        name = name,
                        benched = EventStore.isBenched(context, id),
                        // Same order as the row's own: the stats first, the LastRun object second.
                        lastRunAt = (json.optJSONObject("stats")?.optLong("lastRunAt", 0L) ?: 0L)
                            .takeIf { it > 0L } ?: (last?.at ?: 0L),
                        lastRunMs = last?.ms ?: 0L,
                        lastRunAway = last?.away ?: 0L,
                        lastRunTeach = last?.teach ?: 0L,
                        lastRunDone = last?.done ?: 0,
                        lastRunOf = last?.of ?: 0,
                        lastRunTries = last?.tries ?: 0,
                        lastRunFirst = last?.first ?: 0,
                        lastRunSkipped = last?.skipped ?: 0,
                        lastRunUnconfirmed = last?.unconfirmed ?: false,
                        lastRunWhy = last?.why.orEmpty(),
                        interruptedAt = json.optJSONObject("interrupted")?.optLong("at", 0L) ?: 0L,
                        interruptedStep = json.optJSONObject("interrupted")?.optInt("step", 0) ?: 0,
                        interruptedNote = json.optJSONObject("interrupted")?.optString("note").orEmpty(),
                        // The catalogue copy carries the same keys, so a row that lives only there
                        // dates its note the same way.
                        reviewedAt = json.optLong("reviewedAt", EventRow.NOT_KNOWN)
                    )
                }
            } catch (e: Throwable) {
                // One catalogue entry that will not read is one entry: named and skipped, and the
                // rest of the catalogue still loads.
                reportUnreadableRow(context, file, e)
                null
            }
        }
        return own + fromCatalogue
    }

    fun get(context: Context, id: String, accountId: String = AccountStore.active(context)): EventRow? =
        read(context, rowFile(context, id, accountId), id)

    /**
     * The file a row is actually in. A row taught now lands in the shared folder and the app reads
     * that one first, so a row that only lives there is still a row: reading only the account
     * folder made it look like it did not exist, and a rename then wrote an empty stub over it.
     */
    /**
     * Keeps the picture that says the game is out of attempts for this row, and points the row at it.
     *
     * The same shape as a catalogue mode's: the picture is copied next to the row's own file, so a row taught on
     * one phone and carried to another still has it, and the key is written by the same merge every other row
     * writer uses - a teach, a switch or a note keeps every key it does not name.
     *
     * Returns the path it wrote, or null when the copy or the write failed. A null here is not a failed farm: the
     * loop falls back to the ending that says it does not know why the game stopped, which is what it had before.
     */
    /**
     * Stores how this row repeats, or clears it when [rule] is null.
     *
     * Written through the same merge as every other row writer, so a teach, a switch or a note keeps it and this
     * keeps everything it does not name. Clearing writes an empty block rather than deleting the key: a reader that
     * sees a block with no ceiling reads null, which is the same answer as an absent key and one fewer shape.
     */
    fun saveRuns(
        context: Context,
        rowId: String,
        rule: RunsRule?,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val block = JSONObject()
        if (rule != null) {
            block.put("ceiling", rule.ceilingUsed())
            block.put("budgetMs", rule.budgetMs)
            block.put("settleMs", rule.settleMs)
        }
        val json = JSONObject()
            .put("id", rowId)
            .put("runs", block)
        return write(context, rowId, json, accountId)
    }

    fun saveDrainedFrame(
        context: Context,
        rowId: String,
        source: File,
        accountId: String = AccountStore.active(context)
    ): String? {
        val target = File(rowFile(context, rowId, accountId).parentFile, "$rowId-drained.png")
        val copied = try {
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            target.length() > 0L
        } catch (e: Exception) {
            false
        }
        if (!copied) {
            target.delete()
            return null
        }
        val json = JSONObject()
            .put("id", rowId)
            .put("drainedFrame", target.absolutePath)
        return if (write(context, rowId, json, accountId)) target.absolutePath else null
    }

    /**
     * Whether this row is still there, without reading it.
     *
     * The bar's «الحدث» opens the row he was last inside, and that id outlives the row: a row he
     * deleted left the word standing over a page whose whole content is «الحدث مش موجود», with no
     * press that removes it. A door is a door while there is something behind it, so the question is
     * asked here - the same two places [rowFile] looks - and the answer costs one stat.
     */
    fun exists(context: Context, rowId: String, accountId: String = AccountStore.active(context)): Boolean =
        rowId.isNotBlank() && rowFile(context, rowId, accountId).isFile

    private fun rowFile(context: Context, rowId: String, accountId: String): File {
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        val own = File(dir(context, accountId), "$rowId.json")
        // The catalogue too, in the store's order. GlobalEvents.migrate copies every account's events/ into
        // filesDir/events at launch, and SharedStore.migrate never reads events/ - so a row an older build taught
        // there is in the catalogue and in no window folder. EventRows.list unions the catalogue, so the row was
        // listed and its stats landed, while this answered a path nothing holds: the page said «الحدث مش موجود»
        // about a row on the list, and every write through change failed.
        return RowHome.of(shared, own, File(GlobalEvents.dir(context), "$rowId.json")) ?: own
    }

    /** Saves one taught sequence for a row. A row with no name yet takes the name it is given. */
    /**
     * Saves a teach that was cut off before its pictures were cut: the taps, without images.
     *
     * A step with no picture cannot be matched, so the run passes over these rather than failing
     * them - they are a record of what he pressed, kept so five minutes of his work is not gone,
     * and each one is meant to be re-taught with its picture.
     */
    fun saveDraftSteps(
        context: Context,
        rowId: String,
        name: String,
        kind: String,
        steps: List<EventRecorder.Step>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (steps.isEmpty()) return false
        val array = JSONArray()
        for ((i, step) in steps.withIndex()) {
            array.put(
                JSONObject()
                    .put("id", "draft-$i")
                    .put("image", "")
                    .put("draft", true)
                    .put("action", "tap")
                    .put("repeat", false)
                    .put("repeatChosen", false)
                    .put("waitedMs", step.waitedMs)
                    .put("timeoutMs", timeoutFor(step.waitedMs))
                    .put("fallback", "skip")
                    .put("stable", 0.0)
                    .put("fragile", true)
                    .put("anchor", step.anchorNote)
                    .put("x", step.pressX.toDouble())
                    .put("y", step.pressY.toDouble())
                    .put("label", step.label)
                    .put("proof", 0.0)
                    .put("mask", "")
            )
        }
        val current = get(context, rowId, accountId)
        val json = JSONObject()
            .put("id", rowId)
            .put("name", name.ifBlank { current?.name ?: rowId })
            .put("updatedAt", System.currentTimeMillis())
            .put("autoPlay", if (current?.autoPlayChosen == true) current.autoPlay else true)
            .put(if (kind == KIND_PATH) "path" else "play", array)
        return write(context, rowId, json, accountId)
    }

    /** What dropping one step did, so the page can say it instead of guessing. */
    enum class StepDrop { DROPPED, ENTRY, LAST, MISSING, FAILED }

    /**
     * Drops one step from a row by its id, and keeps what it dropped.
     *
     * Two steps are never droppable. The first one is how the bot recognises the event at all - its
     * picture is the entry, and without it the row can never start. The last one is the press that
     * ends the stage, and a row with no press left is a row that only looks at the screen.
     *
     * The picture files are left where they are, with their names: a step's image is named by its
     * index, so renumbering would rewrite the pictures of every step after it, and a run in flight
     * would then be matching against files that changed under it.
     *
     * What is removed goes to an undo file first, so a step he did not mean to drop is still there.
     */
    fun dropStep(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        accountId: String = AccountStore.active(context)
    ): StepDrop {
        val file = rowFile(context, rowId, accountId)
        val json = try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            return StepDrop.MISSING
        }
        val array = json.optJSONArray(kind) ?: return StepDrop.MISSING
        var index = -1
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString("id") == stepId) {
                index = i
                break
            }
        }
        if (index < 0) return StepDrop.MISSING
        // The entry is the first step with a picture, the last one is the press that ends the stage. A row
        // with either gone does not work, so both are refused here rather than in the page - but "the
        // first step" is not index 0: a press that came before the first frame is kept with no picture,
        // and on that row index 0 is the empty draft while the entry is the picture at index 1, which this
        // used to let him drop. [entryIndexOf] is the one rule, read from the array in hand.
        val entryAt = entryIndexOf((0 until array.length()).map {
            array.optJSONObject(it)?.optString("image").orEmpty()
        })
        if (index == entryAt) return StepDrop.ENTRY
        if (index == array.length() - 1) return StepDrop.LAST

        runCatching {
            val undoDir = File(context.filesDir, "undo").apply { mkdirs() }
            File(undoDir, "$rowId-$stepId-${System.currentTimeMillis()}.json").writeText(
                JSONObject()
                    .put("rowId", rowId)
                    .put("kind", kind)
                    .put("index", index)
                    .put("removedAt", System.currentTimeMillis())
                    .put("step", array.getJSONObject(index))
                    .toString(2)
            )
        }
        // One row keeps the newest of its records: the folder is the only account of what he
        // dropped, and it must not grow for the life of the install.
        runCatching { UndoJournal.keep(context, rowId) }

        val out = JSONArray()
        for (i in 0 until array.length()) if (i != index) out.put(array.get(i))
        carryLoopOverDrop(array.getJSONObject(index), out, index)
        json.put(kind, out)
        json.put("updatedAt", System.currentTimeMillis())
        return if (write(context, rowId, json, accountId)) StepDrop.DROPPED else StepDrop.FAILED
    }

    /**
     * Keeps a repeating block whole when one of its own steps is dropped.
     *
     * The block is carried by two steps - loopStart on its first, loopEnd on its last - so dropping
     * either of those two used to delete the loop without a word, and a sweep that ran twenty times
     * ran once. Here the marker moves to the block's next surviving step, and a block left with a
     * single step stops being a block: both markers go, because one step that repeats is the step's
     * own "repeat", not a loop.
     *
     * [out] is the list after the drop and [index] is where the dropped step was, so the step that
     * follows it now sits at [index] and the one before it at [index] - 1.
     */
    private fun carryLoopOverDrop(dropped: JSONObject, out: JSONArray, index: Int) {
        val start = dropped.optJSONObject("loopStart")
        val ended = dropped.optBoolean("loopEnd", false)
        if (start == null && !ended) return
        val next = out.optJSONObject(index)
        val previous = if (index > 0) out.optJSONObject(index - 1) else null
        // A two-step block that loses one of them has nothing left to repeat.
        val collapses = (start != null && next?.optBoolean("loopEnd") == true) ||
            (ended && previous?.has("loopStart") == true)
        if (collapses) {
            next?.remove("loopEnd")
            previous?.remove("loopStart")
            return
        }
        if (start != null && next != null) next.put("loopStart", start)
        if (ended && previous != null) previous.put("loopEnd", true)
    }

    /**
     * The numbers the crop was measured with, written onto a repaired step.
     *
     * [replaceStep] rewrites the picture and everything measured on it. `stable` and `stableNear` went in one at
     * a time - the near share last, after a repair kept a verdict about a crop it had thrown away - and the two
     * readings beside them were still missing: `cropAgeMs`, how old the frame the crop was cut from was, and
     * `stableGapMs`, the spacing between the frames the anchor was judged on. The step page prints both to him,
     * so a repaired step carried a warning about a picture that no longer existed, or no warning about one that
     * had just been cut from a frame seconds old. Pure, so the carry is checked without a phone.
     */
    internal fun carryCropNumbers(o: org.json.JSONObject, step: com.fishbot.record.EventRecorder.Step) {
        o.put("cropAgeMs", step.cropAgeMs)
        o.put("stableGapMs", step.stableGapMs)
    }

    /**
     * Replaces one step's picture and everything learned about it, in place, from the step itself.
     *
     * A row he got one press wrong on had two choices: drop the step, which loses a press the event
     * needs, or re-teach the whole path, which is twenty presses for one. A step that stopped
     * matching had the same two. This is the third: the step stays where it is - same id, same
     * place in the path, same timeout, fallback and threshold - and only what the new press taught
     * about it changes.
     *
     * Every index is allowed, the first and the last included. dropStep refuses those two because a
     * row with either gone cannot run at all; replacing them is the opposite of that - the entry
     * picture is the one that most needs repairing, because it is how the event is recognised.
     *
     * The pictures are written under a fresh name and the row is pointed at them, never over the
     * old file: a step's picture is named by its index, so overwriting it would rewrite a picture a
     * run in flight is matching against, and the undo copy of the old step would then point at the
     * new picture instead of the one it replaced.
     */
    fun replaceStep(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        step: EventRecorder.Step,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val crop = step.crop ?: return false
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val json = try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            return false
        }
        val array = json.optJSONArray(kind) ?: return false
        var index = -1
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString("id") == stepId) {
                index = i
                break
            }
        }
        if (index < 0) return false
        val images = SharedStore.imagesDir(context).apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val picture = File(images, "row-$rowId-$kind-$index-r$stamp.png")
        val maskFile = File(images, "row-$rowId-$kind-$index-r$stamp.mask.png")
        val written = try {
            FileOutputStream(picture).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (e: Exception) {
            false
        }
        // The mask's own result, the way the teach writer takes it. It used to be thrown away, so a
        // repair could store a mask path for a file that was never written - and the matcher, given
        // a mask it cannot read, searches without one and presses on the pixels the mask exists to
        // ignore. A mask that was taught and did not land makes the repair a failure: the picture
        // goes with it and the row keeps the step it had.
        val maskWritten = if (step.mask == null) {
            true
        } else {
            runCatching {
                FileOutputStream(maskFile).use { step.mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }.isSuccess
        }
        if (!written || !maskWritten) {
            picture.delete()
            maskFile.delete()
            return false
        }
        // What is about to be replaced goes to the undo folder first, exactly as a dropped step
        // does: a repair he did not mean to make is still there, with the picture it had.
        runCatching {
            val undoDir = File(context.filesDir, "undo").apply { mkdirs() }
            File(undoDir, "$rowId-$kind-$stepId-replaced-$stamp.json").writeText(
                JSONObject()
                    .put("rowId", rowId)
                    .put("kind", kind)
                    .put("index", index)
                    .put("replacedAt", stamp)
                    .put("step", array.getJSONObject(index))
                    .toString(2)
            )
        }
        runCatching { UndoJournal.keep(context, rowId) }
        val hasMask = step.mask != null
        val changed = change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            var at = -1
            for (i in 0 until side.length()) {
                if (side.optJSONObject(i)?.optString("id") == stepId) {
                    at = i
                    break
                }
            }
            val o = if (at >= 0) side.optJSONObject(at) else null
            if (o == null) return@change
            // The row stops borrowing a shared step: what he just taught is this row's own picture,
            // and a repair that left the ref in place would keep playing the library's picture.
            o.remove("ref")
            o.put("image", picture.absolutePath)
            o.put("mask", if (hasMask) maskFile.absolutePath else "")
            o.put("x", step.pressX.toDouble())
            o.put("y", step.pressY.toDouble())
            // The repaired picture is cut around the new press, so the fraction is the new one.
            o.put("pressFx", step.pressFx.toDouble())
            o.put("pressFy", step.pressFy.toDouble())
            o.put("label", step.label)
            // A repaired step stands on a new screen, so its signature moves with its picture.
            o.put("screen", step.screen)
            o.put("matchX", step.matchFx.toDouble())
            o.put("matchY", step.matchFy.toDouble())
            o.put("fw", step.frameW)
            o.put("fh", step.frameH)
            o.put("proof", step.proofScore)
            o.put("proofRunnerUp", step.proofRunnerUp)
            o.put("stable", step.stable.toDouble())
            // The two numbers measured on the crop itself, carried the same way and for the same reason: the
            // page tells him «الصورة دي اتقطعت من فريم قديم بـ N» and «الماسك اتحسب على فريمين بينهم N», and a
            // repair that kept the old values said both about a picture that no longer exists - the warning
            // fired on a fresh crop, or stayed silent on one cut from a frame seconds old.
            carryCropNumbers(o, step)
            // And the near share beside it, or a repaired step keeps the number measured on the picture that was
            // just thrown away - while this function removes fragile, anchor, seen, draft and record under the
            // comment that its history goes with the picture. The runner takes the fragility verdict from this
            // one now, so a stale value is the verdict: a step whose old crop was still presses without the
            // agreeing look on a control that may have moved, and one whose old crop was fragile waits on every
            // press for a settle it does not need. -1 is what a repair that measured nothing writes, and the
            // runner reads it as not measured.
            o.put("stableNear", step.stableNear.toDouble())
            // The key that names the control follows the picture, or a re-teach after this repair
            // would match the step by a picture it no longer shows.
            val control = controlKey(crop)
            // Whether this repair is the same control it was: the key is minted from the picture and its action, so
            // an equal key means the same button pressed the same way.
            val sameControl = StepCarry.keepsHistory(o.optString(CONTROL), control)
            if (control.isNotBlank()) o.put(CONTROL, control) else o.remove(CONTROL)
            // And the bar goes with the picture it was measured on. A repair replaces the crop, so a bar a run raised
            // for the old one came back to the number he taught rather than judging art that is no longer there -
            // ThresholdPolicy.afterNewPicture is the rule, and this door did not write the key at all.
            com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                from = o.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP),
                taught = com.fishbot.record.MatchThreshold.STEP
            )?.let { o.put("threshold", it.to) }
            // What the old picture was called about is not true of the new one - but this is not "remove it":
            // `step` is the measurement of the NEW crop (EventRecorder.stopAsync builds it), which is exactly what
            // saveSteps writes with the same expression. Removing the key made a repair on a control that moves
            // completely (a measured near share of 0) come back not fragile, and the press then dropped on the first
            // match on an element that moved - the one state the flag carries that the share cannot.
            o.put("fragile", crop == null || step.fragile)
            o.remove("anchor")
            o.remove("seen")
            // A repaired step is a step with a picture again, whatever it was before.
            o.remove("draft")
            // History follows the control, measurements follow the picture. The scores and the attempts belong to
            // the control he presses, not to the crop that shows it: a repair that presses the same button keeps the
            // record it earned, and without that the card read «نجحت 0 من 0» about a button that had succeeded nine
            // times in twelve - and the next re-teach carried the zero, because the carry list keeps `record`.
            // Only when the control is the same one: a repair that lands on a different control has nothing to hang
            // the old history on. The two candidate paths remove the record with the control for exactly that
            // reason, and their comments say so.
            if (!sameControl) {
                o.remove("record")
            } else {
                // Same control: its history stays. The scores and the best score were measured on the crop being
                // replaced, and they are the only thing that moves a bar - so the new picture starts at the taught
                // number and earns its own.
                (o.opt("record") as? JSONObject)?.let { o.put("record", StepCarry.recordForNewPicture(it)) }
            }
            doc.put("updatedAt", System.currentTimeMillis())
        }
        if (!changed) {
            picture.delete()
            maskFile.delete()
            return false
        }
        // The repair is a write like any other, and it is the one the app pushes him towards - a failed
        // step and the failed-frame card both land here - so it adds a picture and often a mask. It was
        // the only writer of a row's pictures that never swept, which left the count he would use to
        // decide when deletion can be turned on missing its largest term: the row keeps the pictures of
        // the step it just replaced. A phone that is full is a capture that cannot write.
        runCatching { RowPictures.sweep(context, rowId, kind, accountId) }
        return true
    }

    /**
     * The timeout one step is given: what he waited, plus eight seconds of room for the screen,
     * never under eight and never past a minute.
     */
    /**
     * The timeout a step runs at: the number he set by hand when it is a usable one, the taught one
     * otherwise.
     *
     * Pure, so the choice can be proved without a row file. A value outside
     * [MIN_TIMEOUT_MS]..[MAX_TIMEOUT_MS] is not in force - a hand edit or an older build's number is
     * not a decision this app can honour - and the taught value is clamped the way it always was.
     */
    fun timeoutInForce(overrideMs: Long, taughtMs: Long): Long =
        overrideMs.takeIf { it in MIN_TIMEOUT_MS..MAX_TIMEOUT_MS }
            ?: taughtMs.coerceIn(1000L, 120_000L)

    /**
     * How long a step gets to appear, from how long he took before pressing it.
     *
     * Public because three writers ask this question and two of them used to answer it themselves: the review save
     * wrote a flat 15000 for every step, so a stage intro that takes 18 seconds stopped at 15 with «الخطوة مش ظهرت في
     * وقتها» and went to REVIEW, while the same teach through the row path got 26 seconds and played. One function,
     * one answer.
     */
    fun timeoutFor(waitedMs: Int): Long =
        (waitedMs.toLong() + 8_000L).coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)

    /**
     * The longest a step may be given to appear, and the shortest: the same bounds [timeoutFor]
     * enforces, so a number written by hand cannot sit outside what a teach would write.
     */
    const val MIN_TIMEOUT_MS = 8_000L
    const val MAX_TIMEOUT_MS = 60_000L

    /**
     * Sets how long one step is given to appear, and nothing else.
     *
     * A step's timeout was fixed at teach time and never written again: the only way to change it was
     * to re-teach the whole event and hesitate for exactly the right time at that step, which nobody
     * would guess. The fallback and the picture are left exactly as they are - this is one number,
     * and a page that offers it must not cost the step its picture.
     *
     * A value outside [MIN_TIMEOUT_MS]..[MAX_TIMEOUT_MS] is refused rather than clamped: the page is
     * told no, and nothing is written.
     */
    fun setStepTimeout(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        ms: Long,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (ms < MIN_TIMEOUT_MS || ms > MAX_TIMEOUT_MS) return false
        // Written as its own field, never over timeoutMs: the taught value is derived from the wait he
        // left before the press, and a re-teach rewrites it. In the same field, a re-teach would
        // silently undo a number he set for a real reason and he would never know it happened.
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val array = try {
            JSONObject(file.readText()).optJSONArray(kind)
        } catch (e: Exception) {
            null
        } ?: return false
        var found = false
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString("id") == stepId) {
                found = true
                break
            }
        }
        if (!found) return false
        return change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            for (i in 0 until side.length()) {
                val o = side.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                // What the run waits is not this number on its own: WaitBudget.effective lets a learned
                // wait grow above the timeout by half, so a number at or below what the step waits today
                // is him asking for LESS, and the learned number would win and nothing would change -
                // while the caption kept saying «(اتعلم)» over the bigger figure. His number is newer
                // information than the app's own, so the learned wait goes with it; the learner grows it
                // again from his number after its five hits, which is the feature working.
                val waited = com.fishbot.learn.WaitBudget.effectiveFor(
                    taughtMs = o.optLong("timeoutMs", 0L),
                    learnedMs = o.optLong("waitMs", 0L),
                    overrideMs = o.optLong("timeoutOverrideMs", 0L),
                    // The pause, because the window is measured on the tap base: read without it this clamped a
                    // learned wait of 27s on a 14s step with a 6s pause back to 21s, so his number was compared with
                    // a figure the run does not use - and a step whose learned wait is in force had it dropped.
                    waitedMs = o.optInt("waitedMs", 0)
                )
                if (ms <= waited) o.remove("waitMs")
                o.put("timeoutOverrideMs", ms)
                doc.put("updatedAt", System.currentTimeMillis())
                return@change
            }
        }
    }

    /**
     * Drops a timeout he set by hand, so the step's taught one is in force again.
     *
     * No re-teach and nothing to remember: the override is a key, and removing it is the whole
     * change. Safe to call on a step that has none.
     */
    fun clearStepTimeout(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        accountId: String = AccountStore.active(context)
    ): Boolean = change(context, rowId, accountId, create = false) { doc ->
        val side = doc.optJSONArray(kind) ?: return@change
        for (i in 0 until side.length()) {
            val o = side.optJSONObject(i) ?: continue
            if (o.optString("id") != stepId) continue
            o.remove("timeoutOverrideMs")
            doc.put("updatedAt", System.currentTimeMillis())
            return@change
        }
    }

    /**
     * Confirms whether one step repeats, as his decision and not as an observation.
     *
     * A taught step is unconfirmed until he touches this: the recorder noticing a second press is not
     * him deciding, which is why the runner repeats a step only when it repeats AND he chose it. So
     * this writes the choice, not the behaviour.
     *
     * With one exception, and it is deliberate: turning it on also makes the step repeat. A step the
     * recorder saw pressed once carries `repeat = false`, so a switch that only wrote the choice
     * would show ON and do nothing at all - the worst shape a control can have. Turning it off
     * leaves the behaviour exactly as it was taught, so turning it back on restores what he taught
     * rather than inventing something new.
     *
     * A re-teach does not carry this: the steps are rewritten, and the step he chose about is gone.
     * The new one is not the same step, so the choice starts from nothing rather than following a
     * picture onto a control he has not decided about yet.
     */
    fun setStepRepeat(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        repeat: Boolean,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val array = try {
            JSONObject(file.readText()).optJSONArray(kind)
        } catch (e: Exception) {
            null
        } ?: return false
        var found = false
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString("id") == stepId) {
                found = true
                break
            }
        }
        if (!found) return false
        return change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            for (i in 0 until side.length()) {
                val o = side.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                o.put("repeatChosen", repeat)
                if (repeat) o.put("repeat", true)
                doc.put("updatedAt", System.currentTimeMillis())
                return@change
            }
        }
    }

    /** How wide an unknown screen is kept. The same width a row's cover is kept at. */
    private const val UNKNOWN_WIDTH = 240

    /**
     * Keeps the screen a run met that is no step at all, as a proposal for that row.
     *
     * One per row, replaced by the next one, scaled before it is written the way a cover is: a full
     * frame on disk costs the phone two megabytes to draw a thumbnail. Nothing in a run reads it
     * back and nothing is applied from it - the page shows it and offers to teach from it.
     *
     * [expectedStepId] is the step the run was waiting for when this screen appeared, and it is
     * recorded only so he can see where in the event it happened. This call never touches a step,
     * never changes a threshold and never writes to a step's record: a screen that is no step is not
     * a miss against a step, and the two must not share a record.
     */
    fun noteUnknownScreen(
        context: Context,
        rowId: String,
        kind: String,
        screen: Bitmap,
        expectedStepId: String = "",
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (rowId.isBlank() || screen.width <= 0 || screen.height <= 0) return false
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val images = SharedStore.imagesDir(context).apply { mkdirs() }
        val target = File(images, "row-$rowId-unknown.png")
        val height = (screen.height.toLong() * UNKNOWN_WIDTH / screen.width).toInt().coerceAtLeast(1)
        val scaled = try {
            if (screen.width == UNKNOWN_WIDTH) {
                screen
            } else {
                Bitmap.createScaledBitmap(screen, UNKNOWN_WIDTH, height, true)
            }
        } catch (e: Throwable) {
            return false
        }
        val written = try {
            FileOutputStream(target).use { out -> scaled.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } catch (e: Throwable) {
            false
        } finally {
            if (scaled !== screen) scaled.recycle()
        }
        if (!written) {
            target.delete()
            return false
        }
        val at = System.currentTimeMillis()
        val stored = change(context, rowId, accountId, create = false) { doc ->
            doc.put(
                "unknownScreen",
                JSONObject()
                    .put("image", target.absolutePath)
                    .put("at", at)
                    .put("step", expectedStepId)
                    .put("kind", kind)
            )
            doc.put("updatedAt", at)
        }
        // A row that could not take the pointer keeps no picture either: a file nothing names is
        // the same defect as a pointer to a file that is not there.
        if (!stored) target.delete()
        return stored
    }

    /** The proposal this row is holding, or null when it has none. */
    fun unknownScreen(
        context: Context,
        rowId: String,
        accountId: String = AccountStore.active(context)
    ): UnknownScreen? {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return null
        val o = try {
            JSONObject(file.readText()).optJSONObject("unknownScreen")
        } catch (e: Exception) {
            null
        } ?: return null
        val image = o.optString("image")
        if (image.isBlank()) return null
        return UnknownScreen(
            image = image,
            at = o.optLong("at", 0L),
            expectedStepId = o.optString("step"),
            kind = o.optString("kind", KIND_PATH)
        )
    }

    /** Drops the proposal, and the picture with it. Used when he teaches from it or dismisses it. */
    fun clearUnknownScreen(
        context: Context,
        rowId: String,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val current = unknownScreen(context, rowId, accountId) ?: return true
        val cleared = change(context, rowId, accountId, create = false) { doc ->
            doc.remove("unknownScreen")
            doc.put("updatedAt", System.currentTimeMillis())
        }
        if (cleared) File(current.image).delete()
        return cleared
    }

    /**
     * Sets whether one step is required or optional, on the step itself.
     *
     * The runner has always read a step's fallback - retry, skip or stop - and nothing ever wrote
     * anything but retry, so every step was required and a step that never shows could end a run
     * that still had presses to make. This is the store half: the value lives on the step, a repair
     * leaves it alone, and a re-teach carries it (see CARRIED_KEYS).
     */
    fun setStepFallback(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        fallback: StepFallback,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val array = try {
            JSONObject(file.readText()).optJSONArray(kind)
        } catch (e: Exception) {
            null
        } ?: return false
        var found = false
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString("id") == stepId) {
                found = true
                break
            }
        }
        if (!found) return false
        val value = fallback.name.lowercase()
        val changed = change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            for (i in 0 until side.length()) {
                val o = side.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                o.put("fallback", value)
                doc.put("updatedAt", System.currentTimeMillis())
                return@change
            }
        }
        // He changed how the step behaves, so the next run is a rehearsal: the change is his, but
        // what the app does with it has not been watched yet.
        if (changed) runCatching { EventStore.markVerify(context, rowId) }
        return changed
    }

    /**
     * Writes the wait the app learned for one step, or clears it back to the taught timeout.
     *
     * One field, nothing else: no picture, no history, no id. It exists because the wait is the one thing a
     * repair pass may change on a step it did not touch, and the row's own writer is private to this file -
     * the alternative was a second copy of it in the caller, which is how two writers of one file start.
     */
    fun setStepWait(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        waitMs: Long,
        accountId: String = AccountStore.active(context),
        /**
         * Whether the number being written is on the base the run measures on now.
         *
         * No default, on purpose: every caller has to say which base its number is on, because the marker is what
         * makes the rebase pass safe to repeat - a row it wrote is skipped next time, a row it never reached is not,
         * and a number written without it is read as one from before the base moved and gets the pause added to it a
         * second time. The two callers today are the rebase pass and the learner, and both write from the tap base.
         */
        tapBase: Boolean
    ): Boolean {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        return change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            for (i in 0 until side.length()) {
                val o = side.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                if (waitMs > 0L) o.put("waitMs", waitMs) else o.remove("waitMs")
                if (tapBase) o.put("waitBase", com.fishbot.store.WaitRebase.MARK)
                doc.put("updatedAt", System.currentTimeMillis())
                return@change
            }
        }
    }

    /**
     * Records one look at one step: what it scored, whether it was found, and whether it was found
     * on the first frame it was looked at.
     *
     * One call is one visit to that step, not one frame. Bounded: the last [MAX_RECORDED_SCORES]
     * scores are kept and nothing else, because this is written into the row on every attempt.
     *
     * What counts as evidence is not decided here. [AdaptiveThreshold.fold] and
     * [AdaptiveThreshold.foldMiss] decide it, and they are the same two functions the runner judges a
     * step by - one implementation, so the number that decides whether a press is allowed cannot
     * drift from the number that is written down. This used to append whatever the engine passed,
     * including the -1 of a visit that never scored and the best placement of a whole-screen search
     * on a screen that was not this step's: five 0.90 hits beside five such visits made a median of
     * -0.05 and put a step that fails half its looks on the 0.70 floor.
     *
     * [score] is null (or negative, which is the engine's "nothing") for a visit that was never
     * scored: the attempt is counted and no evidence is added. [atTaughtPosition] says whether a
     * miss's best placement was where the step was taught; a miss away from there is the app looking
     * at something that is not this step, and it never moves the bar.
     */
    fun recordStepAttempt(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        score: Double?,
        hit: Boolean,
        firstTry: Boolean,
        atTaughtPosition: Boolean = false,
        runnerUp: Double = -1.0,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val evidence = score?.takeIf { !it.isNaN() && it >= 0.0 }?.coerceAtMost(1.0)
        var found = false
        val written = change(context, rowId, accountId, create = false) { doc ->
            val side = doc.optJSONArray(kind) ?: return@change
            for (i in 0 until side.length()) {
                val o = side.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                found = true
                val old = recordOf(o)
                val folded = if (hit) {
                    AdaptiveThreshold.fold(old, evidence, firstTry, runnerUp)
                } else {
                    AdaptiveThreshold.foldMiss(old, evidence, atTaughtPosition, runnerUp)
                }
                o.put("record", recordJson(folded))
                doc.put("updatedAt", System.currentTimeMillis())
                return@change
            }
        }
        return written && found
    }

    /** One step's record as the row stores it, in the words [recordOf] reads back. */
    private fun recordJson(record: StepRecord): JSONObject = JSONObject()
        .put("attempts", record.attempts)
        .put("hits", record.hits)
        .put("firstTry", record.firstTryHits)
        .put("best", record.bestScore)
        .put("fails", record.fails)
        .put("scores", JSONArray().also { array -> record.scores.forEach { array.put(it) } })

    /** One step's record, or null when it has never been looked at. */
    fun stepRecord(
        context: Context,
        rowId: String,
        kind: String,
        stepId: String,
        accountId: String = AccountStore.active(context)
    ): StepRecord? {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return null
        val array = try {
            JSONObject(file.readText()).optJSONArray(kind)
        } catch (e: Exception) {
            null
        } ?: return null
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            if (o.optString("id") == stepId) return if (o.has("record")) recordOf(o) else null
        }
        return null
    }

    /**
     * One step's record, read from the step itself, or null when it has none.
     *
     * The runner reads the same record to work out the threshold a step actually plays at, and anything
     * else that judges a score has to use that number rather than the configured one - otherwise a step
     * whose bar the app lowered is called fragile for scoring under a bar it no longer plays at.
     */
    fun recordFrom(step: JSONObject): StepRecord? =
        if (step.has("record")) recordOf(step) else null

    /** One step's record out of its JSON, zeroed when it has none. */
    private fun recordOf(o: JSONObject): StepRecord {
        val r = o.optJSONObject("record") ?: return StepRecord()
        val scores = r.optJSONArray("scores")
        val list = ArrayList<Double>(scores?.length() ?: 0)
        if (scores != null) {
            for (i in 0 until scores.length()) {
                val value = scores.optDouble(i, -1.0)
                // A score below zero is not a score. Older builds wrote -1 into the list for a visit
                // that never scored, and a sentinel like that in the evidence is exactly what drags a
                // median down: it is dropped here, so a legacy record heals on its next write instead
                // of carrying the sentinel for ever.
                if (value >= 0.0) list.add(value)
            }
        }
        return StepRecord(
            attempts = r.optInt("attempts", 0).coerceAtLeast(0),
            hits = r.optInt("hits", 0).coerceAtLeast(0),
            firstTryHits = r.optInt("firstTry", 0).coerceAtLeast(0),
            bestScore = r.optDouble("best", -1.0),
            fails = r.optInt("fails", 0).coerceAtLeast(0),
            scores = list.takeLast(MAX_RECORDED_SCORES)
        )
    }

    /** The steps this row already has, by id, for the keys a re-teach must not wipe. */
    private fun carriedSteps(
        context: Context,
        rowId: String,
        kind: String,
        accountId: String
    ): List<JSONObject> {
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return emptyList()
        val array = try {
            JSONObject(file.readText()).optJSONArray(kind)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val out = ArrayList<JSONObject>(array.length())
        for (i in 0 until array.length()) {
            out.add(array.optJSONObject(i) ?: continue)
        }
        return out
    }

    /**
     * The key of the control a taught step presses: its picture's hash and its action.
     *
     * Empty when the picture has no detail to hash - a flat crop cannot tell one control from
     * another, and a key that matches everything is worse than no key at all.
     */
    internal fun controlKey(crop: android.graphics.Bitmap?): String {
        val hash = StepLibrary.hash(crop)
        return if (hash == 0L) "" else java.lang.Long.toHexString(hash) + ":tap"
    }

    /**
     * Keeps the side that is about to be replaced, under its own previous slot.
     *
     * The slot holds the copy an undo would restore. The app has no undo yet: nothing reads it back,
     * and the row page where that button belongs is behind a door nothing reaches today. It is written
     * now because the copy has to exist before it can be restored, and because a teach is the only
     * moment the side it replaces is still in hand.
     *
     * Pure, so the rule can be asked without a teach, a crop or a phone: the caller passes the
     * document it is about to write and the document that is on disk now. Returns whether a slot was
     * written - an empty side is not history worth keeping, and a row that was never taught has none.
     */
    fun keepPrevious(target: JSONObject, before: JSONObject?, kind: String): Boolean {
        val old = before?.optJSONArray(kind) ?: return false
        if (old.length() == 0) return false
        target.put(previousSlot(kind), old)
        return true
    }

    /** The row's document as it is on disk now, for the parts a parsed row does not carry. */
    private fun rawDocument(context: Context, rowId: String, accountId: String): JSONObject? =
        try {
            val file = rowFile(context, rowId, accountId)
            if (file.isFile) JSONObject(file.readText()) else null
        } catch (e: Exception) {
            null
        }

    fun saveSteps(
        context: Context,
        rowId: String,
        name: String,
        kind: String,
        steps: List<EventRecorder.Step>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (steps.isEmpty()) return false
        val images = SharedStore.imagesDir(context).apply { mkdirs() }
        // The steps this row already has, before anything is overwritten: by the control they
        // press, and by the id of the slot they sat in.
        val old = carriedSteps(context, rowId, kind, accountId)
        val byControl = HashMap<String, MutableList<JSONObject>>(old.size)
        val byId = HashMap<String, JSONObject>(old.size)
        for (o in old) {
            val control = o.optString(CONTROL)
            if (control.isNotBlank()) byControl.getOrPut(control) { ArrayList(1) }.add(o)
            val id = o.optString("id")
            if (id.isNotBlank()) byId[id] = o
        }
        // A row taught before the control was written has no picture to compare. Its measurements
        // stay behind - they were taken of a picture the step in that slot may not be any more -
        // and only the one thing he set himself travels, by slot.
        val legacy = old.isNotEmpty() && old.none { it.optString(CONTROL).isNotBlank() }
        val array = JSONArray()
        var written = 0
        for ((i, step) in steps.withIndex()) {
            val crop = step.crop
            var image = ""
            var maskPath = ""
            if (crop != null) {
                val file = File(images, "row-$rowId-$kind-$i.png")
                try {
                    FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    image = file.absolutePath
                } catch (e: Exception) {
                    // A picture that cannot be written leaves a step pointing at a file that is not
                    // there, so this press is dropped rather than stored broken.
                    continue
                }
                // The mask the matcher must ignore, beside the picture and never inside it.
                val mask = step.mask
                if (mask != null) {
                    val maskFile = File(images, "row-$rowId-$kind-$i.mask.png")
                    val ok = runCatching {
                        FileOutputStream(maskFile).use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }.isSuccess
                    if (ok) maskPath = maskFile.absolutePath
                }
                written++
            }
            val fresh = JSONObject()
                .put("id", "$kind-$i")
                // Empty when capture was refused for that press. The press is kept rather than
                // dropped: the runner already passes over a step it cannot see, so dropping it
                // gained nothing except a path that looked complete and a step count that did not
                // match what he pressed - and a step with no picture is now the one he repairs in
                // one press, from the row, without re-teaching the event.
                .put("image", image)
                .put("draft", crop == null)
                // The last step keeps its real action. It used to be written as "finished",
                // which the runner reads as «seen it, end the event» with no tap - so the last
                // thing he pressed was never pressed by the bot.
                .put("action", "tap")
                .put("repeat", step.taps > 1)
                // The rhythm he taught, not one number for every step: a step behind a slow load
                // gets the time it needs, and a step he pressed straight away does not sit for
                // fifteen seconds when the screen is wrong.
                .put("waitedMs", step.waitedMs)
                // The two numbers the step's page prints, written where the event writer (EventRecorder) and
                // the library writer (StepLibrary) already write them and this one did not: readStep asks for
                // both and EventDetailPage prints both, so every row step read zero for each and neither
                // sentence could ever appear on a row he taught. 72744768 fixed the reader half of exactly
                // this symptom; the writer is the other half.
                //
                // And the only way either number reached a row before this was CARRIED_KEYS, which copies
                // them from the previous step of the same control on a re-teach - the one case the comment
                // above that list forbids, because the old answer is a claim about a picture that no longer
                // exists. Both keys are out of that list now.
                .put("cropAgeMs", step.cropAgeMs)
                .put("stableGapMs", step.stableGapMs)
                .put("stableNear", step.stableNear.toDouble())
                .put("timeoutMs", timeoutFor(step.waitedMs))
                // A step that cannot be seen must not stop the run it is part of: the loader already
                // understands "skip", so that is what an empty step is written as.
                .put("fallback", if (crop == null) "skip" else "retry")
                // What the press is expected to do: the same default the event writer fills in, marked
                // the same way, because a teach cannot know whether a press repaints its own control.
                .put("effect", com.fishbot.record.StepEffect.CHANGED_WORD)
                .put("effectDefault", true)
                .put("stable", step.stable.toDouble())
                .put("fragile", crop == null || step.fragile)
                .put(
                    "anchor",
                    if (crop == null && step.anchorNote.isBlank()) "مفيش صورة للخطوة — بدّلها"
                    else step.anchorNote
                )
                // Where he pressed, and how well the crop found itself on its own frame: the
                // position is what a later run can check a tap against, and the proof is what
                // separates a bad teach from a screen that changed.
                .put("x", step.pressX.toDouble())
                .put("y", step.pressY.toDouble())
                // Where inside the picture he pressed. Without it a run presses the centre of the
                // match, which on a control that moved is not where his finger was.
                .put("pressFx", step.pressFx.toDouble())
                .put("pressFy", step.pressFy.toDouble())
                .put("label", step.label)
                // The screen the step was taught on, as a signature: what tells a failure on this
                // step's own screen from a failure on a screen that is not this step's at all.
                .put("screen", step.screen)
                // Fractions of the frame the step was taught on, never pixels; 0 is "no prior".
                // readStep has always taken matchX/matchY and nothing ever wrote them.
                .put("matchX", step.matchFx.toDouble())
                .put("matchY", step.matchFy.toDouble())
                // The capture size the step was taught at, in its own pixels; 0 is "not measured",
                // which is every step taught before this and keeps today's search.
                .put("fw", step.frameW)
                .put("fh", step.frameH)
                .put("proof", step.proofScore)
                .put("proofRunnerUp", step.proofRunnerUp)
                .put("mask", maskPath)
            // A block that repeats: the run plays from this step to the one marked loopEnd, again
            // and again, until the control is gone or the mode's limit is reached.
            if (step.loopTimes > 1) {
                fresh.put(
                    "loopStart",
                    JSONObject()
                        .put("times", step.loopTimes)
                        .put("stopWhen", com.fishbot.record.SWEEP_CONTROL_GONE)
                )
            }
            if (step.loopEnd) fresh.put("loopEnd", true)
            // What he set on this step, and what it has held up like, travels with the control it
            // was measured on - not with the slot it happened to sit in. A control that moved keeps
            // its learning, one that was inserted brings nothing, and one whose picture changed
            // starts clean instead of inheriting a bar it was never measured against.
            val control = controlKey(crop)
            if (control.isNotBlank()) fresh.put(CONTROL, control)
            val same = if (control.isNotBlank()) byControl[control]?.firstOrNull() else null
            // The bar this step had before this teach: the old step's own number when the control carried, or the
            // step in this slot when it did not, or `-` when there was no old step at all.
            val oldBar = (same ?: byId["$kind-$i"])?.optDouble("threshold", -1.0) ?: -1.0
            if (same != null) {
                // One old step is inherited once only, or two new steps would share one history.
                byControl[control]?.remove(same)
                for (key in CARRIED_KEYS) if (same.has(key)) fresh.put(key, same.get(key))
                // The bar belongs to the picture, not to the step, and it is not on the carried list for that
                // reason: every raise it earned was measured on the crop this step no longer shows. It goes back to
                // the number he taught - MatchThreshold.STEP, which is where a row step starts, because nothing
                // stores a per-step taught threshold - and ThresholdPolicy is the one place that says so.
                com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                    from = same.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP),
                    taught = com.fishbot.record.MatchThreshold.STEP
                )?.let { fresh.put("threshold", it.to) }
                // The control's history comes with it; the old picture's scores do not, because the scores are what
                // lowers the bar and this step now shows a different crop. Written back as a copy - the record in
                // `fresh` is the same instance as the old step's.
                (fresh.opt("record") as? JSONObject)?.let {
                    fresh.put("record", StepCarry.recordForNewPicture(it))
                }
            } else if (legacy) {
                // No picture to compare: only his own decision travels, and only by slot - and his own
                // decision is two things now: which way to fall back, and how long to wait. A row taught
                // before the timeout control existed can still carry one, because the dialog is offered
                // on any step.
                byId["$kind-$i"]?.let { slot ->
                    if (slot.has("fallback")) fresh.put("fallback", slot.get("fallback"))
                    if (slot.has("timeoutOverrideMs")) fresh.put("timeoutOverrideMs", slot.get("timeoutOverrideMs"))
                }
            }
            // The teach itself, as a line: the file could not state one, so a bar rising and a step missing had
            // nothing between them and the query could only report a coincidence. from and threshold here are the
            // answer - equal means the carry kept the raise, different means the bar went back to the taught number.
            val taughtBar = fresh.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP)
            if (com.fishbot.record.RunLedger.barMoved(oldBar, taughtBar)) {
                com.fishbot.record.RunLedger.teach(
                    context, System.currentTimeMillis(), rowId, accountId, "$kind-$i",
                    threshold = taughtBar,
                    controlKept = same != null,
                    from = oldBar
                )
            }
            // Whatever the old step in this slot said, a step with no picture is optional: there is
            // nothing for the bot to look for, so it can only be passed over.
            if (crop == null) fresh.put("fallback", "skip")
            array.put(fresh)
        }
        if (written == 0) return false
        val current = get(context, rowId, accountId)
        // Only the side he just taught is named here. The other side is left out of the document
        // entirely, and write() keeps every key this call does not name, so teaching one side
        // carries the other one - with each of its steps' own notes - exactly as it was stored.
        val json = JSONObject()
            .put("id", rowId)
            .put("name", name.ifBlank { current?.name ?: rowId })
            .put("updatedAt", System.currentTimeMillis())
            // Teaching switches the row on - he asked for every event to be connected to the auto
            // bot - unless he turned this one off himself, which is the one case worth keeping.
            .put("autoPlay", if (current?.autoPlayChosen == true) current.autoPlay else true)
            .put(if (kind == KIND_PATH) "path" else "play", array)
        // The side he just replaced is kept in the row's own previous slot before this document is
        // written - the copy an undo will restore once the row page has a door, not one the app can
        // use today. Read from the file rather than from the parsed row: the parse is what the caller
        // asked for, and this needs the array the sweep is about to stop seeing.
        keepPrevious(json, rawDocument(context, rowId, accountId), kind)
        val saved = write(context, rowId, json, accountId)
        // A fresh teach is the fix for a benched row, so it clears the streak and puts it back in play.
        if (saved) EventStore.clearBench(context, rowId)
        // And the steps it shares with the rows he taught before become references instead of
        // second copies. Best effort: a row that stays as taught is still a correct row.
        if (saved) runCatching { StepLibrary.adopt(context) }
        // A re-teach that comes back with fewer steps leaves the old tail's pictures behind, and a
        // step that lost its mask leaves the mask. Nothing names them any more, so they go.
        if (saved) runCatching { RowPictures.sweep(context, rowId, kind, accountId) }
        return saved
    }

    fun setAutoPlay(context: Context, rowId: String, on: Boolean, accountId: String = AccountStore.active(context)): Boolean {
        val current = get(context, rowId, accountId) ?: return false
        // Turning it on before the row has steps inside would not play anything, so the request is
        // refused here and nothing is written - not the value and not the marker. The screen says
        // the same thing and leaves the switch alone. Writing it anyway recorded a tap that never
        // took effect as a decision he made, and because a decision survives a teach, the row then
        // stayed off for ever: he would go and teach the play side and it would still never play.
        if (on && !current.playTaught) return false
        return change(context, rowId, accountId, create = false) { json ->
            json.put("autoPlay", on)
            // A decision he made and the app honoured, so a later teach does not switch it back on.
            json.put("autoPlayChosen", true)
        }
    }

    /** Renames a row, and creates it when it does not exist yet: a new row starts with its name. */
    fun rename(context: Context, rowId: String, name: String, accountId: String = AccountStore.active(context)): Boolean {
        // One name, one row: the run finds a row by matching its name on the screen, and the shared
        // catalogue is keyed by it. Both callers today are the new-row path and both already refuse a
        // name that exists, so this cannot fire on either - it is here so a caller that renames a row
        // later cannot create the duplicate those two were written to avoid.
        if (list(context, accountId).any { it.id != rowId && RowNames.same(it.name, name) }) return false
        val now = System.currentTimeMillis()
        val changed = change(context, rowId, accountId, create = true) { json ->
            json.put("id", rowId)
            json.put("name", name)
            json.put("updatedAt", now)
            if (!json.has("autoPlay")) json.put("autoPlay", true)
            if (!json.has("path")) json.put("path", JSONArray())
            if (!json.has("play")) json.put("play", JSONArray())
        }
        // The shared catalogue keys its entry by the name the event was taught under, so an entry
        // left behind under the old name is the same event listed twice. The row's own rename has
        // already landed either way: a catalogue that cannot be moved is not a reason to undo it.
        if (changed) runCatching { GlobalEvents.rename(context, rowId, name) }
        return changed
    }

    /**
     * Puts a new name at the front of a row's names and makes it the one the list shows.
     *
     * The same event comes back under a new seasonal name with the same steps. He said the newest
     * name shows first and the old one stays, so this adds a label and changes nothing else: the
     * steps, the stats and the file stay exactly where they are.
     */
    fun addName(context: Context, rowId: String, name: String, accountId: String = AccountStore.active(context)): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        val now = System.currentTimeMillis()
        val changed = change(context, rowId, accountId, create = false) { json ->
            val kept = ArrayList<String>()
            kept.add(clean)
            for (existing in names(json.optJSONArray("names"))) {
                if (existing != clean) kept.add(existing)
            }
            val current = json.optString("name").trim()
            if (current.isNotBlank() && kept.none { it == current }) kept.add(current)
            val array = JSONArray()
            kept.forEach { array.put(it) }
            json.put("names", array)
            json.put("name", clean)
            json.put("updatedAt", now)
        }
        // Same reason as rename: the name is the catalogue's key, so the newest name has to be the
        // one the shared entry is filed under.
        if (changed) runCatching { GlobalEvents.rename(context, rowId, clean) }
        return changed
    }

    /**
     * The row this side is the same event as, or null when it is not the same as anything.
     *
     * Exact on purpose: the signature has to match whole, the row has to have steps on that side,
     * and a row already marked as the same event as another is not offered again. Two rows that
     * match means the comparison is not telling them apart, so nothing is returned at all.
     */
    fun findByShape(
        context: Context,
        rowId: String,
        side: String,
        steps: List<FlowStep>,
        accountId: String = AccountStore.active(context)
    ): String? {
        val shape = EventShape.of(steps) ?: return null
        val matches = ArrayList<String>(1)
        for (row in list(context, accountId)) {
            if (row.id == rowId) continue
            val other = if (side == KIND_PATH) row.path else row.play
            if (other.isEmpty()) continue
            if (EventShape.of(other) != shape) continue
            matches.add(row.id)
            if (matches.size > 1) return null
        }
        return matches.firstOrNull()
    }

    /**
     * Accepts a failed step's candidate as that step's own picture.
     *
     * The press is about the row in front of him, so it changes that row and nothing else. A step
     * that was borrowing a shared library entry stops borrowing: the candidate becomes the row's
     * own picture and the `ref` is dropped, because accepting a picture for every event that
     * borrows the same entry is a different decision and has to be made as one.
     *
     * Everything the step carries about how it behaves - where he pressed, how well it scored, how
     * well it has held up - is left exactly as it is. Only the picture and the borrowing change.
     *
     * It is all or nothing. The picture is written to a temporary file first and moved into place
     * only after the row file has taken the change, so a failure partway leaves the row with the
     * picture it had rather than a step pointing at a picture that is not there.
     *
     * [keepBorrow] is the one decision the card puts in front of him. True (the default) corrects
     * the shared entry, so every row that borrows it is fixed at once; false corrects this row only
     * and drops the borrow, which is the path a step with no ref takes anyway. The flag exists so
     * that "this row only" is something the caller says on purpose instead of something that
     * happens because a step had no ref.
     */
    fun acceptCandidate(
        context: Context,
        rowId: String,
        stepId: String,
        candidate: File,
        accountId: String = AccountStore.active(context),
        keepBorrow: Boolean = true
    ): Boolean {
        if (!candidate.isFile || candidate.length() == 0L) return false
        val file = rowFile(context, rowId, accountId)
        if (!file.isFile) return false
        val json = try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            return false
        }
        // Which side and which step, found by the step's own id: the id is what the runner and the
        // candidate both carry, and a row that was re-taught since keeps its ids in step.
        var kind: String? = null
        var index = -1
        for (side in listOf(KIND_PATH, KIND_PLAY)) {
            val array = json.optJSONArray(side) ?: continue
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                if (o.optString("id") != stepId) continue
                kind = side
                index = i
                break
            }
            if (kind != null) break
        }
        if (kind == null || index < 0) return false
        // A step that borrows a shared entry is corrected where every row that borrows it reads:
        // the entry keeps its id and takes the new picture, so one reskin of a shared control is
        // one repair instead of one per event. Dropping the borrow here would fix this row and
        // leave every other row that shares the step matching the old picture.
        val borrowed = json.optJSONArray(kind)?.optJSONObject(index)?.optString("ref").orEmpty()
        if (keepBorrow && borrowed.isNotBlank() && StepLibrary.get(context, borrowed) != null) {
            val repaired = StepLibrary.repair(context, borrowed, candidate) ?: return false
            return change(context, rowId, accountId, create = false) { doc ->
                val array = doc.optJSONArray(kind) ?: return@change
                val o = array.optJSONObject(index) ?: return@change
                // The row keeps its ref; its own copy of the picture is now the corrected one, so
                // a library entry that is lost later still falls back to the right picture.
                o.put("image", repaired.image)
                // And the bar goes with the picture it was measured on. This branch cleared the scores and the
                // record and left the threshold, so a bar a run raised for the old crop survived a corrected
                // picture and the step then cleared at the old bar while the new crop sat under it by the margin.
                com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                    from = o.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP),
                    taught = com.fishbot.record.MatchThreshold.STEP
                )?.let { o.put("threshold", it.to) }
                // The picture is not the one these numbers were measured on: a step accepted on a
                // new screen starts clean, exactly as a step repaired by hand does.
                o.remove("fragile")
                // This path has a file and no crop, so nothing was measured on the new picture: the old numbers
                // must not survive to be read as if they were. -1 is the writer's sentinel for "no reading", and
                // storedFragile reads it as not measured rather than as a share of zero.
                o.put("stable", -1.0)
                o.put("stableNear", -1.0)
                o.remove("anchor")
                o.remove("seen")
                o.remove("record")
                // The key that names the control is minted from the picture, and this path has a
                // file rather than a crop to mint it from: a key left naming the old picture would
                // hand the next re-teach the learning of a control this step no longer is.
                // And the record goes with it, because history follows the control: with no key there is nothing to
                // hang the scores on, and keeping them would hand them to whatever control the next teach mints.
                o.remove("control")
                // And the mask, which belongs to the picture it was cut with. Left in place it is
                // either a size that no longer matches - dropped in silence, so the step is compared
                // with no mask at all - or a region that was still on another screen, which then
                // hides the part of this picture that matters.
                o.remove("mask")
                doc.put("updatedAt", System.currentTimeMillis())
            }
        }
        val images = SharedStore.imagesDir(context).apply { mkdirs() }
        val target = File(images, "row-$rowId-$kind-$index.png")
        val temp = File(images, "row-$rowId-$kind-$index.new")
        val copied = try {
            candidate.inputStream().use { input -> temp.outputStream().use { out -> input.copyTo(out) } }
            temp.length() > 0L
        } catch (e: Exception) {
            false
        }
        if (!copied) {
            temp.delete()
            return false
        }
        // The picture goes into place BEFORE the row names it. The other order wrote the row first
        // and renamed after, so a rename that failed left the row naming a file that was not there -
        // and since a step with no picture stops the run with STEP_NO_PICTURE and blames the event,
        // a repair he made left the row worse than it was.
        //
        // The old picture is kept aside for the length of the write: the two share a path, so a row
        // write that fails has to put the old one back rather than leave the new picture under a
        // step whose numbers describe the old one.
        val backup = File(target.absolutePath + ".prev")
        val hadOld = target.isFile
        if (hadOld) {
            runCatching { target.copyTo(backup, overwrite = true) }
            if (!backup.isFile) {
                temp.delete()
                return false
            }
        }
        if (!temp.renameTo(target)) {
            backup.delete()
            temp.delete()
            return false
        }
        val changed = change(context, rowId, accountId, create = false) { doc ->
            val array = doc.optJSONArray(kind) ?: return@change
            val o = array.optJSONObject(index) ?: return@change
            // The row stops borrowing: what he accepted is this row's own picture from now on.
            o.remove("ref")
            o.put("image", target.absolutePath)
            // The same rule as the library branch above, and for the same reason: the bar belongs to the picture,
            // and this one has never been looked for.
            com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                from = o.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP),
                taught = com.fishbot.record.MatchThreshold.STEP
            )?.let { o.put("threshold", it.to) }
            // What the old picture was called about is not true of this one, and it has not been
            // scored: a candidate accepted on a new screen starts clean, exactly as a step repaired
            // by hand does. Left in place, the bar measured on the old screen followed the step to
            // the new one, which is the one thing this repair is for.
            o.remove("fragile")
            // No crop here either: the numbers measured on the old picture go with it, and -1 is the sentinel
            // that says no reading exists, not a share of zero.
            o.put("stable", -1.0)
            o.put("stableNear", -1.0)
            o.remove("anchor")
            o.remove("seen")
            o.remove("record")
            // And the key that names the control goes with the picture it was minted from; this path
            // has a file, not a crop, so the next teach mints it again from what is really there.
            // The record goes with it, because history follows the control: no key, nothing to hang the scores on.
            o.remove("control")
            // The mask goes with the picture too: it was cut from the old one, and a mask whose size
            // does not match is dropped in silence - the step is then compared with no mask, which
            // is the one thing a mask exists to prevent.
            o.remove("mask")
            doc.put("updatedAt", System.currentTimeMillis())
        }
        if (!changed) {
            // The row was not written, so it still names the step it had: the picture at that path
            // has to be the one that step was measured on.
            if (hadOld && backup.isFile) {
                runCatching { backup.copyTo(target, overwrite = true) }
            } else {
                target.delete()
            }
            backup.delete()
            return false
        }
        backup.delete()
        return true
    }

    /** Removes one taught side of a row, leaving the other as it was. */
    fun clear(context: Context, rowId: String, side: String, accountId: String = AccountStore.active(context)): Boolean {
        val now = System.currentTimeMillis()
        val cleared = change(context, rowId, accountId, create = false) { json ->
            json.put("updatedAt", now)
            // Clearing a side is a rewrite like any other: what was there goes to the previous slot
            // rather than nowhere, and its pictures stay named. Nothing restores it yet - there is no
            // undo until the row page has a door - so this is the copy that undo will read, not a
            // restore he can use today.
            keepPrevious(json, json, side)
            if (side == KIND_PATH) json.put("path", JSONArray()) else json.put("play", JSONArray())
            // Nothing is written about the switch here any more: with no steps inside there is
            // nothing to play either way, and writing "off" would read as a decision he made.
        }
        // Nothing in the row names that side's pictures any more; an undo file still does, and the
        // sweep leaves those alone.
        if (cleared) runCatching { RowPictures.sweep(context, rowId, side, accountId) }
        return cleared
    }

    /**
     * Changes a row where it sits, instead of rebuilding it from a parsed copy.
     *
     * A rename used to build a fresh document out of what the parse carried and write that over the
     * row. Anything the parse did not carry - the steps, their notes, the run's stats - was written
     * back empty, which is how renaming an event emptied it. A name change now changes the name.
     *
     * The change is applied to the file as it is at that moment, under that file's lock, and to both
     * copies of the row when both exist, so the shared copy and the account copy never disagree.
     */
    private fun change(
        context: Context,
        rowId: String,
        accountId: String,
        create: Boolean,
        edit: (JSONObject) -> Unit
    ): Boolean {
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        val own = File(dir(context, accountId), "$rowId.json")
        val targets = ArrayList<File>(2)
        if (shared.isFile) targets.add(shared)
        if (own.isFile && own.absolutePath != shared.absolutePath) targets.add(own)
        if (targets.isEmpty()) {
            // Only in the catalogue: copy it into the shared window folder and edit that copy. In place would
            // edit an entry every account reads - a step change on one account moving the other account's row -
            // and copy-on-write also puts the row where EventStore.file looks first, so the stats and the live
            // file agree from then on.
            val catalogue = File(GlobalEvents.dir(context), "$rowId.json")
            if (RowHome.needsCopyOnWrite(shared.isFile, own.isFile, catalogue.isFile)) {
                val into = File(SharedStore.windowDir(context), "$rowId.json")
                if (!into.isFile && !into.copyFileAtomic(catalogue)) return false
                return into.updateJsonAtomic(edit)
            }
            if (!create) return false
            val fresh = JSONObject()
                .put("id", rowId)
                .put("path", JSONArray())
                .put("play", JSONArray())
            edit(fresh)
            return write(context, rowId, fresh, accountId)
        }
        var ok = false
        for (file in targets) {
            if (file.updateJsonAtomic(edit)) ok = true
        }
        return ok
    }

    /**
     * Deletes the row everywhere it lives. Removing only the account copy left the shared one in
     * place, and since the list reads the shared folder first the row came straight back.
     */
    fun remove(context: Context, rowId: String, accountId: String = AccountStore.active(context)): Boolean {
        val row = get(context, rowId, accountId)
        val own = File(dir(context, accountId), "$rowId.json")
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        var allGone = (!own.isFile || own.delete()) && (!shared.isFile || shared.delete())
        // And the shared catalogue, which keeps its own copy keyed by the event's name: left behind,
        // the row came back as a name with no steps the next time the list was opened.
        val key = row?.name?.let { ScreenFingerprint.normalise(it) }
        for (file in GlobalEvents.files(context)) {
            val json = try {
                JSONObject(file.readText())
            } catch (e: Exception) {
                null
            } ?: continue
            val same = json.optString("id") == rowId ||
                (key != null && key.isNotBlank() && ScreenFingerprint.normalise(json.optString("name")) == key)
            if (!same) continue
            if (!file.delete() && file.isFile) allGone = false
        }
        // The row is gone, so its pictures are named only by undo files now: those stay, the rest go.
        if (allGone) runCatching { RowPictures.forget(context, rowId, accountId) }
        return allGone
    }

    /** A row that is not on the screen today is simply not there; the app says so and moves on. */
    fun available(context: Context, rowId: String, accountId: String = AccountStore.active(context)): Boolean {
        val row = get(context, rowId, accountId) ?: return false
        // The entry is the first step with a picture, not the first step: taking index 0 including a blank
        // one answered "not available" about a row whose entry picture is right there at index 1.
        val at = entryIndexOf(row.path.map { it.image.orEmpty() })
        val entry = row.path.getOrNull(at)?.image ?: return false
        return FlowLoader.exists(context, entry)
    }

    /**
     * Which step of a path the row is recognised by: the first one with a picture, or 0 when none has.
     *
     * The same rule [forcedPathEvent] builds the entry from and the runner asks
     * [com.fishbot.record.EntryAbsence.entryIndex] about, in the one shape a row's steps can be read in
     * here - the file's own JSON, or the parsed list. Kept as one function so the two readers that decide
     * what may be dropped and what is available cannot drift from what the run recognises.
     */
    internal fun entryIndexOf(images: List<String>): Int =
        com.fishbot.record.EntryAbsence.entryIndexOfImages(images)

    /**
     * Whether the run will pass over the step at [index]: never the entry, never the last one.
     *
     * The page's answer and the runner's answer have to be the same one - a dialog that offers
     * «يعدّيها ويكمّل» on a step the run refuses to skip is a control that cannot work. Read as "index
     * above zero", it did exactly that on a row whose first press had no frame, and hid the option on the
     * draft that never plays.
     */
    internal fun skippableAt(images: List<String>, index: Int): Boolean =
        index >= 0 && index < images.size - 1 && index != entryIndexOf(images)

    /**
     * One row file, read on its own.
     *
     * A row that will not read used to take the list with it: the parse was caught but everything
     * built from it was not, so a half-written or corrupt row threw out of list() and the caller
     * saw a failure instead of the rows he taught. A bad row is one row - it is skipped and named
     * in the log, and every good row still loads. The folder itself is not caught here on purpose:
     * a folder that cannot be listed is not one bad row, and the run has to stop for it.
     */
    private fun read(context: Context, file: File, id: String): EventRow? {
        if (!file.isFile) return null
        val json = try {
            JSONObject(file.readText())
        } catch (e: Throwable) {
            reportUnreadableRow(context, file, e)
            return null
        }
        return try {
            rowBuildHook?.invoke(file)
            row(json, context, id)
        } catch (e: Throwable) {
            reportUnreadableRow(context, file, e)
            null
        }
    }

    /**
     * Called just before a parsed row is built, and null in every build.
     *
     * It exists so a test can make one row fail while it is being built - the real case is a picture
     * that will not decode inside a step - and prove the fault stays with that row instead of
     * emptying the list. Nothing in the app sets it.
     */
    @Volatile
    internal var rowBuildHook: ((File) -> Unit)? = null

    /**
     * The hub block on a row, or null when there is none.
     *
     * Null is the whole answer for a row without one, and it is also the answer for a block that is
     * missing its width or a rect: half a block is a rect with no scale, and a rect used at the wrong
     * size points at another entry. A block that cannot be used is not a block.
     *
     * Public because the parse is the thing worth proving - a stored block read back whole, and a
     * row without one read as null - and that can be tested without a file.
     */
    fun hub(o: JSONObject?): HubBlock? {
        if (o == null) return null
        val width = o.optInt("width", 0)
        if (width <= 0) return null
        val column = rect(o.optJSONObject("column")) ?: return null
        val entry = rect(o.optJSONObject("rect")) ?: return null
        if (entry.width <= 0 || entry.height <= 0 || column.width <= 0) return null
        return HubBlock(
            title = o.optString("title", ""),
            tab = o.optString("tab", ""),
            entry = o.optString("entry", ""),
            column = column,
            rect = entry,
            dot = o.optBoolean("dot", false),
            width = width,
            taughtAt = o.optLong("taughtAt", 0L)
        )
    }

    /** One rect, or null when any of its four numbers is missing. */
    fun rect(o: JSONObject?): HubRect? {
        if (o == null) return null
        if (!o.has("left") || !o.has("top") || !o.has("right") || !o.has("bottom")) return null
        return HubRect(
            left = o.optInt("left"),
            top = o.optInt("top"),
            right = o.optInt("right"),
            bottom = o.optInt("bottom")
        )
    }

    /** The block as it is stored: every rect in the pixels of the width it was measured at. */
    private fun HubBlock.toJson(): JSONObject = JSONObject()
        .put("title", title)
        .put("tab", tab)
        .put("entry", entry)
        .put("column", column.toJson())
        .put("rect", rect.toJson())
        .put("dot", dot)
        .put("width", width)
        .put("taughtAt", taughtAt)

    private fun HubRect.toJson(): JSONObject = JSONObject()
        .put("left", left)
        .put("top", top)
        .put("right", right)
        .put("bottom", bottom)

    /** Stores where this row sits in its hub window. Safe to call twice: the last one wins. */
    fun setHub(
        context: Context,
        rowId: String,
        block: HubBlock,
        accountId: String = AccountStore.active(context)
    ): Boolean = change(context, rowId, accountId, create = false) { doc ->
        doc.put("hub", block.toJson())
        doc.put("updatedAt", System.currentTimeMillis())
    }

    /** Drops the block. A row with none behaves exactly as it did before there was one. */
    fun clearHub(
        context: Context,
        rowId: String,
        accountId: String = AccountStore.active(context)
    ): Boolean = change(context, rowId, accountId, create = false) { doc ->
        doc.remove("hub")
        doc.put("updatedAt", System.currentTimeMillis())
    }

    /** The row a parsed file describes, built apart so a fault while building is caught per row. */
    private fun row(json: JSONObject, context: Context, id: String): EventRow {
        // The last run, if the event's file has one. A row that never ran has none, and a run that
        // was recorded before this existed has none either - both read as zero, which is honest.
        val last = EventStore.lastRunOf(json)
        return EventRow(
            id = json.optString("id", id),
            name = json.optString("name", id),
            names = names(json.optJSONArray("names")),
            path = steps(context, json.optJSONArray("path")),
            play = steps(context, json.optJSONArray("play")),
            autoPlayChosen = json.optBoolean("autoPlayChosen", false),
            // A value nobody chose is not a decision: rows taught before this existed carry
            // autoPlay=false because the old code wrote the default, and they are on now.
            autoPlay = if (json.optBoolean("autoPlayChosen", false)) json.optBoolean("autoPlay", true) else true,
            pathNotes = notes(json.optJSONArray("path")),
            playNotes = notes(json.optJSONArray("play")),
            updatedAt = json.optLong("updatedAt", 0L),
            stopNote = stopNote(json),
            // The date the stop note was written, from the key the run already writes beside the
            // reason. Absent on a row that never stopped and on one written before this existed.
            reviewedAt = json.optLong("reviewedAt", EventRow.NOT_KNOWN),
            drainedFrame = json.optString("drainedFrame").takeIf { it.isNotBlank() },
            // The same clamps a mode's block goes through, so a hand edit cannot make a row farm for a night.
            runs = ModeCatalogue.runsRule(json.optJSONObject("runs")),
            hub = hub(json.optJSONObject("hub")),
            // Two sources for one field, in this order: the stats the store writes on every run,
            // then the LastRun object when there is one. Nothing constructs LastRun yet, so reading
            // it alone made "never ran" the permanent state of every row he owns - the stats time is
            // the one that is actually written today.
            lastRunAt = (json.optJSONObject("stats")?.optLong("lastRunAt", 0L) ?: 0L).takeIf { it > 0L }
                ?: (last?.at ?: 0L),
            lastRunMs = last?.ms ?: 0L,
            lastRunAway = last?.away ?: 0L,
            lastRunTeach = last?.teach ?: 0L,
            lastRunDone = last?.done ?: 0,
            lastRunOf = last?.of ?: 0,
            lastRunTries = last?.tries ?: 0,
            lastRunFirst = last?.first ?: 0,
            lastRunSkipped = last?.skipped ?: 0,
            lastRunUnconfirmed = last?.unconfirmed ?: false,
            lastRunWhy = last?.why.orEmpty(),
            interruptedAt = json.optJSONObject("interrupted")?.optLong("at", 0L) ?: 0L,
            interruptedStep = json.optJSONObject("interrupted")?.optInt("step", 0) ?: 0,
            interruptedNote = json.optJSONObject("interrupted")?.optString("note").orEmpty()
        )
    }

    /** Whether this row is benched. A stats read that fails does not take the row with it. */
    private fun isBenched(context: Context, file: File, id: String): Boolean = try {
        EventStore.isBenched(context, id)
    } catch (e: Throwable) {
        reportUnreadableRow(context, file, e)
        false
    }

    /**
     * Names a row that would not read, once per version of the file.
     *
     * Once, because the list is read on the caller's background thread and can be read often: a row
     * that stays broken must not write a line every time. A file that changes and still fails is a
     * new version and is reported again, so a row that keeps being written badly stays visible.
     */
    private fun reportUnreadableRow(context: Context, file: File, e: Throwable) {
        if (!reportedRows.add(file.name + "@" + file.lastModified() + ":" + file.length())) return
        SafetyLog.write(
            context,
            "row skipped: ${file.name} would not read: ${e.javaClass.simpleName}: ${e.message}"
        )
    }

    /** Rows already reported, so a row that stays broken says so once. */
    private val reportedRows: MutableSet<String> =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /**
     * The last stop, as one line: which step it stopped at, and why.
     *
     * The reason is already a finished line - what happened, then what to do - so the step is set
     * apart with a colon rather than a second dash. A stop the app caused never reaches here: those
     * runs do not bench the event, and a row is not blamed for them.
     */
    private fun stopNote(json: JSONObject): String {
        if (json.optString("state") != EventStore.REVIEW) return ""
        val reason = json.optString("reviewReason")
        if (reason.isBlank()) return ""
        val step = json.optInt("reviewAtStep", 0)
        val steps = json.optInt("reviewOfSteps", 0)
        return if (step > 0 && steps > 0) "وقفت عند الخطوة $step من $steps: $reason" else reason
    }

    /**
     * Writes the row, keeping everything the file already said that this call is not changing.
     *
     * A row carries more than its steps: how it has run, whether it is under review, why it last
     * stopped. Those are written by EventStore, not here, and rebuilding the object from a fixed
     * set of fields quietly deleted them every time a name, a switch or one side was saved.
     *
     * The read that keeps them happens inside the same lock as the write. It used to read the file,
     * merge in memory, and then write the result: anything EventStore wrote between those two steps
     * - a success note, a failure count, a bench decision - was read before it landed and written
     * away after it. Losing a note is smaller than losing a step, but the bench circuit breaker
     * counts those notes, so an under-count puts a failing row back in the queue.
     */
    private fun write(context: Context, rowId: String, json: JSONObject, accountId: String): Boolean = try {
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        val own = File(dir(context, accountId), "$rowId.json")
        // rowFile() answers with the shared file whenever it exists, so the second write below went to
        // the same file twice and the account's own copy stopped being updated after a row's first
        // save. The fallback that reads the account copy when the shared one is missing then restored
        // the row at the version of its first save - a silent revert in the one case the fallback
        // exists for.
        val file = if (shared.isFile) shared else own
        val ok = writeOne(file, json)
        // And the other folder, so a row taught now is where every account reads it and the fallback
        // is never a version behind.
        runCatching { writeOne(if (file == shared) own else shared, json) }
        ok
    } catch (e: Exception) {
        false
    }

    /**
     * One file, changed in place when it exists and written whole when it does not. Both halves
     * happen under that file's lock.
     */
    private fun writeOne(file: File, fresh: JSONObject): Boolean {
        file.parentFile?.mkdirs()
        if (file.updateJsonAtomic { current -> keepUnnamed(current, fresh) }) return true
        // Missing, or a file that cannot be parsed: there is nothing to keep, so it is written whole.
        return try {
            file.writeJsonAtomic(fresh.toString(2))
            true
        } catch (e: Exception) {
            false
        }
    }

    /** [fresh] wins on every key it names; every other key already in the document is kept. */
    private fun keepUnnamed(current: JSONObject, fresh: JSONObject) {
        for (key in fresh.keys()) current.put(key, fresh.get(key))
    }

    private fun dir(context: Context, accountId: String) = File(AccountStore.dir(context, accountId), "window")

    /** One step out of a row file, with the point it was taught and pressed at. */
    private fun readStep(o: JSONObject, i: Int, count: Int, image: String?, ref: String?): FlowStep = FlowStep(
        id = o.optString("id", "step-$i"),
        image = image,
        action = when (o.optString("action", "tap").lowercase()) {
            "wait" -> StepAction.WAIT
            // Every row taught before this writer stopped doing it carries "finished" on its last
            // step, and this reader turned that into "seen it, end the event" with no tap - so the
            // last thing he pressed in those rows was never pressed. On the last step the old value
            // reads as the press it was; the same word on a step that is not the last still means the
            // end marker it always meant. Accepted on purpose, so every row already on his phone
            // behaves like a newly taught one and no file has to be rewritten.
            "finished" -> if (i == count - 1) StepAction.TAP else StepAction.FINISHED
            else -> StepAction.TAP
        },
        // A timeout he set by hand is what the run uses, and the taught one stays in the file
        // underneath it: resolving it here means the runner needs no change and no second number,
        // and dropping the override puts the taught value back with nothing re-taught.
        timeoutMs = timeoutInForce(
            o.optLong("timeoutOverrideMs", 0L),
            o.optLong("timeoutMs", 15000L)
        ),
        fallback = when (o.optString("fallback", "retry").lowercase()) {
            "skip" -> StepFallback.SKIP
            "stop" -> StepFallback.STOP
            else -> StepFallback.RETRY
        },
        // The declaration the writers have always filled in and this reader dropped, so a taught row
        // reached the runner with no effect at all and every press it made was written unchecked.
        effect = com.fishbot.record.StepEffect.of(o.optString("effect")),
        effectDefaulted = o.optBoolean("effectDefault", false),
        repeat = o.optBoolean("repeat", false),
        // Whether repeating was his decision, or only what the recorder saw. The runner repeats a
        // step only when both are true, so a row that lost this on the way in would stop repeating
        // a step he had chosen.
        repeatChosen = o.optBoolean("repeatChosen", false),
        // An older row has the mark and not the choice: it plays one press until he confirms it on the step, which
        // is the whole point - the count was the recorder's, not his.
        threshold = MatchThreshold.taught(o.optDouble("threshold", MatchThreshold.STEP)),
        ref = ref,
        // Written since the proof work landed, and dropped on read until now: a row lost the point
        // it was pressed at every time it was loaded again.
        matchX = o.optDouble("matchX", 0.0).toFloat(),
        matchY = o.optDouble("matchY", 0.0).toFloat(),
        // The capture size it was taught at; 0 is a step taught before this was written, and the
        // runner then searches the sizes it always did.
        frameWidth = o.optInt("fw", 0),
        frameHeight = o.optInt("fh", 0),
        // The block that repeats from here, when one starts here; 0 is no loop.
        loopTimes = o.optJSONObject("loopStart")?.optInt("times", 0) ?: 0,
        loopEnd = o.optBoolean("loopEnd", false),
        // How long he waited before this press. 0 is a step taught before the rhythm was kept.
        waitedMs = o.optInt("waitedMs", 0).coerceIn(0, 60_000),
        // The age of the frame this step's picture was cut from. Written since the crop began carrying it,
        // and this reader - the one his rows go through - built every field by hand and had no line for it,
        // so the step's page read zero for every step on his phone and the sentence never appeared. Same
        // omission as pressFx above it, in the same function, for the same reason.
        cropAgeMs = o.optInt("cropAgeMs", 0).coerceIn(0, 60_000),
        // Beside it, and for the same reason this reader needed the line above: it builds every field by
        // hand, and a field with no line here reads as zero for every step on his phone. The stillness's
        // own spacing is the number that says whether the stillness meant anything.
        stableGapMs = o.optInt("stableGapMs", 0).coerceIn(0, 60_000),
        // How still the control was when he taught the step. Every teach writes it; the runner reads
        // it to keep a step taught on a moving control off the one-frame path. Not read here, it was
        // zero on every row step - and zero was the value that made a step fragile, so every row step
        // was held for a second look on a screen that gave one frame and had none. A row whose step is
        // borrowed from the shared library got the number from there; a row taught on its own did not.
        stable = o.optDouble("stable", 0.0).toFloat(),
        // The recorder's verdict, which is the only way the runner can tell a measured zero from an unmeasured one.
        fragile = o.optBoolean("fragile", false),
        // The near pair's share: what fragile and the press are judged on. Absent on a row taught before it
        // existed, and -1 then - the recorder's own word for "no reading", which is not the same as the measured
        // zero a crop that genuinely moved answers. The runner falls back to `stable` for both.
        stableNear = o.optDouble("stableNear", -1.0).toFloat(),
        // The budget this step earned from its own hits, or 0 for the taught one. Written by the
        // recorder and never read back here: the only reader loaded a profile rather than the row, so
        // every row step waited its taught timeout however well it had done.
        waitMs = o.optLong("waitMs", 0L).takeIf { it > 0L } ?: 0L,
        // The base that wait is on, so the rebase pass knows which steps it has already moved. Absent is a step
        // learned before the base moved, which is exactly the step the pass is for.
        waitBase = o.optString("waitBase", ""),
        // A timeout he set by hand, or 0 for the taught one. Absent is the taught one: a row written
        // before this existed has no override and must not read as one.
        // Kept as its own value too, so a page can say which of the two is in force.
        timeoutOverrideMs = o.optLong("timeoutOverrideMs", 0L)
            .takeIf { it in MIN_TIMEOUT_MS..MAX_TIMEOUT_MS } ?: 0L,
        // The screen it was taught on, as a signature; empty is a step taught before this.
        screen = o.optString("screen"),
        pressX = o.optDouble("x", 0.0).toFloat(),
        pressY = o.optDouble("y", 0.0).toFloat(),
        // Where inside the picture he pressed, as fractions of it, or -1 when nothing measured it. The
        // runner presses the centre of whatever it matched when these are missing, and the centre of
        // the picture can be about 110 screen pixels from his finger - so a row that dropped this key
        // pressed the water beside the fish. Flow.kt has read it since it was written; this reader,
        // which is the one his rows go through, did not.
        pressFx = o.optDouble("pressFx", -1.0).toFloat().coerceIn(-1f, 1f),
        pressFy = o.optDouble("pressFy", -1.0).toFloat().coerceIn(-1f, 1f),
        label = o.optString("label"),
        // The mask is only handed on when it is still there: a matcher given a path it cannot open
        // has no way to say so, and a step that stops matching for that reason looks like a screen
        // that changed. A missing mask is not fatal - it means "ignore nothing".
        mask = present(o.optString("mask"))
    )

    private fun steps(context: Context, array: JSONArray?): List<FlowStep> {
        if (array == null) return emptyList()
        val out = ArrayList<FlowStep>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val ref = o.optString("ref").takeIf { it.isNotBlank() }
            // A shared step plays what the library holds, not the copy this row was taught with:
            // that is what makes fixing one entry fix it for every event. The row's own picture is
            // still there to fall back on if the entry is gone.
            val shared = ref?.let { StepLibrary.resolve(context, it) }
            if (shared != null) {
                // The library's picture, the row's meaning: see withSharedPicture. Built from the row
                // even when the row's own picture is gone, because the row is the only place that knows
                // where inside the picture he pressed: a LibraryStep has no press point, so borrowing
                // the entry whole fell back to "not measured" and the run pressed the centre of the
                // match - up to about 110 screen pixels from his finger - on every borrowed step whose
                // picture file had been lost. The library still owns the picture, the threshold and the
                // mask; the row owns the press, as it does on a step that keeps its own picture.
                val own = readStep(
                    o, i, array.length(),
                    o.optString("image").takeIf { it.isNotBlank() },
                    ref
                )
                out.add(
                    own.withSharedPicture(shared)
                        .copy(
                            id = o.optString("id", shared.id),
                            // The row's own word on whether the step is required, even for a step that
                            // borrows its picture: what he set on the step is his, and the library entry
                            // is the same step in another row.
                            fallback = fallbackOf(o, shared.fallback)
                        )
                )
                continue
            }
            // A step with no picture is a recovered draft step, not a broken one: it is read back
            // with a null image so the page can show it and the runner can pass over it.
            //
            // A step that HAS a picture which is not on disk is not this: it keeps its path, so the
            // runner reaches its own check and stops the run with STEP_IMAGE_GONE. Handing it on as
            // no picture would turn a stop into a skip, and a skipped press does not remove one
            // press - it moves every press after it onto a screen it was not taught for, silently.
            val image = o.optString("image").takeIf { it.isNotBlank() }
            out.add(readStep(o, i, array.length(), image, ref))
        }
        return out
    }

    /**
     * A path the app can still open, or null when the file it names is not there.
     *
     * Used for a step's mask and deliberately not for its picture. A mask that is gone means "ignore
     * nothing", which is the honest reading and still a working match, so it is dropped without a
     * word. A picture that is gone is the opposite: the flow was built with that press in it, and the
     * runner stops the run on it (STEP_IMAGE_GONE) rather than stepping over a press and moving every
     * press after it onto a screen it was not taught for. Do not make the picture follow this rule
     * for symmetry.
     */
    private fun present(path: String?): String? = path?.takeIf { it.isNotBlank() && File(it).isFile }

    /**
     * The fallback this step names, or [otherwise] when it names none. Read in the same words the
     * loader reads, so a value written by setStepFallback means the same thing here.
     */
    private fun fallbackOf(o: JSONObject, otherwise: StepFallback): StepFallback =
        when (o.optString("fallback", "").trim().lowercase()) {
            "skip" -> StepFallback.SKIP
            "stop" -> StepFallback.STOP
            "retry" -> StepFallback.RETRY
            else -> otherwise
        }

    private fun names(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val name = array.optString(i).trim()
            if (name.isNotBlank() && out.none { it == name }) out.add(name)
        }
        return out
    }

    private fun notes(array: JSONArray?): List<StepNote> {
        if (array == null) return emptyList()
        val out = ArrayList<StepNote>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out.add(
                StepNote(
                    id = o.optString("id", "step-$i"),
                    note = o.optString("anchor", ""),
                    // The rule the runner applies, applied here too: `storedFragile` was read only by FlowRunner, so a
                    // row taught before the flag meant "a measurement exists" - which is every first press of a fresh
                    // teach - drew the «هش» chip and counted in «خطوات هشة» while the same step's own line said
                    // «الجزء الثابت: ماتقاسش», and the run treated it as not fragile. One fact, one answer.
                    fragile = MatchThreshold.storedFragile(
                        o.optDouble("stable", -1.0).toFloat(),
                        o.optDouble("stableNear", -1.0).toFloat(),
                        o.optBoolean("fragile", false)
                    ),
                    stable = o.optDouble("stable", -1.0).toFloat(),
                    draft = StepNote.draftOf(o),
                    proof = o.optDouble("proof", -1.0),
                    runnerUp = o.optDouble("proofRunnerUp", -1.0),
                    // What the step has actually done on real screens, or null when it has not run.
                    record = if (o.has("record")) recordOf(o) else null
                )
            )
        }
        return out
    }
}

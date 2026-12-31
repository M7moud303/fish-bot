package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * One of the game's modes, exactly as the profile lists them. [name] is the Arabic string and is
 * empty until it has been read off the game itself; until then the English name stands alone rather
 * than a translation that might read wrong.
 */
data class GameMode(
    val id: String,
    val name: String,
    val sub: String,
    /**
     * How many times this mode repeats, when the profile says it does. Null is every mode that
     * runs once, which is all of them until the game's own list says otherwise.
     */
    val runs: RunsRule? = null,
    /**
     * How this mode repeats, when the game lets it: a sweep ladder is pushed once and swept every
     * day, and the number of sweeps is the mode's, not the code's.
     */
    val sweep: SweepRule? = null,
    /**
     * How it is played: [PARTY_SOLO], [PARTY_MATCHMADE] or [PARTY_GUILD]. Solo unless the profile
     * says otherwise, which is what every mode was before the profile carried the word.
     */
    val party: String = PARTY_SOLO,
    /**
     * What a wrong run costs him, in the profile's own word: [RISK_NONE] unless it says otherwise.
     *
     * Read only by [lossBearing]. The word is not a number about his game and nothing here invents one:
     * the game does not tell the app what an attempt is worth, so this is written down from his answer
     * and stays absent until he gives it.
     */
    val risk: String = RISK_NONE,
    /**
     * Who sees this happen: [VISIBILITY_PRIVATE] nobody but the game, [VISIBILITY_COOP] the players
     * inside the run with him, [VISIBILITY_PUBLIC] another player who can watch it back or is being
     * attacked by it.
     *
     * This is not a judgement about the game and it is not a rule. It is the one fact that decides
     * whether a report is even possible: raid attacks another player's base and that player can watch
     * a replay of exactly what was tapped, with his name on it, while dungeons is seen by nobody but
     * the game's own telemetry. A mode the list does not name reads as public, because a wrong guess
     * in that direction costs him one switch and the other direction costs him the account.
     */
    val visibility: String = VISIBILITY_PUBLIC,
    /**
     * How the autopilot may take it: [ModeGate.AUTO] for a mode it may start whenever the mode is on
     * screen, [ModeGate.MANUAL] for one that is his to start however available it looks.
     *
     * The rule it feeds is the one that stops a mode with no counter from becoming the mode the bot runs
     * hardest - it is always on screen, so "on screen" cannot be the only question. That rule was written
     * in ModeGate with its own stop sentence and its own test, and there was no word to say it: the parse
     * below had party, risk and visibility and nothing here, so every mode read as automatic. The word is
     * the profile's, like the other three, and blank or unknown reads as [ModeGate.AUTO] because a typo
     * must not quietly take a mode away from him.
     */
    val cadence: String = ModeGate.AUTO,
    /** The window the game opens it in, or null when it runs all the time. */
    val window: ModeWindow? = null
) {
    val title: String get() = name.ifBlank { sub }
    val hasArabic: Boolean get() = name.isNotBlank()

    /**
     * True when a bad run costs someone other than him. The autopilot is solo-only: a replay that
     * goes wrong in a guild event spends his guild's result, and that is not his to spend.
     */
    val needsCompany: Boolean get() = party != PARTY_SOLO

    /**
     * True when the app must not play this mode on its own.
     *
     * A run that goes wrong in a mode like this spends something he cannot get back, and the app has no
     * way to tell a good run from a lost one. So it stops with a sentence and leaves the mode to him -
     * never a silent skip, which reads as the mode simply not being offered.
     */
    val lossBearing: Boolean get() = risk.isNotBlank()

    /**
     * True when the mode carries a word this build does not know.
     *
     * Kept apart from [lossBearing] only so the stop can say which it was. A mode marked deliberately and a
     * mode whose word was mistyped both stop, and a stop with no reason in it reads as the app refusing for
     * nothing - so the word itself goes on the line.
     */
    val riskUnknown: Boolean get() = risk.isNotBlank() && risk != RISK_LOSS
    /** True when somebody other than him can see this mode happen. */
    val seenByOthers: Boolean get() = visibility != VISIBILITY_PRIVATE

    /**
     * The one sentence a switch's caption shows when this mode is off for this reason, or "" when
     * nobody sees it. The words live here so the page and the row cannot end up saying two things.
     */
    val visibilityNote: String get() = if (seenByOthers) "الناس بتشوفك هنا" else ""

    /** What a row says about the mode, or "" when it is solo. */
    val partyNote: String
        get() = when (party) {
            PARTY_GUILD -> "محتاج جيلد"
            PARTY_MATCHMADE -> "محتاج فريق"
            else -> ""
        }
}

/**
 * How many times a mode's taught block repeats in one run, and what ends it.
 *
 * [max] is the safety ceiling, never the game's cap: the loop stops when the game says there is
 * nothing left, and this is only what stops it if the game never does. [stopWhen] is what "nothing
 * left" looks like on the screen - "control-gone" is the sweep button that is no longer there.
 */
data class SweepRule(val max: Int = 20, val stopWhen: String = SWEEP_CONTROL_GONE)

/** The sweep control is gone from the screen: nothing left to sweep. */
const val SWEEP_CONTROL_GONE = "control-gone"

/** No risk word: the mode may be played unattended, which is every mode until one says otherwise. */
const val RISK_NONE = ""

/**
 * A wrong run in this mode costs him something the app cannot give back: an attempt the game takes away,
 * a run the game will not offer again.
 *
 * The app cannot know this and does not guess at it. It is written on the mode in the profile, by hand,
 * from what he says - so the field is absent everywhere today and the guard below does nothing until a
 * mode carries the word.
 */
const val RISK_LOSS = "loss"

/** The longest risk word the log will print: a profile typo must not become a page of log. */
const val RISK_WORD_MAX = 24

/** Played alone. Every mode the profile does not name is this one. */
const val PARTY_SOLO = "solo"

/** Needs a team the game puts together. A bad run costs strangers, not just him. */
const val PARTY_MATCHMADE = "matchmade"

/** Runs on the guild's calendar. A bad run costs the guild's result. */
const val PARTY_GUILD = "guild"

/** Nobody but the game sees this mode happen. */
const val VISIBILITY_PRIVATE = "private"

/** The players inside the run with him see it: a team, a matchmade team, a guild boss. */
const val VISIBILITY_COOP = "coop"

/** Another player can watch it back, or is being attacked by it. */
const val VISIBILITY_PUBLIC = "public"

/**
 * What the catalogue knows about one mode: the path that reaches it from the home screen, the steps
 * that play inside it, and whether playing inside is allowed.
 *
 * Nothing here is invented. A mode with no recorded path has an empty list and says so; a mode
 * whose switch is off never runs its inside steps, however many it has.
 */
/**
 * What was said about one taught step: how still its anchor was, whether it is fragile, and how
 * well its own picture found itself on the frame it was taught on.
 *
 * [proof] and [runnerUp] are the two numbers a page needs to say honestly how good a step is: the
 * score it got where it was taught, and the best score anywhere else on that screen. A proof at
 * [MatchThreshold.STEP] with a runner-up well below it is a step that will find itself and only
 * itself; a runner-up close to it is a screen with two of the same control, which is what the
 * search region is for. Both are -1 when the step was taught before this was measured.
 */
data class StepNote(
    val id: String,
    val note: String,
    val fragile: Boolean,
    val stable: Float,
    val proof: Double = -1.0,
    val runnerUp: Double = -1.0,
    /**
     * What this step has actually done on real screens, or null when it has never been run: the
     * page's answer to «نجحت 12 من 12» against «بتفشل كتير».
     */
    val record: com.fishbot.store.StepRecord? = null,
    /**
     * The bar this step is judged by, which is not always [MatchThreshold.STEP].
     *
     * The run uses AdaptiveThreshold.effective(configured, record), and that number can be as low as 0.70 once a step
     * has five observations behind it. The card compared a proof against the constant, so a step observed at 0.84 over
     * six visits ran at 0.80 while a proof of 0.82 made the card say «ضعيفة — بدّلها» about a picture that was working.
     * effective can only lower the bar, so the card was never too lenient - it was too strict.
     *
     * Carried here rather than read from the constant at the card, because the number belongs to the step and the card
     * has no other way to know it.
     */
    val threshold: Double = MatchThreshold.STEP,
    /**
     * True for a step with no picture: a recovered draft, or one whose crop the capture refused.
     *
     * The writers have always said this themselves - `saveDraftSteps` and the row's own step writer both put a
     * `draft` key, and a draft carries no image - and the two cards inferred it instead from `stable <= 0`,
     * because a draft step is written with 0. That number is not the same claim: a crop that was measured and
     * genuinely moved also answers 0 (`AnchorReading` says so in its own words), so a step whose whole picture
     * changes was counted as a step with no picture - the card said «من غير صورة — علّمها تاني» about a picture
     * that is there, while the step's own page said «خطوة هشة» and offered the crop. Read from what the writer
     * wrote, and from the image when an older file carries no key.
     */
    val draft: Boolean = false,
    /**
     * True when the step's picture is on disk, not only named: the row's rule, read once at parse time.
     *
     * It is a field rather than a check at the page because the page asks it for every step of every mode on every
     * redraw, and because the catalogue's own taught flags are read from it.
     */
    val taught: Boolean = false
) {
    companion object {
        /**
         * Whether a step's file says it has no picture.
         *
         * One rule for both readers of a step: the writers put `draft` on a step with no image, and an
         * older file carries no key at all - so an empty image path is the same claim in the older shape.
         * It is deliberately not `stable <= 0`: a crop that was measured and genuinely moved answers 0 too,
         * and that step has its picture. Pure, so the split the two cards draw is checked without a phone.
         */
        fun draftOf(o: org.json.JSONObject): Boolean =
            o.optBoolean("draft", false) || o.optString("image").isBlank()
    }
}

/**
 * One farm inside a mode: a taught event row, played in turn, with its own ceiling for the day.
 *
 * A mode used to hold one play block, so a mode meant one event set. He works the other way round: he teaches
 * events as rows, then wants a set of them played one after another - and a second taught block inside the mode
 * would mean teaching the same event twice. So a farm names a row by id, and the row's own steps are what plays.
 *
 * [ceiling] is this farm's own limit for the day, separate from the mode's: a mode that holds three farms may
 * play thirty rounds across them, ten of one. It is his safety number, never the game's cap, and it is clamped
 * the way every other ceiling in the catalogue is.
 */
data class ModeFarm(
    val rowId: String,
    val ceiling: Int = DEFAULT_FARM_CEILING
) {
    companion object {
        /** The same ceiling a mode has when he has not said otherwise. */
        const val DEFAULT_FARM_CEILING = 30
    }
}

data class ModeEntry(
    val mode: GameMode,
    val path: List<FlowStep> = emptyList(),
    val play: List<FlowStep> = emptyList(),
    val autoPlay: Boolean = false,
    /**
     * True when he set this mode's switch himself rather than it being the default.
     *
     * A visible mode's switch starts off, and "off because nobody asked" and "off because he said so"
     * are two different facts: the first is what the caption under the switch explains, the second is
     * his decision, and the caption must not argue with it.
     */
    val autoPlayChosen: Boolean = false,
    val pathNotes: List<StepNote> = emptyList(),
    val playNotes: List<StepNote> = emptyList(),
    val hasOwnPath: Boolean = false,
    val hasOwnPlay: Boolean = false,
    /**
     * The repeat rule this mode runs under, or null when it runs once.
     *
     * The game's own list (modes.json) says how a mode repeats; a mode's stored file may say it
     * again, and what he has on his phone wins over what shipped in the app.
     */
    val runs: RunsRule? = null,
    /**
     * The picture of the screen this mode ends on - the one he confirmed as «دي شاشة الخلاص؟» - as a
     * path in the app's own folder, or null until he confirms one.
     *
     * Optional and absent by default: a mode nobody has confirmed a drained screen for has no
     * picture, and nothing that reads it may treat that as an error. It is one per mode, the latest
     * confirmation, because the screen a farm ends on changes with the stage.
     */
    val drainedFrame: String? = null,
    /**
     * The farms this mode plays in turn, in his order. Empty is a mode that plays its own play block, which is
     * every mode until he names a row - so an old file, and every mode that never had farms, behaves as before.
     */
    val farms: List<ModeFarm> = emptyList()
) {
    /** Somebody other than him can see this mode happen: see [GameMode.visibility]. */
    val seenByOthers: Boolean get() = mode.seenByOthers

    /** The one sentence the switch's caption shows for a visible mode, or "" when nobody sees it. */
    val visibilityNote: String get() = mode.visibilityNote

    /**
     * Taught means a step the bot can actually see, the row's own rule: a name and a file behind it.
     *
     * This answered `path.isNotEmpty()`, so a mode whose pictures were pruned read taught, the modes page counted it
     * and offered it, and the run stopped at the first gone picture - while the row's page refused the same state in
     * its own words. The weaker rule sat on the page he picks a mode from.
     *
     * Both lists are asked because either can be the populated one: the notes are parsed from the same file, and a
     * catalogue built in memory carries only the steps. Both sides use [Pictures.canSee], so neither can answer with
     * the name alone.
     */
    val pathTaught: Boolean get() = pathNotes.any { it.taught } || path.any { EventRow.hasPicture(it) }
    val playTaught: Boolean get() = playNotes.any { it.taught } || play.any { EventRow.hasPicture(it) }
    /**
     * Steps whose picture is there and unstable, counted apart from steps with no picture at all.
     *
     * The split is [StepNote.draft] - the writers' own word - rather than `stable <= 0`, which also
     * catches a crop that was measured and genuinely moved. See [StepNote.draft].
     */
    val fragileCount: Int get() =
        pathNotes.count { it.fragile && !it.draft } + playNotes.count { it.fragile && !it.draft }
    val draftCount: Int get() =
        pathNotes.count { it.draft } + playNotes.count { it.draft }

    /** Said in words on the page: a mode has a path of its own or it has none. */
    val pathSource: String
        get() = if (hasOwnPath) "مسار متعلم" else "مفيش مسار لسه"

    /**
     * What to call this mode in a sentence, when its name is empty.
     *
     * Every mode's name is "" at this ref, so the status line read «جوه » with nothing after it and the
     * path event was called «المسار إلى ». The id is what the catalogue does have, and a word after a
     * word beats an empty slot after one.
     */
    private val called: String
        get() = mode.name.ifBlank { mode.id }

    /** The path as the runner wants it: the first step's picture is what it looks for first. */
    val pathEvent: FlowEvent?
        get() = firstPicture(path)?.let { entry ->
            FlowEvent(id = "path-${mode.id}", name = "المسار إلى $called", entry = entry, steps = path)
        }

    /** The steps inside the mode, only when he turned playing inside on for this mode. */
    val playEvent: FlowEvent?
        get() = if (!autoPlay) null else playEventWhenHandStarted

    /**
     * The steps inside the mode, whatever his switch says.
     *
     * autoPlay decides whether the app walks into the mode on its own; it says nothing about whether there are
     * steps inside it. A mode he starts by hand is already inside, so the steps are the ones to play - and reading
     * [playEvent] there meant a mode with autoPlay off walked him to the door and stopped, with a line saying the
     * path only delivers him.
     */
    val playEventWhenHandStarted: FlowEvent?
        get() = firstPicture(play)?.let { entry ->
            FlowEvent(id = "play-${mode.id}", name = "جوه $called", entry = entry, steps = play)
        }

    /**
     * The picture this mode is recognised by: the first step that has one.
     *
     * Not the first step. A press that came before the first frame is kept with no picture at all - the
     * recorder says so where it writes the step - so on such a path index 0 is the draft and the entry
     * is the picture at index 1. Taking index 0 built the event around a picture that cannot be found,
     * so the mode was never walked into, and a path of nothing but drafts produced an event with a
     * blank entry instead of no event. EventRows.forcedPathEvent reads a row's path this way already;
     * this is the same rule for a mode's.
     */
    private fun firstPicture(steps: List<FlowStep>): String? =
        steps.firstOrNull { !it.image.isNullOrBlank() }?.image
}

/**
 * The list of the game's modes and what he has taught the app about each one. The list itself comes
 * from the profile's modes.json, so a new mode is one line there and nothing here changes.
 */
/**
 * The window the game opens a mode in, when it sets one: days of the week in server time, and from
 * and to as "HH:MM". No days means every day.
 */
data class ModeWindow(
    val days: List<String> = emptyList(),
    val from: String = "",
    val to: String = "",
    val server: Boolean = true
) {
    /** A window that covers the whole day: Guild Wars runs 24 hours on its two days. */
    val allDay: Boolean get() = from == "00:00" && (to == "23:59" || to == "24:00")
}

object ModeCatalogue {

    const val KIND_PATH = "path"

    /** The key that names the control a step presses, the same one the row file carries. */
    private const val CONTROL = "control"

    /**
     * What a re-teach carries from the step that pressed the same control before it.
     *
     * The row writer carries [fallback], [seen], [record] and the timeout he set, and a mode needs the
     * same four plus the numbers this writer used to recompute from nothing: the bar a step was taught
     * at, whether he confirmed it repeats, the wait it earned from its own hits, the effect it
     * declares, and whether that declaration is the app's own. A re-teach replaces the whole array, so
     * without this a mode he configured forgot every one of them the moment he recorded it again -
     * "I set it and it forgot".
     */
    // One list for both writers, so the row and a mode cannot drift apart again: this one said nine and the row's
    // said four. See StepCarry.KEYS.
    private val CARRIED = StepCarry.KEYS
    const val KIND_PLAY = "play"

    fun modes(context: Context): List<GameMode> {
        val text = try {
            context.assets.open("games/${GameProfiles.current().id}/modes.json")
                .bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            return emptyList()
        }
        return parse(text)
    }

    /**
     * The same list, from the file's own text.
     *
     * Split out so the reading and the parsing are not one function: a test can hand this a mode with one
     * word changed and see what the catalogue makes of it, which is the only way to assert that a word the
     * profile carries reaches the gate that acts on it.
     */
    internal fun parse(text: String): List<GameMode> {
        val array = try {
            JSONObject(text).optJSONArray("modes")
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val out = ArrayList<GameMode>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            // Nothing about the game's own numbers is read from this file: a mode's chances, their
            // timers, the kind of reset, closing times and opening windows were all removed, because
            // none of them were ever read off his game.
            out.add(
                GameMode(
                    id,
                    o.optString("name", id),
                    o.optString("sub", ""),
                    runsRule(o.optJSONObject("runs")),
                    sweep = sweepRule(o.optJSONObject("sweep")),
                    party = partyOf(o.optString("party")),
                    risk = riskOf(o.optString("risk")),
                    visibility = visibilityOf(o.optString("visibility")),
                    cadence = cadenceOf(o.optString("cadence")),
                    window = windowOf(o.optJSONObject("window"))
                )
            )
        }
        return out
    }

    /**
     * The window a mode opens in, or null when it has none.
     *
     * A window that cannot be read is dropped rather than kept half-read: a mode stuck outside a
     * window it can never match would never run at all. Days are three letters, in any case.
     */
    private fun windowOf(o: JSONObject?): ModeWindow? {
        if (o == null) return null
        val days = ArrayList<String>()
        o.optJSONArray("days")?.let { a ->
            for (i in 0 until a.length()) {
                val day = a.optString(i).trim().lowercase().take(3)
                if (day.length == 3) days.add(day)
            }
        }
        val from = o.optString("from", "").trim()
        val to = o.optString("to", "").trim()
        if (!isTime(from) || !isTime(to)) return null
        return ModeWindow(days, from, to, o.optBoolean("server", true))
    }

    /** "HH:MM" in server time, with 24:00 allowed as the end of a day. */
    private fun isTime(s: String): Boolean =
        s == "24:00" || Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(s)

    /**
     * The sweep rule in one mode's JSON, or null when the mode does not sweep.
     *
     * A block with no usable max is no rule: a mode that sweeps for ever is worse than one that
     * does not sweep at all. The stop condition is a name, not a sentence, because the runner has to
     * compare it.
     */
    private fun sweepRule(o: JSONObject?): SweepRule? {
        if (o == null) return null
        val max = o.optInt("max", 0)
        if (max <= 0) return null
        val stop = o.optString("stopWhen", SWEEP_CONTROL_GONE).trim().lowercase()
        return SweepRule(
            max = max.coerceIn(1, MAX_SWEEP),
            stopWhen = if (stop.isBlank()) SWEEP_CONTROL_GONE else stop
        )
    }

    fun load(context: Context, accountId: String = AccountStore.active(context)): List<ModeEntry> =
        modes(context).map { entry(context, it.id, accountId) ?: ModeEntry(it) }

    fun entry(
        context: Context,
        modeId: String,
        accountId: String = AccountStore.active(context)
    ): ModeEntry? {
        val mode = modes(context).firstOrNull { it.id == modeId } ?: return null
        val own = read(context, modeId, accountId)
        val ownPath = steps(own?.optJSONArray("path"))
        val ownPlay = steps(own?.optJSONArray("play"))
        // One path per mode, and nothing inherited: a mode either has one or it does not.
        return ModeEntry(
            mode = mode,
            path = ownPath,
            play = ownPlay,
            // Off until he turns it on, for every mode, and nothing in the app turns it on for him.
            // A visible mode is not refused - his account is his call - it starts off, and the one
            // sentence that says why is visibilityNote.
            autoPlay = own?.optBoolean("autoPlay", false) ?: false,
            // A file written before this key existed but carrying a switch he set is still his
            // decision, not a default: the key being present at all is the evidence.
            autoPlayChosen = own?.optBoolean("autoPlayChosen", own?.has("autoPlay") == true) ?: false,
            pathNotes = notes(own?.optJSONArray("path")),
            playNotes = notes(own?.optJSONArray("play")),
            hasOwnPath = ownPath.isNotEmpty(),
            hasOwnPlay = ownPlay.isNotEmpty(),
            // His own file first, then the game's list: a mode that repeats is a property of the
            // mode, not of the account that taught it, but a stored rule is the later word.
            runs = runsRule(own?.optJSONObject("runs")) ?: mode.runs,
            drainedFrame = own?.optString("drainedFrame")?.takeIf { it.isNotBlank() },
            farms = farms(own?.optJSONArray("farms"))
        )
    }

    /**
     * The rule one farm plays under: the mode's rule, with the farm's own ceiling.
     *
     * A farm's ceiling is his number for that farm, so it is the one that bounds the loop; the mode's budget and
     * settle are properties of the mode and carry over unchanged. A mode with no rule at all still gets one, built
     * from the catalogue's own defaults - a farm with no ceiling would repeat for ever.
     */
    fun farmRule(entry: ModeEntry, farm: ModeFarm): RunsRule {
        val base = entry.runs ?: RunsRule(
            ceiling = farm.ceiling,
            budgetMs = DEFAULT_RUN_BUDGET_MS,
            settleMs = DEFAULT_RUN_SETTLE_MS
        )
        return base.copy(ceiling = farm.ceiling)
    }

    /**
     * The farms a mode's file names, in his order.
     *
     * A farm with no row id is dropped rather than kept as a blank: it can name nothing, and a mode that kept it
     * would spend a turn on nothing. The same row twice is dropped the second time, because the same event set
     * played twice in one turn is a ceiling spent twice on the same screen.
     */
    internal fun farms(array: JSONArray?): List<ModeFarm> {
        if (array == null) return emptyList()
        val out = ArrayList<ModeFarm>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val row = o.optString("row").trim()
            if (row.isBlank() || out.any { it.rowId == row }) continue
            val ceiling = o.optInt("ceiling", ModeFarm.DEFAULT_FARM_CEILING)
            out.add(ModeFarm(row, ceiling.coerceIn(1, MAX_RUN_CEILING)))
        }
        return out
    }

    /**
     * Writes a mode's farms, in his order, and returns true when written.
     *
     * A farm that names a row which is not on the phone is written anyway: the row may come back with a restore,
     * and the page is where a missing one is said. The run skips it, and skipping it here would quietly edit his
     * mode the moment a restore is in progress.
     */
    fun setFarms(
        context: Context,
        modeId: String,
        farms: List<ModeFarm>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (modeId.isBlank()) return false
        val json = read(context, modeId, accountId) ?: JSONObject()
        val array = JSONArray()
        for (farm in farms) {
            if (farm.rowId.isBlank()) continue
            array.put(
                JSONObject()
                    .put("row", farm.rowId)
                    .put("ceiling", farm.ceiling.coerceIn(1, MAX_RUN_CEILING))
            )
        }
        if (array.length() == 0) json.remove("farms") else json.put("farms", array)
        return write(context, modeId, accountId, json)
    }

    /**
     * The repeat rule in one mode's JSON, or null when it has none.
     *
     * Every bound is clamped here rather than trusted: a number outside the range is a typo in a
     * profile or a value an older build wrote, and a mode that repeats for ever, or repeats with no
     * pause to let the screen settle, is worse than a mode that runs once. A block with no usable
     * max is no rule at all, which is how every mode behaves today.
     */
    internal fun runsRule(o: JSONObject?): RunsRule? {
        if (o == null) return null
        // "ceiling" is his safety limit, never the game's cap: the loop stops when the game says no,
        // and this is only what stops it if the game never does. A block with no ceiling is no rule.
        val ceiling = o.optInt("ceiling", 0)
        if (ceiling <= 0) return null
        return RunsRule(
            ceiling.coerceIn(1, MAX_RUN_CEILING),
            o.optLong("budgetMs", DEFAULT_RUN_BUDGET_MS).coerceIn(60_000L, 7_200_000L),
            o.optLong("settleMs", DEFAULT_RUN_SETTLE_MS).coerceIn(1_000L, 30_000L)
        )
    }

    /**
     * The top of the ceiling range, and the same number the engine's RunsRule defaults to. It is a
     * safety limit, not a game rule: a profile that writes 500 is pulled back to it, and a block
     * that names only a budget still gets one.
     */
    /**
     * The party a mode needs, in three words.
     *
     * A value the app does not know reads as matchmade, not solo: a guild event the profile spells
     * wrong must not end up on the autopilot, and the cost of the other mistake is one mode he runs
     * by hand. Nothing named at all is solo, which is every mode the profile has not classified.
     */
    /**
     * The mode's risk word, read strictly.
     *
     * The word is kept as it was written, lowercased: absent is [RISK_NONE], [RISK_LOSS] is the one word
     * this build understands, and anything else stops the run too - the app has been told something about
     * this mode that it cannot read, and a mode it cannot read is one it must not play on its own. Keeping
     * the word rather than flattening it to [RISK_LOSS] is what lets the stop print it, so a typo reads as
     * «كلمة مخسرش فاهمها» instead of as a refusal with no reason.
     */
    fun riskOf(raw: String): String = raw.trim().lowercase()

    /**
     * The stored word for who sees this mode.
     *
     * Anything the file does not name reads as public. The two directions are not the same size: a
     * wrong guess towards public costs him one switch he can turn on, and towards private it costs a
     * mode the bot plays in front of people who can report it. Public is also the only answer for a
     * mode that is not solo - a matchmade team or a guild boss is other people by definition.
     */
    fun visibilityOf(raw: String): String = when (raw.trim().lowercase()) {
        VISIBILITY_PRIVATE -> VISIBILITY_PRIVATE
        VISIBILITY_COOP -> VISIBILITY_COOP
        else -> VISIBILITY_PUBLIC
    }

    /**
     * The stored word for how the autopilot may take this mode.
     *
     * Only [ModeGate.MANUAL] is manual: blank is [ModeGate.AUTO], which is every mode in the game's own
     * list today, and an unknown word is AUTO too - the fail-safe direction here is the other one, because
     * reading a typo as manual would take a mode he can play away from him silently.
     */
    private fun cadenceOf(raw: String): String = when (raw.trim().lowercase()) {
        ModeGate.MANUAL -> ModeGate.MANUAL
        else -> ModeGate.AUTO
    }

    private fun partyOf(raw: String): String = when (raw.trim().lowercase()) {
        PARTY_SOLO -> PARTY_SOLO
        PARTY_GUILD -> PARTY_GUILD
        PARTY_MATCHMADE -> PARTY_MATCHMADE
        "" -> PARTY_SOLO
        else -> PARTY_MATCHMADE
    }


    /** The top of the sweep range: twenty is the Dungeons ladder, and nothing sane goes past it. */
    private const val MAX_SWEEP = 50

    private const val MAX_RUN_CEILING = 30

    private const val DEFAULT_RUN_BUDGET_MS = 2_400_000L
    private const val DEFAULT_RUN_SETTLE_MS = 8_000L

    private fun read(context: Context, modeId: String, accountId: String): JSONObject? {
        val file = fileFor(context, modeId, accountId)
        if (!file.isFile) return null
        return try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Whether this mode already holds steps of [kind] on this account.
     *
     * The question a row's draft recovery asks of the row, asked of a mode: its steps live in its own
     * document rather than in an [com.fishbot.store.EventRows] model, so the reader is here. A draft is
     * the wreck of a teach that never finished and carries no pictures, and [saveSteps] writes the array
     * it is given - so recovering one over a mode that already has a taught path replaces steps the bot
     * can match with steps it cannot.
     */
    fun hasSteps(
        context: Context,
        modeId: String,
        kind: String,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val array = read(context, modeId, accountId)?.optJSONArray(kind) ?: return false
        return array.length() > 0
    }

    /** Saves a taught sequence for one mode, one picture per step, and returns true when written. */
    fun saveSteps(
        context: Context,
        modeId: String,
        kind: String,
        steps: List<EventRecorder.Step>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val mode = modes(context).firstOrNull { it.id == modeId } ?: return false
        if (steps.isEmpty()) return false
        val images = AccountStore.imagesDir(context, accountId).apply { mkdirs() }
        // What the mode already holds, by the control each step presses: a re-teach of the same picture
        // must not wipe what he set on that step afterwards. The row writer's rule and its own key.
        val before = read(context, modeId, accountId)?.optJSONArray(kind)
        val carried = HashMap<String, JSONObject>()
        for (j in 0 until (before?.length() ?: 0)) {
            val o = before?.optJSONObject(j) ?: continue
            val key = o.optString(CONTROL)
            if (key.isNotBlank()) carried.putIfAbsent(key, o)
        }
        val array = JSONArray()
        var written = 0
        for ((i, step) in steps.withIndex()) {
            // A step with no crop is a recovered draft step: it is kept with no picture rather than
            // dropped, which is the last place a five-minute teach could still vanish.
            val crop = step.crop
            var image = ""
            var maskPath = ""
            if (crop != null) {
                val file = File(images, "mode-$modeId-$kind-$i.png")
                try {
                    FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    image = file.absolutePath
                } catch (e: Exception) {
                    image = ""
                }
                // The mask the matcher must ignore, beside the picture and never inside it. This
                // writer did not save it at all, so a mode taught on a button that carries a count or
                // a timer ran the matcher on the numbers.
                val mask = step.mask
                if (mask != null) {
                    val maskFile = File(images, "mode-$modeId-$kind-$i.mask.png")
                    val ok = runCatching {
                        FileOutputStream(maskFile).use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }.isSuccess
                    if (ok) maskPath = maskFile.absolutePath
                }
            }
            written++
            val fresh =
                JSONObject()
                    .put("id", "$kind-$i")
                    .put("image", image)
                    .put("draft", crop == null)
                    // Every step is the press he taught, the last one included. It used to be written
                    // as "finished", which the reader turns into "seen it, end the event" with no tap -
                    // so the last thing he pressed in a mode was never pressed by the bot. The row
                    // writer was fixed for exactly this; a mode whose last press is a claim button has
                    // the same problem, and the screen a mode ends on is what drainedFrame names.
                    .put("action", "tap")
                    .put("repeat", step.taps > 1)
                    .put("waitedMs", step.waitedMs)
                    .put("timeoutMs", com.fishbot.store.EventRows.timeoutFor(step.waitedMs))
                    .put("screen", step.screen)
                    // The same rule the row writes: a step with a picture is retried, a step without
                    // one is passed over. The last step used to be "stop", which was the other half of
                    // the same split the action carried - a last step that is a press like any other
                    // is retried like any other, and a run whose last control is genuinely gone meets
                    // its own stop conditions.
                    .put("fallback", if (crop == null) "skip" else "retry")
                    .put("stable", step.stable.toDouble())
                    .put("stableNear", step.stableNear.toDouble())
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchorNote)
                    // The capture size the step was taught at; 0 is "not measured", which keeps
                    // the search the runner does today.
                    .put("fw", step.frameW)
                    .put("fh", step.frameH)
                    // Where he pressed and where the picture was found, in the row file's own keys, and
                    // the words on the control. The reader asks for all four and this writer named none
                    // of them: a mode's press went to the centre of the match instead of where he
                    // pressed, the search started from no prior, and the text route had nothing to read.
                    .put("x", step.pressX.toDouble())
                    .put("y", step.pressY.toDouble())
                    // Where inside the picture he pressed, in the same key names the row writer uses:
                    // the runner presses the centre of the match when these are absent, and a mode
                    // taught on a button that moved has its press somewhere else in the box.
                    .put("pressFx", step.pressFx.toDouble())
                    .put("pressFy", step.pressFy.toDouble())
                    .put("matchX", step.matchFx.toDouble())
                    .put("matchY", step.matchFy.toDouble())
                    .put("label", step.label)
                    .put("mask", maskPath)
            // The control this step presses, in the row file's own key and computed by the row's own
            // function: it is what the learning below travels with, so an inserted step brings nothing
            // and a control taught on a new picture starts clean.
            val control = com.fishbot.store.EventRows.controlKey(crop)
            if (control.isNotBlank()) fresh.put(CONTROL, control)
            val carriedStep = carried[control]
            // The bar this step had before this teach, for the ledger line below: the old step's own number when
            // the control carried, `-` when there was nothing to carry from.
            val oldBar = carriedStep?.optDouble("threshold", -1.0) ?: -1.0
            carried[control]?.let { same ->
                for (key in CARRIED) if (same.has(key)) fresh.put(key, same.get(key))
                // The bar belongs to the picture here too: this crop has never been looked for, so the number it
                // starts at is the one he taught, not the one the old crop earned.
                com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                    from = same.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP),
                    taught = com.fishbot.record.MatchThreshold.STEP
                )?.let { fresh.put("threshold", it.to) }
                // The row path's rule, for the mode path's own writer: the control's history comes with it, the old
                // picture's scores do not - they are what lowers a bar, and the crop is new.
                (fresh.opt("record") as? org.json.JSONObject)?.let {
                    fresh.put("record", StepCarry.recordForNewPicture(it))
                }
            }
            // The teach itself, the row path's own line: a mode's bar rising and a step missing had nothing between
            // them in the file, so the query could only report a coincidence.
            val taughtBar = fresh.optDouble("threshold", com.fishbot.record.MatchThreshold.STEP)
            if (RunLedger.barMoved(oldBar, taughtBar)) {
                RunLedger.teach(
                    context, System.currentTimeMillis(), modeId, accountId, "$kind-$i",
                    threshold = taughtBar,
                    controlKept = carriedStep != null,
                    from = oldBar
                )
            }
            array.put(fresh)
            // The same shape the row path writes: a block that repeats, from this step to the one
            // marked loopEnd.
            if (step.loopTimes > 1) {
                array.getJSONObject(array.length() - 1).put(
                    "loopStart",
                    JSONObject().put("times", step.loopTimes).put("stopWhen", SWEEP_CONTROL_GONE)
                )
            }
            if (step.loopEnd) array.getJSONObject(array.length() - 1).put("loopEnd", true)
        }
        if (written == 0) return false
        val current = entry(context, modeId, accountId) ?: ModeEntry(mode)
        val json = JSONObject()
            .put("id", modeId)
            .put("name", mode.name)
            .put("path", if (kind == KIND_PATH) array else JSONArray().also { a -> current.path.forEach { a.put(stepJson(it)) } })
            .put("play", if (kind == KIND_PLAY) array else JSONArray().also { a -> current.play.forEach { a.put(stepJson(it)) } })
            .put("autoPlay", current.autoPlay)
        return write(context, modeId, accountId, json)
    }

    fun setAutoPlay(
        context: Context,
        modeId: String,
        on: Boolean,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val current = entry(context, modeId, accountId) ?: return false
        val json = JSONObject()
            .put("id", modeId)
            .put("name", current.mode.name)
            .put("path", JSONArray().also { a -> current.path.forEach { a.put(stepJson(it)) } })
            .put("play", JSONArray().also { a -> current.play.forEach { a.put(stepJson(it)) } })
            // Playing inside a mode only ever happens when he turned it on for that mode.
            .put("autoPlay", on && current.playTaught)
            // And the fact that the switch is his decision and not the default. It is written even
            // when there is nothing to play yet, so a mode he switched on before teaching it does not
            // read afterwards as one he never asked for.
            .put("autoPlayChosen", true)
        return write(context, modeId, accountId, json)
    }

    /**
     * Moves every learned wait in this account's modes onto the base the run measures on now.
     *
     * The rows have their own pass ([com.fishbot.store.WaitRebase]); a mode's steps live in their own file, so
     * nothing in that pass reached them - and a mode is the path the farm plays everything by. A mode taught with a
     * 21s wait and a 6s pause was getting 15 seconds of search, and the steps that needed the most time are the ones
     * that stopped early.
     *
     * [rebase] is handed in rather than written again here: the arithmetic belongs to one place, and this is a walk
     * over a file. Entries already marked are skipped, so the pass can be repeated, resumed and run per account. The
     * file is written once per mode it touches, from the document it read, so nothing else in it is rebuilt.
     *
     * Returns how many steps it moved.
     */
    fun rebaseWaits(
        context: Context,
        accountId: String = AccountStore.active(context),
        rebase: (waitMs: Long, waitedMs: Int, taughtMs: Long) -> Long
    ): Int {
        var moved = 0
        for (mode in load(context, accountId)) {
            val doc = read(context, mode.mode.id, accountId) ?: continue
            var touched = false
            for (kind in listOf(KIND_PATH, KIND_PLAY)) {
                val array = doc.optJSONArray(kind) ?: continue
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val waitMs = o.optLong("waitMs", 0L)
                    val waitedMs = o.optInt("waitedMs", 0)
                    if (!com.fishbot.store.WaitRebase.needsRebase(
                            o.optString("waitBase", ""), waitMs, waitedMs
                        )
                    ) continue
                    // The taught timeout the way both readers of this file resolve it, not the raw key: a mode step
                    // written without timeoutMs has no taught number in the file at all, and against 0 the ceiling
                    // collapses onto the pause itself (1.5 x 0 + waited), so a learned 21000 with a 6000 pause came
                    // out at the pause alone - zero search, a step that fails every time, and marked so that no
                    // later pass would look at it again. 15000 is the default both readers substitute.
                    val taughtMs = EventRows.timeoutInForce(
                        o.optLong("timeoutOverrideMs", 0L),
                        o.optLong("timeoutMs", 15_000L)
                    )
                    val next = rebase(waitMs, waitedMs, taughtMs)
                    if (next > 0L) o.put("waitMs", next) else o.remove("waitMs")
                    o.put("waitBase", com.fishbot.store.WaitRebase.MARK)
                    touched = true
                    if (next != waitMs) moved++
                }
            }
            if (touched) write(context, mode.mode.id, accountId, doc)
        }
        return moved
    }

    /**
     * Keeps the picture of the screen the mode ended on, the one he confirmed as «دي شاشة الخلاص؟»,
     * and returns where it was kept, or null when nothing could be read or written.
     *
     * The frame is copied into the app's own folder instead of being referenced where the capture
     * left it: the capture service rotates its frames, so a path into that ring is a picture that
     * will not be there tomorrow. One per mode, the latest confirmation. It is optional - a mode
     * without one is a mode nobody has confirmed yet, not a mode in error.
     */
    fun saveDrainedFrame(
        context: Context,
        modeId: String,
        source: File,
        accountId: String = AccountStore.active(context)
    ): String? {
        if (!source.isFile || source.length() == 0L) return null
        val mode = modes(context).firstOrNull { it.id == modeId } ?: return null
        val images = AccountStore.imagesDir(context, accountId).apply { mkdirs() }
        val target = File(images, "mode-$modeId-drained.png")
        val copied = try {
            source.inputStream().use { input -> target.outputStream().use { out -> input.copyTo(out) } }
            target.length() > 0L
        } catch (e: Exception) {
            false
        }
        if (!copied) {
            target.delete()
            return null
        }
        // Only the key this call owns: write() keeps every key the file already holds, so a mode
        // that has a path, steps and a repeat rule keeps all of them.
        val json = JSONObject()
            .put("id", modeId)
            .put("name", mode.name)
            .put("drainedFrame", target.absolutePath)
        return if (write(context, modeId, accountId, json)) target.absolutePath else null
    }

    fun clear(
        context: Context,
        modeId: String,
        kind: String,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val current = entry(context, modeId, accountId) ?: return false
        val json = JSONObject()
            .put("id", modeId)
            .put("name", current.mode.name)
            .put("path", JSONArray().also { a -> if (kind != KIND_PATH) current.path.forEach { a.put(stepJson(it)) } })
            .put("play", JSONArray().also { a -> if (kind != KIND_PLAY) current.play.forEach { a.put(stepJson(it)) } })
            .put("autoPlay", if (kind == KIND_PLAY) false else current.autoPlay)
        return write(context, modeId, accountId, json)
    }

    private fun write(context: Context, modeId: String, accountId: String, json: JSONObject): Boolean = try {
        val file = fileFor(context, modeId, accountId)
        file.parentFile?.mkdirs()
        // Every writer here builds the document it knows about, so a key it does not name - the
        // repeat rule, today - would be dropped by a teach, a switch or a clear. What the file
        // already says is kept and what this call names wins, the same rule EventRows uses.
        val merged = JSONObject().apply {
            read(context, modeId, accountId)?.let { current ->
                for (key in current.keys()) put(key, current.get(key))
            }
            for (key in json.keys()) put(key, json.get(key))
        }
        // Every writer here rebuilds the arrays it owns, and a step JSON built from a FlowStep carries
        // no control key (a FlowStep has no such field) - so a switch flip would drop it and the next
        // teach would have nothing to carry by. It is copied from the file this write replaces, by slot.
        val previous = read(context, modeId, accountId)
        for (kind in listOf(KIND_PATH, KIND_PLAY)) {
            val fresh = merged.optJSONArray(kind) ?: continue
            val old = previous?.optJSONArray(kind) ?: continue
            val byId = HashMap<String, String>()
            for (j in 0 until old.length()) {
                val o = old.optJSONObject(j) ?: continue
                val control = o.optString(CONTROL)
                if (control.isNotBlank()) byId[o.optString("id")] = control
            }
            for (j in 0 until fresh.length()) {
                val o = fresh.optJSONObject(j) ?: continue
                if (o.optString(CONTROL).isNotBlank()) continue
                byId[o.optString("id")]?.let { control -> o.put(CONTROL, control) }
            }
        }
        file.writeJsonAtomic(merged.toString(2))
        true
    } catch (e: Exception) {
        false
    }

    private fun fileFor(context: Context, modeId: String, accountId: String) =
        File(modesDir(context, accountId), "$modeId.json")

    private fun modesDir(context: Context, accountId: String) =
        File(AccountStore.dir(context, accountId), "modes")

    private fun stepJson(step: FlowStep): JSONObject {
        val o = JSONObject()
            .put("id", step.id)
            .put("image", step.image ?: "")
            .put("action", step.action.name.lowercase())
            .put("repeat", step.repeat)
            .put("timeoutMs", step.timeoutMs)
            .put("fallback", step.fallback.name.lowercase())
            .put("threshold", step.threshold)
            .put("fw", step.frameWidth)
            .put("fh", step.frameHeight)
            .put("waitedMs", step.waitedMs)
            .put("screen", step.screen)
            // The fields the row file has always carried and this one did not. A mode step and a row
            // step are the same step saved two ways, and this writer named eleven keys while the
            // reader beside it asked for fourteen: the mask went, so the matcher pressed on the pixels
            // the mask exists to ignore; the press fraction went, so every mode press landed on the
            // centre of the match instead of where he pressed; repeatChosen went, so a repeat he
            // confirmed never repeated; and stable went, which the reader's own comment says was fixed
            // on the read side and stayed broken on the write side. Every save rewrites the whole file
            // through here, so one flip of a mode's switch was enough to lose what he had taught.
            .put("repeatChosen", step.repeatChosen)
            .put("stable", step.stable.toDouble())
                    .put("stableNear", step.stableNear.toDouble())
            .put("ref", step.ref ?: "")
            .put("matchX", step.matchX.toDouble())
            .put("matchY", step.matchY.toDouble())
            .put("x", step.pressX.toDouble())
            .put("y", step.pressY.toDouble())
            .put("pressFx", step.pressFx.toDouble())
            .put("pressFy", step.pressFy.toDouble())
            .put("waitMs", step.waitMs)
            // Which base that wait is on. A mode is saved by rebuilding this array from its steps, so a key this
            // writer does not name is gone on the next flip of a switch - and the marker is the only record that the
            // rebase pass has already moved the number, so losing it means the pause gets added a second time.
            .put("waitBase", step.waitBase)
            .put("timeoutOverrideMs", step.timeoutOverrideMs)
            .put("label", step.label)
            .put("effect", step.effect.word)
            // The app's own declaration, kept apart from his. Without this key a mode step came back as a
            // promise he never made: the recorder fills in effect=changed at teach time and marks it
            // effectDefault, the row reader keeps the mark, and this writer - the second way a step is
            // saved - dropped it. A press that changed nothing then reached the row's sentence as
            // «آخر 3 مرات الضغط مغيرش حاجة», the promise-broken line, instead of the observation.
            .put("effectDefault", step.effectDefaulted)
            .put("mask", step.mask ?: "")
        // The same shape the recorder writes: one key on the step the block starts at, one on the
        // step it ends at.
        if (step.loopTimes > 1) {
            o.put("loopStart", JSONObject().put("times", step.loopTimes).put("stopWhen", SWEEP_CONTROL_GONE))
        }
        if (step.loopEnd) o.put("loopEnd", true)
        return o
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
                    taught = Pictures.canSee(o.optString("image"))
                )
            )
        }
        return out
    }

    private fun steps(array: JSONArray?): List<FlowStep> {
        if (array == null) return emptyList()
        val out = ArrayList<FlowStep>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            // A step with no picture reads back with a null image: the runner passes over it.
            val image = o.optString("image").takeIf { it.isNotBlank() }
            out.add(
                FlowStep(
                    id = o.optString("id", "step-$i"),
                    image = image,
                    action = when (o.optString("action", "tap").lowercase()) {
                        "wait" -> StepAction.WAIT
                        // Every mode taught before the writer stopped doing it carries "finished" on
                        // its last step, and this reader turned that into "seen it, end the event" with
                        // no tap - so the last thing he pressed in those modes was never pressed. On
                        // the last step it reads as the press it was; the same word on a step that is
                        // not the last still means the end marker it always meant. The old value is
                        // accepted on purpose, so every mode already on his phone behaves like a newly
                        // taught one and no file has to be rewritten.
                        "finished" -> if (i == array.length() - 1) StepAction.TAP else StepAction.FINISHED
                        else -> StepAction.TAP
                    },
                    // The same rule as the row's own reader: a timeout he set by hand is what runs,
                    // and the taught one stays underneath it.
                    timeoutMs = EventRows.timeoutInForce(
                        o.optLong("timeoutOverrideMs", 0L),
                        o.optLong("timeoutMs", 15000L)
                    ).coerceIn(1000L, 120000L),
                    timeoutOverrideMs = o.optLong("timeoutOverrideMs", 0L),
                    // Where the picture was found and where he pressed inside it, in the row file's own
                    // keys: without these a mode's press went to the centre of the match.
                    matchX = o.optDouble("matchX", 0.0).toFloat(),
                    matchY = o.optDouble("matchY", 0.0).toFloat(),
                    pressX = o.optDouble("x", 0.0).toFloat(),
                    pressY = o.optDouble("y", 0.0).toFloat(),
                    pressFx = o.optDouble("pressFx", -1.0).toFloat(),
                    pressFy = o.optDouble("pressFy", -1.0).toFloat(),
                    waitMs = o.optLong("waitMs", 0L).takeIf { it > 0L } ?: 0L,
                    // And the base it is on, so a save keeps the marker the rebase pass wrote and a second pass
                    // knows this step is already moved.
                    waitBase = o.optString("waitBase", ""),
                    label = o.optString("label"),
                    // A mask path that is not there reads as no mask, the way the row reader treats it:
                    // a matcher handed a path it cannot open cannot say so, and the step then looks
                    // like a screen that changed.
                    mask = o.optString("mask").takeIf { it.isNotBlank() },
                    effect = StepEffect.of(o.optString("effect")),
                    // A step saved before this key existed reads as his own declaration, the way it read
                    // until the key was written: the mark only ever takes a promise away.
                    effectDefaulted = o.optBoolean("effectDefault", false),
                    ref = o.optString("ref").takeIf { it.isNotBlank() },
                    fallback = when (o.optString("fallback", "retry").lowercase()) {
                        "skip" -> StepFallback.SKIP
                        "stop" -> StepFallback.STOP
                        else -> StepFallback.RETRY
                    },
                    repeat = o.optBoolean("repeat", false),
                    repeatChosen = o.optBoolean("repeatChosen", false),
                    threshold = MatchThreshold.taught(o.optDouble("threshold", MatchThreshold.STEP)),
                    // The capture size it was taught at; 0 is a step taught before this was written.
                    frameWidth = o.optInt("fw", 0),
                    frameHeight = o.optInt("fh", 0),
                    loopTimes = o.optJSONObject("loopStart")?.optInt("times", 0)
                        ?: o.optInt("loopTimes", 0),
                    loopEnd = o.optBoolean("loopEnd", false),
                    waitedMs = o.optInt("waitedMs", 0).coerceIn(0, 60_000),
                    // Written with every teach (:517) and parsed for the card (:677), and dropped
                    // here - so every mode step read as "nothing measured" and the fragility guard
                    // never saw one. Absent is 0, which is the value that means never measured.
                    stable = o.optDouble("stable", 0.0).toFloat(),
                    // And the near pair beside it, for the same reason the line above exists: a field with no
                    // line here reads as zero on every mode step. Absent reads -1, the writer's sentinel for "no
                    // reading": 0 is a measured zero, and a mode step written before the key existed is neither
                    // measured nor zero.
                    stableNear = o.optDouble("stableNear", -1.0).toFloat(),
                    screen = o.optString("screen")
                )
            )
        }
        return out
    }
}

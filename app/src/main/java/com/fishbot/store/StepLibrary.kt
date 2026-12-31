package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The steps that are the same for every event, kept once.
 *
 * The way into the events window, the way to the profile centre, the way back: every row he teaches
 * carries its own copy of them. This is where one copy lives, and a row references it instead of
 * holding it. The row keeps its own steps - the ones that are only its own - and a shared one is
 * `{"ref": "lib-..."}` in the same list, in the same place, so the runner sees one path either way.
 *
 * Two things this deliberately does not do:
 *  - it never deletes a picture. A row that stops carrying its copy keeps the file it already had,
 *    and the row's own `image` stays in the JSON beside the ref, so a lost library entry falls back
 *    to the picture that was taught rather than breaking the event.
 *  - it never merges on a guess. The rule is in [StepMerge], it needs the same picture in the same
 *    place in the path of two different rows, and every rewrite is read back and counted before it
 *    is kept.
 */
data class LibraryStep(
    val id: String,
    val name: String,
    /** The one picture, in the library's own folder. */
    val image: String,
    val action: String,
    val repeat: Boolean,
    /**
     * Whether repeating this step was his decision, as opposed to what the step does.
     *
     * `repeat` is the behaviour; this is who decided it. The runner repeats a step only when both
     * are true, and a library entry that kept one without the other would give every row that
     * borrows the step a repeat he never asked for - or lose the one he did.
     */
    val repeatChosen: Boolean = false,
    val timeoutMs: Long,
    val fallback: String,
    val threshold: Double,
    val stable: Double,
    /**
     * The near pair's share, which fragile and the press are judged on; -1 when it was never kept.
     *
     * -1 is the recorder's sentinel for "no reading" and 0 is a measured zero - a crop that moved answers 0 on
     * purpose - so an entry written before the key existed must not read as either measured or zero.
     */
    val stableNear: Double = -1.0,
    val fragile: Boolean,
    val anchor: String,
    val hash: Long,
    val taughtAt: Long,
    /** The score this step got the first time it was found on a real screen, or -1 when unseen. */
    val seen: Double = -1.0,
    /** How many rows reference it, counted the last time it was written. */
    val uses: Int = 0,
    /**
     * How many times this entry's picture has been replaced. The step is the same step; only the
     * art changed, so the id stays and the count says how many pictures it has been through.
     */
    val rev: Int = 0,
    /**
     * The picture this entry had before the last repair, kept on disk and never deleted. A repair
     * that turns out to be wrong can be looked at against what it replaced, and the library still
     * never deletes a picture.
     */
    val prevImage: String = "",
    /**
     * How long he waited before pressing, in milliseconds, as the step was taught.
     *
     * It is part of how a step is played, not of what it looks like: the same button pressed after a
     * countdown and pressed immediately are two different rhythms, and a shared entry that dropped
     * it would give every row that borrows the step the wrong one. Zero means nobody taught a wait.
     */
    val waitedMs: Int = 0,
    /**
     * How old the frame was that this picture was cut from, in milliseconds, as the step was taught.
     *
     * Zero on every step taught before this was written, and on a step whose frame was fresh. Read by the
     * step's page, which says it when it is worth saying: a picture cut from an old frame is the cause
     * behind a step that never matches, and nothing else on that page can name it.
     */
    val cropAgeMs: Int = 0,
    /**
     * How far apart the two frames behind [stable] were, in milliseconds, as the step was taught.
     *
     * Zero on every step taught before this was written. Read by the step's page, which says it when the
     * gap is wide enough that a periodic animation could have been at the same phase twice - the one
     * thing that makes a "perfectly still" reading wrong on a slow phone.
     */
    val stableGapMs: Int = 0
) {
    fun toFlowStep(): FlowStep = FlowStep(
        id = id,
        image = image,
        // No "finished" branch: the library has no last step, so the word can only be a legacy one,
        // and it is normalised on load (libraryAction) and on write (the candidate's word) - nothing
        // can reach this function carrying it. The branch that mapped it was dead the day those two
        // landed, and a dead branch on the page that explains behaviour is how it comes back.
        action = when (action.lowercase()) {
            "wait" -> StepAction.WAIT
            else -> StepAction.TAP
        },
        timeoutMs = timeoutMs.coerceIn(1000L, 120000L),
        fallback = when (fallback.lowercase()) {
            "skip" -> StepFallback.SKIP
            "stop" -> StepFallback.STOP
            else -> StepFallback.RETRY
        },
        repeat = repeat,
        // The choice is part of the step, not of the row that taught it: without this line the
        // library keeps the behaviour and every row that borrows it loses who decided.
        repeatChosen = repeatChosen,
        threshold = MatchThreshold.taught(threshold),
        ref = id,
        // The rhythm is part of the step, not of the row that taught it: without this line the
        // library keeps the wait and every run that plays a shared step presses without it.
        waitedMs = waitedMs,
        // Carried here for the same reason `stable` had to be: the field is on this class, read from the
        // JSON and written back, and the function that turns it into the step a run and a page use dropped
        // it - so a library step always read as taught from a fresh frame.
        cropAgeMs = cropAgeMs,
        // Same rule as the line above it: a field on this class that this function does not pass is a
        // field every library step reads as zero.
        stableGapMs = stableGapMs,
        // How still the control was when he taught it. The library has kept it since the beginning
        // (Step.stable, written with every teach) and this function dropped it, so every step that
        // arrived through the shared library read as "nothing measured" - and a step taught on a
        // moving control protects only the row that taught it. Same silence as the row reader's, in
        // the second of the four doors.
        stable = stable.toFloat(),
        stableNear = stableNear.toFloat(),
        // The verdict this entry's own numbers produce, computed on read by `MatchThreshold.storedFragile`. Without
        // this line every entry arrived at a run as not fragile whatever its readings said, because FlowStep's
        // default is false and nothing else wrote it - so a shared step judged fragile pressed on the first match
        // in every row that borrowed it.
        fragile = fragile
    )
}

/**
 * The word a library entry is read with.
 *
 * The library has no last step, so "finished" in an entry can only be a legacy last step - learned
 * before the candidate guard existed, or already on his phone from before it. It reads as the press it
 * was, which is what the row reader does with its own last step. A blank word is a tap, the default
 * every other reader uses.
 */
internal fun libraryAction(word: String): String =
    if (word.equals("finished", ignoreCase = true) || word.isBlank()) "tap" else word

object StepLibrary {

    private const val FILE = "steps.json"
    private const val DIR = "steps"

    /**
     * The one lock every write to steps.json takes.
     *
     * The library is a single document that three things change: a teach, the score a run got on a
     * shared step, and the startup pass that counts how many rows use one. Two of them read the
     * list, change their own entry and write the whole thing back, so the second write put back the
     * list it had read a moment earlier and the other change was gone.
     */
    private val LIBRARY_LOCK = Any()

    /** What one migration pass did, in numbers he can be shown. */
    data class Report(
        val shared: Int,
        val placed: Int,
        val rowsRewritten: Int,
        val skipped: Int,
        /** Steps that looked alike and were deliberately left with their own pictures. */
        val leftAlone: Int = 0
    ) {
        val didNothing: Boolean get() = shared == 0 && rowsRewritten == 0
        fun line(): String = when {
            shared == 0 && leftAlone == 0 -> "مفيش خطوات مشتركة جديدة"
            shared == 0 -> "مفيش خطوات اتشاركت — $leftAlone خطوة شكلها متشابه واتسابت زي ما هي"
            else -> "خطوات مشتركة: $shared خطوة، اتحطت في $placed مكان، واتعدّل $rowsRewritten ملف" +
                if (leftAlone > 0) " — و$leftAlone خطوة اتسابت زي ما هي" else ""
        }
    }

    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<LibraryStep>>()

    /** The data the last completed pass ran against, and whether a pass is running right now. */
    @Volatile private var passedStamp: String? = null
    @Volatile private var passRunning: Boolean = false

    fun file(context: Context): File = File(context.filesDir, FILE)

    fun imagesDir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    // ---- reading ---------------------------------------------------------------------------

    /**
     * The library as it is now.
     *
     * A file that cannot be read is not cached as an empty library: that would hide every shared
     * step from every row until the process restarted, and - before [update] - the next write would
     * have replaced the whole file with the one entry it was adding.
     */
    fun all(context: Context): List<LibraryStep> {
        cache[key(context)]?.let { return it }
        val steps = readOrNull(context) ?: return emptyList()
        cache[key(context)] = steps
        return steps
    }

    fun get(context: Context, id: String): LibraryStep? = all(context).firstOrNull { it.id == id }

    /** The step a row's `ref` points at, or null when the library no longer has it. */
    fun resolve(context: Context, ref: String): FlowStep? = get(context, ref)?.toFlowStep()

    /** Drops the in-memory copy: the next read comes from the file. */
    fun invalidate(context: Context) {
        cache.remove(key(context))
    }

    private fun key(context: Context): String = context.filesDir.absolutePath

    /**
     * The library format this build writes, and the highest one it will read.
     *
     * A file from a newer build is refused rather than half-read: its steps may carry fields this
     * build has no field for, and every write here rebuilds the document from what it parsed - so
     * reading a newer file and then saving would delete what it did not understand. Refused, it is
     * left exactly as it is, and the line says why.
     */
    private const val VERSION = 1

    /** The library, or null when the file is there and cannot be read. No file is an empty library. */
    private fun readOrNull(context: Context): List<LibraryStep>? {
        val f = file(context)
        if (!f.isFile) return emptyList()
        return try {
            val root = JSONObject(f.readText())
            val version = root.optInt("version", VERSION)
            if (version > VERSION) {
                SafetyLog.write(
                    context,
                    "step library is version $version and this build reads $VERSION — left alone, nothing written"
                )
                null
            } else {
                parse(root)
            }
        } catch (e: Exception) {
            null
        }
    }

    internal fun parse(root: JSONObject): List<LibraryStep> {
        val array = root.optJSONArray("steps") ?: return emptyList()
        val out = ArrayList<LibraryStep>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val image = o.optString("image")
            // An entry with no id or no picture is not a step anybody can play.
            if (id.isBlank() || image.isBlank()) continue
            out.add(
                LibraryStep(
                    id = id,
                    name = o.optString("name", id),
                    image = image,
                    // A library entry has no notion of a last step, so the only "finished" one can
                    // hold is a legacy last step learned before the candidate guard existed - and an
                    // entry already on his phone was written with it. It reads as the press it was,
                    // the same rule the row reader applies to its own last step.
                    action = libraryAction(o.optString("action")),
                    repeat = o.optBoolean("repeat", false),
                    repeatChosen = o.optBoolean("repeatChosen", false),
                    timeoutMs = o.optLong("timeoutMs", 15000L),
                    fallback = o.optString("fallback", "retry"),
                    threshold = MatchThreshold.taught(o.optDouble("threshold", MatchThreshold.STEP)),
                    // -1 for an absent key: the writer's sentinel, so "no reading" survives the read instead of
                    // arriving as a measured zero that the fragile rule would honour.
                    stable = o.optDouble("stable", -1.0),
                    stableNear = o.optDouble("stableNear", -1.0),
                    // The same rule the runner applies, so an entry cannot be fragile on a page and not in a run.
                    // The read side computes it; put() merges it with `||`, so a stale flag heals on the next write.
                    fragile = MatchThreshold.storedFragile(
                        o.optDouble("stable", -1.0).toFloat(),
                        o.optDouble("stableNear", -1.0).toFloat(),
                        o.optBoolean("fragile", false)
                    ),
                    anchor = o.optString("anchor", ""),
                    hash = o.optString("hash", "").toLongOrNull(16) ?: 0L,
                    taughtAt = o.optLong("taughtAt", 0L),
                    seen = o.optDouble("seen", -1.0),
                    uses = o.optInt("uses", 0),
                    rev = o.optInt("rev", 0),
                    prevImage = o.optString("prevImage", ""),
                    waitedMs = o.optInt("waitedMs", 0),
                    cropAgeMs = o.optInt("cropAgeMs", 0),
                    stableGapMs = o.optInt("stableGapMs", 0)
                )
            )
        }
        return out
    }

    /**
     * Read the library, change it and write it back as one step, under one lock, from the file as it
     * is at that moment.
     *
     * Every writer used to read the list, change its own part and write the whole thing back: a
     * teach landing while the startup migration pass was adding the step it had just learned put
     * back the list it had read a moment earlier, and one of the two entries was gone. The entries
     * are his taught steps - the one thing this app must never lose - so the read and the write are
     * now one transaction, and the change is always made against what is on disk.
     *
     * False means nothing was written: a file that is there and cannot be read is left exactly as
     * it is, because replacing it with the one entry in hand would lose every other one.
     */
    /**
     * [update], for a caller that knows whether it changed anything: the change lambda answers true
     * when the list was modified, and only then is it written.
     *
     * noteScore runs on a matched press. A step that scored what it already scored has nothing to
     * write, and rewriting the whole library to say so is a parse and an atomic rename per press.
     */
    private fun updateIfChanged(context: Context, change: (MutableList<LibraryStep>) -> Boolean): Boolean =
        synchronized(LIBRARY_LOCK) {
            val current = readOrNull(context)
            if (current == null) {
                SafetyLog.write(context, "step library not written: steps.json could not be read")
                return@synchronized false
            }
            val steps = current.toMutableList()
            if (!change(steps)) return@synchronized true
            write(context, steps)
        }

    /**
     * Raises one library step's threshold, for every row that borrows its picture.
     *
     * The library is where a ref'd step's number lives, and it is one entry for every row that uses
     * it: the change is written against what is on disk, under the same lock as every other writer,
     * so a teach landing at the same moment cannot put the old list back.
     */
    fun setThreshold(context: Context, stepId: String, threshold: Double): Boolean {
        if (stepId.isBlank()) return false
        val value = threshold.coerceIn(
            com.fishbot.learn.ThresholdPolicy.FLOOR,
            com.fishbot.learn.ThresholdPolicy.CEILING
        )
        var hit = false
        val ok = updateIfChanged(context) { steps ->
            var changed = false
            for (i in steps.indices) {
                if (steps[i].id != stepId) continue
                hit = true
                if (steps[i].threshold == value) continue
                steps[i] = steps[i].copy(threshold = value)
                changed = true
            }
            changed
        }
        return ok && hit
    }

    private fun update(context: Context, change: (MutableList<LibraryStep>) -> Unit): Boolean =
        synchronized(LIBRARY_LOCK) {
            val current = readOrNull(context)
            if (current == null) {
                SafetyLog.write(context, "step library not written: steps.json could not be read")
                return@synchronized false
            }
            val steps = current.toMutableList()
            change(steps)
            write(context, steps)
        }


    /**
     * One entry as the file holds it, and the one place its keys are written.
     *
     * Its own function so a test can round-trip an entry through [parse] without a file or a Context - which is
     * the check StepKeySetsTest cannot make, because a key missing from BOTH the writer and the reader passes it.
     */
    internal fun stepJson(step: LibraryStep): JSONObject =
        JSONObject()
            .put("id", step.id)
            .put("name", step.name)
                    .put("image", step.image)
                    .put("action", step.action)
                    .put("repeat", step.repeat)
                    .put("repeatChosen", step.repeatChosen)
                    .put("timeoutMs", step.timeoutMs)
                    .put("fallback", step.fallback)
                    .put("threshold", step.threshold)
                    .put("stable", step.stable)
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchor)
                    .put("hash", java.lang.Long.toHexString(step.hash))
                    .put("taughtAt", step.taughtAt)
                    .put("seen", step.seen)
                    .put("uses", step.uses)
                    .put("rev", step.rev)
                    .put("prevImage", step.prevImage)
                    .put("waitedMs", step.waitedMs)
                    .put("cropAgeMs", step.cropAgeMs)
                    .put("stableGapMs", step.stableGapMs)
            .put("stableNear", step.stableNear)

    private fun write(context: Context, steps: List<LibraryStep>): Boolean = try {
        val array = JSONArray()
        for (step in steps) {
            array.put(stepJson(step))
        }
        file(context).writeJsonAtomic(JSONObject().put("version", VERSION).put("steps", array).toString(2))
        invalidate(context)
        true
    } catch (e: Exception) {
        SafetyLog.write(context, "step library write failed: ${e.message}")
        false
    }

    // ---- the picture's fingerprint ----------------------------------------------------------

    /**
     * A 64-bit average hash of a step's picture: each of 64 cells is one bit, set when that cell is
     * brighter than the picture's own average. It survives a re-render, a small shift of the same
     * button and a change of tint, which is what makes it usable for recognising that two rows were
     * taught the same button.
     *
     * A picture with no detail at all - every cell on one side of the average - gives a hash that
     * cannot tell anything from anything, so it is reported as zero: never merged.
     */
    fun hash(bitmap: Bitmap?): Long {
        if (bitmap == null) return 0L
        val small = try {
            Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        } catch (e: Exception) {
            return 0L
        }
        val pixels = IntArray(64)
        small.getPixels(pixels, 0, 8, 0, 0, 8, 8)
        val grey = IntArray(64)
        var sum = 0L
        for (i in 0 until 64) {
            val p = pixels[i]
            val v = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            grey[i] = v
            sum += v
        }
        val average = sum / 64
        var hash = 0L
        var set = 0
        for (i in 0 until 64) {
            if (grey[i] >= average) {
                hash = hash or (1L shl i)
                set++
            }
        }
        return if (set == 0 || set == 64) 0L else hash
    }

    fun hashOf(path: String?): Long = print(path)?.hash ?: 0L

    /**
     * What a step's picture is, measured once: the 64-bit hash that decides whether two steps are
     * worth comparing, and the 64x64 grey copy that decides whether they really are the same.
     */
    class Print(val hash: Long, val grey: IntArray)

    fun print(path: String?): Print? {
        if (path.isNullOrBlank()) return null
        return try {
            printOf(BitmapFactory.decodeFile(path))
        } catch (e: Exception) {
            null
        }
    }

    fun printOf(bitmap: Bitmap?): Print? {
        if (bitmap == null) return null
        val size = StepVerify.SIZE
        val small = try {
            Bitmap.createScaledBitmap(bitmap, size, size, true)
        } catch (e: Exception) {
            return null
        }
        val pixels = IntArray(size * size)
        small.getPixels(pixels, 0, size, 0, 0, size, size)
        val grey = IntArray(size * size)
        for (i in grey.indices) {
            val p = pixels[i]
            grey[i] = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        return Print(StepMerge.hashOfGrey(grey), grey)
    }

    // ---- one entry -------------------------------------------------------------------------

    /**
     * Puts one taught step into the library, copying its picture into the library's own folder so
     * the entry does not depend on the row that happened to teach it.
     */
    fun put(
        context: Context,
        name: String,
        picture: File?,
        action: String = "tap",
        repeat: Boolean = false,
        repeatChosen: Boolean = false,
        timeoutMs: Long = 15000L,
        fallback: String = "retry",
        threshold: Double = MatchThreshold.STEP,
        stable: Double = 0.0,
        /**
         * The near pair's share; -1.0 keeps whatever the entry already holds, the same rule as the choice, and 0.0
         * is a measured zero that overwrites it.
         */
        stableNear: Double = -1.0,
        fragile: Boolean = false,
        anchor: String = "",
        waitedMs: Int = 0
    ): LibraryStep? {
        if (picture == null || !picture.isFile) return null
        val hash = hashOf(picture.absolutePath)
        if (hash == 0L) return null
        // An entry is found by the picture it carries, not only by the id its picture would earn.
        // A repaired entry keeps its id and takes the new picture's hash, so the two stop agreeing:
        // looking the entry up by its hash is what keeps one picture from becoming two entries.
        val current = all(context).firstOrNull { it.hash == hash && it.hash != 0L }
        val id = current?.id ?: StepMerge.ref(hash)
        // The picture the entry already has is the one every row reads; only a missing or empty
        // file is written, so a teach of the same picture cannot undo a repair.
        val kept = current?.image?.takeIf { File(it).length() > 0L }
        val target = File(imagesDir(context), "$id.png")
        val image = kept ?: target.absolutePath
        if (kept == null) {
            // Whole or not at all, and an empty file is a copy that never finished: a copy killed
            // halfway used to leave a truncated png under the name every row that references this
            // step reads, and because the file existed it was never written again.
            if (target.length() <= 0L && !picture.copyFileAtomic(target)) {
                SafetyLog.write(context, "step library copy failed: $id")
                return null
            }
        }
        var merged: LibraryStep? = null
        val saved = update(context) { steps ->
            // Found by the picture it carries first, then by the id that picture would earn: a
            // writer that landed between the read above and this lock is found rather than
            // duplicated.
            var at = steps.indexOfFirst { it.hash == hash && it.hash != 0L }
            if (at < 0) at = steps.indexOfFirst { it.id == id }
            val existing = if (at >= 0) steps[at] else null
            val step = LibraryStep(
                id = existing?.id ?: id,
                name = name.ifBlank { existing?.name ?: id },
                image = existing?.image?.takeIf { File(it).length() > 0L } ?: image,
                action = action,
                repeat = repeat,
                // A put that is told nothing about the choice must not erase one already made:
                // the entry keeps his decision until he changes it.
                repeatChosen = repeatChosen || existing?.repeatChosen == true,
                timeoutMs = timeoutMs,
                fallback = fallback,
                threshold = threshold,
                stable = stable,
                // A put that is told nothing keeps what the entry already holds, like the choice above: -1 means
                // "not measured here", and it must not erase a number another teach measured. The test is >= 0,
                // not > 0, because a measured zero is a reading - a crop that moved answers 0 on purpose - and the
                // old > 0 read it as "told nothing" and kept the number it was meant to replace.
                stableNear = if (stableNear >= 0.0) stableNear else (existing?.stableNear ?: -1.0),
                fragile = fragile || (existing?.fragile ?: false),
                anchor = anchor.ifBlank { existing?.anchor ?: "" },
                hash = hash,
                taughtAt = existing?.taughtAt ?: System.currentTimeMillis(),
                seen = existing?.seen ?: -1.0,
                uses = existing?.uses ?: 0,
                rev = existing?.rev ?: 0,
                prevImage = existing?.prevImage ?: "",
                // A caller that knows nothing about the rhythm does not erase the one on record.
                waitedMs = if (waitedMs > 0) waitedMs else existing?.waitedMs ?: 0
            )
            if (at >= 0) steps[at] = step else steps.add(step)
            merged = step
        }
        return if (saved) merged else null
    }

    /**
     * Replaces one shared step's picture without changing which step it is.
     *
     * The entry's identity used to be its picture: the id is made from the picture's hash, so the
     * only way to correct one was to make a different entry - which every row that borrows the old
     * one would never see. Accepting a corrected picture therefore dropped the borrow and copied the
     * picture into the one row, and a single reskin of a shared control cost one repair per event,
     * each needing its own run from step 0, with three failed runs benching a row. This keeps the
     * id, the day it was taught and how many rows use it, and changes the picture and its hash: every
     * row that references it resolves the new picture at once. What was measured on the old picture
     * does not cross - see the copy below for which fields and why.
     *
     * The old picture is kept on disk and named in [LibraryStep.prevImage]; nothing here deletes a
     * picture.
     */
    fun repair(context: Context, id: String, picture: File?): LibraryStep? {
        if (picture == null || !picture.isFile || picture.length() == 0L) return null
        val hash = hashOf(picture.absolutePath)
        if (hash == 0L) return null
        var repaired: LibraryStep? = null
        val saved = update(context) { steps ->
            val at = steps.indexOfFirst { it.id == id }
            if (at < 0) return@update
            val entry = steps[at]
            // The same picture again is not a repair. Nothing compared the hashes, so every press of «صلّح» bumped
            // the rev and copied another file into the library folder - and a card that had said the repair failed
            // sent him straight back to press it again.
            if (hash == entry.hash) {
                repaired = entry
                return@update
            }
            val rev = entry.rev + 1
            val target = File(imagesDir(context), "$id-r$rev.png")
            if (target.length() <= 0L && !picture.copyFileAtomic(target)) {
                SafetyLog.write(context, "step library repair copy failed: $id")
                return@update
            }
            val fresh = entry.copy(
                image = target.absolutePath,
                hash = hash,
                rev = rev,
                prevImage = entry.image,
                // Everything measured on the picture that was just replaced goes with it. -1 is this writer's
                // sentinel for "no reading" and 0 is a measured zero - a crop that moved answers 0 on purpose - so
                // an old number must not survive here and be read as a reading of the new art. Left in place, a
                // shared step re-skinned on a control that moved completely kept 0.9 from the old crop, and
                // [MatchThreshold.storedFragile] told every row that borrows it the step was safe to press on the
                // first match - and that number also fed the «هش» chip and `fragileCount` on rows that never showed
                // that picture.
                //
                // No caller has a reading of the new picture to pass: both hand over a bare file (the repair card
                // carries a [com.fishbot.record.FailedFrame.Pending], which is the candidate file and the old
                // picture's score, and [EventRows.acceptCandidate] is given a candidate file), and stillness is
                // measured from two frames during a teach, not from one crop. So the sentinel is written
                // explicitly, never an old number and never a zero that would read as a measurement.
                stable = -1.0,
                stableNear = -1.0,
                // A repaired entry is not fragile until a run says so - the rule the row's own steps follow.
                fragile = false,
                // The old picture's best score is the same kind of number and goes for the same reason: [Fragility]
                // reads `seen` to write «الدرجة نزلت من 94% لـ 71%», and across a repair that sentence compares the
                // scores of two different pictures - which is exactly what `StepCarry.measured` already refuses for
                // a row's step. The entry's history (its id, the day it was taught, its uses) stays; the numbers
                // measured on the art do not.
                seen = -1.0,
                // And the bar, which is the same kind of number: a bar raised to 0.90 for the old crop then judged
                // the new art on every row that borrows this entry - and the new art has never cleared it once on
                // its own, MARGIN is 0.03, so the step sat under the bar, failed every time, and three failures
                // benched a row that was repaired. ThresholdPolicy.afterNewPicture answers null when there is no
                // raise to drop, so an ordinary repair keeps the number it had.
                threshold = com.fishbot.learn.ThresholdPolicy.afterNewPicture(
                    from = entry.threshold,
                    taught = com.fishbot.record.MatchThreshold.STEP
                )?.to ?: entry.threshold,
                // The note under a fragile step names the old picture's drop, and the place the old control was
                // found is not where this one may be.
                anchor = "",
                // Both describe the frame the old crop was cut from. This one was cut from a different frame, and
                // its age and the gap between its two frames were never recorded: zero is this file's "nothing
                // recorded", the value every step taught before those keys existed carries.
                cropAgeMs = 0,
                stableGapMs = 0
            )
            steps[at] = fresh
            repaired = fresh
        }
        return if (saved) repaired else null
    }

    /**
     * A shared step that scores worse on a real screen is marked fragile once, for every row that
     * uses it, so one weakening is not reported once per event. Returns true when it just turned
     * fragile, which is worth saying out loud.
     *
     * [bar] is the threshold the step was judged at in the run that produced [score]: the caller passes
     * the same AdaptiveThreshold.effective number the runner used, which can sit under this entry's own
     * threshold once the history supports a lower one. Without it a shared step was called fragile for
     * scoring 0.82 while every row that uses it was running it at 0.80. A negative bar means the caller
     * has no run to point at and the entry's own threshold is used.
     */
    fun noteScore(context: Context, id: String, score: Double, bar: Double = -1.0): Boolean {
        var note: String? = null
        val written = updateIfChanged(context) { steps ->
            val at = steps.indexOfFirst { it.id == id }
            if (at < 0) return@updateIfChanged false
            val step = steps[at]
            // The same rule the row's own steps use, against this entry's bar: at or above it the step is
            // not fragile and the flag comes off, under it the flag goes on once. A shared step that is
            // marked here is marked in every row that references it, and one that recovers is cleared in
            // them too - the library is where the picture lives.
            val after = com.fishbot.record.Fragility.after(
                seen = step.seen,
                fragile = step.fragile,
                anchor = step.anchor,
                score = score,
                threshold = if (bar > 0.0) bar else step.threshold
            ) ?: return@updateIfChanged false
            steps[at] = step.copy(
                seen = if (after.seen >= 0.0) after.seen else step.seen,
                fragile = after.fragile,
                anchor = after.anchor
            )
            note = after.anchor
            true
        }
        if (!written) return false
        val text = note ?: return false
        // Written into every row that references the entry, clearing included: a row that still said «هش»
        // about a picture that now scores over the bar would send him to re-teach a step that works.
        markRowsFragile(context, id, text)
        return true
    }

    /** Writes the fragile flag into every row step that references it, so the list can show it. */
    private fun markRowsFragile(context: Context, id: String, note: String) {
        for (doc in documents(context)) {
            val json = doc.json() ?: continue
            var changed = false
            for (side in doc.sides) {
                val array = json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val step = array.optJSONObject(i) ?: continue
                    if (step.optString("ref") != id) continue
                    step.put("fragile", note.isNotBlank())
                    if (note.isBlank()) step.remove("anchor") else step.put("anchor", note)
                    changed = true
                }
            }
            if (changed) doc.write(json)
        }
    }

    // ---- learning the shared ones from what he already taught ------------------------------

    /**
     * Finds the steps that are already the same across the rows he taught and makes them shared.
     *
     * Safe to call on every start: a step that already references the library is not a candidate,
     * so a second pass finds nothing and writes nothing. Every document is read back and its step
     * counts compared before the rewrite is kept; a document that does not match is put back as it
     * was, and the pass says so instead of leaving a path short.
     */
    fun migrate(context: Context): Report {
        val docs = documents(context).mapNotNull { doc ->
            val text = doc.text() ?: return@mapNotNull null
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                return@mapNotNull null
            }
            Parsed(doc, json, text)
        }
        if (docs.isEmpty()) return Report(0, 0, 0, 0)

        // Every step that could be shared, measured from the picture it already has: the hash that
        // groups it with its lookalikes, and the 32x32 copy that has to agree before it is merged.
        val candidates = ArrayList<StepCandidate>()
        val prints = HashMap<String, IntArray>()
        for (parsed in docs) {
            for (side in parsed.doc.sides) {
                val array = parsed.json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val step = array.optJSONObject(i) ?: continue
                    if (step.optString("ref").isNotBlank()) continue
                    val image = step.optString("image").takeIf { it.isNotBlank() } ?: continue
                    val print = print(image) ?: continue
                    val hash = print.hash
                    if (hash == 0L) continue
                    prints[placeOf(parsed.doc.owner, side, i)] = print.grey
                    candidates.add(
                        StepCandidate(
                            owner = parsed.doc.owner,
                            side = side,
                            index = i,
                            count = array.length(),
                            id = step.optString("id", "$side-$i"),
                            hash = hash,
                            // A row's last step carries the old word "finished" on every row taught
                            // before the writer stopped writing it, and the library has no notion of a
                            // last step: learned as it stands, that word ends the event in every row
                            // that borrows the picture. It is learned as the press it was.
                            action = if (i == array.length() - 1 &&
                                step.optString("action").equals("finished", ignoreCase = true)
                            ) "tap" else step.optString("action", "tap"),
                            repeat = step.optBoolean("repeat", false)
                        )
                    )
                }
            }
        }
        // A hash groups lookalikes; the pictures then decide. A member whose picture does not match
        // the seed's within the tight bound keeps its own picture, and a group that falls below two
        // rows is not a shared step at all: it is left alone and counted, because one wrong merge
        // would leave a row playing a picture it never taught.
        var leftAlone = 0
        val clusters = ArrayList<SharedCluster>()
        for (cluster in StepMerge.clusters(candidates)) {
            val seedGrey = prints[placeOf(cluster.seed.owner, cluster.seed.side, cluster.seed.index)]
            if (seedGrey == null) {
                leftAlone += cluster.members.size
                continue
            }
            val kept = ArrayList<StepCandidate>()
            for (member in cluster.members) {
                val grey = prints[placeOf(member.owner, member.side, member.index)]
                if (grey != null && StepVerify.samePicture(seedGrey, grey)) kept.add(member) else leftAlone++
            }
            if (kept.map { it.owner }.distinct().size < 2) {
                leftAlone += kept.size
                continue
            }
            clusters.add(SharedCluster(cluster.ref, cluster.seed, kept))
        }
        if (clusters.isEmpty()) return Report(0, 0, 0, 0, leftAlone)

        // The library entries first: each one keeps one picture, copied out of the row that taught it.
        var learned = 0
        for (cluster in clusters) {
            val seed = seedStepOf(docs, cluster.seed)
            val picture = seed?.optString("image")?.takeIf { it.isNotBlank() }?.let { File(it) }
            val saved = put(
                context = context,
                name = nameFor(cluster.seed.side, cluster.seed.role),
                picture = picture,
                // The candidate's word, not the raw document's: the candidate is where a legacy last
                // step's "finished" was turned into the press it was (see StepCandidate above), and
                // reading the document again threw that away - the entry was written with the word the
                // guard exists to remove, and every row that borrows the picture plays it back.
                action = cluster.seed.action,
                repeat = seed?.optBoolean("repeat", cluster.seed.repeat) ?: cluster.seed.repeat,
                // The choice is read from the row's own document, which is where a teach writes it;
                // the candidate carries the behaviour and not the decision.
                repeatChosen = seed?.optBoolean("repeatChosen", false) ?: false,
                timeoutMs = seed?.optLong("timeoutMs", 15000L) ?: 15000L,
                fallback = seed?.optString("fallback", "retry") ?: "retry",
                threshold = MatchThreshold.taught(seed?.optDouble("threshold", MatchThreshold.STEP) ?: MatchThreshold.STEP),
                stable = seed?.optDouble("stable", 0.0) ?: 0.0,
                fragile = seed?.optBoolean("fragile", false) ?: false,
                anchor = seed?.optString("anchor", "") ?: ""
            )
            if (saved != null) learned++
        }
        if (learned == 0) return Report(0, 0, 0, 0, leftAlone)

        // Then the references, one document at a time, verified before the write is kept.
        var rewritten = 0
        var placed = 0
        var skipped = 0
        for (parsed in docs) {
            val before = stepCounts(parsed.json, parsed.doc.sides)
            val mine = clusterPlaces(clusters, parsed.doc.owner)
            if (mine == 0) continue
            for (cluster in clusters) {
                for (member in cluster.members) {
                    if (member.owner != parsed.doc.owner) continue
                    val array = parsed.json.optJSONArray(member.side) ?: continue
                    val step = array.optJSONObject(member.index) ?: continue
                    if (step.optString("ref").isNotBlank()) continue
                    step.put("ref", cluster.ref)
                    placed++
                }
            }
            // Written back only while the file still holds the text this pass read. A row he
            // taught again while the pass was running is newer than anything this pass has, and
            // the pass has no business replacing it with its own copy of the old one - which is
            // exactly what the old rollback below did, and it undid a fresh teach.
            val kept = parsed.doc.replaceIfUnchanged(parsed.original, parsed.json.toString(2)) { after ->
                sameShape(runCatching { JSONObject(after) }.getOrNull(), before)
            }
            if (kept) {
                rewritten++
            } else {
                // Nothing is put back by hand any more: replaceIfUnchanged restores the old bytes
                // itself when its own check fails, and never touched the file when the row had
                // changed. Either way the row is as he left it, and the next pass picks it up.
                skipped++
                placed -= mine
            }
        }
        updateUses(context)
        return Report(learned, placed, rewritten, skipped, leftAlone)
    }

    /** How many steps of one document a pass would have rewritten, for the report after a rollback. */
    private fun clusterPlaces(clusters: List<SharedCluster>, owner: String): Int =
        clusters.sumOf { cluster -> cluster.members.count { it.owner == owner } }

    /**
     * Makes sure the shared steps have been learned from the rows as they are now, on a worker.
     *
     * It never blocks and never decodes a picture on the caller's thread: a run that starts before
     * the pass has finished plays the rows as they are, each step with its own picture, which is
     * exactly what they were before the pass. A pass that already covers the current data does
     * nothing at all, so asking often costs a file listing and no more.
     */
    fun ensureMigrated(context: Context) {
        if (passRunning) return
        val app = context.applicationContext
        passRunning = true
        Thread {
            try {
                val current = stamp(app)
                if (current != passedStamp) {
                    val report = migrate(app)
                    passedStamp = current
                    if (!report.didNothing) SafetyLog.write(app, "steps: ${report.line()}")
                }
            } catch (e: Throwable) {
                // A failed pass leaves every row as it was; the next one tries again.
                SafetyLog.write(app, "step library pass failed: ${e.message}")
            } finally {
                passRunning = false
            }
        }.start()
    }

    /** A cheap fingerprint of the taught data: every document's name, size and time. */
    private fun stamp(context: Context): String {
        val parts = ArrayList<String>()
        for (doc in documents(context)) {
            val file = doc.file
            parts.add("${file.name}:${file.length()}:${file.lastModified()}")
        }
        return parts.sorted().joinToString("|")
    }

    /**
     * A row that was just taught takes the shared steps it already has, so teaching an event does
     * not store a second copy of the way in. It goes through the same worker as everything else: a
     * teach is not the moment to walk every row's pictures.
     */
    fun adopt(context: Context) = ensureMigrated(context)

    private fun updateUses(context: Context) {
        val counts = HashMap<String, MutableSet<String>>()
        for (doc in documents(context)) {
            val json = doc.json() ?: continue
            for (side in doc.sides) {
                val array = json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val ref = array.optJSONObject(i)?.optString("ref").orEmpty()
                    if (ref.isBlank()) continue
                    counts.getOrPut(ref) { HashSet() }.add(doc.owner)
                }
            }
        }
        update(context) { steps ->
            for (i in steps.indices) {
                val uses = counts[steps[i].id]?.size ?: 0
                if (uses != steps[i].uses) steps[i] = steps[i].copy(uses = uses)
            }
        }
    }

    private fun nameFor(side: String, role: String): String {
        val place = when (role) {
            "first" -> "أول خطوة"
            "last" -> "آخر خطوة"
            else -> "خطوة $role"
        }
        val which = when (side) {
            "play" -> "جوه الحدث"
            "steps" -> "داخل الحدث"
            else -> "في المسار"
        }
        return "$place $which"
    }

    private fun placeOf(owner: String, side: String, index: Int): String = "$owner|$side|$index"

    private fun seedStepOf(docs: List<Parsed>, seed: StepCandidate): JSONObject? {
        val parsed = docs.firstOrNull { it.doc.owner == seed.owner } ?: return null
        return parsed.json.optJSONArray(seed.side)?.optJSONObject(seed.index)
    }

    private fun stepCounts(json: JSONObject, sides: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (side in sides) out[side] = json.optJSONArray(side)?.length() ?: 0
        return out
    }

    /** The rewrite kept every step of every side: nothing was dropped on the way. */
    private fun sameShape(after: JSONObject?, before: Map<String, Int>): Boolean {
        if (after == null) return false
        for ((side, count) in before) {
            if ((after.optJSONArray(side)?.length() ?: 0) != count) return false
        }
        return true
    }

    // ---- the files that hold taught rows ----------------------------------------------------

    /**
     * One taught document: a row of the events window (its way in and its steps inside) or an
     * event recorded straight into the profile.
     *
     * The same row can sit in the shared folder and in an account folder; the shared folder is read
     * first and is the one rewritten, because that is the copy the app actually reads.
     */
    class Doc(val file: File, val sides: List<String>, val owner: String) {
        fun text(): String? = try {
            if (file.isFile) file.readText() else null
        } catch (e: Exception) {
            null
        }

        fun json(): JSONObject? = text()?.let {
            try {
                JSONObject(it)
            } catch (e: Exception) {
                null
            }
        }

        fun write(json: JSONObject): Boolean = writeText(json.toString(2))

        fun writeText(text: String): Boolean = try {
            file.writeJsonAtomic(text)
            true
        } catch (e: Exception) {
            false
        }

        /**
         * Writes [replacement] only if the file still holds [expected], and only if the result
         * passes [verify]. See [replaceIfUnchanged]: a row that changed while the pass was running
         * is left alone, and one whose rewrite does not come out whole gets its old bytes back.
         */
        fun replaceIfUnchanged(expected: String, replacement: String, verify: (String) -> Boolean): Boolean =
            try {
                file.replaceIfUnchanged(expected, replacement, verify)
            } catch (e: Exception) {
                false
            }
    }

    private class Parsed(val doc: Doc, val json: JSONObject, val original: String)

    private fun documents(context: Context): List<Doc> {
        val out = ArrayList<Doc>()
        val seen = HashSet<String>()
        fun add(dir: File?, prefix: String, sides: List<String>) {
            dir?.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") }
                ?.sortedBy { it.name }
                ?.forEach { file ->
                    val id = try {
                        JSONObject(file.readText()).optString("id", file.nameWithoutExtension)
                    } catch (e: Exception) {
                        file.nameWithoutExtension
                    }
                    val owner = "$prefix:$id"
                    if (!seen.add(owner)) return@forEach
                    out.add(Doc(file, sides, owner))
                }
        }
        add(SharedStore.windowDir(context), "row", listOf("path", "play"))
        val root = File(context.filesDir, "accounts")
        root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach { account ->
            add(File(account, "window"), "row", listOf("path", "play"))
            add(File(account, "events"), "event", listOf("steps"))
        }
        return out
    }
}

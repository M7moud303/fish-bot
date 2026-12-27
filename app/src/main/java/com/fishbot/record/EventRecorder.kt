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
import java.util.ArrayDeque

/**
 * Turns one played event into a profile entry. While it is armed it keeps a short ring of small
 * frames and every tap he makes; when it stops it cuts a small crop around each distinct tap point,
 * groups repeated taps into one repeating step, and writes the whole thing in the format the flow
 * engine already reads.
 */
object EventRecorder {

    /**
     * One press, and the screen he was looking at when he made it.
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
     * [scale] travels with the crop because the two capture sources feed the ring at two different
     * scales, and the single global was whichever wrote last.
     */
    data class Tap(
        val ts: Long,
        val x: Float,
        val y: Float,
        val crop: Bitmap? = null,
        val scale: Float = 1f
    )

    /**
     * What one press gives a step: the picture, the share of it that stayed still, and the mask of
     * the pixels that did not.
     */
    data class Anchor(val picture: Bitmap, val stable: Float, val mask: Bitmap?)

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
         * The pixels of [crop] that stayed still before he pressed, white kept and black ignored,
         * or null when nothing moved or there was only one frame to judge by. The matcher leaves
         * the black ones out, so a count or a timer on the button cannot fail the step.
         */
        val mask: Bitmap? = null
    )

    /** How many presses were merged into the step before it, for the anchor note. */
    @Volatile
    var mergedPresses = 0
        private set

    /** How long a recording may run before it stops itself. */
    const val MAX_MS = 6 * 60 * 1000L

    // Four frames is still enough to see what moved just before a press, and it halves the ring's
    // memory: at full resolution each stored frame is about 5 MB.
    private const val RING = 4
    private const val FRAME_SCALE = 3
    private const val CROP_PX = 220f
    private const val SAME_POINT_PX = 60f

    /** Below this share of still pixels, a step is called fragile the moment it is taught. */
    private const val STABLE_MIN = 0.45f
    private const val CELL_DIFF = 42
    private const val MIN_ANCHOR_PX = 24

    /** The same press seen by two signals inside this window and this distance is one press. */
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

    @Volatile
    var active = false
        private set

    /** Identity capture: the next tap marks the account name/ID on screen, cropped and saved. */
    @Volatile
    private var identityTarget: String? = null

    @Volatile
    var startedAt = 0L
        private set

    @Volatile
    var frameScale: Float = FRAME_SCALE.toFloat()
        private set

    fun startIdentity(accountId: String) {
        synchronized(tapsLock) { taps.clear() }
        clearFrames()
        identityTarget = accountId
        startedAt = System.currentTimeMillis()
        active = true
    }

    val isIdentityCapture: Boolean get() = identityTarget != null

    fun start() {
        mergedPresses = 0
        lastCropFrame = null
        synchronized(tapsLock) { taps.clear() }
        clearFrames()
        startedAt = System.currentTimeMillis()
        autoStopped = false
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
        synchronized(tapsLock) { taps.clear() }
        clearFrames()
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
    fun onFrame(frame: Bitmap, ts: Long, scale: Float) {
        if (!active) return
        frameScale = scale
        if (System.currentTimeMillis() - startedAt > MAX_MS) {
            // The session stops taking frames and presses, but it stays stoppable: clearing active
            // here made his stop a no-op - stopAndSaveChecked returns when nothing is active - so a
            // teach that ran long was thrown away with no draft, no line and its markers still on
            // screen. autoStopped is the flag that says why, and the stop that follows saves it.
            autoStopped = true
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
    fun onTap(x: Float, y: Float) {
        if (!active || autoStopped) return
        val last = synchronized(tapsLock) { taps.lastOrNull() }
        val now = System.currentTimeMillis()
        if (last != null && now - last.ts < DEDUPE_MS &&
            kotlin.math.abs(last.x - x) < DEDUPE_PX && kotlin.math.abs(last.y - y) < DEDUPE_PX
        ) {
            // One press seen twice by two signals, not two presses: the step keeps a count and
            // says so, so he can see that a press was merged.
            mergedPresses++
            return
        }
        // Cut here, not at stop: this is the only moment the frame he was looking at is still the
        // frame the press belongs to. Both timestamps come from System.currentTimeMillis - onFrame
        // is called by the capture threads with that same clock - so the comparison means something.
        var crop: Bitmap? = null
        var scale = frameScale
        synchronized(frames) {
            val frame = frames.lastOrNull { it.first <= now }
            if (frame != null && frame !== lastCropFrame) {
                scale = frame.third
                crop = runCatching { cropAround(frame.second, x, y, frame.third) }.getOrNull()
                lastCropFrame = frame
            }
        }
        synchronized(tapsLock) { taps.add(Tap(now, x, y, crop, scale)) }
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
            val crop = cropAround(frame.second, tap.x, tap.y, frame.third) ?: return false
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

    /** The crops and the matching, with no say over whether a session is live. */
    private fun drainSteps(): List<Step> {
        val recorded = takeTaps()
        val ring = ArrayList<Triple<Long, Bitmap, Float>>()
        synchronized(frames) {
            ring.addAll(frames)
            frames.clear()
        }
        val steps = ArrayList<Step>()
        try {
            var lastX = Float.NaN
            var lastY = Float.NaN
            var index = 0
            for (tap in recorded) {
                val same = !lastX.isNaN() &&
                    Math.abs(tap.x - lastX) < SAME_POINT_PX && Math.abs(tap.y - lastY) < SAME_POINT_PX
                if (same && steps.isNotEmpty()) {
                    val previous = steps.removeAt(steps.size - 1)
                    steps.add(previous.copy(taps = previous.taps + 1))
                    lastX = tap.x
                    lastY = tap.y
                    continue
                }
                // The frame the press was compared with, for the proof below only: the picture is
                // the one cut at press time and is never taken from here.
                val frame = ring.lastOrNull { it.first <= tap.ts } ?: ring.lastOrNull()
                // No picture is a known state, not a reason to lose the session: the step keeps the
                // tap and the event is saved as one that still needs review. A picture of another
                // screen is not a known state, it is a step that can never match.
                val anchor = tap.crop?.let { crop ->
                    if (frame != null) anchorFor(ring, frame, tap, crop, tap.scale)
                    else Anchor(crop, 1f, null)
                }
                // Prove the crop on the frame it was cut from, before it is stored: the matcher that
                // will look for it on a run is the one that looks for it here, so a step that cannot
                // find itself now would never match later, and it is better to know at teach time
                // than to blame the screen afterwards.
                // At the step's own threshold, not at zero: a search that accepts anything always
                // returns something, so the number behind the note could never fail and a step that
                // cannot find itself at the threshold it will run at still read as fine.
                val proofThreshold = MatchThreshold.STEP
                val proof = if (frame != null && anchor != null) {
                    runCatching {
                        TemplateMatcher.find(frame.second, anchor.picture, proofThreshold, anchor.mask)
                    }.getOrNull()
                } else {
                    null
                }
                // The proof is the answer to "can this step find its own picture", and until now it
                // was computed, stored and never read. Saying it at teach time is the cheapest
                // quality signal the app has: a step that cannot find itself will never match on a
                // run, and he can re-teach that one step instead of blaming the game afterwards.
                // No match at the threshold is the weakest case of all, not a pass.
                val weakProof = proof == null || proof.score < proofThreshold
                steps.add(
                    Step(
                        id = "step-${index++}",
                        crop = anchor?.picture,
                        taps = 1,
                        pressX = tap.x,
                        pressY = tap.y,
                        // The tree the service already holds, at most a second and a half old: the
                        // label of the control under his finger, or "" when the game draws its own.
                        label = runCatching { TreeSnapshot.labelAt(tap.x, tap.y) }.getOrDefault(""),
                        proofScore = proof?.score ?: -1.0,
                        proofX = proof?.x ?: -1,
                        proofY = proof?.y ?: -1,
                        stable = anchor?.stable ?: 0f,
                        mask = anchor?.mask,
                        fragile = anchor == null || anchor.stable < STABLE_MIN,
                        anchorNote = when {
                            weakProof -> "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني"
                            anchor == null -> "مفيش صورة للخطوة"
                            anchor.stable < STABLE_MIN -> "الجزء اللي دُس عليه بيتغير — خطوة هشة"
                            anchor.stable >= 0.85f -> "الجزء الثابت: الصورة كلها تقريبًا"
                            mergedPresses > 0 ->
                                "الجزء الثابت: ${(anchor.stable * 100).toInt()}% — اتدمجت $mergedPresses ضغطة"
                            else -> "الجزء الثابت: ${(anchor.stable * 100).toInt()}% من الصورة"
                        }
                    )
                )
                lastX = tap.x
                lastY = tap.y
            }
        } finally {
            ring.forEach { it.second?.recycle() }
        }
        return steps
    }

    /**
     * The anchor for one tap: the part of what he pressed that did not move in the frames just
     * before he pressed it. A fixed button gives a big still area; a button carrying a count or a
     * timer gives a small one, and that step is marked fragile at teach time instead of failing
     * silently on a run.
     *
     * Returns the anchor picture and the share of the original crop that stayed still.
     */
    private fun anchorFor(
        ring: List<Triple<Long, Bitmap, Float>>,
        frame: Triple<Long, Bitmap, Float>,
        tap: Tap,
        crop: Bitmap,
        scale: Float
    ): Anchor? {
        // The picture's own rectangle, so the cells below are cells of the picture and not of a
        // second copy of the same arithmetic.
        // cropBox takes frame pixels, and the tap arrives in screen pixels: the same division the
        // crop above went through, so the picture and the mask are the same rectangle. Without it a
        // tap at screen x=900 on a 3x screen asked for a box starting at 864 in a 359-wide frame,
        // clamped to a 1-pixel crop, and every step he taught came out fragile with no mask.
        val picture = screenTapBox(
            frame.second.width, frame.second.height, tap.x, tap.y, scale
        ) ?: return Anchor(crop, 0f, null)
        // Compare against the frame before it, when there is one: the area that changed between the
        // two is the area that moves, and it is exactly what an anchor must not rely on.
        val previous = ring.lastOrNull { it.first < frame.first }
        if (previous == null || previous.second.width != frame.second.width) {
            return Anchor(crop, 1f, maskFor(ring, frame, tap, null, scale))
        }
        val left = picture[0]
        val top = picture[1]
        val cells = 6
        val cellW = (crop.width / cells).coerceAtLeast(1)
        val cellH = (crop.height / cells).coerceAtLeast(1)
        var stableCells = 0
        var minX = cells
        var minY = cells
        var maxX = -1
        var maxY = -1
        for (cy in 0 until cells) {
            for (cx in 0 until cells) {
                var changed = 0
                var samples = 0
                var x = cx * cellW
                while (x < (cx + 1) * cellW && x < crop.width) {
                    var y = cy * cellH
                    while (y < (cy + 1) * cellH && y < crop.height) {
                        val ax = left + x
                        val ay = top + y
                        if (ax < previous.second.width && ay < previous.second.height) {
                            val a = crop.getPixel(x, y)
                            val b = previous.second.getPixel(ax, ay)
                            val diff = kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                                kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                                kotlin.math.abs((a and 0xFF) - (b and 0xFF))
                            if (diff > CELL_DIFF) changed++
                            samples++
                        }
                        y += 2
                    }
                    x += 2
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
        val fraction = stableCells.toFloat() / (cells * cells)
        if (maxX < minX || maxY < minY) return Anchor(crop, 0f, maskFor(ring, frame, tap, null, scale))
        val boxLeft = (minX * cellW).coerceIn(0, crop.width - 1)
        val boxTop = (minY * cellH).coerceIn(0, crop.height - 1)
        val boxRight = (((maxX + 1) * cellW).coerceAtMost(crop.width))
        val boxBottom = (((maxY + 1) * cellH).coerceAtMost(crop.height))
        val boxW = boxRight - boxLeft
        val boxH = boxBottom - boxTop
        // A box too small to recognise is worse than the whole crop, so it is not used.
        val box = intArrayOf(boxLeft, boxTop, boxW, boxH)
        if (boxW < MIN_ANCHOR_PX || boxH < MIN_ANCHOR_PX) {
            return Anchor(crop, fraction, maskFor(ring, frame, tap, null, scale))
        }
        return Anchor(
            Bitmap.createBitmap(crop, boxLeft, boxTop, boxW, boxH),
            fraction,
            maskFor(ring, frame, tap, box, scale)
        )
    }

    /**
     * The mask for the picture the step will carry: white where the pixels stayed still in the
     * frames before he pressed, black where they moved.
     *
     * [box] is the part of the crop the anchor kept, or null when the whole crop is the picture. The
     * frames are the ones already in the ring, so this costs a read of two small regions per step
     * and no extra capture. No mask is stored when the frames disagree about the size, when there is
     * only the one frame, or when too little of the picture stayed still for the mask to mean
     * anything.
     */
    private fun maskFor(
        ring: List<Triple<Long, Bitmap, Float>>,
        frame: Triple<Long, Bitmap, Float>,
        tap: Tap,
        box: IntArray?,
        scale: Float
    ): Bitmap? {
        // The same rectangle the picture was cut from, from the same function, in the same space:
        // see cropBox. The tap is in screen pixels and the frame is scaled, so it is divided here
        // exactly as cropAround divides it.
        val crop = screenTapBox(
            frame.second.width, frame.second.height, tap.x, tap.y, scale
        ) ?: return null
        val left = crop[0] + (box?.get(0) ?: 0)
        val top = crop[1] + (box?.get(1) ?: 0)
        val w = box?.get(2) ?: crop[2]
        val h = box?.get(3) ?: crop[3]
        if (w < 8 || h < 8) return null
        val before = ring
            .filter { it.first < frame.first && it.second.width == frame.second.width && it.second.height == frame.second.height }
            .takeLast(2)
        if (before.isEmpty()) return null
        val frames = ArrayList<IntArray>(before.size + 1)
        for (f in listOf(frame) + before) {
            if (left + w > f.second.width || top + h > f.second.height) return null
            val px = IntArray(w * h)
            f.second.getPixels(px, 0, w, left, top, w, h)
            frames.add(px)
        }
        val keep = TeachMask.keep(frames, w, h)
        if (TeachMask.keptShare(keep) < TeachMask.MIN_KEPT) return null
        return TeachMask.bitmap(keep, w, h)
    }

    private fun cropAround(frame: Bitmap, cx: Float, cy: Float, scale: Float): Bitmap? {
        val box = screenTapBox(frame.width, frame.height, cx, cy, scale) ?: return null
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
        scale: Float
    ): IntArray? {
        val s = if (scale > 0f) scale else 1f
        return cropBox(frameW, frameH, screenX / s, screenY / s, scale)
    }

    fun cropBox(frameW: Int, frameH: Int, cx: Float, cy: Float, scale: Float): IntArray? {
        if (frameW < 16 || frameH < 16) return null
        val s = if (scale > 0f) scale else 1f
        val half = (CROP_PX / 2f / s).toInt().coerceAtLeast(24)
        val left = (cx - half).toInt().coerceIn(0, (frameW - 1).coerceAtLeast(0))
        val top = (cy - half).toInt().coerceIn(0, (frameH - 1).coerceAtLeast(0))
        val width = (half * 2).coerceAtMost(frameW - left)
        val height = (half * 2).coerceAtMost(frameH - top)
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
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchorNote)
                    // Where he pressed, and how well the crop found itself on its own frame.
                    .put("x", step.pressX.toDouble())
                    .put("y", step.pressY.toDouble())
                    .put("label", step.label)
                    .put("proof", step.proofScore)
                    .put("mask", if (crop != null && step.mask != null) maskFile.absolutePath else "")
                    .put("timeoutMs", 15000)
                    .put("fallback", if (i == steps.size - 1) "stop" else "retry")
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

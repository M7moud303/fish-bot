package com.fishbot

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

    data class Tap(val ts: Long, val x: Float, val y: Float)

    data class Step(
        val id: String,
        /** The screen around the tap, or null when capture was refused and only the tap is known. */
        val crop: Bitmap?,
        val taps: Int,
        val action: StepAction = StepAction.TAP
    )

    /** How long a recording may run before it stops itself. */
    const val MAX_MS = 6 * 60 * 1000L

    private const val RING = 6
    private const val FRAME_SCALE = 3
    private const val CROP_PX = 220f
    private const val SAME_POINT_PX = 60f

    /** The same press seen by two signals inside this window and this distance is one press. */
    private const val DEDUPE_MS = 450L
    private const val DEDUPE_PX = 90f

    private val taps = ArrayList<Tap>()
    private val frames = ArrayDeque<Pair<Long, Bitmap>>()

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
        taps.clear()
        frames.clear()
        identityTarget = accountId
        startedAt = System.currentTimeMillis()
        active = true
    }

    val isIdentityCapture: Boolean get() = identityTarget != null

    fun start() {
        taps.clear()
        frames.clear()
        startedAt = System.currentTimeMillis()
        active = true
    }

    fun cancel() {
        identityTarget = null
        active = false
        taps.clear()
        frames.clear()
    }

    /** Called from the capture loop with each processed frame, in screen pixels already scaled. */
    fun onFrame(frame: Bitmap, ts: Long, scale: Float) {
        if (!active) return
        frameScale = scale
        if (System.currentTimeMillis() - startedAt > MAX_MS) {
            active = false
            return
        }
        synchronized(frames) {
            frames.addLast(ts to frame.copy(Bitmap.Config.RGB_565, false))
            while (frames.size > RING) frames.removeFirst()?.second?.recycle()
        }
    }

    /** The newest frame still in the ring, as a copy the caller owns and must recycle. */
    fun latestFrame(): Bitmap? = synchronized(frames) {
        frames.lastOrNull()?.second?.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** One press must never become two steps, whichever signal reported it first. */
    fun onTap(x: Float, y: Float) {
        if (!active) return
        val last = taps.lastOrNull()
        val now = System.currentTimeMillis()
        if (last != null && now - last.ts < DEDUPE_MS &&
            kotlin.math.abs(last.x - x) < DEDUPE_PX && kotlin.math.abs(last.y - y) < DEDUPE_PX
        ) {
            return
        }
        taps.add(Tap(now, x, y))
    }

    /**
     * Turns the last tap into the account's identity image and returns it, or null when nothing was
     * tapped while the ring still had a frame.
     */
    fun finishIdentity(context: android.content.Context): Boolean {
        val account = identityTarget
        identityTarget = null
        active = false
        val tap = taps.lastOrNull() ?: return false
        val ring = ArrayList<Pair<Long, Bitmap>>()
        synchronized(frames) {
            ring.addAll(frames)
            frames.clear()
        }
        try {
            val frame = ring.lastOrNull { it.first <= tap.ts } ?: ring.lastOrNull() ?: return false
            val crop = cropAround(frame.second, tap.x / frameScale, tap.y / frameScale) ?: return false
            val out = java.io.ByteArrayOutputStream()
            crop.compress(Bitmap.CompressFormat.PNG, 100, out)
            if (account == null) return false
            return AccountStore.saveIdentityAt(context, account, out, tap.x.toInt(), tap.y.toInt())
        } finally {
            ring.forEach { it.second.recycle() }
            taps.clear()
        }
    }

    /** Cuts the crops and returns the steps; the caller shows them for review before saving. */
    fun stop(): List<Step> {
        active = false
        val recorded = ArrayList(taps)
        val ring = ArrayList<Pair<Long, Bitmap>>()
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
                val frame = ring.lastOrNull { it.first <= tap.ts } ?: ring.lastOrNull()
                // No picture is a known state, not a reason to lose the session: the step keeps the
                // tap and the event is saved as one that still needs review.
                val crop = frame?.let { cropAround(it.second, tap.x / frameScale, tap.y / frameScale) }
                steps.add(Step(id = "step-${index++}", crop = crop, taps = 1))
                lastX = tap.x
                lastY = tap.y
            }
        } finally {
            ring.forEach { it.second.recycle() }
        }
        taps.clear()
        return steps
    }

    private fun cropAround(frame: Bitmap, cx: Float, cy: Float): Bitmap? {
        val half = (CROP_PX / 2f / frameScale).toInt().coerceAtLeast(24)
        val left = (cx - half).toInt().coerceIn(0, (frame.width - 1).coerceAtLeast(0))
        val top = (cy - half).toInt().coerceIn(0, (frame.height - 1).coerceAtLeast(0))
        val width = (half * 2).coerceAtMost(frame.width - left)
        val height = (half * 2).coerceAtMost(frame.height - top)
        if (width < 16 || height < 16) return null
        return Bitmap.createBitmap(frame, left, top, width, height)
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
            eventSteps.put(
                JSONObject()
                    .put("id", step.id)
                    // An empty image means "this step was never seen": the loader drops it rather
                    // than letting anything tap on a guess.
                    .put("image", if (crop != null) file.absolutePath else "")
                    .put("action", if (i == steps.size - 1) "finished" else "tap")
                    .put("repeat", step.taps > 1)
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
        File(eventsDir, "$eventId.json").writeText(entry.toString(2))
        return true
    }
}

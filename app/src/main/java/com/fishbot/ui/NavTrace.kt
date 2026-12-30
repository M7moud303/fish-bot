package com.fishbot.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Choreographer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap

/**
 * What actually happened when the app moved from one page to another, recorded on the phone.
 *
 * Every page change in this app goes through one of a handful of calls - a row is tapped, a page is
 * pushed, the back gesture completes, the bubble opens settings - and each of those now says so
 * here. From that moment the recorder watches the display's own frame clock until the page has
 * settled, and writes down what it saw: how long the move took, how many frames were drawn, which
 * ones were missed, how many windows were open, and whether the motion was the window's or the
 * page's own.
 *
 * The cost is one frame callback for the length of one transition (under a second) and a few longs
 * per transition. Nothing is allocated per frame, nothing runs while the app is at rest, and the
 * numbers are only written to a string when he asks for the file.
 */
object NavTrace {

    /** Where the move came from, because a swipe and a tap settle very differently. */
    enum class Source(val label: String) {
        SWIPE("سحب"),
        BACK_GESTURE("سحب رجوع"),
        SYSTEM_BACK("زر الرجوع"),
        TAP("ضغط"),
        BUBBLE("الفقاعة"),
        AUTO("تلقائي"),
        SYSTEM("النظام")
    }

    /** One page change, from the moment it was decided to the moment the page stopped moving. */
    class Step(
        val from: String,
        val target: String,
        val source: Source,
        val expectedMs: Long,
        val windowAnim: String,
        val activities: Int,
        val animatorScale: Float,
        val inWindowSlide: Boolean,
        val commitNs: Long
    ) {
        val callNs: Long = System.nanoTime()
        var resumeNs: Long = 0L
        var settleNs: Long = 0L

        /**
         * The rate this move is running at, from the gaps it has already seen.
         *
         * It starts as the display's and becomes the move's own on the second frame: the first gap
         * is the first evidence there is, and a move that runs at another rate than the session
         * started at is measured against the one it is actually keeping.
         */
        var frameMsNow: Float = frameMs
        var dropMsNow: Long = dropMs
        private val recentGaps = ArrayList<Long>(8)

        /** One gap of this move, kept so the threshold follows the rate instead of the guess. */
        fun observe(gapMs: Long) {
            if (gapMs <= 0L) return
            if (recentGaps.size == 8) recentGaps.removeAt(0)
            recentGaps.add(gapMs)
            frameMsNow = frameMsOf(recentGaps, frameMs)
            dropMsNow = dropMsOf(frameMsNow)
        }
        /**
         * True once the move itself has said it landed (see [moved]).
         *
         * The frame clock is the watchdog, not the measure: a window move used to be closed at its
         * own deadline - resume plus the planned animation plus slack - so every record reported
         * that deadline no matter how long the move took.
         */
        var landed: Boolean = false

        /**
         * One gap of this move: judged, then counted into the rate.
         *
         * The order is the whole point. Observing first put the gap inside the median it was then
         * measured against, so one long build raised its own bar: the report printed a 200ms worst
         * gap beside zero dropped frames.
         */
        fun gap(gapMs: Long) {
            frames++
            if (gapMs > dropMsNow) drops++
            observe(gapMs)
            if (gapMs > worstGapMs) worstGapMs = gapMs
        }

        var entered: String = ""
        var translucent: Boolean = false
        var frames: Int = 0
        var drops: Int = 0
        var worstGapMs: Long = 0L
        var closed: Boolean = false
        var note: String = ""

        /** Where the target page spent its time before its first frame, in order. */
        val pageMarks: StringBuilder = StringBuilder()

        /** Decision to settled, which is the number he feels. */
        val totalMs: Long
            get() = if (settleNs == 0L || commitNs == 0L) 0L else (settleNs - commitNs) / 1_000_000L

        /** The call to the page being visible: how long the app itself took. */
        val openMs: Long
            get() = if (resumeNs == 0L) 0L else (resumeNs - callNs) / 1_000_000L
    }

    /**
     * One move inside the window: the deck's own pages travelling, with what the move cost.
     *
     * Every move in the app happens inside one window now, so the activity-based [Step] above never
     * saw any of them: the report had entries for the moves that started or finished a window and
     * nothing at all for the navigation he actually does all day. This is the same measurement -
     * planned time, real time, frames, the worst gap - recorded by the deck itself.
     */
    class DeckMove(
        val fromPage: Int,
        val toPage: Int,
        val source: Source,
        val plannedMs: Long,
        val actualMs: Long,
        val frames: Int,
        val worstGapMs: Long,
        val restarts: Int,
        /** The finger's speed at the moment it lifted, in pixels per second, or 0 for a tap. */
        val releaseVelocity: Float,
        /**
         * How long the move waited for its own first frame, from the call to the frame it first
         * moved on. It is the page build, not the animation, and it is the number that says so.
         */
        val firstFrameMs: Long = 0L
    ) {
        val atNs: Long = System.nanoTime()

        /**
         * The gaps of this move's own frames, newest last, eight of them at most.
         *
         * Kept apart from [worst], which is the five longest for the report: this is the recent
         * shape of the whole move, and the middle of it is the rate the move ran at.
         */
        private val recentGaps = ArrayList<Long>(8)

        fun observeGap(gapMs: Long) {
            if (gapMs <= 0L) return
            if (recentGaps.size == 8) recentGaps.removeAt(0)
            recentGaps.add(gapMs)
        }

        /**
         * The rate this move ran at: the middle of its own frame gaps.
         *
         * Not the mean, and not the display's rate read at app start. The mean is dragged by the
         * one long frame nearly every move has - seven 8ms gaps and one 40ms gap average 12ms - so
         * a move that kept its rate reported far fewer frames than it drew and the ratio called it
         * dropped. That mean was the source of the note putting a 2.7% bias on the kind column, and
         * this supersedes it. The middle gap is the rate; before any gap has been seen the fallback
         * is the rate the session started at.
         */
        fun medianFrameMs(): Float = frameMsOf(recentGaps, frameMs)

        /** Frames the move should have taken at the rate it ran at, for the ratio in the report. */
        val plannedFrames: Int get() {
            if (plannedMs <= 0L) return 0
            val per = medianFrameMs()
            return if (per <= 0f) 0 else (plannedMs / per).toInt()
        }

        /** The worst gaps of the move, longest first, with the frame and the position they hit. */
        var worst: List<Gap> = emptyList()

        /**
         * What the landing cost, in milliseconds of main thread, and how long it was until the next
         * frame was drawn.
         *
         * A move that settles cleanly and then blocks for 25ms on the frame it lands has a stutter
         * he feels and a move record that says it was fine. The host's rebuild and the card capture
         * happen inside the landing callback and in the frame after it, so this is where that cost
         * shows up. Filled in by deckLanded, after the move has been recorded.
         */
        var landingMs: Long = 0L
        var landingFrameMs: Long = 0L
    }

    /** One long frame: which frame of the move it was, how long, and where the page was. */
    class Gap(val frame: Int, val ms: Long, val progress: Float)

    private const val KEEP_DECK = 40
    private val deckMoves = ArrayDeque<DeckMove>()

    /**
     * Called by the deck when a settle comes to rest. Cheap: a few longs, once per move.
     *
     * It also closes the activity-based [Step] a call site may have opened for this same move
     * (openSettings calls begin() before asking the deck to move). That step waited for an activity
     * to resume, which a deck move never does, so it used to sit until the 1500ms hard limit and
     * close stamped "the page did not appear in time" with an open time of zero - the trace saying
     * the move had failed when it had done nothing of the kind.
     */
    fun deckSettled(
        fromPage: Int,
        toPage: Int,
        source: Source,
        plannedMs: Long,
        actualMs: Long,
        frames: Int,
        worstGapMs: Long,
        restarts: Int,
        releaseVelocity: Float = 0f,
        gaps: List<Gap> = emptyList(),
        recentGaps: List<Long> = emptyList(),
        firstFrameMs: Long = 0L
    ) {
        if (!enabled) return
        val step = live
        if (step != null && step.resumeNs == 0L) {
            step.resumeNs = System.nanoTime()
            step.entered = step.target
            step.note = "دكة"
            finish(step)
        }
        synchronized(deckMoves) {
            val move = DeckMove(
                fromPage, toPage, source, plannedMs, actualMs, frames, worstGapMs, restarts,
                releaseVelocity, firstFrameMs
            )
            move.worst = gaps.sortedByDescending { it.ms }.take(5)
            // Every gap the deck kept, in order, so the move can find its own rate.
            for (gap in recentGaps) move.observeGap(gap)
            deckMoves.addLast(move)
            while (deckMoves.size > KEEP_DECK) deckMoves.removeFirst()
        }
    }

    /**
     * What the landing cost. Called by the deck once the host has finished the landing.
     *
     * [landingMs] is the time the landing callback held the main thread - the host's rebuild.
     * [landingFrameMs] is how long it then took until the next frame was drawn, which is what he
     * actually sees: the landing's work plus anything it queued, as one long frame.
     */
    fun deckLanded(page: Int, landingMs: Long, landingFrameMs: Long) {
        if (!enabled) return
        val move = synchronized(deckMoves) { deckMoves.lastOrNull() } ?: return
        // The landing belongs to the move that ended on this page. A second move finishing inside
        // the same frame is the current record, and writing this landing onto it would put one
        // move's cost on another move's line.
        if (move.toPage != page) return
        move.landingMs = landingMs
        move.landingFrameMs = landingFrameMs
    }

    /**
     * The deck came to rest without moving: there is nothing left to wait for.
     *
     * A step opened for a move that turned out to be a no-op - a back gesture cancelled before it
     * travelled anywhere - would otherwise sit live until the hard limit and then be recorded as a
     * page that never appeared, which is the one thing it certainly did not do.
     */
    fun deckRested() {
        if (!enabled) return
        val step = live ?: return
        if (step.resumeNs != 0L) return
        step.resumeNs = System.nanoTime()
        step.entered = step.target
        step.note = "دكة واقفة"
        finish(step)
    }

    /** The last move the deck finished, or null before the first one. */
    fun lastDeck(): DeckMove? = synchronized(deckMoves) { deckMoves.lastOrNull() }

    fun deckHistory(): List<DeckMove> = synchronized(deckMoves) { deckMoves.toList() }

    /** When the last page mark was taken, so each mark reports its own slice. */
    private var markAt = 0L

    /**
     * Off unless something turns it on.
     *
     * It used to default to true, so every navigation on his phone wrote a trace file and nothing
     * in the app ever read it: work on the frame thread for a file nobody opens. The settings page's
     * export row is the way to get one now, and it turns this on for the session it needs.
     */
    @JvmField
    var enabled: Boolean = false

    /**
     * A dropped frame is a gap past this much. It is worked out from the display's own refresh
     * rate (1.6 frames of it), not from a 60Hz constant: on a 120Hz phone the old 25ms called two
     * whole missed frames a clean run, and on a 90Hz one it called a single long frame a drop.
     */
    @Volatile
    var dropMs: Long = 27L

    /** The display's own frame interval, for the report and for the ratio below. */
    @Volatile
    var frameMs: Float = 16.7f

    /**
     * The frame time a run of gaps says the move actually ran at: their median.
     *
     * The rate read once at install is a guess about the whole session. A panel that switches
     * between 120 and 60, or a first frame that arrives late, turns that guess into a wrong answer
     * for every move after it: at 120Hz a threshold of 13ms calls every ordinary 16.7ms frame a
     * drop, and the report reads a perfect move as half dropped. The median of the gaps the move has
     * already seen is the rate it is actually running at, and one long frame cannot move it.
     */
    internal fun frameMsOf(gaps: List<Long>, fallback: Float): Float {
        if (gaps.isEmpty()) return fallback
        val sorted = gaps.sorted()
        val mid = sorted[sorted.size / 2]
        return if (mid > 0L) mid.toFloat() else fallback
    }

    /** A gap is a drop when it is past one and a half frames of the rate the move is running at. */
    internal fun dropMsOf(frameMs: Float): Long =
        (frameMs * 1.6f).toLong().coerceAtLeast(1L)

    /** If no page resumes (a move that goes nowhere), the record still closes at this point. */
    private const val HARD_LIMIT_MS = 1_500L

    /** How long a gesture stays "the one that caused this move". */
    private const val GESTURE_WINDOW_NS = 1_500_000_000L

    private const val KEEP = 80

    private var app: Context? = null

    private val history = ArrayDeque<Step>()
    private var live: Step? = null
    private var watching = false
    private var lastFrameNs = 0L
    private var deadlineNs = 0L

    /** Moves that were replaced by another one before they finished: the double starts, counted. */
    var overlaps: Int = 0
        private set

    private var topRoute: String = "؟"
    private var alive: Int = 0
    private var lastGestureNs: Long = 0L
    private var lastGestureSource: Source? = null
    private val inWindowSlide = WeakHashMap<Activity, Boolean>()

    /** Called once from the application, so settings can be read without a context at every move. */
    /**
     * Wires the trace to the app and turns it on.
     *
     * It was never turned on. `enabled` was introduced with the trace and left false, with no toggle
     * anywhere, so every record in this file was a no-op on the phone: begin() returned before it
     * stamped anything, the deck recorded no move, and the row in متقدم that writes "سجل الحركة" to
     * Download exported an empty file - the one thing he would use it for.
     *
     * What it costs: one frame callback while a move is running (the watch stops when the step
     * closes), a few longs per move, and eighty steps kept at most. No strings are built until the
     * log is exported.
     */
    fun install(context: Context) {
        app = context.applicationContext
        enabled = true
        runCatching {
            val mgr = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            val hz = mgr?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate ?: 0f
            if (hz > 1f) {
                frameMs = 1000f / hz
                dropMs = (frameMs * 1.6f).toLong()
            }
        }
    }

    // ------------------------------------------------------------------ routes and windows

    /** The page a screenshot would name. Browse carries its level, so a push says where it went. */
    fun route(activity: Activity): String = when (activity) {
        is HomeActivity -> "الرئيسية"
        is GalleryActivity -> "المعرض"
        is BrowseActivity -> "تصفح/" + (
            activity.intent?.getStringExtra(BrowseActivity.EXTRA_LEVEL) ?: "؟"
            )
        else -> activity.javaClass.simpleName
    }

    /** The page on screen right now, for a call site that is about to leave it. */
    fun current(): String = topRoute

    /** Set when a page slides inside its window, so the report can tell that from a window animation. */
    fun noteInWindowSlide(activity: Activity, on: Boolean) {
        if (on) inWindowSlide[activity] = true
    }

    // ------------------------------------------------------------------ lifecycle

    fun onCreated(activity: Activity) {
        alive++
    }

    fun onDestroyed(activity: Activity) {
        alive = (alive - 1).coerceAtLeast(0)
        inWindowSlide.remove(activity)
    }

    /**
     * The move has landed: the page is where the animation was taking it.
     *
     * Called by the animation that drove it - PageTransition's rise and drop - at the moment it comes
     * to rest. Until this existed the only thing that ended a window move was its own deadline, so
     * every record reported the deadline: a 60ms build reported 480ms for a 280ms rise, and the
     * report could not show a move that ran long because every move read the same.
     */
    fun moved() {
        if (!enabled) return
        val step = live ?: return
        if (step.closed || step.landed) return
        step.settleNs = System.nanoTime()
        step.landed = true
    }

    /** A page is on screen: this is what the last move was waiting for. */
    fun onResumed(activity: Activity) {
        topRoute = route(activity)
        val step = live ?: return
        if (step.resumeNs != 0L) return
        step.resumeNs = System.nanoTime()
        step.entered = topRoute
        step.translucent = translucent(activity)
        deadlineNs = step.resumeNs + (step.expectedMs + 140L) * 1_000_000L
    }

    // ------------------------------------------------------------------ recording

    /** A gesture decided the move. The moment is kept so the report measures from the decision. */
    fun markGesture(source: Source) {
        if (!enabled) return
        lastGestureNs = System.nanoTime()
        lastGestureSource = source
    }

    /**
     * A move is starting. Called immediately before the startActivity or finish that makes it, with
     * the animation the call site asked for, so the report can name who is driving the motion.
     */
    fun begin(
        target: String,
        source: Source,
        expectedMs: Long = 0L,
        windowAnim: String = "0,0",
        slide: Boolean = false
    ) {
        if (!enabled) return
        // A second move asked for while the first was still running replaces it here, so the first
        // one never reaches the history. That is a double start, and it is counted rather than
        // silently lost.
        if (live != null) overlaps++
        val commit = if (lastGestureSource == source && System.nanoTime() - lastGestureNs < GESTURE_WINDOW_NS) {
            lastGestureNs
        } else {
            System.nanoTime()
        }
        lastGestureSource = null
        val step = Step(
            from = topRoute,
            target = target,
            source = source,
            expectedMs = expectedMs,
            windowAnim = windowAnim,
            activities = alive,
            animatorScale = animatorScale(),
            inWindowSlide = slide,
            commitNs = commit
        )
        live = step
        deadlineNs = 0L
        // A move can be decided off the main thread - an automatic start, a service opening the
        // app. The record is still written, but the frame clock belongs to the main thread, so no
        // watcher is started from anywhere else and the app is never touched from the wrong thread.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            startWatch()
        } else {
            step.note = "اتنده من غير الخيط الرئيسي"
            finish(step)
        }
    }

    private fun startWatch() {
        if (watching) return
        watching = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!enabled) {
                watching = false
                return
            }
            val step = live
            if (step == null) {
                watching = false
                lastFrameNs = 0L
                return
            }
            if (lastFrameNs != 0L) step.gap((frameTimeNanos - lastFrameNs) / 1_000_000L)
            lastFrameNs = frameTimeNanos
            // The landing frame is counted, and the move's time is the moment it landed - not the
            // frame that noticed, and not the deadline. A step that has not said it landed keeps the
            // last frame it drew, as before.
            if (!step.landed) step.settleNs = frameTimeNanos
            if (step.landed && frameTimeNanos >= step.settleNs) {
                finish(step)
                return
            }
            val hardStop = step.callNs + HARD_LIMIT_MS * 1_000_000L
            if (deadlineNs != 0L && frameTimeNanos >= deadlineNs) {
                // The watchdog, for a move that never said it landed. Its time is the last frame it
                // drew, and the note says the record is a timeout rather than a measurement.
                if (step.note.isEmpty()) step.note = "المكالمة عدت مهلتها من غير وصول"
                finish(step)
                return
            }
            if (deadlineNs == 0L && frameTimeNanos >= hardStop) {
                step.note = "الصفحة مظهرتش في الوقت"
                finish(step)
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun finish(step: Step) {
        if (step.closed) return
        markAt = 0L
        step.closed = true
        live = null
        watching = false
        lastFrameNs = 0L
        deadlineNs = 0L
        synchronized(history) {
            history.addLast(step)
            while (history.size > KEEP) history.removeFirst()
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            NavReadout.refresh()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { NavReadout.refresh() }
        }
    }

    /**
     * Records one step of building the page that is opening, so the trace says where the time went
     * instead of only how much of it there was. Each call reports the time since the previous mark,
     * and the first mark measures from the moment the move was asked for.
     */
    @JvmStatic
    fun pageMark(label: String) {
        if (!enabled) return
        val step = live ?: return
        val now = System.nanoTime()
        val since = if (markAt == 0L) now - step.callNs else now - markAt
        markAt = now
        if (step.pageMarks.isNotEmpty()) step.pageMarks.append(" · ")
        step.pageMarks.append(label).append(' ').append(since / 1_000_000L).append(" مللي")
    }

    /** The last closed move, or the one still running. */
    fun last(): Step? = live ?: synchronized(history) { history.lastOrNull() }

    fun history(): List<Step> = synchronized(history) { history.toList() }

    // ------------------------------------------------------------------ the file

    /**
     * Writes everything recorded so far to a text file he can send back. On a phone that has a
     * Downloads folder it lands there through the media store, so no permission is asked for and it
     * shows up in Files and in any app's attach picker.
     *
     * The path it returns is a claim that bytes are there, so the write is checked before it is made.
     * It was not: the copy into Downloads ran inside a runCatching whose result was thrown away, and
     * the path was returned either way - a full disk, a closed stream or a refused provider left a
     * name in the Downloads list that opens to nothing, and he goes looking for a log that was never
     * written. A failed copy now removes its own pending row and falls through to the app's own folder.
     */
    /**
     * The same report, written where a share sheet can reach it.
     *
     * The row that offers it used to print the path it had written, and a path is not a file he can
     * send: on Android 11+ the fallback folder is app-private, which no file manager on his phone can
     * open, so the sentence named a door that was not there. The report goes into the app's own folder
     * and the row shares it, the way «احفظ السجل ملف» already does.
     */
    fun exportFile(context: Context): java.io.File {
        val name = "fishbot-nav-" +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val dir = java.io.File(context.filesDir, "runledger").apply { mkdirs() }
        val file = java.io.File(dir, name)
        file.writeText(report(context))
        return file
    }

    fun export(context: Context): String {
        val text = report(context)
        val name = "fishbot-nav-" +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        download(context, name, text)?.let { return it }
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = File(dir, name)
        file.writeText(text)
        return file.absolutePath
    }

    /**
     * The Downloads copy, or null when it did not land.
     *
     * Null is the whole point: the caller names a path to him, and a path is only true when the bytes
     * are behind it. The pending row is cleared only after the stream closed cleanly, and a row that
     * did not clear is deleted rather than left in the picker as a name with nothing in it.
     */
    private fun download(context: Context, name: String, text: String): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                ?: return@runCatching false
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
        if (written) return "Download/$name"
        runCatching { resolver.delete(uri, null, null) }
        return null
    }

    // ------------------------------------------------------------------ what the report says

    private fun animatorScale(): Float = runCatching {
        val ctx = app ?: return 1f
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

    private fun transitionScale(): Float = runCatching {
        val ctx = app ?: return 1f
        Settings.Global.getFloat(
            ctx.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f
        )
    }.getOrDefault(1f)

    private fun windowScale(): Float = runCatching {
        val ctx = app ?: return 1f
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
    }.getOrDefault(1f)

    private fun translucent(activity: Activity): Boolean = runCatching {
        val a = activity.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
        val v = a.getBoolean(0, false)
        a.recycle()
        v
    }.getOrDefault(false)

    /** The whole trace as one text file: a header that says how it was measured, then every move. */
    fun report(context: Context): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        // The display's own size, not this window's: the capture reads Display.getRealMetrics, and the
        // header used to print displayMetrics - the app's window minus the system decor - so it said a
        // screen the app was not working on. Same read and same fallback as CaptureService.screenSize.
        val dm = runCatching {
            val mgr = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            val d = mgr?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
            if (d != null) {
                val real = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                d.getRealMetrics(real)
                if (real.widthPixels > 0 && real.heightPixels > 0) real else null
            } else null
        }.getOrNull() ?: context.resources.displayMetrics
        val refresh = runCatching {
            val mgr = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            mgr?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate ?: 0f
        }.getOrDefault(0f)
        val sb = StringBuilder()
        // Stamped from the installed build, never typed: the header said 213 while the phone ran 220.
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "بناء ${info.versionCode} · ${info.versionName}"
        }.getOrElse { "بناء غير معروف" }
        sb.appendLine("fishbot · سجل التنقل · $version")
        sb.appendLine("الوقت: $stamp")
        sb.appendLine(
            "الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} · أندرويد ${Build.VERSION.RELEASE} " +
                "(SDK ${Build.VERSION.SDK_INT}) · شاشة ${dm.widthPixels}x${dm.heightPixels}px " +
                "· ${dm.density} كثافة · ${"%.1f".format(Locale.US, refresh)} هرتز"
        )
        sb.appendLine(
            "مقاييس الحركة: انتقالي ${transitionScale()} · نوافذ ${windowScale()} · " +
                "رسوم ${animatorScale()} (صفر معناها إن النظام بيلغي الحركة)"
        )
        sb.appendLine("")
        sb.appendLine("طريقة القياس:")
        sb.appendLine("- الحركة بتتسجل من لحظة القرار: ضغط الزر لحظة رفع الصباع، والسحب لحظة ما الإصبع")
        sb.appendLine("  يعدي مسافة القرار (قبل ما يترفع، لأن الصفحة بتتحرك تحت الصباع).")
        sb.appendLine("- الفريمات متعددة من ساعة العرض نفسها (Choreographer) من أول فريم بعد ظهور")
        sb.appendLine(
            "  الصفحة لحد آخر فريم في الحركة. الفريم الضايع = فجوة أكبر من ${dropMs}مللي " +
                "(1.6 فريم من ${"%.1f".format(Locale.US, frameMs)}مللي)."
        )
        sb.appendLine("- عدد النوافذ = الأنشطة الحية وقت القرار، مش الأنشطة اللي في الـback stack بس.")
        sb.appendLine("")
        val all = history()
        if (all.isEmpty()) {
            sb.appendLine("مفيش حركة اتسجلت لسه.")
        } else {
            all.forEachIndexed { i, s -> sb.append(format(i + 1, s)) }
        }
        sb.appendLine("")
        sb.appendLine("--- حركة الدكة (داخل نفس النافذة) ---")
        val deck = deckHistory()
        if (deck.isEmpty()) {
            sb.appendLine("مفيش حركة دكة اتسجلت لسه.")
        } else {
            deck.forEachIndexed { i, m -> sb.appendLine(formatDeck(i + 1, m)) }
        }
        if (overlaps > 0) sb.appendLine("حركات اتلغت قبل ما تخلص: $overlaps")
        sb.appendLine("")
        sb.appendLine("--- سجل الصفحات الخام (PageTrace) ---")
        sb.appendLine(PageTrace.dump())
        sb.appendLine("")
        sb.appendLine("--- إطارات الصفحة الحالية (UiFrames) ---")
        sb.appendLine(UiFrames.summary().ifEmpty { "مفيش عينات كفاية" })
        val since = UiFrames.sinceReset()
        if (since.isNotEmpty()) sb.appendLine(since)
        return sb.toString()
    }

    /**
     * What this move cost, on one line after the timing: the throw that caused it, and what the
     * landing cost when the deck has measured it.
     *
     * ASCII only. It is a diagnostic line that goes through a patch and a report, and a label that
     * arrives as question marks is worse than a label in the wrong language.
     */
    private fun cost(m: DeckMove): String {
        val sb = StringBuilder()
        if (m.releaseVelocity != 0f) {
            sb.append(" | throw ").append(Math.round(kotlin.math.abs(m.releaseVelocity))).append(" px/s")
        }
        if (m.firstFrameMs > 0L) {
            sb.append(" | first frame ").append(m.firstFrameMs).append("ms late")
        }
        if (m.landingMs > 0L || m.landingFrameMs > 0L) {
            sb.append(" | landing ").append(m.landingMs).append("ms, next frame ")
                .append(m.landingFrameMs).append("ms")
        }
        return sb.toString()
    }

    private fun formatDeck(index: Int, m: DeckMove): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US)
            .format(Date(System.currentTimeMillis() - (System.nanoTime() - m.atNs) / 1_000_000L))
        val ratio = if (m.plannedFrames <= 0) 0f else m.frames.toFloat() / m.plannedFrames
        val restarts = if (m.restarts > 0) " · اتعادت ${m.restarts}" else ""
        return "$index) $time  صفحة ${m.fromPage} → ${m.toPage}  [${m.source.label}]  " +
            "${m.actualMs} مللي (مخطط ${m.plannedMs}) · فريمات ${m.frames}/${m.plannedFrames} " +
            "(${"%.2f".format(Locale.US, ratio)}×) · أسوأ فجوة ${m.worstGapMs} مللي" + restarts +
            if (m.worst.isEmpty()) cost(m) else "\n     " + cost(m) + m.worst.joinToString(" \u00b7 ") {
                "فريم ${it.frame} ${it.ms}مللي عند ${"%.2f".format(Locale.US, it.progress)}"
            }
    }

    private fun format(index: Int, s: Step): String {
        val sb = StringBuilder()
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date((System.currentTimeMillis() - (System.nanoTime() - s.callNs) / 1_000_000L)))
        sb.appendLine("$index) $time  ${s.from} → ${s.entered.ifEmpty { s.target }}  [${s.source.label}]")
        sb.appendLine(
            "   القرار ← الاستقرار: ${s.totalMs} مللي · النداء ← الصفحة ظهرت: ${s.openMs} مللي"
        )
        sb.appendLine("   فريمات: ${s.frames} · ضايعة: ${s.drops} · أسوأ فجوة: ${s.worstGapMs} مللي")
        sb.appendLine(
            "   النافذة: ${s.windowAnim} · شفافة: ${if (s.translucent) "نعم" else "لا"} · " +
                "سلايد جوه الصفحة: ${if (s.inWindowSlide) "نعم" else "لا"} · " +
                "نوافذ: ${s.activities} · مقياس الرسوم: ${s.animatorScale}"
        )
        if (s.pageMarks.isNotEmpty()) sb.appendLine("   بناء الصفحة: ${s.pageMarks}")
        if (s.note.isNotEmpty()) sb.appendLine("   ملاحظة: ${s.note}")
        return sb.toString()
    }
}

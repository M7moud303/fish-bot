package com.fishbot.capture

import com.fishbot.learn.Recut
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import com.fishbot.ui.LatestFrame
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.view.View
import android.os.SystemClock
import android.os.IBinder
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Display
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

class CaptureService : Service() {

    companion object {
        /** Past this the log is trimmed rather than deleted: about a session of ordinary lines. */
        internal const val MAX_LOG_BYTES = 200_000

        /** How much of the log survives a trim. Under the cap, so the next line still fits. */
        internal const val LOG_TAIL_BYTES = 150_000

        /**
         * The newest lines of a log that has outgrown its cap, measured in UTF-8 bytes.
         *
         * The file used to be deleted whole the moment it passed the cap, which threw away the
         * lines written just before a crash - the only ones worth having. A line that would not fit
         * whole is dropped rather than cut, so the kept text always starts at a line boundary.
         */
        internal fun keptLogTail(text: String, capBytes: Int = LOG_TAIL_BYTES): String {
            if (text.toByteArray().size <= capBytes) return text
            var bytes = 0
            val kept = ArrayDeque<String>()
            for (line in text.split('\n').asReversed()) {
                val size = line.toByteArray().size + 1
                if (bytes + size > capBytes && kept.isNotEmpty()) break
                kept.addFirst(line)
                bytes += size
            }
            return kept.joinToString("\n")
        }

        @Volatile var status: String = "متوقف"
        /** Which event and step the profile flow is on, empty when no flow is running. */
        @Volatile var flowStatus: String = ""
        /** Set by the events list's run button; the flow starts on the next processed frame. */
        @Volatile private var autopilotEnabled = false
        @Volatile private var autopilotGeneration = 0

        @JvmStatic
        fun setAutopilot(on: Boolean) {
            autopilotEnabled = on
            if (on) TapGate.stopReason = ""
            if (on) autopilotGeneration++
        }

        @JvmStatic
        fun isAutopilotOn(): Boolean = autopilotEnabled

        /**
         * A session started by a control that means "run this now" - a row's play mark, a mode, the
         * banner - carries this. The control he pressed is the consent, so the session is armed for
         * as long as it lasts and his own switch is not touched.
         */
        const val EXTRA_ARM_AUTOPILOT = "armAutopilot"
        const val ACTION_STOP = "com.fishbot.STOP"

        /** His hand on the screen, or a hardware stop: end the run now and do not resume. */
        fun abortFromUserTouch(reason: String) {
            val service = activeService
            if (service != null) {
                service.abortRun(reason)
            } else {
                TapGate.close(reason)
                autopilotEnabled = false
            }
        }

        @Volatile var running: Boolean = false

        /**
         * True while a page is showing the live preview. `filesDir/last.jpg` exists only for that
         * preview, and it used to be encoded and written every second whether anybody was looking
         * or not - a JPEG encode and a disk write per second, for a picture nothing read.
         *
         * The page that shows the preview owns this: it turns it on while it is visible and off
         * when it is not. The snapshot request ("صورة الآن") writes the file regardless, so asking
         * for a picture still shows one.
         */
        @Volatile private var previewWanted: Boolean = false

        /** Turns the preview's file writes on or off. Called by the page that shows the preview. */
        @JvmStatic
        fun setPreviewWanted(on: Boolean) {
            previewWanted = on
        }

        @JvmStatic
        fun isPreviewWanted(): Boolean = previewWanted

        /**
         * True while a page draws the game behind itself. The backdrop needs the newest frame, not
         * the settings preview's file: the file exists only while settings is open, so a page fed
         * from it draws nothing on a phone that never opened settings and a still from that visit
         * afterwards. While this is on, the capture loop hands each frame to [LatestFrame]; while it
         * is off it does nothing extra. The page that draws the backdrop owns it.
         */
        @Volatile private var backdropWanted: Boolean = false

        /** Turns the backdrop's frames on or off. Called by the page that draws behind itself. */
        @JvmStatic
        fun setBackdropWanted(on: Boolean) {
            backdropWanted = on
            if (!on) LatestFrame.clear()
        }


        @JvmStatic
        fun isBackdropWanted(): Boolean = backdropWanted

        /** Recording mode: while true every captured frame (once per second) is also saved to the gallery. */
        @Volatile var recording: Boolean = false

        /**
         * True while capture is paused. The MediaProjection, the VirtualDisplay and the
         * ImageReader all stay alive, so resuming needs no consent dialog and no trip to the app.
         */
        @Volatile var paused: Boolean = false

        /** True while a projection is held: capture can be paused and resumed without the app. */
        @JvmStatic
        val isCapturing: Boolean get() = running

        /** True while capture is paused. */
        @JvmStatic
        val isPaused: Boolean get() = paused

        /** Last failure of the recording path, so the app can show it instead of dying silently. */
        @Volatile var lastError: String = ""
        @Volatile var lastErrorAt: Long = 0L

        /** Newest saved frame, so the app can confirm that saving actually works. */
        @Volatile var lastFrameName: String = ""
        @Volatile var lastFrameAt: Long = 0L

        /** Set by snapshot(): the next frame is written immediately, even while paused. */
        @Volatile private var snapshotRequest = false

        /** Application context, kept so pause/resume can write the session statistics. */
        @Volatile private var appContext: Context? = null

        /** How many frames recording mode has written since it was turned on. */
        @Volatile var savedFrames: Int = 0

        /** Live measured callback rate and successful gallery-save rate. */
        @Volatile var fps: Double = 0.0
            private set
        @Volatile var savedFps: Double = 0.0
            private set
        private val captureTimes = ArrayDeque<Long>()
        private val saveTimes = ArrayDeque<Long>()
        @Volatile var frameSaveEveryMs: Long = 3000L
            private set

        /** How long the last recording save took, and how many were skipped because it was too slow. */
        @Volatile private var lastSaveCostMs = 0L
        @Volatile private var skippedSaves = 0L
        @Volatile private var activeService: CaptureService? = null

        /** Count ImageReader delivery callbacks in the rolling one-second window. */
        @JvmStatic
        fun recordCaptureCallback(now: Long = SystemClock.elapsedRealtime()) {
            synchronized(captureTimes) {
                captureTimes.addLast(now)
                while (captureTimes.isNotEmpty() && now - captureTimes.peekFirst() > 1000L) captureTimes.removeFirst()
                fps = captureTimes.size.toDouble()
            }
        }

        /** Current callback count in the rolling one-second window. */
        @JvmStatic
        fun measuredCaptureRate(now: Long = SystemClock.elapsedRealtime()): Double = synchronized(captureTimes) {
            while (captureTimes.isNotEmpty() && now - captureTimes.peekFirst() > 1000L) captureTimes.removeFirst()
            fps = captureTimes.size.toDouble()
            fps
        }

        /** Rolling measured rate of successful saved frames; goes to zero after five quiet seconds. */
        @JvmStatic
        fun measuredSaveRate(now: Long = SystemClock.elapsedRealtime()): Double = synchronized(saveTimes) {
            while (saveTimes.isNotEmpty() && now - saveTimes.peekFirst() > 5000L) saveTimes.removeFirst()
            savedFps = if (saveTimes.size >= 2) {
                val span = (saveTimes.peekLast() - saveTimes.peekFirst()).coerceAtLeast(1L)
                (saveTimes.size - 1) * 1000.0 / span
            } else 0.0
            savedFps
        }

        private fun recordSavedFrame(now: Long) {
            synchronized(saveTimes) {
                saveTimes.addLast(now)
                while (saveTimes.isNotEmpty() && now - saveTimes.peekFirst() > 5000L) saveTimes.removeFirst()
                savedFps = if (saveTimes.size >= 2) {
                    val span = (saveTimes.peekLast() - saveTimes.peekFirst()).coerceAtLeast(1L)
                    (saveTimes.size - 1) * 1000.0 / span
                } else 0.0
            }
        }

        /** Store the selected interval and apply it to an active service immediately. */
        @JvmStatic
        fun setImageSaveInterval(context: Context, intervalMs: Long): Boolean {
            if (!BotConfigLoader.setImageSaveInterval(context, intervalMs)) return false
            frameSaveEveryMs = intervalMs
            activeService?.let { service ->
                service.config = service.config.copy(frameSaveEveryMs = intervalMs)
                service.lastRecordSave = 0L
            }
            return true
        }
        /** Synchronizes a migrated default with an already-running capture service. */
        @JvmStatic
        fun applySaveIntervalFromConfig(context: Context) {
            val interval = BotConfigLoader.load(context).frameSaveEveryMs
                .takeIf { it in setOf(500L, 1000L, 2000L, 3000L, 5000L) } ?: 3000L
            frameSaveEveryMs = interval
            activeService?.let { service ->
                service.config = service.config.copy(frameSaveEveryMs = interval)
                service.lastRecordSave = 0L
            }
        }

        @Volatile var frameWidth: Int = 0
        @Volatile var frameHeight: Int = 0
        @Volatile var costMs: Long = 0L

        /** Turns recording mode on and resets the saved-frame counter. */
        @JvmStatic
        fun startRecording() {
            savedFrames = 0
            synchronized(saveTimes) { saveTimes.clear(); savedFps = 0.0 }
            recording = true
        }

        /** Turns recording mode off. Frames already saved stay in the gallery. */
        @JvmStatic
        fun stopRecording() {
            recording = false
        }

        /** Flips recording mode and returns the new state. */
        @JvmStatic
        fun toggleRecording(): Boolean {
            if (recording) stopRecording() else startRecording()
            return recording
        }

        /** Pauses capture: frames stop being processed, the projection stays alive. */
        @JvmStatic
        fun pause(): Boolean {
            if (!running) return false
            paused = true
            status = "موقوف مؤقتًا ⏸"
            fps = 0.0
            appContext?.let { SessionStats.commit(it) }
            return true
        }

        /** Resumes a paused capture without asking the system for a new projection. */
        @JvmStatic
        fun resume(): Boolean {
            if (!running) return false
            paused = false
            status = "شغال ✅"
            return true
        }

        /** Pauses a running capture, or resumes a paused one; returns true when paused after the call. */
        @JvmStatic
        fun togglePause(): Boolean {
            if (!running) return false
            if (paused) resume() else pause()
            return paused
        }

        /** Asks for one frame to be written to the gallery right away, paused or not. */
        @JvmStatic
        fun snapshot(): Boolean {
            if (!running) return false
            snapshotRequest = true
            return true
        }
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var scratchFull: Bitmap? = null
    private var scratchCropped: Bitmap? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null

    private var captureWidth = 0
    private var captureHeight = 0
    private var densityDpi = 160

    private var lastSave = 0L
    private var lastRecordSave = 0L

    private var config: BotConfig = BotConfig()
    private var flowRunner: FlowRunner? = null
    private var flowTried = false
    private var modeRunner: FlowRunner? = null
    private var modeId: String? = null
    /** True when this capture was started only to take him into a mode, so it ends with the run. */
    private var forMode = false
    private var flowTapRefused = false
    private var flowScreenWidth = 0
    private var autopilotSeenGeneration = -1

    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val timeFormat = SimpleDateFormat("HH-mm-ss-SSS", Locale.US)

    override fun onBind(intent: Intent?): IBinder? = null

    /** Appends one timestamped line to filesDir/log.txt. Never throws. */
    @Synchronized
    private fun log(msg: String) {
        try {
            val f = File(filesDir, "log.txt")
            if (f.length() > MAX_LOG_BYTES) {
                // The newest lines are the ones written just before a crash, and they used to be
                // exactly what the file was deleted for. Keep the tail instead, so a crash still has
                // its own lines around it.
                val kept = runCatching { keptLogTail(f.readText()) }.getOrNull()
                if (kept != null) f.writeText(kept) else f.delete()
            }
            val line = "${stamp.format(Date())} $msg\n"
            FileOutputStream(f, true).use { it.write(line.toByteArray()) }
        } catch (e: Throwable) {
            // logging must never break the service
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The stop action is answered before anything else, and it is answered unconditionally.
        // It used to sit below the safety check and below SafetyGuard.onServiceStart, so a stop
        // arriving on a service that was already running counted as an abnormal restart and could
        // push the app into safe mode instead of stopping it - the button made things worse.
        if (intent?.action == ACTION_STOP) {
            log("stop from notification")
            abortRun("إيقاف من الإشعار")
            return START_NOT_STICKY
        }
        // Nothing runs until the safety check passes for this build, and a service that keeps
        // coming back after an abnormal stop is not allowed to come back at all.
        val check = SafetyCheck.ensure(this)
        if (!check.passed) {
            log("safety check failed: ${check.failures.joinToString("; ")}")
            TapGate.close("فحص الأمان مش عدّى")
            stopSelf()
            return START_NOT_STICKY
        }
        val abnormal = SafetyGuard.onServiceStart(this)
        if (SafetyGuard.safeMode(this) || abnormal >= 2) {
            val why = if (abnormal >= 2) "الخدمة رجعت لوحدها $abnormal مرة" else SafetyGuard.safeReason(this)
            SafetyGuard.enterSafeMode(this, why)
            TapGate.close("الوضع الآمن: $why")
            autopilotEnabled = false
            runCatching { stopService(Intent(this, BubbleService::class.java)) }
            log("safe mode: refusing to start ($why)")
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val chId = "cap"
        nm.createNotificationChannel(
            NotificationChannel(chId, "Capture", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = android.app.PendingIntent.getService(
            this,
            2,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, chId)
            .setContentTitle("303")
            .setContentText("بيلتقط الشاشة")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            // Works even when the app itself will not draw: the shade is the system's, not ours.
            .addAction(Notification.Action.Builder(null, "إيقاف", stopIntent).build())
            .build()

        // Android 12+ can refuse a foreground start outright; a refusal must leave a sentence in
        // the log and a stopped service, never an exception out of onStartCommand.
        val foreground = try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1, n)
            }
            true
        } catch (e: Throwable) {
            log("start: foreground refused: ${e.message}")
            noteError("التقاط الشاشة اترفض من النظام: ${e.message ?: "من غير سبب"}")
            false
        }
        if (!foreground) {
            stopSelf()
            return START_NOT_STICKY
        }

        log("start: foreground ok")

        // A start that arrives while this service is already capturing is not a second capture.
        // Without this, the row-run path (which does not check `running` the way the badge does)
        // built a second MediaProjection and a second ImageReader on top of the first, and two
        // capture threads wrote the same scratch bitmap at the same time.
        //
        // It sits here, below startForeground, and not at the top: a start that arrives through
        // startForegroundService owes the system a startForeground within five seconds, and a
        // refusal that returns before it would trade a second capture for a "did not then call
        // Service.startForeground" crash. The notification above is the live one, so the contract
        // is satisfied and the second start is refused without touching the capture that is running.
        if (running || projection != null) {
            log("start: already capturing — the second start is ignored")
            return START_NOT_STICKY
        }

        forMode = intent?.getBooleanExtra("forMode", false) ?: false
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            log("start: no projection data, stopping")
            LiveStatus.onCaptureConsent(false)
            noteError("التقاط الشاشة ما وصلش — دوس شغّل تاني وقبل الموافقة")
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            stopSelf()
            return START_NOT_STICKY
        }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // جزء 2 من 3
        val p = try {
            mpm.getMediaProjection(code, data)
        } catch (e: Exception) {
            log("start: getMediaProjection failed: ${e.message}")
            null
        }
        if (p == null) {
            log("start: projection is null, stopping")
            LiveStatus.onCaptureConsent(false)
            noteError("النظام رفض التقاط الشاشة — قبل الموافقة عشان الصور تتسجل")
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            stopSelf()
            return START_NOT_STICKY
        }
        projection = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                log("projection stopped by system")
                stopSelf()
            }
        }, null)
        log("projection obtained")
        LiveStatus.onCaptureConsent(true)
        paused = false
        flowRunner = null
        flowTried = false
        modeRunner = null
        modeId = null
        flowTapRefused = false
        appContext = applicationContext
        SessionStats.beginSession(this)

        val t = HandlerThread("cap")
        t.start()
        thread = t
        val h = Handler(t.looper)
        handler = h

        densityDpi = (resources.displayMetrics.densityDpi / 2).coerceAtLeast(1)
        lastSave = 0L
        lastRecordSave = 0L
        fps = 0.0
        savedFps = 0.0
        synchronized(captureTimes) { captureTimes.clear() }
        synchronized(saveTimes) { saveTimes.clear() }
        frameWidth = 0
        frameHeight = 0
        costMs = 0L

        config = BotConfigLoader.load(this)
        // Autopilot as he left it: the switch writes the config now, and this is where the record
        // is read back, so the choice survives the process dying.
        autopilotEnabled = config.autopilot
        // onCreate is the only place that can arm it without a race: anything a caller sets before
        // the service exists is overwritten by the line above. A row's play mark used to start a
        // session that matched the screen, passed the ticket guard and pressed nothing, because
        // every tap is refused while the autopilot is off - and the row then read as broken and
        // could be benched for failing.
        if (intent?.getBooleanExtra(EXTRA_ARM_AUTOPILOT, false) == true) setAutopilot(true)
        frameSaveEveryMs = config.frameSaveEveryMs
        activeService = this
        log("config: maxDepth=${config.maxDepth} seats=${config.seats} frameSaveEveryMs=${config.frameSaveEveryMs}")

        try {
            buildDisplay(true)
        } catch (e: Exception) {
            status = "خطأ في تشغيل الكابتشر: ${e.message}"
            log("display create failed: ${e.message}")
        }

        val dmgr = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayManager = dmgr
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}

            override fun onDisplayRemoved(displayId: Int) {}

            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                try {
                    buildDisplay(false)
                } catch (e: Exception) {
                    status = "خطأ عند تغيير الدوران: ${e.message}"
                    log("rotation rebuild failed: ${e.message}")
                }
            }
        }
        displayListener = listener
        dmgr.registerDisplayListener(listener, h)

        running = true
        AutoRecord.start(this)
        status = "بدأ… استنى ثانية"
        return START_NOT_STICKY
    }

    /**
     * Stops a live run and leaves the screen to him. Called by the notification action, the bubble,
     * a hardware key and by his own finger. It never restarts: a new run has to be started by hand.
     */
    fun abortRun(reason: String) {
        TapGate.close(reason)
        autopilotEnabled = false
        autopilotGeneration++
        flowRunner = null
        flowTried = true
        status = "وقفت: $reason"
        log("abort: $reason")
        stopSelf()
    }

    /** Builds the VirtualDisplay at half the real screen size, or rebuilds it after a rotation. */
    private fun buildDisplay(force: Boolean) {
        val p = projection ?: return
        val h = handler ?: return

        val size = refreshScreenSize()
        val cw = size.first / 2
        val chh = size.second / 2
        if (cw <= 0 || chh <= 0) {
            log("buildDisplay: bad size ${size.first}x${size.second}")
            return
        }
        if (!force && display != null && cw == captureWidth && chh == captureHeight) return

        val old = display
        // The old reader stays open until the display has been pointed at the new one: closing it
        // first leaves the VirtualDisplay rendering into a dead surface for the length of the
        // rebuild, which is the source of the frame errors right after a rotation.
        val oldReader = reader
        reader = null

        captureWidth = cw
        captureHeight = chh

        val r = try {
            ImageReader.newInstance(cw, chh, PixelFormat.RGBA_8888, 2)
        } catch (e: Throwable) {
            log("reader failed: ${e.javaClass.simpleName}: ${e.message}")
            noteError("مش قادر أجهز التقاط الشاشة: ${e.message ?: e.javaClass.simpleName}")
            stopSelf()
            return
        }
        r.setOnImageAvailableListener({ rd ->
            recordCaptureCallback()
            val img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                handleFrame(img, cw, chh)
            } catch (e: Exception) {
                log("frame error: ${e.message}")
            } finally {
                img.close()
            }
        }, h)
        reader = r

        if (old == null) {
            // Android 14+ throws here when the session is not clean. A throw that leaves this method
            // uncaught takes the whole process down, so it is turned into a sentence and a stop.
            display = try {
                p.createVirtualDisplay(
                    "fishbot", cw, chh, densityDpi,
// جزء 3 من 3
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    r.surface, null, h
                )
            } catch (e: Throwable) {
                log("virtual display failed: ${e.javaClass.simpleName}: ${e.message}")
                noteError("التقاط الشاشة اترفض من النظام: ${e.message ?: e.javaClass.simpleName}")
                stopSelf()
                return
            }
            log("virtual display created: ${cw}x$chh dpi=$densityDpi")
        } else {
            // Same projection, new size: swap the surface and resize instead of creating a
            // second VirtualDisplay (Android 14 allows only one per MediaProjection session).
            old.setSurface(r.surface)
            old.resize(cw, chh, densityDpi)
            display = old
            log("virtual display recreated after rotation: ${cw}x$chh dpi=$densityDpi")
        }
        // Only now, with the display on the new surface, is the old reader released.
        oldReader?.setOnImageAvailableListener(null, null)
        runCatching { oldReader?.close() }
    }

    /** The display size, read when capture starts and when the display changes, not every frame. */
    private var cachedScreenSize: Pair<Int, Int>? = null

    private fun refreshScreenSize(): Pair<Int, Int> = screenSize().also { cachedScreenSize = it }

    private fun screenSizeCached(): Pair<Int, Int> = cachedScreenSize ?: refreshScreenSize()

    /** Real current display size, so a landscape game is captured in landscape. */
    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        val dmgr = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val d = dmgr.getDisplay(Display.DEFAULT_DISPLAY)
        if (d != null) {
            val m = DisplayMetrics()
            d.getRealMetrics(m)
            if (m.widthPixels > 0 && m.heightPixels > 0) return m.widthPixels to m.heightPixels
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    /** The last frame seen while nothing was being tapped, sampled, for the noise floor. */
    private var lastIdleFrame: IntArray? = null

    /** Long enough after a touch that the screen is settled and a change would be the game's own. */
    private val IDLE_GAP_MS = 1500L

    private fun handleFrame(img: Image, cw: Int, chh: Int) {
        LiveStatus.onFrameSeen()
        // Both capture paths feed the recorder, so both must count. Counting only the accessibility
        // screenshots made "no frames arrived" possible on a session that had frames all along.
        RecordDiag.frames++
        // A snapshot request is served even while paused, so "صورة الآن" always works.
        val shot = snapshotRequest
        if (paused && !shot) return

        val now = System.currentTimeMillis()
        val recordingDue = recording && now - lastRecordSave >= config.frameSaveEveryMs
        if (!shot && now - lastSave < 1000 && !recordingDue) return

        val t0 = System.currentTimeMillis()
        try {
            val plane = img.planes[0]
            val rowWidth = plane.rowStride / plane.pixelStride
            val bmp = frameBitmap(plane.buffer, rowWidth, chh, cw)
            // While no touch is in flight, this frame and the one before it are what "nothing
            // happened" looks like on this screen. It is only ever used to raise the change
            // threshold, so a wrong reading here cannot let a tap through.
            if (!shot && SystemClock.elapsedRealtime() - TapGate.lastDispatchAt > IDLE_GAP_MS) {
                val now = ScreenDiff.sampleFrame(bmp)
                lastIdleFrame?.let { before -> NoiseFloor.observe(ScreenDiff.maxCellDiff(before, now)) }
                lastIdleFrame = now
            }
            // The preview file is for the settings page and nothing else. It is written while that
            // page is on screen, and on a snapshot request, and not the rest of the time: the
            // encode and the write were happening every second for a file nobody read.
            // The page's backdrop, from the frame itself rather than from the preview's file: one
            // downscale at most every 400ms, on this thread, and nothing on disk.
            if (backdropWanted) LatestFrame.publish(bmp)
            if (shot || previewWanted) {
                val tmp = File(filesDir, "tmp.jpg")
                FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 70, it) }
                val last = File(filesDir, "last.jpg")
                if (!tmp.renameTo(last)) {
                    last.delete()
                    if (!tmp.renameTo(last)) log("preview: could not move tmp.jpg")
                }
            }
            val cost = System.currentTimeMillis() - t0
            lastSave = now

            if (shot) {
                snapshotRequest = false
                if (saveFrame(bmp, now)) {
                    savedFrames++
                    recordSavedFrame(SystemClock.elapsedRealtime())
                }
            } else if (recording && now - lastRecordSave >= config.frameSaveEveryMs) {
                // Recording has its own timer so a slow preview can never starve it.
                // One save at a time, on this thread: nothing queues, so a rate the phone cannot
                // hold shows up as a skipped picture, never as a backlog or a stalled capture. A
                // save that took longer than the interval is the phone telling us it cannot hold
                // this speed, so the next due one is skipped and counted instead of piling on.
                if (lastSaveCostMs > config.frameSaveEveryMs) {
                    // That frame only. The timer is advanced and the cost cleared, so the next due
                    // save tries again: leaving both untouched made every later frame take this
                    // branch, which is recording stopping for the rest of the session.
                    skippedSaves++
                    lastRecordSave = now
                    lastSaveCostMs = 0L
                } else {
                    lastRecordSave = now
                    val saveStart = System.currentTimeMillis()
                    if (saveFrame(bmp, now)) {
                        savedFrames++
                        recordSavedFrame(SystemClock.elapsedRealtime())
                    }
                    lastSaveCostMs = System.currentTimeMillis() - saveStart
                }
            }

            if (!paused) {
                val fpsNow = fps
                frameWidth = cw
                frameHeight = chh
                costMs = cost
                status = "شغال ✅\nفريم/ثانية: %.1f\nالحجم: %dx%d\nوقت المعالجة: %d ms".format(fpsNow, cw, chh, cost)
            }

            EventRecorder.onFrame(bmp, now, if (bmp.width > 0) screenSizeCached().first.toFloat() / bmp.width else 1f)
            if (ModeRun.pending() != null || ModeRun.running != null) {
                runMode(bmp, now)
            } else {
                runFlow(bmp, now)
            }
        } catch (e: Throwable) {
            // Throwable, not Exception: an OutOfMemoryError from a full-resolution copy used to
            // escape this handler and take the whole service down into a permanent safe mode,
            // where a caught error leaves a sentence and the next frame a chance.
            noteError("حفظ الفريم فشل: ${e.message}")
            status = "خطأ في الحفظ: ${e.message}"
        }
    }

    /**
     * Copies the frame into one reused bitmap instead of allocating two multi-megabyte bitmaps
     * per frame, which is what made the preview stutter: the allocation churn alone was feeding
     * the collector every second.
     */
    private fun frameBitmap(
        buffer: java.nio.ByteBuffer,
        rowWidth: Int,
        height: Int,
        width: Int
    ): Bitmap {
        var full = scratchFull
        if (full == null || full.width != rowWidth || full.height != height) {
            full?.recycle()
            full = Bitmap.createBitmap(rowWidth, height, Bitmap.Config.ARGB_8888)
            scratchFull = full
        }
        buffer.rewind()
        full.copyPixelsFromBuffer(buffer)
        if (width == rowWidth) return full

        var cropped = scratchCropped
        if (cropped == null || cropped.width != width || cropped.height != height) {
            cropped?.recycle()
            cropped = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            scratchCropped = cropped
        }
        android.graphics.Canvas(cropped).drawBitmap(full, 0f, 0f, null)
        return cropped
    }

    /**
     * Saves one frame as Pictures/FishBot/<yyyy-MM-dd>/HH-mm-ss.jpg.
     * API 29+ goes through MediaStore, so no storage permission is needed.
     * Older APIs fall back to the app's own external files folder.
     */
    /**
     * Walks the active profile's event flow on each processed frame. Everything game-specific lives
     * in the profile; this only supplies the frame, the real screen scale and the tap bridge.
     */
    private fun runFlow(bmp: Bitmap, now: Long) {
        if (!config.autopilot && !autopilotEnabled) {
            TapGate.close("الأوتوبايلوت مقفول")
            return
        }
        if (autopilotSeenGeneration != autopilotGeneration) {
            autopilotSeenGeneration = autopilotGeneration
            flowRunner = null
            flowTried = false
        }
        var runner = flowRunner
        if (runner == null) {
            if (flowTried) return
            flowTried = true
            // Try to settle the account from the screen before anything else. Unsure means stop.
            if (!AccountStore.isConfirmed(this)) {
                val identified = AccountIdentity.resolve(this, bmp)
                if (identified == null) {
                    // On the screen, not only in files/log.txt: the capture keeps running, the card
                    // stays live and nothing plays, so a reason he cannot read is a silent stop.
                    val why = "الحساب مش معروف من الشاشة — واقف. علّم الحساب من صفحة اللي البوت شايفه."
                    log(why)
                    LiveStatus.onRefusal(why)
                    return
                }
                log("الحساب اتأكد من الشاشة: ${AccountStore.activeLabel(this)}")
            }
            val profile = GameProfiles.current()
            val monitor = FlowPrefs.monitorOnly(this, profile.id, true)
            TapGate.monitorOnly = monitor
            TapGate.runActive = true
            // What day it is, read once at the start of the run: some of what the game does depends
            // on the date, and the whole run should agree on which day it is playing.
            log("flow: ${TodaySource.refresh(this).today.line}")
            // The steps every event shares are learned from what he already taught, on a worker:
            // never on this thread, which is the one taking frames. A row whose refs are not written
            // yet plays its own pictures, so a run that starts first loses nothing.
            runCatching { StepLibrary.ensureMigrated(this) }
            // What he taught lives in window/ and in the account folders; FlowLoader reads the
            // profile's assets and events/ only. Without this the autopilot played the shipped
            // flow and none of his own rows - it looked like it worked and never played a thing he
            // taught.
            // His rows, read once and guarded. A read that fails is not an empty list: empty means
            // he has taught nothing, and the shipped flow is then the flow. A read that threw means
            // the app cannot see what he taught, and carrying on would play the shipped flow
            // instead of his rows - the bot doing something he did not ask for, with one line in
            // log.txt to explain it. So the run stops here and says why, once: flowTried is already
            // set above, so this is not retried every frame.
            val rows = try {
                EventRows.list(this)
            } catch (e: Throwable) {
                val why = "المسارات المتعلمة مش مقروءة — وقفت"
                log("$why: ${e.javaClass.simpleName}: ${e.message}")
                SafetyLog.write(
                    this,
                    "run stopped: the taught rows could not be read: ${e.javaClass.simpleName}: ${e.message}"
                )
                LiveStatus.onRefusal(why)
                TapGate.close(why)
                return
            }
            // Covers belong to the rows that exist: a deleted event does not leave its picture
            // behind. The list is in hand already, so this is a folder scan and nothing more.
            EventCover.prune(this, rows.mapTo(HashSet()) { it.id })
            // A benched row has failed three runs in a row and waits for a fresh teach; the rest of
            // the app already treats it that way, so the autopilot must not put it back in front of
            // the game on its own.
            val taught = rows
                .filter { !it.benched }
                .flatMap { row -> listOfNotNull(row.autoPathEvent, row.autoPlayEvent) }
            // One row he picked by hand, or the whole flow. A picked row is a single run: it plays
            // its way in and its steps, and then the run stops instead of scanning for the next
            // thing on the screen. The choice is cleared as soon as that run ends, so an unattended
            // run after it is the ordinary one again.
            val picked = config.runEvent.trim()
            // The same list, not a second read: a second read that threw here would escape into
            // the frame handler and be reported as a frame that failed to save.
            val pickedRow = if (picked.isBlank()) null else rows.firstOrNull { it.id == picked }
            if (picked.isNotBlank() && pickedRow == null) {
                log("الحدث المختار مش موجود — رجعت للمسارات كلها")
                BotConfigLoader.setRunEvent(this, "")
            } else if (pickedRow != null && !pickedRow.pathTaught) {
                log("«${pickedRow.name}» لسه ماتعلمش مسار — مفيش حاجة تتشغل")
                BotConfigLoader.setRunEvent(this, "")
                return
            } else if (pickedRow != null && pickedRow.benched) {
                log("«${pickedRow.name}» موقوف لحد ما تعلّمه من جديد")
                BotConfigLoader.setRunEvent(this, "")
                return
            }
            val oneRow = pickedRow?.let { row -> listOfNotNull(row.forcedPathEvent, row.forcedPlayEvent) }
            val loaded = FlowLoader.load(this, profile)
            val flow = if (oneRow != null) {
                Flow(oneRow)
            } else {
                FlowPrefs.apply(this, profile, Flow(loaded.events + taught))
            }
            if (flow.isEmpty) {
                log("الأوتوبايلوت مفعّل بس مفيش خطوات جاهزة في البروفايل")
                return
            }
            runner = FlowRunner(
                context = this,
                flow = flow,
                state = FlowState(this),
                monitorOnly = monitor,
                accountConfirmed = AccountStore.isConfirmed(this),
                onlyEventId = null,
                stopWhenQueueEmpty = oneRow != null,
                onDirectFinished = {
                    // The picked row has had its run; the next unattended one is the normal flow.
                    BotConfigLoader.setRunEvent(this, "")
                    log("خلصت الجولة المختارة — رجعت للمسارات كلها")
                },
                // The ledger was wired only on the mode runner, so the loop that actually runs -
                // the autopilot - wrote nothing. It is the one place the numbers are worth having.
                onAttempt = { eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how ->
                    RunLedger.append(
                        this,
                        RunLedger.line(
                            System.currentTimeMillis(), eventId, stepId, attempt,
                            match, threshold, waitedMs, outcome, frames, how
                        )
                    )
                },
                onFailedStep = { eventId, stepId, screen, near, threshold, pressX, pressY ->
                    // The crop of the frame the step failed on, kept as a proposal. It is judged
                    // first by Recut - recognisable but under the line, and his press point still on
                    // the box - and nothing in the run reads it back: the picture he taught stays the
                    // picture that runs until he accepts a new one.
                    FailedFrame.note(
                        this, eventId, stepId, screen,
                        Recut.Box(near.x, near.y, near.width, near.height),
                        pressX, pressY, threshold, near.score
                    )
                },
                onEventStart = { eventId, screen ->
                    // The row's picture, one per event, replaced by each run. A write that fails
                    // leaves no file and the row simply has no picture - never a placeholder.
                    EventCover.save(this, eventId, screen)
                },
                loadTemplate = ::loadStepTemplate,
                log = { line -> log("flow: $line") }
            )
            flowRunner = runner
            log("flow: ${flow.events.size} حدث، مراقبة=$monitor")
        }
        // A toggle flipped while the run is live applies on the next frame, not the next run.
        TapGate.monitorOnly = FlowPrefs.monitorOnly(this, GameProfiles.current().id, true)
        val live = flowRunner
        if (live != null && live.isAborted) {
            TapGate.close(live.status)
            return
        }
        TapGate.runActive = true
        if (flowScreenWidth == 0) flowScreenWidth = screenSizeCached().first
        runner.screenScale = if (bmp.width > 0) flowScreenWidth.toFloat() / bmp.width else 1f
        // The runner gets the monotonic clock: every duration it measures is an elapsed time, and
        // the gate it feeds stamps its last dispatch from the same clock. It used to get wall
        // clock here while the service stamped uptime millis, so the rate limit never fired.
        runner.onFrame(bmp, SystemClock.elapsedRealtime(), { x, y ->
            val service = FishAccessibilityService.instance
            // The gold-ticket guard sits in front of the touch itself, not in the flow: a run is
            // never the thing that decides whether a ticket may be spent.
            val verdict = TicketGuard.check(this, bmp, x, y, runner.screenScale)
            if (verdict.refused) {
                log("حماية التذاكر: ${verdict.reason}")
                LiveStatus.onRefusal(verdict.reason)
                TapGate.lastTapRefusal = "ticket"
                false
            } else if (service == null) {
                if (!flowTapRefused) {
                    flowTapRefused = true
                    log("صلاحية Accessibility مش مفعّلة — الأوتوبايلوت مش هيدوس")
                }
                false
            } else {
                service.tap(x, y)
            }
        }, { stopSelf() })
        flowStatus = runner.status
    }

    /**
     * Takes him into one mode, and only then, and only if he turned that mode's switch on, plays the
     * steps inside it. Every tap goes through the same gate and the same watchdogs as the autopilot,
     * and an unconfirmed account still stops everything before the first step.
     */
    private fun runMode(bmp: Bitmap, now: Long) {
        var runner = modeRunner
        if (runner == null) {
            val id = modeId ?: ModeRun.take() ?: return
            modeId = id
            val isRow = ModeRun.isRow()
            val entry = if (isRow) null else ModeCatalogue.entry(this, id)
            val row = if (isRow) EventRows.get(this, id) else null
            val title = row?.name ?: entry?.mode?.title ?: id
            // He started this run himself, so the row's auto switch does not get a say.
            val pathEvent = row?.forcedPathEvent ?: entry?.pathEvent
            if (pathEvent == null) {
                log("mode: مفيش مسار متعلم لـ$title — مش هبدأ")
                ModeRun.report("مفيش مسار لـ$title")
                endMode()
                return
            }
            if (!AccountStore.isConfirmed(this)) {
                log("mode: الحساب مش متأكد — مش هبدأ المسار")
                ModeRun.report("الحساب مش متأكد — وقفت")
                endMode()
                return
            }
            // A run he started by hand is not a monitor run: pressing play means "run this", and a
            // monitor run presses nothing. His «مراقبة فقط» switch still governs the automatic path.
            TapGate.monitorOnly =
                if (ModeRun.handStarted) false
                else FlowPrefs.monitorOnly(this, GameProfiles.current().id, true)
            TapGate.runActive = true
            runner = buildModeRunner(pathEvent) { afterPath(id) }
            modeRunner = runner
            ModeRun.report("رايح $title")
            log("mode: بدأت المسار لـ$title")
        }
        val live = modeRunner ?: return
        if (live.isAborted) {
            TapGate.close(live.status)
            ModeRun.report(live.status)
            endMode()
            return
        }
        TapGate.runActive = true
        if (flowScreenWidth == 0) flowScreenWidth = screenSizeCached().first
        live.screenScale = if (bmp.width > 0) flowScreenWidth.toFloat() / bmp.width else 1f
        live.onFrame(bmp, SystemClock.elapsedRealtime(), { x, y ->
            val service = FishAccessibilityService.instance
            // He started this run by hand, and that changes nothing: a ticket is still not spent.
            val verdict = TicketGuard.check(this, bmp, x, y, live.screenScale)
            if (verdict.refused) {
                log("حماية التذاكر: ${verdict.reason}")
                LiveStatus.onRefusal(verdict.reason)
                TapGate.lastTapRefusal = "ticket"
                false
            } else {
                service != null && service.tap(x, y)
            }
        }, {})
        flowStatus = live.status
        ModeRun.report(live.status)
    }

    /** The path arrived. Only his own switch for this mode can let anything run inside it. */
    private fun afterPath(id: String) {
        val isRow = ModeRun.isRow()
        val entry = if (isRow) null else ModeCatalogue.entry(this, id)
        val row = if (isRow) EventRows.get(this, id) else null
        val title = row?.name ?: entry?.mode?.title ?: id
        val play = row?.forcedPlayEvent ?: entry?.playEvent
        if (play == null) {
            log("mode: وصلت $title — المسار بيوصلك وبس")
            ModeRun.report("وصلت $title")
            endMode()
            return
        }
        log("mode: $title — التشغيل جوه اتفعّل، ببدأ الخطوات")
        ModeRun.report("جوه $title")
        modeRunner = buildModeRunner(play) {
            ModeRun.report("خلص $title")
            endMode()
        }
    }

    private fun buildModeRunner(event: FlowEvent?, done: () -> Unit): FlowRunner? {
        if (event == null) {
            endMode()
            return null
        }
        return FlowRunner(
            context = this,
            flow = Flow(emptyList()),
            state = FlowState(this),
            monitorOnly = TapGate.monitorOnly,
            accountConfirmed = AccountStore.isConfirmed(this),
            onlyEventId = null,
            directEvent = event,
            onDirectFinished = done,
            onStepScore = { eventId, stepId, score ->
                if (ScoreNotes.note(this, eventId, stepId, score)) {
                    log("mode: $stepId بقت خطوة هشة (درجة $score)")
                    ModeRun.report("خطوة هشة: $stepId")
                }
            },
            // The ledger is written, never read: it is what makes a threshold arguable later.
            onAttempt = { eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how ->
                RunLedger.append(
                    this,
                    RunLedger.line(
                        System.currentTimeMillis(), eventId, stepId, attempt,
                        match, threshold, waitedMs, outcome, frames, how
                    )
                )
            },
            onFailedStep = { eventId, stepId, screen, near, threshold, pressX, pressY ->
                FailedFrame.note(
                    this, eventId, stepId, screen,
                    Recut.Box(near.x, near.y, near.width, near.height),
                    pressX, pressY, threshold, near.score
                )
            },
            loadTemplate = ::loadStepTemplate,
            log = { line -> log("mode: $line") }
        )
    }

    private fun endMode() {
        modeRunner = null
        modeId = null
        TapGate.runActive = false
        ModeRun.finish()
        // A capture that existed only for this run does not outlive it.
        if (forMode) {
            forMode = false
            stopSelf()
        }
    }

    private fun loadStepTemplate(path: String): Bitmap? = FlowLoader.openImage(this, path)

    private fun saveFrame(bmp: Bitmap, whenMs: Long): Boolean {
        val d = Date(whenMs)
        val day = dayFormat.format(d)
        val name = timeFormat.format(d) + ".jpg"

        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${FrameStore.RELATIVE_BASE}/$day")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                noteError("مش قادر أحفظ في المعرض: MediaStore رجّع مسار فاضي")
                return false
            }
            val ok = try {
                contentResolver.openOutputStream(uri).use { out ->
                    out != null && bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
            } catch (e: Exception) {
                noteError("الكتابة في المعرض فشلت: ${e.message}")
                false
            }
            // A write that failed is not a picture: the pending entry is deleted as it stands. It
            // used to be marked finished first and then deleted, which publishes a broken entry for
            // as long as the delete takes, and leaves a visible one if the delete fails.
            if (ok) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                try {
                    contentResolver.update(uri, done, null, null)
                } catch (e: Exception) {
                    log("record: finish failed: ${e.message}")
                }
            } else {
                try {
                    contentResolver.delete(uri, null, null)
                } catch (e: Exception) {
                    // nothing else to do
                }
                return false
            }
            noteSaved(name)
            return true
        }

        val dir = FrameStore.dayDir(this, day)
        if (!dir.exists() && !dir.mkdirs()) {
            noteError("مش قادر أعمل فولدر الصور: ${dir.absolutePath}")
            return false
        }
        return try {
            FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            noteSaved(name)
            true
        } catch (e: Exception) {
            noteError("كتابة الصورة فشلت: ${e.message}")
            false
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Records a save failure so the app can show it instead of looking dead. */
    private fun noteError(msg: String) {
        lastError = msg
        lastErrorAt = System.currentTimeMillis()
        log(msg)
    }

    private fun noteSaved(name: String) {
        lastFrameName = name
        lastFrameAt = System.currentTimeMillis()
        lastError = ""
    }

    override fun onDestroy() {
        log("stop")
        SafetyGuard.onCleanStop(this)
        // No capture, no bubble: it is the control over a running session, nothing else.
        runCatching { stopService(Intent(this, BubbleService::class.java)) }
        scratchFull?.recycle()
        scratchFull = null
        scratchCropped?.recycle()
        scratchCropped = null
        SessionStats.endSession(this)
        paused = false
        snapshotRequest = false
        recording = false
        running = false
        AutoRecord.stopAndSave(this)
        status = "متوقف"
        fps = 0.0
        savedFps = 0.0
        synchronized(captureTimes) { captureTimes.clear() }
        synchronized(saveTimes) { saveTimes.clear() }
        modeRunner = null
        modeId = null
        ModeRun.finish()
        TapGate.close("الخدمة وقفت")
        activeService = null
        frameWidth = 0
        frameHeight = 0
        costMs = 0L
        displayListener?.let { displayManager?.unregisterDisplayListener(it) }
        displayListener = null
        displayManager = null
        reader?.setOnImageAvailableListener(null, null)
        display?.release()
        display = null
        reader?.close()
        reader = null
        projection?.stop()
        projection = null
        // The capture thread is stopped and then waited for: a frame still in flight would touch a
        // reader that is already closed.
        val t = thread
        t?.quitSafely()
        runCatching { t?.join(500L) }
        thread = null
        handler = null
        super.onDestroy()
    }
}

package com.fishbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Display
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CaptureService : Service() {

    companion object {
        @Volatile var status: String = "متوقف"
        @Volatile var running: Boolean = false
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null

    private var captureWidth = 0
    private var captureHeight = 0
    private var densityDpi = 160

    private var frames = 0
    private var windowStart = 0L
    private var lastSave = 0L

    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    override fun onBind(intent: Intent?): IBinder? = null

    /** Appends one timestamped line to filesDir/log.txt. Never throws. */
    @Synchronized
    private fun log(msg: String) {
        try {
            val f = File(filesDir, "log.txt")
            if (f.length() > 200_000) f.delete()
            val line = "${stamp.format(Date())} $msg\n"
            FileOutputStream(f, true).use { it.write(line.toByteArray()) }
        } catch (e: Throwable) {
            // logging must never break the service
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val chId = "cap"
        nm.createNotificationChannel(
            NotificationChannel(chId, "Capture", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, chId)
            .setContentTitle("Fish Bot")
            .setContentText("بيلتقط الشاشة")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }

        log("start: foreground ok")

        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            log("start: no projection data, stopping")
            stopSelf()
            return START_NOT_STICKY
        }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

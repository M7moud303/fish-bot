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
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import java.io.File
import java.io.FileOutputStream

class CaptureService : Service() {

    companion object {
        @Volatile var status: String = "متوقف"
        @Volatile var running: Boolean = false
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null

    private var frames = 0
    private var windowStart = 0L
    private var lastSave = 0L

    override fun onBind(intent: Intent?): IBinder? = null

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

        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(code, data)
        projection = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, null)

        val dm = resources.displayMetrics
        val cw = dm.widthPixels / 2
        val ch = dm.heightPixels / 2

        val t = HandlerThread("cap")
        t.start()
        thread = t
        val h = Handler(t.looper)

        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        reader = r
        windowStart = System.currentTimeMillis()
        frames = 0

        r.setOnImageAvailableListener({ rd ->
            val img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                frames++
                val now = System.currentTimeMillis()
                if (now - lastSave >= 1000) {
                    val t0 = System.currentTimeMillis()
                    val plane = img.planes[0]
                    val rowWidth = plane.rowStride / plane.pixelStride
                    val full = Bitmap.createBitmap(rowWidth, ch, Bitmap.Config.ARGB_8888)
                    full.copyPixelsFromBuffer(plane.buffer)
                    val bmp = Bitmap.createBitmap(full, 0, 0, cw, ch)
                    val tmp = File(filesDir, "tmp.jpg")
                    FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 70, it) }
                    tmp.renameTo(File(filesDir, "last.jpg"))
                    val cost = System.currentTimeMillis() - t0
                    lastSave = now
                    val secs = (now - windowStart) / 1000.0
                    val fps = if (secs > 0) frames / secs else 0.0
                    status = "شغال ✅\nفريم/ثانية: %.1f\nالحجم: %dx%d\nوقت المعالجة: %d ms".format(fps, cw, ch, cost)
                    if (secs >= 5) {
                        frames = 0
                        windowStart = now
                    }
                }
            } finally {
                img.close()
            }
        }, h)

        display = p.createVirtualDisplay(
            "fishbot", cw, ch, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, h
        )

        running = true
        status = "بدأ… استنى ثانية"
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        status = "متوقف"
        display?.release()
        reader?.close()
        projection?.stop()
        thread?.quitSafely()
        super.onDestroy()
    }
}

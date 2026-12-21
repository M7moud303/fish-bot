package com.fishbot

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var btnPrimary: MaterialButton
    private lateinit var btnRecord: MaterialButton
    private lateinit var tvState: TextView
    private lateinit var tvFps: TextView
    private lateinit var tvSize: TextView
    private lateinit var tvCost: TextView
    private lateinit var tvSaved: TextView
    private lateinit var tvNote: TextView
    private lateinit var tvPreviewHint: TextView
    private lateinit var preview: ImageView

    private val handler = Handler(Looper.getMainLooper())
    private var noteUntil = 0L

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }

        btnPrimary = findViewById(R.id.btnPrimary)
        btnRecord = findViewById(R.id.btnRecord)
        tvState = findViewById(R.id.tvState)
        tvFps = findViewById(R.id.tvFps)
        tvSize = findViewById(R.id.tvSize)
        tvCost = findViewById(R.id.tvCost)
        tvSaved = findViewById(R.id.tvSaved)
        tvNote = findViewById(R.id.tvNote)
        tvPreviewHint = findViewById(R.id.tvPreviewHint)
        preview = findViewById(R.id.ivPreview)

        btnPrimary.setOnClickListener {
            if (CaptureService.running) {
                showNote(getString(R.string.msg_stopping))
                stopService(Intent(this, CaptureService::class.java))
            } else {
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
            }
        }

        btnRecord.setOnClickListener {
            if (!CaptureService.running) {
                showNote(getString(R.string.msg_start_first))
                return@setOnClickListener
            }
            val on = CaptureService.toggleRecording()
            showNote(
                if (on) getString(R.string.msg_rec_on)
                else getString(R.string.msg_rec_off, CaptureService.savedFrames)
            )
            refresh()
        }

        findViewById<MaterialButton>(R.id.btnSwipe).setOnClickListener { runTestSwipe() }
        findViewById<MaterialButton>(R.id.btnFolder).setOnClickListener { openPicturesFolder() }
        findViewById<MaterialButton>(R.id.btnA11y).setOnClickListener { openAccessibilitySettings() }

        refresh()
    }

    /** Redraws the whole screen from the capture service's live state. */
    private fun refresh() {
        val running = CaptureService.running
        val recording = CaptureService.recording

        tvState.text =
            getString(if (running) R.string.state_running else R.string.state_stopped)
        tvState.backgroundTintList = ColorStateList.valueOf(
            getColor(if (running) R.color.teal else R.color.surfaceVariant)
        )
        tvState.setTextColor(getColor(if (running) R.color.onTeal else R.color.textMuted))

        tvFps.text =
            if (running) String.format(Locale.US, "%.1f", CaptureService.fps)
            else getString(R.string.value_none)
        tvSize.text =
            if (CaptureService.frameWidth > 0 && CaptureService.frameHeight > 0)
                "${CaptureService.frameWidth}×${CaptureService.frameHeight}"
            else getString(R.string.value_none)
        tvCost.text =
            if (running && CaptureService.costMs > 0) "${CaptureService.costMs} ms"
            else getString(R.string.value_none)
        tvSaved.text = CaptureService.savedFrames.toString()

        // Primary button follows the capture state: teal start, amber stop.
        btnPrimary.setText(if (running) R.string.stop_capture else R.string.start_capture)
        btnPrimary.setIconResource(if (running) R.drawable.ic_stop else R.drawable.ic_play)
        btnPrimary.backgroundTintList = ColorStateList.valueOf(
            getColor(if (running) R.color.amber else R.color.teal)
        )
        btnPrimary.setTextColor(getColor(if (running) R.color.onAmber else R.color.onTeal))
        btnPrimary.iconTint = ColorStateList.valueOf(
            getColor(if (running) R.color.onAmber else R.color.onTeal)
        )

        // Recording toggle shows its own on/off state.
        btnRecord.setText(if (recording) R.string.btn_record_stop else R.string.btn_record)
        btnRecord.setTextColor(getColor(if (recording) R.color.amber else R.color.textPrimary))
        btnRecord.strokeColor = ColorStateList.valueOf(
            getColor(if (recording) R.color.amber else R.color.stroke)
        )
        btnRecord.iconTint = ColorStateList.valueOf(
            getColor(if (recording) R.color.amber else R.color.teal)
        )

        if (noteUntil != 0L && System.currentTimeMillis() > noteUntil) {
            noteUntil = 0L
            tvNote.visibility = View.GONE
        }

        // Live preview, refreshed once per second from last.jpg.
        val f = File(filesDir, "last.jpg")
        if (running && f.exists()) {
            val bmp = BitmapFactory.decodeFile(f.absolutePath)
            if (bmp != null) {
                preview.setImageBitmap(bmp)
                tvPreviewHint.visibility = View.GONE
            }
        } else if (!running) {
            preview.setImageDrawable(null)
            tvPreviewHint.visibility = View.VISIBLE
        }
    }

    /** Short line under the primary button that clears itself after a few seconds. */
    private fun showNote(msg: String) {
        tvNote.text = msg
        tvNote.visibility = View.VISIBLE
        noteUntil = System.currentTimeMillis() + 5000
    }

    private fun runTestSwipe() {
        val svc = FishAccessibilityService.instance
        if (svc == null) {
            showNote(getString(R.string.msg_a11y_off))
            return
        }
        val size = screenSize()
        val x = size.first / 2f
        val y1 = size.second * 0.30f
        val y2 = size.second * 0.70f
        showNote(getString(R.string.msg_swiping))
        val sent = svc.swipe(x, y1, x, y2, 300L) { ok ->
            handler.post {
                showNote(getString(if (ok) R.string.msg_swipe_ok else R.string.msg_swipe_cancelled))
            }
        }
        if (!sent) showNote(getString(R.string.msg_swipe_failed))
    }

    /**
     * Opens the newest frame in Pictures/FishBot in the gallery, which is the closest a normal app
     * can get to the folder itself. Falls back to the gallery root, then to a toast.
     */
    private fun openPicturesFolder() {
        val newest = newestSavedFrame()
        if (newest != null) {
            val open = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(newest, "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (tryStart(open)) return
        }
        val gallery = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
        }
        if (tryStart(gallery)) {
            if (newest == null) Toast.makeText(this, R.string.msg_folder_empty, Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, R.string.msg_folder_no_app, Toast.LENGTH_LONG).show()
    }

    /** Content URI of the most recent frame this app saved to Pictures/FishBot, or null. */
    private fun newestSavedFrame(): Uri? {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relativePathColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH
            else MediaStore.Images.Media.DATA
        val selection = "$relativePathColumn LIKE ?"
        val args = arrayOf("Pictures/FishBot%")
        return try {
            contentResolver.query(
                collection,
                arrayOf(MediaStore.Images.Media._ID),
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun openAccessibilitySettings() {
        val i = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        if (!tryStart(i)) Toast.makeText(this, R.string.msg_a11y_off, Toast.LENGTH_LONG).show()
    }

    /** Real current screen size, used to place the test swipe in the middle of the screen. */
    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val b = wm.currentWindowMetrics.bounds
            if (b.width() > 0 && b.height() > 0) return b.width() to b.height()
        }
        val m = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJECTION && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startForegroundService(i)
        }
    }

    private companion object {
        const val REQ_PROJECTION = 100
        const val REQ_NOTIFICATIONS = 1
    }
}

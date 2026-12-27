package com.fishbot.ui

import android.app.Activity
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup

/**
 * The picture one screen hands the next.
 *
 * A page that opens over home can photograph it, because home is still there. A page that is its
 * own Activity cannot: by the time it draws, home is gone. So the screen that leaves takes the
 * picture before it goes, and the screen that arrives draws it as its field.
 *
 * One capture, taken by the screen that already knows how to take it, and no blur added here.
 */
object PageHandoff {

    /** The last picture a screen handed over, if it is still fresh enough to be the truth. */
    @JvmField
    var bitmap: Bitmap? = null

    private var takenAt = 0L

    /** Past this age the picture is not what he left, and the page falls back to its own field. */
    private const val STALE_MS = 4000L

    fun capture(activity: Activity) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        val fresh = runCatching { CardBlur.captureView(content, root, 6) }.getOrNull() ?: return
        bitmap?.recycle()
        bitmap = fresh
        takenAt = System.currentTimeMillis()
    }

    /** The picture, if it is still worth drawing. */
    fun fresh(): Bitmap? {
        val bmp = bitmap ?: return null
        if (bmp.isRecycled) return null
        if (System.currentTimeMillis() - takenAt > STALE_MS) return null
        return bmp
    }
}

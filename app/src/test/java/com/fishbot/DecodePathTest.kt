package com.fishbot

import android.graphics.Bitmap
import com.fishbot.capture.FrameStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * A picture shown small is decoded small.
 *
 * Every picture in the tree is a full screen capture, and they were decoded whole into 44dp, 46dp,
 * 52dp and 120dp views: about 10MB of bitmap each, on the main thread, one per step of an event.
 * The sampler is the same one the gallery already uses for its frames.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DecodePathTest {

    private fun png(width: Int, height: Int): File {
        val file = File.createTempFile("frame", ".png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    @Test
    fun aScreenshotIsSampledDownToTheViewThatDrawsIt() {
        val file = png(1080, 2400)
        val decoded = FrameStore.decodePath(file.absolutePath, 120)
        assertNotNull(decoded)
        // Powers of two: 1080/8 = 135 is the first step at or above 120, so the bitmap is 135x300
        // rather than 1080x2400 - 1.2% of the memory, which is the difference between a list that
        // draws and one that runs out of heap.
        assertEquals(135, decoded!!.width)
        assertEquals(300, decoded.height)
        decoded.recycle()
    }

    @Test
    fun aPictureSmallerThanTheViewIsNotBlownUp() {
        val file = png(80, 60)
        val decoded = FrameStore.decodePath(file.absolutePath, 320)
        assertNotNull(decoded)
        assertEquals("a sample of 1 leaves it as it is", 80, decoded!!.width)
        decoded.recycle()
    }

    @Test
    fun aFileThatIsNotAPictureDecodesToNothing() {
        val file = File.createTempFile("broken", ".png")
        file.writeText("not a picture")
        assertNull("a broken file is a row without a picture, not a crash", FrameStore.decodePath(file.absolutePath, 120))
    }
}

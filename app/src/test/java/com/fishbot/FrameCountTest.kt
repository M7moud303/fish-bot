package com.fishbot

import android.content.Context
import com.fishbot.capture.FrameStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The frame count is a cached number, not a walk.
 *
 * It used to walk the folder on every call - every file stat'd, the whole list sorted and built into
 * File objects - and the home page calls it every second on the thread that draws the page, to show
 * a number that only changes when a frame is saved or deleted. These cases pin the two properties
 * that make the cache safe: a repeated call does not re-walk, and a delete is reflected at once
 * rather than five seconds later.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FrameCountTest {

    private fun context(): Context = org.robolectric.RuntimeEnvironment.getApplication()

    private fun seed(days: Int, perDay: Int): Int {
        val root = FrameStore.root(context())
        var n = 0
        for (d in 1..days) {
            val day = File(root, "2026-12-0$d")
            day.mkdirs()
            for (i in 1..perDay) {
                File(day, "frame-$i.jpg").writeText("x")
                n++
            }
        }
        return n
    }

    @Test
    fun theCountIsCachedAndADeleteShowsUpAtOnce() {
        FrameStore.invalidateCount()
        val seeded = seed(days = 3, perDay = 4)
        assertEquals("the first call walks and counts", seeded, FrameStore.count(context()))

        // A file goes behind the cache's back: the next call still answers from the cache, which is
        // the whole point of it - the page cannot pay for a walk every second.
        val victim = File(File(FrameStore.root(context()), "2026-12-01"), "frame-1.jpg")
        assertEquals("the file was there", true, victim.delete())
        assertEquals("a second call is answered from the cache", seeded, FrameStore.count(context()))

        // A delete the app knows about invalidates it, so the number is right immediately.
        FrameStore.invalidateCount()
        assertEquals("after the invalidation the count is the truth", seeded - 1, FrameStore.count(context()))
    }

    @Test
    fun onlyJpgFilesAreCounted() {
        FrameStore.invalidateCount()
        val root = FrameStore.root(context())
        val day = File(root, "2026-12-09")
        day.mkdirs()
        File(day, "a.jpg").writeText("x")
        File(day, "b.jpg").writeText("x")
        File(day, "notes.txt").writeText("not a frame")
        assertEquals("the number is frames, not files", 2, FrameStore.count(context()))
    }
}

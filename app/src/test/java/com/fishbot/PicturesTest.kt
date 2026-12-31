package com.fishbot

import com.fishbot.store.Pictures
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * «Can the bot see this picture» is the file being there, not its name being in the record.
 *
 * Two surfaces ask it and they answered differently: the row refused a step whose file was pruned and the modes page
 * offered a mode whose pictures were pruned, and he learned which was right by losing a run at the first gone
 * picture. One rule, checked here against real files.
 */
class PicturesTest {

    private val made = ArrayList<File>()

    private fun file(name: String, content: String = "x"): File {
        val f = File.createTempFile(name, ".png")
        f.writeText(content)
        made.add(f)
        return f
    }

    @After
    fun clean() {
        for (f in made) f.delete()
    }

    @Test
    fun aNameWithAFileBehindItCanBeSeen() {
        assertTrue(Pictures.canSee(file("step").absolutePath))
    }

    @Test
    fun aNameWithNothingBehindItCannot() {
        // The shape that cost a run: the record still names the picture, the file is gone.
        val gone = File.createTempFile("step", ".png")
        val path = gone.absolutePath
        gone.delete()
        assertFalse(Pictures.canSee(path))
    }

    @Test
    fun noPathIsNoPicture() {
        assertFalse(Pictures.canSee(null))
        assertFalse(Pictures.canSee(""))
        assertFalse(Pictures.canSee("   "))
    }

    @Test
    fun aDirectoryIsNotAPicture() {
        val dir = File.createTempFile("dir", "")
        dir.delete()
        dir.mkdirs()
        made.add(dir)
        assertFalse(Pictures.canSee(dir.absolutePath))
    }
}

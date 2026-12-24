package com.fishbot

import com.fishbot.record.SharedCluster
import com.fishbot.record.StepCandidate
import com.fishbot.record.StepMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which taught steps count as the same step. The rule is strict on purpose: a wrong merge makes one
 * event's step tap where another event's step should have.
 */
class StepMergeTest {

    private fun step(
        owner: String,
        index: Int,
        count: Int,
        hash: Long,
        side: String = "path",
        action: String = "tap",
        repeat: Boolean = false,
        id: String = "path-$index"
    ) = StepCandidate(owner, side, index, count, id, hash, action, repeat)

    @Test
    fun theSameFirstStepOfTwoRowsIsOneSharedStep() {
        val clusters = StepMerge.clusters(
            listOf(
                step("row-a", 0, 3, 0x00FF00FF00FF00FF),
                step("row-b", 0, 3, 0x00FF00FF00FF00FF)
            )
        )
        assertEquals(1, clusters.size)
        assertEquals(2, clusters[0].uses)
        assertEquals("first", clusters[0].seed.role)
    }

    @Test
    fun aStepInsideTheEventIsNeverTheWayIntoIt() {
        // Same button pressed in the same place, but one row met it on the way in and the other
        // inside the event: those are two different steps in two different screens.
        val clusters = StepMerge.clusters(
            listOf(
                step("row-a", 0, 3, 0x00FF00FF00FF00FF, side = "path"),
                step("row-b", 0, 3, 0x00FF00FF00FF00FF, side = "play")
            )
        )
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun aStepUsedByOneRowIsNotShared() {
        assertTrue(StepMerge.clusters(listOf(step("row-a", 0, 3, 0x1234L))).isEmpty())
    }

    @Test
    fun theSamePictureInADifferentPlaceInThePathIsNotTheSameStep() {
        // Same button, but in one row it is the way in and in the other it is the way out: those
        // are two steps that happen to look alike, and merging them would replay one as the other.
        val clusters = StepMerge.clusters(
            listOf(
                step("row-a", 0, 3, 0x00FF00FF00FF00FF),
                step("row-b", 1, 3, 0x00FF00FF00FF00FF)
            )
        )
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun twoStepsOfOneRowAreNeverOneStep() {
        val clusters = StepMerge.clusters(
            listOf(
                step("row-a", 0, 3, 0x00FF00FF00FF00FF),
                step("row-a", 0, 3, 0x00FF00FF00FF00FF, side = "play")
            )
        )
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun aDifferentActionOrRepeatIsADifferentStep() {
        val samePicture = 0x00FF00FF00FF00FF
        assertTrue(
            StepMerge.clusters(
                listOf(step("row-a", 0, 3, samePicture), step("row-b", 0, 3, samePicture, action = "wait"))
            ).isEmpty()
        )
        assertTrue(
            StepMerge.clusters(
                listOf(step("row-a", 0, 3, samePicture), step("row-b", 0, 3, samePicture, repeat = true))
            ).isEmpty()
        )
    }

    @Test
    fun aPictureFarEnoughApartIsNotMerged() {
        val near = StepMerge.clusters(
            listOf(step("row-a", 0, 3, 0x00FF00FF00FF00FF), step("row-b", 0, 3, 0x00FF00FF00FF00FE))
        )
        assertEquals(1, near.size)
        val far = StepMerge.clusters(
            listOf(step("row-a", 0, 3, 0x00FF00FF00FF00FF), step("row-b", 0, 3, 0x0000FFFF0000FFFF))
        )
        assertTrue(far.isEmpty())
    }

    @Test
    fun aStepWithNoPictureIsNeverMerged() {
        assertTrue(
            StepMerge.clusters(listOf(step("row-a", 0, 3, 0L), step("row-b", 0, 3, 0L))).isEmpty()
        )
    }

    @Test
    fun closenessIsNotChainedThroughTheMembers() {
        // A is close to B and B is close to C, but A is not close to C. Growing the group from A
        // only keeps A and B: a chain would have pulled C in and merged two different buttons.
        val a = 0xFFFF0000FFFF0000UL.toLong()
        val b = 0xFFFF0000FFFF0003UL.toLong()
        val c = 0xFFFF0000FFFF00FFUL.toLong()
        val clusters = StepMerge.clusters(
            listOf(
                step("row-a", 0, 2, a),
                step("row-b", 0, 2, b),
                step("row-c", 0, 2, c)
            )
        )
        assertEquals(1, clusters.size)
        assertEquals(2, clusters[0].members.size)
        assertTrue(clusters[0].members.none { it.owner == "row-c" })
    }

    @Test
    fun theSamePictureAlwaysEarnsTheSameRef() {
        val one = StepMerge.clusters(
            listOf(step("row-a", 0, 3, 0x00FF00FF00FF00FF), step("row-b", 0, 3, 0x00FF00FF00FF00FF))
        )
        val again = StepMerge.clusters(
            listOf(
                step("row-z", 0, 4, 0x00FF00FF00FF00FF),
                step("row-a", 0, 3, 0x00FF00FF00FF00FF),
                step("row-b", 0, 3, 0x00FF00FF00FF00FF)
            )
        )
        assertEquals(one[0].ref, again[0].ref)
        assertEquals(StepMerge.ref(0x00FF00FF00FF00FF), one[0].ref)
    }

    @Test
    fun theLastStepOfTwoPathsIsSharedAsTheLastStep() {
        val clusters: List<SharedCluster> = StepMerge.clusters(
            listOf(
                step("row-a", 4, 5, 0x00000000FFFFFFFF),
                step("row-b", 2, 3, 0x00000000FFFFFFFF)
            )
        )
        assertEquals(1, clusters.size)
        assertEquals("last", clusters[0].seed.role)
    }
}

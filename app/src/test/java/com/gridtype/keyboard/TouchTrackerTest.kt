package com.gridtype.keyboard

import com.gridtype.keyboard.CompassDirection.*
import com.gridtype.keyboard.InteractionType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Plays finger paths on a grid of 100 x 100 px cells. The cell under test is "11", from 100 to 200. */
class TouchTrackerTest {

    private fun tracker(x: Float, y: Float) = TouchTracker(x, y, 0L, GridMetrics(100f, 100f))

    /** Straight lines between the points, [stepMs] per 8 ms-style touch sample, [steps] samples per line. */
    private fun play(vararg points: Pair<Int, Int>, steps: Int = 6, stepMs: Long = 8): Interaction {
        val (startX, startY) = points.first()
        val tracker = tracker(startX.toFloat(), startY.toFloat())
        var time = 0L
        for ((from, to) in points.toList().zipWithNext()) {
            for (i in 1..steps) {
                time += stepMs
                val f = i / steps.toFloat()
                tracker.moveTo(from.first + (to.first - from.first) * f, from.second + (to.second - from.second) * f, time)
            }
        }
        return tracker.finish().interaction
    }

    private fun circle(startX: Float, startY: Float, diameter: Float, ms: Long): Interaction {
        val tracker = tracker(startX, startY)
        val samples = (ms / 8).toInt()
        for (i in 1..samples) {
            val angle = 2 * PI * i / samples
            // Starts at the leftmost point of the circle
            tracker.moveTo(
                startX + diameter / 2 * (1 - cos(angle)).toFloat(),
                startY - diameter / 2 * sin(angle).toFloat(),
                i * 8L
            )
        }
        return tracker.finish().interaction
    }

    private val tap = Interaction(TAP, null)
    private val loop = Interaction(LOOP, null)
    private fun drag(d: CompassDirection) = Interaction(DRAG, d)
    private fun dragReturn(d: CompassDirection) = Interaction(DRAG_RETURN, d)

    @Test
    fun taps_surviveSmallMovements() {
        assertEquals(tap, tracker(150f, 150f).finish().interaction)
        assertEquals(tap, play(150 to 150, 165 to 155))
        // Right on a border, and circling a corner
        assertEquals(tap, play(198 to 150, 205 to 150))
        assertEquals(tap, play(195 to 195, 205 to 195, 205 to 205, 195 to 205, 195 to 195))
    }

    @Test
    fun shortSwipe_countsBeforeLeavingTheCell() {
        assertEquals(drag(E), play(120 to 150, 160 to 150))
        assertEquals(drag(NW), play(170 to 170, 135 to 135))
        assertEquals(dragReturn(S), play(150 to 120, 150 to 165, 150 to 122))
    }

    @Test
    fun veryFastFlick_isReadFromItsLastPosition() {
        assertEquals(drag(W), play(150 to 150, 60 to 150, steps = 1))
        assertEquals(dragReturn(W), play(150 to 150, 60 to 150, 150 to 150, steps = 1))
    }

    @Test
    fun direction_doesNotDependOnWhereInTheCellItStarts() {
        for (startX in listOf(110, 150, 190)) for (startY in listOf(110, 150, 190)) {
            assertEquals("from $startX,$startY", drag(N), play(startX to startY, startX + 15 to startY - 100))
            assertEquals("from $startX,$startY", drag(SE), play(startX to startY, startX + 90 to startY + 90))
            assertEquals(
                "from $startX,$startY", dragReturn(W),
                play(startX to startY, startX - 100 to startY + 12, startX to startY + 5)
            )
        }
    }

    /** On the globe key, Copy, Cut and the language picker sit next to each other. */
    @Test
    fun neighbouringDirections_tolerateASlant() {
        for ((direction, degrees) in listOf(N to 0, NE to 45, E to 90)) for (slant in listOf(-18, 18)) {
            val angle = (degrees + slant) * PI / 180
            val end = (50 + 90 * sin(angle)).toInt() to (150 - 90 * cos(angle)).toInt()
            assertEquals("$direction, $slant degrees off", drag(direction), play(50 to 150, end))
        }
    }

    @Test
    fun slowOrCurvedSwipe_isNotDropped() {
        // Spends well over 30 ms in the E cell on its way to SE
        assertEquals(drag(SE), play(150 to 150, 230 to 220, steps = 60))
        assertEquals(drag(SE), play(150 to 150, 215 to 165, 235 to 230, steps = 12))
        assertEquals(dragReturn(W), play(150 to 150, 60 to 160, 80 to 205, 150 to 160, steps = 10))
    }

    @Test
    fun loops_anySizeAndSpeed() {
        for (diameter in listOf(50f, 100f, 150f)) for (ms in listOf(120L, 250L, 600L)) {
            assertEquals("$diameter px in $ms ms", loop, circle(130f, 150f, diameter, ms))
        }
    }

    @Test
    fun narrowReturn_isNotALoop() {
        // Down and back with a finger-wide gap, next to a corner so it visits three cells
        assertEquals(dragReturn(SE), play(185 to 185, 260 to 230, 270 to 270, 235 to 260, 187 to 190))
    }

    @Test
    fun longPress_needsAStillFinger() {
        val still = tracker(150f, 150f)
        still.moveTo(160f, 150f, 300)
        assertTrue(still.canLongPress)
        assertEquals(LONG_PRESS, still.longPress().interaction.type)
        assertEquals(LONG_PRESS, still.finish().interaction.type)

        val swiping = tracker(120f, 150f)
        swiping.moveTo(160f, 150f, 300)
        assertFalse(swiping.canLongPress)
    }

    @Test
    fun overlappingFingers_areAllKeptInTypingOrder() {
        val queue = TouchQueue<String>()
        queue.add(1, "t")
        queue.add(2, "h")
        assertEquals(listOf("t"), queue.release(1))
        queue.add(3, "e")
        assertEquals(listOf("h"), queue.release(2))
        assertEquals(listOf("e"), queue.release(3))

        // The second finger lifts first
        queue.add(4, "a")
        queue.add(5, "n")
        assertEquals(listOf("a", "n"), queue.release(5))
        assertEquals(emptyList<String>(), queue.release(4))
        assertTrue(queue.all.isEmpty())
    }
}

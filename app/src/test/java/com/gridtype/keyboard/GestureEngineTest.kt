package com.gridtype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureEngineTest {

    /** Resolves a finished gesture from sectors and the ms spent in each. */
    private fun resolve(vararg path: Pair<String, Long>): Interaction {
        var time = 1000L
        val dwells = path.map { (sector, ms) ->
            DwellTrack(sector, time, time + ms).also { time += ms }
        }
        return resolveInteraction(
            dwells,
            longPressTriggered = false,
            isSwipe = path.any { it.first != "C" },
            touchReleased = true,
            currentTimeMs = time
        ).second
    }

    private fun drag(d: CompassDirection) = Interaction(InteractionType.DRAG, d)
    private fun dragReturn(d: CompassDirection) = Interaction(InteractionType.DRAG_RETURN, d)
    private val loop = Interaction(InteractionType.LOOP, null)

    @Test
    fun basicGestures() {
        assertEquals(Interaction(InteractionType.TAP, null), resolve("C" to 80))
        assertEquals(drag(CompassDirection.W), resolve("C" to 40, "W" to 60))
        assertEquals(dragReturn(CompassDirection.W), resolve("C" to 40, "W" to 80, "C" to 20))
        assertEquals(
            Interaction(InteractionType.BOLT, CompassDirection.E),
            resolve("C" to 40, "E" to 60, "C" to 40, "E" to 40)
        )
    }

    @Test
    fun diagonalDragCuttingACorner_isStillADiagonal() {
        assertEquals(drag(CompassDirection.SE), resolve("C" to 40, "E" to 10, "SE" to 60))
        assertEquals(
            dragReturn(CompassDirection.SE),
            resolve("C" to 40, "E" to 10, "SE" to 60, "S" to 10, "C" to 20)
        )
    }

    @Test
    fun loops_slowQuickFullAndUnfinished() {
        assertEquals(loop, resolve("C" to 40, "E" to 50, "SE" to 50, "S" to 50, "C" to 20))
        // Middle sector brushed
        assertEquals(loop, resolve("C" to 40, "E" to 50, "SE" to 10, "S" to 50, "C" to 20))
        // Whole circle at speed
        assertEquals(
            loop,
            resolve("C" to 30, "N" to 20, "NE" to 20, "E" to 20, "SE" to 35, "S" to 20, "SW" to 20, "W" to 20, "C" to 9)
        )
        // Overlapping its own start
        assertEquals(
            loop,
            resolve(
                "C" to 40, "N" to 40, "NE" to 40, "E" to 40, "SE" to 40, "S" to 40,
                "SW" to 40, "W" to 40, "NW" to 40, "N" to 40, "C" to 20
            )
        )
        // Lifted just before closing the circle
        assertEquals(
            loop,
            resolve("C" to 40, "E" to 40, "SE" to 40, "S" to 40, "SW" to 40, "W" to 40, "NW" to 40, "N" to 40)
        )
    }

    @Test
    fun wobblyDragReturn_isNotMistakenForALoop() {
        assertEquals(
            dragReturn(CompassDirection.W),
            resolve("C" to 40, "W" to 60, "SW" to 10, "W" to 60, "C" to 20)
        )
        assertEquals(
            dragReturn(CompassDirection.W),
            resolve("C" to 40, "W" to 60, "SW" to 50, "W" to 60, "C" to 20)
        )
    }

    @Test
    fun jumpAcrossTheCell_isDiscarded() {
        assertNull(resolve("C" to 40, "W" to 60, "E" to 60, "C" to 20).type)
    }

    private fun sector(downX: Float, x: Float, y: Float = 150f, col: Int, left: Float, right: Float) =
        sectorFor(downX, x, y, col, 1, 100f, 100f, left, right, touchSlop = 8f)

    @Test
    fun sector_followsCellBorders() {
        assertEquals("C", sector(150f, 105f, col = 1, left = 0f, right = 0f))
        assertEquals("W", sector(150f, 95f, col = 1, left = 0f, right = 0f))
        assertEquals("NE", sector(150f, 205f, y = 95f, col = 1, left = 0f, right = 0f))
        assertEquals("W", sector(50f, -5f, col = 0, left = 200f, right = 0f))
    }

    @Test
    fun sector_atTheScreenEdge_needsOnlyAShortSwipeOutward() {
        assertEquals("W", sector(50f, 15f, col = 0, left = 0f, right = 200f))
        assertEquals("E", sector(350f, 385f, col = 3, left = 200f, right = 0f))
        assertEquals("NE", sector(350f, 385f, y = 95f, col = 3, left = 200f, right = 0f))
        // A finger that barely moves is still a tap
        assertEquals("C", sector(350f, 356f, col = 3, left = 200f, right = 0f))
        // With room beside the grid the border still decides
        assertEquals("C", sector(50f, 15f, col = 0, left = 200f, right = 0f))
    }
}

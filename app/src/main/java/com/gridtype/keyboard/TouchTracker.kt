package com.gridtype.keyboard

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The grid a touch lands on, in px. [roomLeft] and [roomRight] are the free space up to the screen edges. */
class GridMetrics(
    val cellWidth: Float,
    val cellHeight: Float,
    val roomLeft: Float = Float.MAX_VALUE,
    val roomRight: Float = Float.MAX_VALUE,
    val touchSlop: Float = 0f
)

/**
 * Follows one finger from landing to lifting and works out its gesture.
 *
 * The cells it passes through tell loops and bolts apart. Whether it is a tap or a swipe, and in which
 * direction, is measured from where the finger landed. A short swipe therefore counts before it leaves the
 * cell, and landing near a border doesn't bend its direction. Distances are in cells, so 1 is a neighbour.
 */
class TouchTracker(
    private val downX: Float,
    private val downY: Float,
    downTime: Long,
    private val grid: GridMetrics
) {
    private val startCol = (downX / grid.cellWidth).toInt().coerceIn(0, 3)
    private val startRow = (downY / grid.cellHeight).toInt().coerceIn(0, 3)
    private val dwells = mutableListOf(DwellTrack("C", downTime))
    private var lastTime = downTime

    private var x = 0f
    private var y = 0f
    private var farX = 0f
    private var farY = 0f
    private var doubleArea = 0f

    val squareName = "$startCol$startRow"

    /** True once the finger has properly left its cell. */
    var hasLeftCell = false
        private set

    var isLongPress = false
        private set

    private val farthest get() = hypot(farX, farY)

    val canLongPress get() = !hasLeftCell && !isLongPress && farthest < SWIPE_DISTANCE

    /** Records a new position. Returns true if the finger crossed into another sector. */
    fun moveTo(px: Float, py: Float, time: Long): Boolean {
        val newX = (px - downX) / grid.cellWidth
        val newY = (py - downY) / grid.cellHeight
        doubleArea += x * newY - newX * y
        x = newX
        y = newY
        if (hypot(x, y) > farthest) {
            farX = x
            farY = y
        }
        lastTime = time

        // A finger resting on a border trembles across it; that is not a swipe
        val sector = if (farthest < JITTER_DISTANCE) "C" else sectorFor(
            downX, px, py, startCol, startRow, grid.cellWidth, grid.cellHeight,
            grid.roomLeft, grid.roomRight, grid.touchSlop
        )
        if (sector != "C") hasLeftCell = true
        if (dwells.last().sector == sector) return false
        dwells.last().exitTime = time
        dwells.add(DwellTrack(sector, time))
        return true
    }

    fun longPress(): InteractionDescription {
        isLongPress = true
        return describe(listOf("L"), Interaction(InteractionType.LONG_PRESS, null))
    }

    /** The gesture as it looks so far. */
    fun preview(): InteractionDescription {
        val (raw, interaction) = resolve(released = false)
        return describe(raw, interaction)
    }

    /** The gesture, with the finger lifted at its last position. */
    fun finish(): InteractionDescription {
        dwells.last().exitTime = lastTime
        val (raw, byCells) = resolve(released = true)
        return describe(raw, if (isLongPress) byCells else measured(raw, byCells))
    }

    private fun resolve(released: Boolean) =
        resolveInteraction(dwells, isLongPress, hasLeftCell, released, lastTime)

    private fun describe(raw: List<String>, interaction: Interaction) =
        InteractionDescription(squareName, raw, interaction, dwells.map { it.copy() })

    private fun measured(raw: List<String>, byCells: Interaction): Interaction {
        val type = byCells.type
        if (farthest < SWIPE_DISTANCE) {
            // Too short for anything but a tap, or a small swipe into the next cell
            return if (type == InteractionType.DRAG) Interaction(type, directionOf(x, y))
            else Interaction(InteractionType.TAP, null)
        }

        val returned = hypot(x, y) < farthest * RETURNED_FRACTION
        val roundness = abs(doubleArea) / 2 / (farthest * farthest) // 0.79 for a circle, 0 for a straight line
        if (type == InteractionType.BOLT) return byCells
        if (type == InteractionType.LOOP && !(returned && roundness < MAX_LINE_ROUNDNESS)) return byCells
        if (returned && roundness >= MIN_LOOP_ROUNDNESS) return Interaction(InteractionType.LOOP, null)

        // A scribble: jumping across the cell, passing through it again, or an unfinished circle
        val sectors = dwells.map { it.sector }.dropWhile { it == "C" }.let { if (returned) it.dropLastWhile { s -> s == "C" } else it }
        if (type == null && (raw == listOf("DISCARDED") || "C" in sectors || ringTravel(sectors) > 2)) return byCells

        return if (returned) Interaction(InteractionType.DRAG_RETURN, directionOf(farX, farY))
        else Interaction(InteractionType.DRAG, directionOf(x, y))
    }

    private fun directionOf(dx: Float, dy: Float): CompassDirection {
        val eighths = (atan2(dx, -dy) / (Math.PI / 4)).roundToInt() // clockwise from north
        return CompassDirection.entries[(eighths + 8) % 8]
    }

    private companion object {
        /** Movement that still counts as holding still. */
        const val JITTER_DISTANCE = 0.2f

        /** From here on it is a swipe, even inside the cell. */
        const val SWIPE_DISTANCE = 0.3f

        /** Ending closer to the start than this share of the farthest point means the finger came back. */
        const val RETURNED_FRACTION = 0.5f

        const val MIN_LOOP_ROUNDNESS = 0.45f
        const val MAX_LINE_ROUNDNESS = 0.2f
    }
}

/**
 * The fingers on the grid, oldest first. Fast typing lands the next finger before the last one lifts,
 * so each is followed on its own.
 */
class TouchQueue<T> {
    private val touches = LinkedHashMap<Long, T>()

    val all: Collection<T> get() = touches.values

    operator fun get(id: Long): T? = touches[id]

    fun add(id: Long, touch: T) {
        touches[id] = touch
    }

    fun drop(id: Long): T? = touches.remove(id)

    /**
     * Takes out the lifted finger and every finger that landed before it, in landing order.
     * Finishing those together keeps letters in the order they were typed.
     */
    fun release(id: Long): List<T> {
        if (id !in touches) return emptyList()
        val released = mutableListOf<T>()
        val iterator = touches.entries.iterator()
        while (iterator.hasNext()) {
            val (key, touch) = iterator.next()
            iterator.remove()
            released += touch
            if (key == id) break
        }
        return released
    }
}

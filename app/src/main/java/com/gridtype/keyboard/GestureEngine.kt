package com.gridtype.keyboard

data class InteractionDescription(
    val squareName: String,
    val rawInteraction: List<String>,
    val interaction: Interaction,
    val timings: List<DwellTrack>
)

data class DwellTrack(
    val sector: String,
    val entryTime: Long,
    var exitTime: Long? = null
)

fun areAdjacent(dir1: String, dir2: String): Boolean {
    val c1 = when (dir1) {
        "NW" -> Pair(0, 0)
        "N"  -> Pair(0, 1)
        "NE" -> Pair(0, 2)
        "W"  -> Pair(1, 0)
        "E"  -> Pair(1, 2)
        "SW" -> Pair(2, 0)
        "S"  -> Pair(2, 1)
        "SE" -> Pair(2, 2)
        else -> return false
    }
    val c2 = when (dir2) {
        "NW" -> Pair(0, 0)
        "N"  -> Pair(0, 1)
        "NE" -> Pair(0, 2)
        "W"  -> Pair(1, 0)
        "E"  -> Pair(1, 2)
        "SW" -> Pair(2, 0)
        "S"  -> Pair(2, 1)
        "SE" -> Pair(2, 2)
        else -> return false
    }
    return Math.abs(c1.first - c2.first) <= 1 && Math.abs(c1.second - c2.second) <= 1
}

enum class InteractionType {
    TAP, LONG_PRESS, DRAG, DRAG_RETURN, BOLT, LOOP;

    override fun toString(): String {
        return when (this) {
            TAP -> "tap"
            LONG_PRESS -> "long_press"
            DRAG -> "drag"
            DRAG_RETURN -> "drag-return"
            BOLT -> "bolt"
            LOOP -> "loop"
        }
    }
}

enum class CompassDirection {
    N, NE, E, SE, S, SW, W, NW
}

data class Interaction(
    val type: InteractionType?,
    val direction: CompassDirection?
)

fun resolveInteraction(
    dwells: List<DwellTrack>,
    longPressTriggered: Boolean,
    isSwipe: Boolean,
    touchReleased: Boolean,
    currentTimeMs: Long
): Pair<List<String>, Interaction> {
    if (!isSwipe) {
        if (longPressTriggered) {
            return Pair(listOf("L"), Interaction(InteractionType.LONG_PRESS, null))
        }
        if (touchReleased) {
            return Pair(listOf("C"), Interaction(InteractionType.TAP, null))
        }
        return Pair(emptyList(), Interaction(null, null))
    }

    val rawDirections = mutableListOf<String>()
    // Skip the starting "C" if it exists as the first dwell
    val swipeDwells = if (dwells.firstOrNull()?.sector == "C") dwells.drop(1) else dwells

    for (i in swipeDwells.indices) {
        val dwell = swipeDwells[i]
        if (dwell.sector == "C") {
            if (rawDirections.lastOrNull() != "C") rawDirections.add("C")
        } else {
            val duration = (dwell.exitTime ?: currentTimeMs) - dwell.entryTime
            val isLast = (i == swipeDwells.lastIndex)
            // Dropping a brief sector can leave the same one twice in a row; that is still one sector.
            if ((isLast || duration >= 30) && rawDirections.lastOrNull() != dwell.sector) {
                rawDirections.add(dwell.sector)
            }
        }
    }

    if (rawDirections.isEmpty()) {
        return Pair(emptyList(), Interaction(null, null))
    }

    // A quick circle spends under 30 ms in some sectors, so loops are judged on every sector visited.
    val returned = swipeDwells.last().sector == "C"
    val visited = swipeDwells.map { it.sector }.let { if (returned) it.dropLast(1) else it }
    val travel = ringTravel(visited)
    if (travel >= (if (returned) LOOP_TRAVEL_RETURNED else LOOP_TRAVEL_OPEN)) {
        return Pair(rawDirections, Interaction(InteractionType.LOOP, null))
    }

    // Check adjacency on compass directions only
    val compassOnly = rawDirections.filter { it != "C" }
    for (i in 0 until compassOnly.size - 1) {
        if (!areAdjacent(compassOnly[i], compassOnly[i + 1])) {
            return Pair(listOf("DISCARDED"), Interaction(null, null))
        }
    }

    val interaction = resolveInteractionFromRaw(rawDirections)
    if (interaction.type == null && returned && rawDirections.size == 3 && travel >= 2) {
        // A small quick loop (e.g. E, SE, S) whose middle sector was too brief to count above
        return Pair(rawDirections, Interaction(InteractionType.LOOP, null))
    }
    return Pair(rawDirections, interaction)
}

private val RING = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

/** Sectors of net travel (out of 8) that make a circle when the finger ends in the start cell... */
private const val LOOP_TRAVEL_RETURNED = 4

/** ...and when it stops just short of it. */
private const val LOOP_TRAVEL_OPEN = 6

/**
 * Net number of 45-degree steps travelled around the start cell, in either direction.
 * Wobbling back and forth cancels out. Returns 0 if the path isn't a continuous ring.
 */
internal fun ringTravel(sectors: List<String>): Int {
    var net = 0
    for (i in 1 until sectors.size) {
        val from = RING.indexOf(sectors[i - 1])
        val to = RING.indexOf(sectors[i])
        if (from < 0 || to < 0) return 0
        val step = (to - from + 12) % 8 - 4
        if (step < -2 || step > 2) return 0
        net += step
    }
    return kotlin.math.abs(net)
}

/**
 * Which way the finger has left its start cell: a compass sector, or "C" while still inside.
 *
 * Normally the cell border decides. In an outer column with no room beside it (the grid pushed
 * against the screen edge) the finger can't cross that border, so a shorter move outward counts.
 *
 * @param roomLeft free space between the grid and the left screen edge, in px; same for [roomRight]
 */
fun sectorFor(
    downX: Float,
    x: Float,
    y: Float,
    startCol: Int,
    startRow: Int,
    cellWidth: Float,
    cellHeight: Float,
    roomLeft: Float,
    roomRight: Float,
    touchSlop: Float
): String {
    var col = kotlin.math.floor(x / cellWidth).toInt()
    val row = kotlin.math.floor(y / cellHeight).toInt()

    fun threshold(available: Float) = minOf(cellWidth * 0.3f, maxOf(available * 0.5f, touchSlop))
    if (col == startCol) {
        val gridWidth = cellWidth * 4
        if (startCol == 0 && roomLeft < cellWidth / 2 && downX - x >= threshold(downX + roomLeft)) {
            col = -1
        } else if (startCol == 3 && roomRight < cellWidth / 2 &&
            x - downX >= threshold(gridWidth - downX + roomRight)
        ) {
            col = 4
        }
    }

    val vertical = if (row < startRow) "N" else if (row > startRow) "S" else ""
    val horizontal = if (col < startCol) "W" else if (col > startCol) "E" else ""
    return (vertical + horizontal).ifEmpty { "C" }
}

private fun resolveInteractionFromRaw(raw: List<String>): Interaction {
    // 1. Tap: raw is ["C"]
    if (raw == listOf("C")) {
        return Interaction(InteractionType.TAP, null)
    }

    // 2. Long Press: raw is ["L"]
    if (raw == listOf("L")) {
        return Interaction(InteractionType.LONG_PRESS, null)
    }

    // 3. Drag: exactly 1 compass direction
    if (raw.size == 1) {
        val dir = raw[0].toCompassDirection()
        if (dir != null) {
            return Interaction(InteractionType.DRAG, dir)
        }
    }

    // 4. Drag-return: exactly [D, "C"]
    if (raw.size == 2 && raw[1] == "C") {
        val dir = raw[0].toCompassDirection()
        if (dir != null) {
            return Interaction(InteractionType.DRAG_RETURN, dir)
        }
    }

    // 5. Bolt: exactly [D1, "C", D2] where D1 == D2
    if (raw.size == 3 && raw[1] == "C") {
        val dir1 = raw[0].toCompassDirection()
        val dir2 = raw[2].toCompassDirection()
        if (dir1 != null && dir1 == dir2) {
            return Interaction(InteractionType.BOLT, dir1)
        }
    }

    // 6. Loop: 3 or more adjacent compass directions going around the cell, ending with "C"
    if (raw.size >= 4 && raw.last() == "C") {
        val compassDirs = raw.subList(0, raw.size - 1)
        val allAreCompass = compassDirs.all { it.toCompassDirection() != null }
        if (allAreCompass) {
            var adjacent = true
            for (i in 0 until compassDirs.size - 1) {
                if (!areAdjacent(compassDirs[i], compassDirs[i + 1])) {
                    adjacent = false
                    break
                }
            }
            if (adjacent && ringTravel(compassDirs) >= 2) {
                return Interaction(InteractionType.LOOP, null)
            }
            // Out and back the same way with a wobble in between (e.g. W, SW, W) is a drag-return
            if (adjacent && compassDirs.first() == compassDirs.last()) {
                return Interaction(InteractionType.DRAG_RETURN, compassDirs.first().toCompassDirection())
            }
        }
    }

    return Interaction(null, null)
}

fun String.toCompassDirection(): CompassDirection? {
    return try {
        CompassDirection.valueOf(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}

fun getDirectionAngle(direction: CompassDirection): Float {
    return when (direction) {
        CompassDirection.N -> 0f
        CompassDirection.NE -> 45f
        CompassDirection.E -> 90f
        CompassDirection.SE -> 135f
        CompassDirection.S -> 180f
        CompassDirection.SW -> 225f
        CompassDirection.W -> 270f
        CompassDirection.NW -> 315f
    }
}

fun hasLowDwellDiscard(timings: List<DwellTrack>): Boolean {
    val swipeDwells = if (timings.firstOrNull()?.sector == "C") timings.drop(1) else timings
    if (swipeDwells.size <= 1) return false

    for (i in 0 until swipeDwells.lastIndex) {
        val dwell = swipeDwells[i]
        if (dwell.sector != "C") {
            val exitTime = dwell.exitTime
            if (exitTime != null) {
                val duration = exitTime - dwell.entryTime
                if (duration < 30) {
                    return true
                }
            }
        }
    }
    return false
}

fun getDiscardedSquares(lastInteraction: InteractionDescription): List<String> {
    val squareName = lastInteraction.squareName
    if (squareName.length != 2) return emptyList()
    val startX = squareName[0].toString().toIntOrNull() ?: return emptyList()
    val startY = squareName[1].toString().toIntOrNull() ?: return emptyList()

    val swipeDwells = if (lastInteraction.timings.firstOrNull()?.sector == "C") lastInteraction.timings.drop(1) else lastInteraction.timings
    if (swipeDwells.size <= 1) return emptyList()

    val discardedSquares = mutableListOf<String>()
    for (i in 0 until swipeDwells.lastIndex) {
        val dwell = swipeDwells[i]
        if (dwell.sector != "C") {
            val exitTime = dwell.exitTime
            if (exitTime != null) {
                val duration = exitTime - dwell.entryTime
                if (duration < 30) {
                    val target = getTargetSquareForSector(startX, startY, dwell.sector)
                    if (target != null) {
                        discardedSquares.add(target)
                    }
                }
            }
        }
    }
    return discardedSquares
}

fun getTargetSquareForSector(startX: Int, startY: Int, sector: String): String? {
    val dx = when (sector) {
        "NW", "W", "SW" -> -1
        "N", "S" -> 0
        "NE", "E", "SE" -> 1
        else -> 0
    }
    val dy = when (sector) {
        "NW", "N", "NE" -> -1
        "W", "E" -> 0
        "SW", "S", "SE" -> 1
        else -> 0
    }
    val tx = (startX + dx).coerceIn(0, 3)
    val ty = (startY + dy).coerceIn(0, 3)
    return "$tx$ty"
}

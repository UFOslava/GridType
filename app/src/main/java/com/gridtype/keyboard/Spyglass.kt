package com.gridtype.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Looks at keys instead of typing with them: [square] is the key shown enlarged, or null while
 * waiting for a key to be tapped. Nothing is typed until it is closed.
 */
data class Spyglass(val square: String? = null) {
    /** What a touch on [touched] leads to, or null when it closes the spyglass. */
    fun touch(touched: String): Spyglass? = when {
        touched == CLOSE_SQUARE -> null
        square != null -> Spyglass() // Pick another key
        else -> Spyglass(touched)
    }

    companion object {
        /** The right end of the spacebar. The rest of the spacebar can be looked at like any other key. */
        const val CLOSE_SQUARE = "33"
    }
}

/** What one gesture on a key does; [command] is null when it does nothing. */
data class KeyAction(val type: InteractionType, val command: KeyboardCommand?)

/** The three gestures a key has in each [direction], or in place when it is null. Always in the same order. */
fun keyActions(
    direction: CompassDirection?,
    commandAt: (InteractionType, CompassDirection?) -> KeyboardCommand?
): List<KeyAction> {
    val types = if (direction == null) {
        listOf(InteractionType.TAP, InteractionType.LONG_PRESS, InteractionType.LOOP)
    } else {
        listOf(InteractionType.DRAG, InteractionType.DRAG_RETURN, InteractionType.BOLT)
    }
    return types.map { type ->
        KeyAction(
            type,
            commandAt(type, direction)?.takeUnless { it is KeyboardCommand.TypeString && it.cleanText.isEmpty() }
        )
    }
}

/** The color of each gesture, in the spyglass and in the debug drawings on the grid. */
fun gestureColor(type: InteractionType): Color = when (type) {
    InteractionType.TAP -> Color(0xFFF97316)
    InteractionType.LONG_PRESS -> Color(0xFFEC4899)
    InteractionType.DRAG -> Color(0xFF22C55E)
    InteractionType.DRAG_RETURN -> Color(0xFF06B6D4)
    InteractionType.BOLT -> Color(0xFFEAB308)
    InteractionType.LOOP -> Color(0xFF8B5CF6)
}

/** A command in words. Text is shown as it is typed. */
fun commandName(command: KeyboardCommand): String = when (command) {
    is KeyboardCommand.TypeString -> when {
        command.cleanText == " " -> "space"
        command.cleanText.length > MAX_TEXT -> command.cleanText.take(MAX_TEXT) + "…"
        else -> command.cleanText
    }
    KeyboardCommand.OpenEmojiDrawer -> "emoji"
    KeyboardCommand.OpenSettings -> "settings"
    KeyboardCommand.HideKeyboard -> "hide"
    KeyboardCommand.IncrementHeight -> "taller"
    KeyboardCommand.DecrementHeight -> "shorter"
    KeyboardCommand.IncrementHorizontalOffset -> "move right"
    KeyboardCommand.DecrementHorizontalOffset -> "move left"
    KeyboardCommand.CarriageReturn -> "enter"
    KeyboardCommand.CycleLayout -> "next layout"
    KeyboardCommand.OpenLanguagePicker -> "languages"
    KeyboardCommand.ShowClipboard -> "clipboard"
    KeyboardCommand.Shift -> "shift"
    KeyboardCommand.CapsLock -> "caps lock"
    KeyboardCommand.Unshift -> "unshift"
    is KeyboardCommand.SwitchMode -> if (command.mode == KeyboardMode.NUMBERS) "123" else "abc"
    KeyboardCommand.CycleLabelView -> "labels"
    KeyboardCommand.OpenSpyglass -> "spyglass"
    KeyboardCommand.SmartBackspace -> "backspace"
    KeyboardCommand.DeleteForward -> "delete next"
    KeyboardCommand.DeleteWordBack -> "delete word"
    KeyboardCommand.DeleteWordForward -> "next word"
    KeyboardCommand.RemoveCurrentWord -> "whole word"
    KeyboardCommand.CursorBack -> "cursor back"
    KeyboardCommand.CursorForward -> "cursor next"
    KeyboardCommand.SelectAll -> "select all"
    KeyboardCommand.Copy -> "copy"
    KeyboardCommand.Cut -> "cut"
    KeyboardCommand.PasteLast -> "paste"
    KeyboardCommand.Tab -> "tab"
    KeyboardCommand.Combine -> "combine"
}

private const val MAX_TEXT = 14

private val directionsAsGrid = listOf(
    listOf(CompassDirection.NW, CompassDirection.N, CompassDirection.NE),
    listOf(CompassDirection.W, null, CompassDirection.E),
    listOf(CompassDirection.SW, CompassDirection.S, CompassDirection.SE)
)

/** One key, enlarged: the middle is the key itself, and each tile around it is a swipe that way. Three gestures per tile. */
@Composable
fun SpyglassKey(
    modifier: Modifier = Modifier,
    palette: KeyPalette = DefaultKeyPalette,
    commandAt: (InteractionType, CompassDirection?) -> KeyboardCommand?
) {
    Column(modifier.background(palette.controlCell)) {
        for (row in directionsAsGrid) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (direction in row) {
                    ActionsTile(
                        keyActions(direction, commandAt),
                        direction,
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(1.5.dp)
                            .background(
                                if (direction == null) palette.pressedCell else palette.inputCell,
                                RoundedCornerShape(8.dp)
                            ),
                        palette
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionsTile(
    actions: List<KeyAction>,
    direction: CompassDirection?,
    modifier: Modifier,
    palette: KeyPalette
) {
    BoxWithConstraints(modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
        val lineHeight = maxHeight / actions.size
        val markSize = minOf(lineHeight * 0.75f, maxWidth * 0.2f)
        val gap = markSize * 0.35f
        val room = maxWidth - markSize - gap
        Column(Modifier.fillMaxSize()) {
            for ((type, command) in actions) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    GestureMark(type, direction, Modifier.size(markSize).alpha(if (command == null) 0.25f else 1f))
                    if (command != null) {
                        val label = keyLabelFor(command, type)
                        val isText = command is KeyboardCommand.TypeString && command.cleanText != " "
                        val name = if (label?.kind == LabelKind.MARK) label.text else commandName(command)
                        FittedText(
                            name,
                            minOf(
                                if (isText && name.length <= 2) lineHeight * 0.8f else lineHeight * 0.6f,
                                room / (name.length * LETTER_WIDTH)
                            ),
                            palette.colorOf(if (isText && label != null) label.kind else LabelKind.COMMAND),
                            Modifier.padding(start = gap)
                        )
                    } else {
                        // Dim and grey, so it can't be taken for a key that types "-"
                        FittedText(
                            "-", lineHeight * 0.8f, palette.colorOf(LabelKind.CONTROL),
                            Modifier.padding(start = gap).alpha(0.4f)
                        )
                    }
                }
            }
        }
    }
}

/** The loop symbol: an arrow running clockwise round [center] until its head bites its own thin tail. */
fun DrawScope.drawOuroboros(color: Color, center: Offset, radius: Float, stroke: Float) {
    fun at(degrees: Float, distance: Float): Offset {
        val radians = Math.toRadians(degrees.toDouble())
        return center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * distance
    }

    /** Fills a stretch of the ring whose thickness goes from [startWidth] to [endWidth]. */
    fun band(start: Float, end: Float, startWidth: Float, endWidth: Float) {
        val steps = 24
        val path = Path()
        for (i in 0..2 * steps + 1) { // Along the outside, then back along the inside
            val isOutside = i <= steps
            val done = (if (isOutside) i else 2 * steps + 1 - i) / steps.toFloat()
            val half = (startWidth + (endWidth - startWidth) * done) / 2
            val point = at(start + (end - start) * done, if (isOutside) radius + half else radius - half)
            if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        drawPath(path, color)
    }

    val tail = -50f
    band(tail, tail + 120f, stroke * 0.3f, stroke)
    band(tail + 118f, tail + 302f, stroke, stroke)
    band(tail + 300f, tail + 362f, stroke * 3.2f, stroke * 0.3f) // The head
}

/** The symbol of a gesture, a small version of what the debug mode draws on the grid. */
@Composable
private fun GestureMark(type: InteractionType, direction: CompassDirection?, modifier: Modifier) {
    val color = gestureColor(type)
    Canvas(modifier) {
        val stroke = size.minDimension * 0.14f
        when (type) {
            InteractionType.TAP -> drawCircle(color, radius = size.minDimension * 0.25f)
            InteractionType.LOOP -> drawOuroboros(color, center, size.minDimension * 0.38f, stroke)
            InteractionType.LONG_PRESS ->
                drawCircle(color, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
            InteractionType.DRAG, InteractionType.DRAG_RETURN, InteractionType.BOLT ->
                rotate(direction?.let(::getDirectionAngle) ?: 0f) {
                    val head = size.minDimension * 0.28f
                    val top = Offset(center.x, stroke / 2)
                    val bottom = Offset(center.x, size.height - stroke / 2)
                    fun line(from: Offset, x: Float, y: Float) =
                        drawLine(color, from, Offset(from.x + x, from.y + y), stroke, StrokeCap.Round)
                    drawLine(color, bottom, top, stroke, StrokeCap.Round)
                    line(top, -head, head)
                    line(top, head, head)
                    if (type == InteractionType.DRAG_RETURN) {
                        line(bottom, -head, -head)
                        line(bottom, head, -head)
                    }
                }
        }
    }
}

/** Takes the spacebar's place while the spyglass is on: what to do next, and the way out. */
@Composable
fun SpyglassBar(spyglass: Spyglass, modifier: Modifier = Modifier, palette: KeyPalette = DefaultKeyPalette) {
    Row(modifier) {
        // Enter can be picked too, but there is nothing to pick while a key is enlarged
        val messageCells = if (spyglass.square == null) 2f else 3f
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(messageCells)
                .fillMaxHeight()
                .padding(1.5.dp)
                .background(palette.pressedCell, RoundedCornerShape(8.dp))
        ) {
            val message = if (spyglass.square == null) "Tap a key to see" else "Tap to pick another key"
            val size = minOf(maxHeight * 0.25f, maxWidth * 0.92f / (message.length * LETTER_WIDTH))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FittedText(message, size, Color.White)
                if (spyglass.square == null) FittedText("all its gestures", size, Color.White)
            }
        }
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(1.5.dp)
                .background(Color.White, RoundedCornerShape(8.dp))
        ) {
            val size = minOf(maxWidth, maxHeight)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(KeyIcons.Close, contentDescription = null, tint = Color.Black, modifier = Modifier.size(size * 0.42f))
                FittedText("Close", size * 0.24f, Color.Black)
            }
        }
    }
}

@Composable
private fun FittedText(text: String, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(
        text,
        modifier = modifier,
        style = TextStyle(
            color = color, fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.SemiBold
        ),
        maxLines = 1,
        softWrap = false
    )
}

/** About how wide a letter is, as a share of the font size. */
private const val LETTER_WIDTH = 0.7f

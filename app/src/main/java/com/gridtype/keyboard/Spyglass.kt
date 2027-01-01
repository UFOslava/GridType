package com.gridtype.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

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

/** One thing a key does. [gesture] is empty for the plain tap or swipe. */
data class KeyAction(val gesture: String, val type: InteractionType, val command: KeyboardCommand)

/** Everything a key does in one [direction], or without any direction when it is null. */
fun keyActions(
    direction: CompassDirection?,
    commandAt: (InteractionType, CompassDirection?) -> KeyboardCommand?
): List<KeyAction> {
    val gestures = if (direction == null) {
        listOf("" to InteractionType.TAP, "loop" to InteractionType.LOOP, "hold" to InteractionType.LONG_PRESS)
    } else {
        listOf("" to InteractionType.DRAG, "& back" to InteractionType.DRAG_RETURN, "bolt" to InteractionType.BOLT)
    }
    return gestures.mapNotNull { (name, type) ->
        commandAt(type, direction)
            ?.takeUnless { it is KeyboardCommand.TypeString && it.cleanText.isEmpty() }
            ?.let { KeyAction(name, type, it) }
    }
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

/** One key, enlarged: the middle is the key itself, and each tile around it is a swipe that way. */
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
private fun ActionsTile(actions: List<KeyAction>, modifier: Modifier, palette: KeyPalette) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val room = maxWidth * 0.94f
        val height = if (actions.size > 2) maxHeight * 0.8f else maxHeight
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            for (action in actions) {
                val label = keyLabelFor(action.command, action.type)
                val isText = action.command is KeyboardCommand.TypeString && action.command.cleanText != " "
                val name = if (label?.kind == LabelKind.MARK) label.text else commandName(action.command)
                val color = palette.colorOf(if (isText && label != null) label.kind else LabelKind.COMMAND)
                val isPlain = action.gesture.isEmpty()
                val size = when {
                    !isPlain -> height * 0.21f
                    isText && name.length <= 2 -> height * 0.42f
                    else -> height * 0.26f
                }
                // The small gesture name takes about three quarters of the room of full-size letters
                val letters = name.length + if (isPlain) 0f else action.gesture.length * 0.75f + 1f
                FittedText(
                    buildAnnotatedString {
                        if (!isPlain) {
                            withStyle(SpanStyle(color = palette.colorOf(LabelKind.CONTROL), fontSize = 0.75.em)) {
                                append(action.gesture)
                            }
                            append(" ")
                        }
                        withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(name) }
                    },
                    minOf(size, room / (letters * LETTER_WIDTH))
                )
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
                FittedText(whiteText(message), size)
                if (spyglass.square == null) FittedText(whiteText("all its gestures"), size)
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
                FittedText(
                    buildAnnotatedString { withStyle(SpanStyle(Color.Black, fontWeight = FontWeight.Bold)) { append("Close") } },
                    size * 0.24f
                )
            }
        }
    }
}

private fun whiteText(text: String) =
    buildAnnotatedString { withStyle(SpanStyle(Color.White, fontWeight = FontWeight.Bold)) { append(text) } }

@Composable
private fun FittedText(text: AnnotatedString, size: Dp) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(text, style = TextStyle(fontSize = fontSize, lineHeight = fontSize * 1.2f), maxLines = 1, softWrap = false)
}

/** About how wide a letter is, as a share of the font size. */
private const val LETTER_WIDTH = 0.7f

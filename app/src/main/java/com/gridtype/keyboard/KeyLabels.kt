package com.gridtype.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.BreakIterator
import kotlin.math.cos
import kotlin.math.sin

/** What a key label stands for. Decides its color, and whether it is drawn as a chip. */
enum class LabelKind { TAP_LETTER, SWIPE_LETTER, SYMBOL, MARK, TEXT_CHIP, CONTROL, COMMAND }

/** One label on a key: either [text] or, for some control actions, an [icon]. */
data class KeyLabel(val kind: LabelKind, val text: String = "", val icon: ImageVector? = null)

/** How much is drawn on the keys. What the keys do is the same in every view. */
enum class LabelView {
    /** Every label. */
    FULL,
    /** Letters and digits, and the main action of each control key. */
    PRIMARY,
    /** No labels at all, except the eye on the spacebar that leads back. */
    BLIND;

    fun next(): LabelView = entries[(ordinal + 1) % entries.size]

    /** Whether to draw the label of kind [kind] that stands for a [type] gesture. */
    fun shows(kind: LabelKind, type: InteractionType): Boolean = when (this) {
        FULL -> true
        PRIMARY -> kind == LabelKind.TAP_LETTER || kind == LabelKind.SWIPE_LETTER ||
            kind == LabelKind.CONTROL && type == InteractionType.TAP
        BLIND -> false
    }

    /** Shown right after switching to this view: what happened, and how to get every label back. */
    val hint: Pair<String, String?>
        get() = when (this) {
            FULL -> "All labels shown" to null
            PRIMARY -> "Symbols hidden" to "Swipe up twice to undo"
            BLIND -> "All labels hidden" to "Swipe up to show them"
        }

    companion object {
        /** The view saved under [name], or [FULL] if there is none. */
        fun named(name: String?): LabelView = entries.find { it.name == name } ?: FULL
    }
}

/**
 * The label for [command], or null when there is nothing to draw for it.
 * Arrows point the way the finger drags, so they stay right when back and forward swap in right-to-left languages.
 */
fun keyLabelFor(command: KeyboardCommand?, type: InteractionType, direction: CompassDirection? = null): KeyLabel? = when (command) {
    is KeyboardCommand.TypeString -> textLabel(command.cleanText, type)
    KeyboardCommand.SmartBackspace, KeyboardCommand.DeleteForward ->
        KeyLabel(LabelKind.CONTROL, icon = if (direction == CompassDirection.E) KeyIcons.DeleteRight else KeyIcons.DeleteLeft)
    KeyboardCommand.CursorBack, KeyboardCommand.CursorForward ->
        KeyLabel(LabelKind.CONTROL, icon = if (direction == CompassDirection.E) KeyIcons.Right else KeyIcons.Left)
    KeyboardCommand.Copy -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Copy)
    KeyboardCommand.Cut -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Cut)
    KeyboardCommand.PasteLast -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Paste)
    KeyboardCommand.CarriageReturn -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Return)
    // Two neighbouring swipes open the drawer; one smiley is enough
    KeyboardCommand.OpenEmojiDrawer ->
        if (direction == CompassDirection.NE) null else KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Smiley)
    KeyboardCommand.HideKeyboard -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Down)
    KeyboardCommand.DecrementHorizontalOffset -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Left)
    KeyboardCommand.IncrementHorizontalOffset -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Right)
    KeyboardCommand.Shift -> KeyLabel(LabelKind.COMMAND, icon = KeyIcons.Shift)
    KeyboardCommand.CapsLock -> KeyLabel(LabelKind.COMMAND, icon = KeyIcons.CapsLock)
    KeyboardCommand.Unshift -> KeyLabel(LabelKind.COMMAND, icon = KeyIcons.Unshift)
    KeyboardCommand.Tab -> KeyLabel(LabelKind.COMMAND, icon = KeyIcons.Tab)
    KeyboardCommand.Combine -> KeyLabel(LabelKind.COMMAND, text = "C") // As on MessagEase
    is KeyboardCommand.SwitchMode ->
        KeyLabel(LabelKind.CONTROL, text = if (command.mode == KeyboardMode.NUMBERS) "123" else "abc")
    KeyboardCommand.OpenLanguagePicker -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Globe)
    KeyboardCommand.CycleLabelView -> KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Eye)
    KeyboardCommand.IncrementHeight -> KeyLabel(LabelKind.CONTROL, text = "h+")
    KeyboardCommand.DecrementHeight -> KeyLabel(LabelKind.CONTROL, text = "h−")
    else -> null
}

private fun textLabel(text: String, type: InteractionType): KeyLabel? {
    if (text.isEmpty()) return null
    if (text == " ") return KeyLabel(LabelKind.CONTROL, icon = KeyIcons.Space)

    val codePoints = text.codePoints().toArray()
    if (codePoints.all(::isCombiningMark)) {
        return KeyLabel(LabelKind.MARK, "\u25CC$text") // Dotted circle, so the mark is visible on its own
    }
    if (graphemeCount(text) > MAX_PLAIN_GRAPHEMES) {
        val end = text.offsetByCodePoints(0, MAX_PLAIN_GRAPHEMES)
        return KeyLabel(LabelKind.TEXT_CHIP, text.substring(0, end) + "…")
    }
    val base = codePoints.filterNot(::isCombiningMark)
    val kind = when {
        base.size != 1 || !Character.isLetterOrDigit(base[0]) -> LabelKind.SYMBOL
        type == InteractionType.TAP -> LabelKind.TAP_LETTER
        else -> LabelKind.SWIPE_LETTER
    }
    return KeyLabel(kind, text)
}

/** Longer text gets a shortened label in a chip, so it can't be mistaken for a real character. */
private const val MAX_PLAIN_GRAPHEMES = 2

private fun isCombiningMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

private fun graphemeCount(text: String): Int {
    val boundary = BreakIterator.getCharacterInstance()
    boundary.setText(text)
    var count = 0
    while (boundary.next() != BreakIterator.DONE) count++
    return count
}

/** Every key color, derived from one hue. */
class KeyPalette(hue: Float) {
    val inputCell = oklch(0.26f, 0.025f, hue)
    val controlCell = oklch(0.22f, 0.02f, hue)
    val pressedCell = oklch(0.40f, 0.09f, hue)

    private val tapLetter = oklch(0.84f, 0.21f, hue)
    private val swipeLetter = oklch(0.87f, 0.14f, hue - 55f)
    private val symbol = oklch(0.80f, 0.12f, hue + 50f)
    private val mark = oklch(0.78f, 0.13f, hue + 110f)
    private val chip = oklch(0.84f, 0.015f, hue)
    private val control = oklch(0.74f, 0.02f, hue)
    private val command = oklch(0.88f, 0.08f, hue)
    val commandChip = oklch(0.33f, 0.06f, hue)

    fun colorOf(kind: LabelKind): Color = when (kind) {
        LabelKind.TAP_LETTER -> tapLetter
        LabelKind.SWIPE_LETTER -> swipeLetter
        LabelKind.SYMBOL -> symbol
        LabelKind.MARK -> mark
        LabelKind.TEXT_CHIP -> chip
        LabelKind.CONTROL -> control
        LabelKind.COMMAND -> command
    }
}

private fun oklch(lightness: Float, chroma: Float, hueDegrees: Float): Color {
    val radians = Math.toRadians(hueDegrees.toDouble())
    val a = (chroma * cos(radians)).toFloat()
    val b = (chroma * sin(radians)).toFloat()
    return Color(lightness, a, b, colorSpace = ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
}

/** English green. Becomes per-language once themes exist. */
val DefaultKeyPalette = KeyPalette(hue = 145f)

private val swipeSlots = listOf(
    CompassDirection.NW to Alignment.TopStart,
    CompassDirection.N to Alignment.TopCenter,
    CompassDirection.NE to Alignment.TopEnd,
    CompassDirection.W to Alignment.CenterStart,
    CompassDirection.E to Alignment.CenterEnd,
    CompassDirection.SW to Alignment.BottomStart,
    CompassDirection.S to Alignment.BottomCenter,
    CompassDirection.SE to Alignment.BottomEnd,
)

/** Draws one key: the tap action in the middle and each drag action on the side it is dragged to. */
@Composable
fun KeyCell(
    square: String,
    isPressed: Boolean,
    modifier: Modifier = Modifier,
    palette: KeyPalette = DefaultKeyPalette,
    view: LabelView = LabelView.FULL,
    commandAt: (InteractionType, CompassDirection?) -> KeyboardCommand?
) {
    val tapLabel = keyLabelFor(commandAt(InteractionType.TAP, null), InteractionType.TAP)
    val isInputField = square[0] != '0' && square[1] != '3' ||
        tapLabel?.kind == LabelKind.TAP_LETTER // The 0 of the numbers mode, on the space bar
    val cellColor = when {
        isPressed -> palette.pressedCell
        isInputField -> palette.inputCell
        else -> palette.controlCell
    }
    BoxWithConstraints(
        modifier = modifier
            .padding(1.5.dp)
            .background(cellColor, RoundedCornerShape(8.dp))
    ) {
        // Sized from the key, not from the system font scale, so labels never outgrow it
        val keySize = minOf(maxWidth, maxHeight)
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 2.dp)) {
            tapLabel?.takeIf { view.shows(it.kind, InteractionType.TAP) }?.let {
                val size = if (it.kind == LabelKind.CONTROL && it.icon == null) keySize * 0.24f else keySize * 0.42f
                LabelView(it, size, Alignment.Center, palette)
            }

            for ((direction, alignment) in swipeSlots) {
                val command = commandAt(InteractionType.DRAG, direction)
                val label = when {
                    // The way back to the hidden labels stays visible, crossed out while any are hidden
                    command == KeyboardCommand.CycleLabelView && view != LabelView.FULL ->
                        KeyLabel(LabelKind.COMMAND, icon = KeyIcons.EyeOff)
                    else -> keyLabelFor(command, InteractionType.DRAG, direction)
                        ?.takeIf { view.shows(it.kind, InteractionType.DRAG) }
                } ?: continue
                val size = when {
                    label.icon == KeyIcons.EyeOff -> keySize * 0.3f
                    label.kind == LabelKind.SWIPE_LETTER -> keySize * 0.25f
                    else -> keySize * 0.21f
                }
                LabelView(label, size, alignment, palette)
            }
        }
    }
}

/**
 * Covers the spacebar after a switch to [view] and fades out over [HINT_FADE_MS], or remains while [stays].
 * Touches go through to the keys.
 */
@Composable
fun LabelViewHint(
    view: LabelView,
    stays: Boolean,
    onFaded: () -> Unit,
    modifier: Modifier = Modifier,
    palette: KeyPalette = DefaultKeyPalette
) {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(view, stays) {
        alpha.snapTo(1f)
        // Slow at first, so there is time to read it
        if (!stays) {
            alpha.animateTo(0f, tween(HINT_FADE_MS, easing = FastOutLinearInEasing))
            onFaded()
        }
    }
    val (title, wayBack) = view.hint
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .padding(1.5.dp)
            .background(palette.pressedCell, RoundedCornerShape(8.dp))
    ) {
        // Sized from the spacebar, like the key labels
        val fontSize = with(LocalDensity.current) { minOf(maxWidth / 16, maxHeight * 0.28f).toSp() }
        val style = TextStyle(
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize * 1.3f,
            textAlign = TextAlign.Center
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = style, maxLines = 1, softWrap = false)
            if (wayBack != null) {
                Text(wayBack, style = style, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

private const val HINT_FADE_MS = 10_000

@Composable
private fun BoxScope.LabelView(label: KeyLabel, size: Dp, alignment: Alignment, palette: KeyPalette) {
    val color = palette.colorOf(label.kind)
    if (label.icon != null) {
        Icon(
            label.icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier
                .align(alignment)
                .then(if (label.kind == LabelKind.COMMAND) Modifier.background(palette.commandChip, commandChipShape) else Modifier)
                .size(size)
        )
        return
    }
    val isChip = label.kind == LabelKind.TEXT_CHIP
    val fontSize = with(LocalDensity.current) { (if (isChip) size * 0.8f else size).toSp() }
    Text(
        text = label.text,
        color = color,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            fontWeight = if (alignment == Alignment.Center) FontWeight.SemiBold else FontWeight.Medium
        ),
        modifier = Modifier
            .align(alignment)
            .then(
                when (label.kind) {
                    LabelKind.TEXT_CHIP -> Modifier.dashedOutline(color).padding(horizontal = 2.dp)
                    LabelKind.COMMAND -> Modifier.background(palette.commandChip, commandChipShape).padding(horizontal = 3.dp)
                    else -> Modifier
                }
            )
    )
}

private val commandChipShape = RoundedCornerShape(3.dp)

private fun Modifier.dashedOutline(color: Color) = drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
    )
}

/** Line icons for the control actions, on a 24x24 grid. Drawn here because fonts vary in which symbols they have. */
internal object KeyIcons {
    val DeleteLeft = icon("M9 5H21V19H9L2 12ZM12 9L18 15M18 9L12 15")
    val DeleteRight = icon("M15 5H3V19H15L22 12ZM12 9L6 15M6 9L12 15")
    val Copy = icon("M9 8H20V21H9ZM5 16H4V3H15V4")
    val Cut = icon(
        "M6 3A3 3 0 1 0 6 9A3 3 0 1 0 6 3ZM6 15A3 3 0 1 0 6 21A3 3 0 1 0 6 15Z" +
            "M20 4L8.1 15.9M14.5 14.5L20 20M8.1 8.1L12 12"
    )
    val Paste = icon("M8 5H5V21H19V5H16M8 3H16V7H8Z")
    val Return = icon("M20 5V13H4M9 8L4 13L9 18")
    val Smiley = icon("M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3ZM8 14C9.5 17 14.5 17 16 14M9 9V10M15 9V10")
    val Space = icon("M4 10V15H20V10")
    val Down = icon("M5 9L12 16L19 9")
    val Left = icon("M15 5L8 12L15 19")
    val Right = icon("M9 5L16 12L9 19")
    val Shift = icon("M4 16L12 7L20 16Z")
    val CapsLock = icon("M4 14L12 5L20 14ZM4 19H20")
    val Unshift = icon("M4 8L12 17L20 8Z")
    val Tab = icon("M3 12H16M11 7L16 12L11 17M20 6V18")
    val Close = icon("M6 6L18 18M18 6L6 18")
    val Eye = icon("M2 12C6 5 18 5 22 12C18 19 6 19 2 12ZM12 9A3 3 0 1 0 12 15A3 3 0 1 0 12 9Z")
    val EyeOff = icon("M2 12C6 5 18 5 22 12C18 19 6 19 2 12ZM5 20L19 4")
    val Globe = icon(
        "M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3ZM3 12H21" +
            "M12 3C14.8 6 14.8 18 12 21M12 3C9.2 6 9.2 18 12 21"
    )

    private fun icon(path: String): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            .build()
}

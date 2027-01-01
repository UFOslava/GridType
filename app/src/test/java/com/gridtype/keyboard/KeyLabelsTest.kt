package com.gridtype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyLabelsTest {

    private fun label(text: String, type: InteractionType = InteractionType.DRAG): Pair<LabelKind, String>? =
        keyLabelFor(KeyboardCommand.TypeString(text), type)?.let { it.kind to it.text }

    @Test
    fun plainCharacters_areShownAsThemselves() {
        assertEquals(LabelKind.TAP_LETTER to "a", label("a", InteractionType.TAP))
        assertEquals(LabelKind.SWIPE_LETTER to "v", label("v"))
        assertEquals(LabelKind.SWIPE_LETTER to "7", label("7"))
        assertEquals(LabelKind.SYMBOL to "$", label("$"))
        assertEquals(LabelKind.SYMBOL to "π²", label("π²"))
        assertEquals(LabelKind.SYMBOL to "😊", label("😊"))
    }

    @Test
    fun combiningMarks_areShownOnADottedCircle() {
        assertEquals(LabelKind.MARK to "\u25CC\u05B8", label("\u05B8"))
        // A letter that carries a mark is still a letter
        assertEquals(LabelKind.SWIPE_LETTER to "\u05D0\u05B8", label("\u05D0\u05B8"))
    }

    @Test
    fun longText_getsAShortenedChip() {
        assertEquals(LabelKind.TEXT_CHIP to "th…", label("thanks!"))
    }

    @Test
    fun cursorArrows_pointTheWayTheyAreDragged() {
        fun icon(command: KeyboardCommand, direction: CompassDirection) =
            keyLabelFor(command, InteractionType.DRAG, direction)?.icon
        assertEquals(KeyIcons.Left, icon(KeyboardCommand.CursorBack, CompassDirection.W))
        assertEquals(KeyIcons.Left, icon(KeyboardCommand.CursorForward, CompassDirection.W)) // Right-to-left
        assertEquals(KeyIcons.DeleteRight, icon(KeyboardCommand.DeleteForward, CompassDirection.E))
    }

    @Test
    fun labelViews_cycleFromAllToNone() {
        assertEquals(LabelView.PRIMARY, LabelView.FULL.next())
        assertEquals(LabelView.BLIND, LabelView.PRIMARY.next())
        assertEquals(LabelView.FULL, LabelView.BLIND.next())
        assertEquals(LabelView.BLIND, LabelView.named("BLIND"))
        assertEquals(LabelView.FULL, LabelView.named(null))
    }

    @Test
    fun hints_sayHowManySwipesBringEveryLabelBack() {
        assertEquals(LabelView.FULL, LabelView.BLIND.next())
        assertEquals("Swipe up to show them", LabelView.BLIND.hint.second)
        assertEquals(LabelView.FULL, LabelView.PRIMARY.next().next())
        assertEquals("Swipe up twice to undo", LabelView.PRIMARY.hint.second)
        assertNull(LabelView.FULL.hint.second)
    }

    @Test
    fun primaryView_keepsLettersDigitsAndMainControls() {
        fun shown(type: InteractionType) = LabelKind.entries.filter { LabelView.PRIMARY.shows(it, type) }
        assertEquals(
            listOf(LabelKind.TAP_LETTER, LabelKind.SWIPE_LETTER, LabelKind.CONTROL), shown(InteractionType.TAP)
        )
        assertEquals(listOf(LabelKind.TAP_LETTER, LabelKind.SWIPE_LETTER), shown(InteractionType.DRAG))
        assertEquals(emptyList<LabelKind>(), LabelKind.entries.filter { LabelView.BLIND.shows(it, InteractionType.TAP) })
    }

    @Test
    fun enterKey_hasOneSmiley() {
        val smileys = CompassDirection.entries.filter {
            val command = InteractionLookupEngine.commandAt("03", InteractionType.DRAG, it)
            keyLabelFor(command, InteractionType.DRAG, it)?.icon == KeyIcons.Smiley
        }
        assertEquals(listOf(CompassDirection.N), smileys)
    }

    @Test
    fun emptyGestures_haveNoLabel() {
        assertNull(keyLabelFor(null, InteractionType.TAP))
        assertNull(label(""))
    }
}

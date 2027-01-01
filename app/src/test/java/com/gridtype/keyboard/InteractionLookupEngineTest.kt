package com.gridtype.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractionLookupEngineTest {

    private val engine = InteractionLookupEngine

    @After
    fun reset() {
        engine.isRtl = false
        engine.mode = KeyboardMode.LETTERS
    }

    private fun drag(square: String, d: CompassDirection) = engine.commandAt(square, InteractionType.DRAG, d)
    private fun dragReturn(square: String, d: CompassDirection) =
        engine.commandAt(square, InteractionType.DRAG_RETURN, d)

    @Test
    fun backspaceAndSpace_leftToRight() {
        assertEquals(KeyboardCommand.SmartBackspace, engine.commandAt("02", InteractionType.TAP, null))
        assertEquals(KeyboardCommand.SmartBackspace, drag("02", CompassDirection.W))
        assertEquals(KeyboardCommand.DeleteForward, drag("02", CompassDirection.E))
        assertEquals(KeyboardCommand.DeleteWordBack, dragReturn("02", CompassDirection.W))
        assertEquals(KeyboardCommand.DeleteWordForward, dragReturn("02", CompassDirection.E))
        assertEquals(KeyboardCommand.RemoveCurrentWord, engine.commandAt("02", InteractionType.LOOP, null))
        assertEquals(KeyboardCommand.CursorBack, drag("13", CompassDirection.W))
        assertEquals(KeyboardCommand.CursorForward, drag("33", CompassDirection.E))
    }

    @Test
    fun backAndForward_flipTogetherInRtl() {
        engine.isRtl = true
        assertEquals(KeyboardCommand.SmartBackspace, drag("02", CompassDirection.E))
        assertEquals(KeyboardCommand.DeleteForward, drag("02", CompassDirection.W))
        assertEquals(KeyboardCommand.DeleteWordBack, dragReturn("02", CompassDirection.E))
        assertEquals(KeyboardCommand.CursorBack, drag("23", CompassDirection.E))
        // Moving the keyboard itself is physical, so it doesn't flip
        assertEquals(KeyboardCommand.DecrementHorizontalOffset, drag("00", CompassDirection.W))
        assertEquals(KeyboardCommand.CycleLayout, dragReturn("01", CompassDirection.E))
    }

    @Test
    fun upFromTheSpacebar_cyclesTheLabelView_inEveryMode() {
        for (mode in KeyboardMode.entries) {
            engine.mode = mode
            for (square in listOf("13", "23", "33")) {
                assertEquals(KeyboardCommand.CycleLabelView, drag(square, CompassDirection.N))
            }
        }
    }

    @Test
    fun upFromEnter_opensTheEmojiDrawer_inEveryMode() {
        for (mode in KeyboardMode.entries) {
            engine.mode = mode
            assertEquals(KeyboardCommand.CarriageReturn, engine.commandAt("03", InteractionType.TAP, null))
            assertEquals(KeyboardCommand.OpenEmojiDrawer, drag("03", CompassDirection.N))
            assertEquals(KeyboardCommand.OpenEmojiDrawer, drag("03", CompassDirection.NE)) // As on MessagEase
        }
    }

    @Test
    fun globeCell() {
        assertEquals(KeyboardCommand.OpenLanguagePicker, engine.commandAt("01", InteractionType.LONG_PRESS, null))
        assertEquals(KeyboardCommand.Copy, drag("01", CompassDirection.N))
        assertEquals(KeyboardCommand.Cut, dragReturn("01", CompassDirection.N))
        assertEquals(KeyboardCommand.Cut, drag("01", CompassDirection.NE))
        assertEquals(KeyboardCommand.PasteLast, drag("01", CompassDirection.S))
        assertEquals(KeyboardCommand.ShowClipboard, dragReturn("01", CompassDirection.S))
        assertEquals(KeyboardCommand.SelectAll, engine.commandAt("01", InteractionType.LOOP, null))
    }

    @Test
    fun writingDirection_isDeclaredOrGuessedFromLetters() {
        assertFalse(engine.isRtlLayout(null, listOf("a", "b", ".")))
        assertTrue(engine.isRtlLayout(null, listOf("א", "ב", "a", "1")))
        assertTrue(engine.isRtlLayout("rtl", listOf("a")))
        assertFalse(engine.isRtlLayout("ltr", listOf("א")))
        assertFalse(engine.isRtlLayout(null, emptyList()))
    }

    @Test
    fun pickerRow_coversOnlyTheInputField() {
        assertEquals(0, pickerRowAt(0.5f, 0.1f, 3))
        assertEquals(2, pickerRowAt(0.5f, 0.74f, 3))
        assertNull(pickerRowAt(0.1f, 0.3f, 3)) // still on the globe column
        assertNull(pickerRowAt(0.5f, 0.8f, 3)) // on the space bar
        assertNull(pickerRowAt(0.5f, 0.3f, 0))
    }
}

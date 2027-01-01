package com.gridtype.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpyglassTest {

    private val engine = InteractionLookupEngine

    @After
    fun reset() {
        engine.mode = KeyboardMode.LETTERS
    }

    private fun names(square: String, direction: CompassDirection?) =
        keyActions(direction) { type, d -> engine.commandAt(square, type, d) }
            .map { it.command?.let(::commandName) }

    @Test
    fun holdingAnySpacebarCell_opensIt_inEveryMode() {
        for (mode in KeyboardMode.entries) {
            engine.mode = mode
            for (square in listOf("13", "23", "33")) {
                assertEquals(
                    KeyboardCommand.OpenSpyglass, engine.commandAt(square, InteractionType.LONG_PRESS, null)
                )
            }
        }
    }

    @Test
    fun touches_pickAKey_thenAnother_orClose() {
        val opened = Spyglass()
        assertEquals(Spyglass("22"), opened.touch("22"))
        assertEquals(Spyglass("13"), opened.touch("13")) // The spacebar is a key too
        assertEquals(opened, Spyglass("22").touch("22"))
        assertEquals(opened, Spyglass("22").touch("03"))
        assertNull(opened.touch("33"))
        assertNull(Spyglass("22").touch("33"))
    }

    @Test
    fun everyTile_hasThreeGestures_inAFixedOrder() {
        // Tap, long press, loop
        assertEquals(listOf("123", "languages", "select all"), names("01", null))
        assertEquals(listOf("space", "spyglass", null), names("13", null))
        // Drag, drag-return, bolt
        assertEquals(listOf("copy", "cut", null), names("01", CompassDirection.N))
        assertEquals(listOf(null, null, null), names("01", CompassDirection.W))
    }

    @Test
    fun typedText_isShownAsItIs_unlessItIsLongOrEmpty() {
        assertEquals("é", commandName(KeyboardCommand.TypeString("é")))
        assertEquals("Best regards, …", commandName(KeyboardCommand.TypeString("Best regards, Me")))
        assertEquals(
            listOf(null, null, null), keyActions(null) { _, _ -> KeyboardCommand.TypeString("") }.map { it.command }
        )
    }
}

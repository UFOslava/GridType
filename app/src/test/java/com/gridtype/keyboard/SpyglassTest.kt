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

    private fun named(square: String, direction: CompassDirection?) =
        keyActions(direction) { type, d -> engine.commandAt(square, type, d) }
            .map { it.gesture to commandName(it.command) }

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
    fun everyGestureOfAKey_isListed() {
        assertEquals(listOf("" to "123", "loop" to "select all", "hold" to "languages"), named("01", null))
        assertEquals(listOf("" to "copy", "& back" to "cut"), named("01", CompassDirection.N))
        assertEquals(listOf("" to "space", "hold" to "spyglass"), named("13", null))
        assertEquals(emptyList<Pair<String, String>>(), named("01", CompassDirection.W))
    }

    @Test
    fun typedText_isShownAsItIs_unlessItIsLongOrEmpty() {
        assertEquals("é", commandName(KeyboardCommand.TypeString("é")))
        assertEquals("Best regards, …", commandName(KeyboardCommand.TypeString("Best regards, Me")))
        assertEquals(
            emptyList<KeyAction>(), keyActions(null) { _, _ -> KeyboardCommand.TypeString("") }
        )
    }
}

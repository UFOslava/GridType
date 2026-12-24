package com.gridtype.keyboard

import android.view.inputmethod.InputConnection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CombineCharactersTest {

    @Test
    fun accents_joinTheLetterBeforeThem() {
        assertEquals("ê", combineCharacters("e^"))
        assertEquals("É", combineCharacters("E´"))
        assertEquals("ñ", combineCharacters("n~"))
        assertEquals("ü", combineCharacters("u¨"))
        assertEquals("å", combineCharacters("a°"))
        assertEquals("ç", combineCharacters("c,"))
    }

    @Test
    fun otherPairs() {
        assertEquals("©", combineCharacters("CO"))
        assertEquals("ø", combineCharacters("o/"))
        assertEquals("½", combineCharacters("12"))
    }

    @Test
    fun unrelatedCharacters_stayAsTheyAre() {
        assertNull(combineCharacters("ab"))
        assertNull(combineCharacters("q^"))
        assertNull(combineCharacters(" ^"))
        assertNull(combineCharacters("e"))
    }

    @Test
    fun combineKey_replacesTheTwoCharacters() {
        val connection = mockk<InputConnection>(relaxed = true)
        every { connection.getSelectedText(0) } returns null
        every { connection.getTextBeforeCursor(2, 0) } returns "e^"
        KeyboardController().handleEdit(KeyboardCommand.Combine, connection)
        verify(exactly = 1) {
            connection.deleteSurroundingText(2, 0)
            connection.commitText("ê", 1)
        }
    }

    @Test
    fun tabKey_typesATab() {
        val connection = mockk<InputConnection>(relaxed = true)
        KeyboardController().handleEdit(KeyboardCommand.Tab, connection)
        verify(exactly = 1) { connection.commitText("\t", 1) }
    }
}

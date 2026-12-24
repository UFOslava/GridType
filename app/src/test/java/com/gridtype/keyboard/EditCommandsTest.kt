package com.gridtype.keyboard

import android.view.KeyEvent
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

/** Runs edits against a small in-memory text field. "|" marks the cursor; "[...]" a selection. */
class EditCommandsTest {

    private class Field(marked: String) {
        var text = marked.replace(Regex("[|\\[\\]]"), "")
        var start = marked.indexOfFirst { it == '|' || it == '[' }
        var end = if (marked.contains('[')) marked.indexOf(']') - 1 else start

        val connection = mockk<InputConnection>(relaxed = true).also { ic ->
            every { ic.getTextBeforeCursor(any(), any()) } answers { text.substring(0, start).takeLast(firstArg()) }
            every { ic.getTextAfterCursor(any(), any()) } answers { text.substring(end).take(firstArg()) }
            every { ic.getSelectedText(any()) } answers { if (start == end) null else text.substring(start, end) }
            every { ic.getExtractedText(any(), any()) } answers {
                ExtractedText().also { it.text = text; it.selectionStart = start; it.selectionEnd = end }
            }
            every { ic.deleteSurroundingText(any(), any()) } answers {
                val before = firstArg<Int>()
                text = text.removeRange(end, end + secondArg<Int>()).removeRange(start - before, start)
                start -= before
                end = start
                true
            }
            every { ic.commitText(any(), any()) } answers {
                val typed = firstArg<CharSequence>().toString()
                text = text.replaceRange(start, end, typed)
                start += typed.length
                end = start
                true
            }
            every { ic.setSelection(any(), any()) } answers {
                start = firstArg()
                end = secondArg()
                true
            }
        }

        override fun toString() = text.substring(0, start) + "|" + text.substring(start)
    }

    private fun run(marked: String, command: KeyboardCommand.Edit): String {
        val field = Field(marked)
        KeyboardController().handleEdit(command, field.connection)
        return field.toString()
    }

    @Test
    fun characters() {
        assertEquals("ab|d", run("abc|d", KeyboardCommand.SmartBackspace))
        assertEquals("a|", run("a👍🏽|", KeyboardCommand.SmartBackspace))
        assertEquals("abc|e", run("abc|de", KeyboardCommand.DeleteForward))
        assertEquals("|x", run("|👨‍💻x", KeyboardCommand.DeleteForward))
    }

    @Test
    fun wordBack() {
        assertEquals("hello |", run("hello world|", KeyboardCommand.DeleteWordBack))
        assertEquals("hello |", run("hello world  |", KeyboardCommand.DeleteWordBack))
        assertEquals("I |", run("I don't|", KeyboardCommand.DeleteWordBack))
        assertEquals("wait|", run("wait...|", KeyboardCommand.DeleteWordBack))
        assertEquals("one|", run("one\n|", KeyboardCommand.DeleteWordBack))
        assertEquals("one\n|", run("one\n  |", KeyboardCommand.DeleteWordBack))
        assertEquals("ok 👍|", run("ok 👍👍|", KeyboardCommand.DeleteWordBack))
        assertEquals("שלום |", run("שלום עולם|", KeyboardCommand.DeleteWordBack))
    }

    @Test
    fun wordForward() {
        assertEquals("a| c", run("a| b c", KeyboardCommand.DeleteWordForward))
        assertEquals("|two", run("|\ntwo", KeyboardCommand.DeleteWordForward))
        assertEquals("a|b", run("a|, b".replace(", ", ","), KeyboardCommand.DeleteWordForward))
    }

    @Test
    fun currentWord() {
        assertEquals("one | three", run("one tw|o three", KeyboardCommand.RemoveCurrentWord))
        assertEquals("one | three", run("one two| three", KeyboardCommand.RemoveCurrentWord))
        assertEquals("one | three", run("one |two three", KeyboardCommand.RemoveCurrentWord))
        assertEquals("one |", run("one two |", KeyboardCommand.RemoveCurrentWord))
    }

    @Test
    fun everyDelete_removesASelectionFirst() {
        for (command in listOf(
            KeyboardCommand.SmartBackspace, KeyboardCommand.DeleteForward, KeyboardCommand.DeleteWordBack,
            KeyboardCommand.DeleteWordForward, KeyboardCommand.RemoveCurrentWord
        )) {
            assertEquals("a |d", run("a [b c] d".replace("] ", "]"), command))
        }
    }

    @Test
    fun cursor() {
        assertEquals("a|b", run("ab|", KeyboardCommand.CursorBack))
        assertEquals("ab|", run("a|b", KeyboardCommand.CursorForward))
        assertEquals("|👍🏽", run("👍🏽|", KeyboardCommand.CursorBack))
        assertEquals("|ab", run("|ab", KeyboardCommand.CursorBack))
        assertEquals("|abc", run("[ab]c", KeyboardCommand.CursorBack))
        assertEquals("ab|c", run("[ab]c", KeyboardCommand.CursorForward))
    }

    @Test
    fun terminals_getKeyPressesInstead() {
        val keys = mutableListOf<Pair<Int, Boolean>>()
        val controller = KeyboardController { code, meta -> keys += code to (meta and KeyEvent.META_CTRL_ON != 0) }
        val terminal = mockk<InputConnection>(relaxed = true)
        every { terminal.getTextBeforeCursor(any(), any()) } returns ""
        every { terminal.getTextAfterCursor(any(), any()) } returns ""
        every { terminal.getSelectedText(any()) } returns null
        every { terminal.getExtractedText(any(), any()) } returns null

        controller.handleEdit(KeyboardCommand.DeleteForward, terminal)
        controller.handleEdit(KeyboardCommand.DeleteWordBack, terminal)
        controller.handleEdit(KeyboardCommand.DeleteWordForward, terminal)
        controller.handleEdit(KeyboardCommand.CursorBack, terminal, isRtl = false)
        controller.handleEdit(KeyboardCommand.CursorBack, terminal, isRtl = true)

        assertEquals(
            listOf(
                KeyEvent.KEYCODE_FORWARD_DEL to false,
                KeyEvent.KEYCODE_DEL to true,
                KeyEvent.KEYCODE_FORWARD_DEL to true,
                KeyEvent.KEYCODE_DPAD_LEFT to false,
                KeyEvent.KEYCODE_DPAD_RIGHT to false
            ),
            keys
        )
    }

    @Test
    fun clipboard() {
        val field = Field("a|b")
        val controller = KeyboardController()
        controller.handleEdit(KeyboardCommand.PasteLast, field.connection, clipText = { "XY" })
        assertEquals("aXY|b", field.toString())

        controller.handleEdit(KeyboardCommand.PasteLast, field.connection, clipText = { null })
        verify { field.connection.performContextMenuAction(android.R.id.paste) }
        controller.handleEdit(KeyboardCommand.Copy, field.connection)
        verify { field.connection.performContextMenuAction(android.R.id.copy) }
        controller.handleEdit(KeyboardCommand.Cut, field.connection)
        verify { field.connection.performContextMenuAction(android.R.id.cut) }
        controller.handleEdit(KeyboardCommand.SelectAll, field.connection)
        verify { field.connection.performContextMenuAction(android.R.id.selectAll) }
    }

    @Test
    fun clipboardHistory_isNewestFirstWithoutRepeats() {
        val history = ClipboardHistory(maxSize = 2)
        for (text in listOf("a", "b", " ", "a", "c")) history.add(Clip(text, isSensitive = false))
        assertEquals(listOf("c", "a"), history.clips.map { it.text })
    }
}

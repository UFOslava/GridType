package com.gridtype.keyboard

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class EnterKeyTest {

    private val text = InputType.TYPE_CLASS_TEXT
    private val multiLine = text or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    /** Everything one press of Enter does in a field with these settings. */
    private fun press(inputType: Int, imeOptions: Int, label: String? = null, labelAction: Int = 0): List<String> {
        val done = mutableListOf<String>()
        val connection = mockk<InputConnection>(relaxed = true)
        every { connection.performEditorAction(any()) } answers { done += "action ${firstArg<Int>()}"; true }
        every { connection.commitText(any(), any()) } answers { done += "text ${firstArg<CharSequence>()}"; true }
        val editor = EditorInfo().also {
            it.inputType = inputType
            it.imeOptions = imeOptions
            it.actionLabel = label
            it.actionId = labelAction
        }
        KeyboardController { key, meta -> done += "key $key $meta" }.handleEnter(editor, connection)
        return done
    }

    @Test
    fun runsTheActionOfTheField() {
        val url = text or InputType.TYPE_TEXT_VARIATION_URI
        assertEquals(listOf("action ${EditorInfo.IME_ACTION_GO}"), press(url, EditorInfo.IME_ACTION_GO))
        for (action in listOf(
            EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_PREVIOUS
        )) {
            // Apps add other flags next to the action
            assertEquals(listOf("action $action"), press(text, action or EditorInfo.IME_FLAG_NO_FULLSCREEN))
        }
    }

    @Test
    fun runsTheAppsOwnAction() {
        assertEquals(listOf("action 42"), press(text, EditorInfo.IME_ACTION_UNSPECIFIED, "Join", 42))
    }

    @Test
    fun startsANewLineWhereTheFieldWantsOne() {
        val noAction = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        assertEquals(listOf("text \n"), press(multiLine, EditorInfo.IME_ACTION_SEND or noAction))
        assertEquals(listOf("text \n"), press(multiLine, EditorInfo.IME_ACTION_DONE or noAction, "Join", 42))
        assertEquals(listOf("text \n"), press(multiLine, EditorInfo.IME_ACTION_NONE))
        assertEquals(listOf("text \n"), press(multiLine, EditorInfo.IME_ACTION_UNSPECIFIED))
    }

    @Test
    fun pressesTheKeyInSingleLineFieldsWithoutAnActionAndInTerminals() {
        val enter = listOf("key ${KeyEvent.KEYCODE_ENTER} 0")
        assertEquals(enter, press(text, EditorInfo.IME_ACTION_UNSPECIFIED))
        assertEquals(enter, press(text, EditorInfo.IME_ACTION_NONE))
        assertEquals(enter, press(InputType.TYPE_NULL, EditorInfo.IME_FLAG_NO_ENTER_ACTION))
    }
}

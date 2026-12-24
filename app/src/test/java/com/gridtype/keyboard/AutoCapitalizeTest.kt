package com.gridtype.keyboard

import android.text.InputType
import android.view.inputmethod.InputConnection
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCapitalizeTest {

    private val controller = KeyboardController()
    private val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    /** A field whose cursor is at the start of a sentence, or in the middle of one. */
    private fun field(atSentenceStart: Boolean) = mockk<InputConnection>().also { connection ->
        every { connection.getCursorCapsMode(any()) } answers {
            if (atSentenceStart) firstArg<Int>() and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else 0
        }
    }

    @Test
    fun capitalizesOnlyAtTheStartOfASentence() {
        assertTrue(controller.shouldCapitalize(sentences, field(atSentenceStart = true)))
        assertFalse(controller.shouldCapitalize(sentences, field(atSentenceStart = false)))
    }

    @Test
    fun leavesFieldsAloneThatDontAskForCapitals() {
        val start = field(atSentenceStart = true)
        assertFalse(controller.shouldCapitalize(InputType.TYPE_CLASS_TEXT, start))
        assertFalse(controller.shouldCapitalize(InputType.TYPE_NULL, start))
        assertFalse(controller.shouldCapitalize(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED, start))
        assertFalse(controller.shouldCapitalize(sentences, null))
    }

    @Test
    fun neverCapitalizesAddressesOrPasswords() {
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )) {
            assertFalse(controller.shouldCapitalize(sentences or variation, field(atSentenceStart = true)))
        }
    }
}

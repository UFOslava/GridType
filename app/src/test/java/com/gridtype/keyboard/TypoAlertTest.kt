package com.gridtype.keyboard

import android.content.Context
import android.content.SharedPreferences
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.FileNotFoundException
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TypoAlertTest {

    @get:Rule
    val filesDir = TemporaryFolder()

    private val preferences = mockk<SharedPreferences>()
    private val vibrator = mockk<Vibrator>(relaxed = true)
    private val context = mockk<Context>()
    private val connection = mockk<InputConnection>()
    private val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    @Before
    fun setUp() {
        every { preferences.getString("active_layout", any()) } returns "english.lang"
        every { context.getSharedPreferences(any(), any()) } returns preferences
        every { context.filesDir } returns filesDir.root
        every { context.getSystemService(Vibrator::class.java) } returns vibrator
        every { context.contentResolver.query(any(), any(), any(), any(), any()) } returns null
        every { context.assets.open(any()) } throws FileNotFoundException()
        every { context.assets.open("dictionaries/english.txt") } answers {
            File("src/main/assets/dictionaries/english.txt").inputStream()
        }
        useLanguage("english.lang")
        switchOn(true)
    }

    private fun switchOn(on: Boolean) {
        every { preferences.getBoolean(TYPO_ALERT_PREF, any()) } answers { if (on) true else secondArg() }
    }

    private fun useLanguage(file: String) {
        File("src/main/assets/layouts/english.lang").copyTo(File(filesDir.root, "layouts/$file"), overwrite = true)
        every { preferences.getString("active_layout", any()) } returns file
        InteractionLookupEngine.loadLayout(context)
    }

    private fun assertBuzzes(times: Int, before: String, typed: String = " ", field: Int = sentences) {
        every { connection.getTextBeforeCursor(any(), any()) } returns before
        val editor = EditorInfo().apply { inputType = field }
        TypoAlert(context).apply {
            beforeTyping(typed, editor, connection)
            close()
            awaitIdle()
        }
        verify(exactly = times) { vibrator.vibrate(any<VibrationEffect>()) }
    }

    @Test
    fun buzzesOnATypo() = assertBuzzes(1, "I saw teh")

    @Test
    fun staysQuietOnACorrectWord() = assertBuzzes(0, "I saw the")

    @Test
    fun staysQuietInsideAWord() = assertBuzzes(0, "I saw teh", typed = "m")

    @Test
    fun isOffByDefault() {
        switchOn(false)
        assertBuzzes(0, "I saw teh")
    }

    @Test
    fun staysQuietInPasswordFields() = assertBuzzes(
        0, "teh", field = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    )

    @Test
    fun staysQuietInALanguageWithoutAWordList() {
        useLanguage("klingon.lang")
        assertBuzzes(0, "I saw teh")
    }

    @Test
    fun acceptsWordsFromThePersonalDictionary() {
        every { context.contentResolver.query(any(), any(), any(), any(), any()) } returns mockk(relaxed = true) {
            every { moveToNext() } returnsMany listOf(true, false)
            every { getString(0) } returns "Teh"
        }
        assertBuzzes(0, "I saw teh")
    }
}

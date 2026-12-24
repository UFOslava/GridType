package com.gridtype.keyboard

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.UserDictionary
import android.text.InputType
import android.util.Log
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.io.FileNotFoundException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

const val TYPO_ALERT_PREF = "buzz_on_typos"

/**
 * Buzzes when a finished word is misspelled. Off until switched on in the settings. Words are only
 * compared with the bundled list and Android's personal dictionary: nothing is stored or sent.
 *
 * A language is supported when assets/dictionaries has a word list with the name of its language file.
 */
class TypoAlert(private val context: Context) {

    private val preferences by lazy { context.getSharedPreferences("gridtype_settings", Context.MODE_PRIVATE) }
    private val vibrator by lazy { context.getSystemService(Vibrator::class.java) }

    /** One thread, so that reading the word list never delays typing. It also guards the fields below. */
    private val worker = Executors.newSingleThreadExecutor()
    private var loadedLanguage: String? = null
    private var dictionary: WordList? = null

    /** Call before [typed] goes into the text field, because an app may clear the field on Enter. */
    fun beforeTyping(typed: String, editor: EditorInfo?, connection: InputConnection?) {
        if (connection == null || editor == null || !preferences.getBoolean(TYPO_ALERT_PREF, false)) return
        if (isPrivate(editor.inputType, editor.imeOptions) || !isProse(editor.inputType)) return
        val language = InteractionLookupEngine.baseLanguage ?: return
        // Only a space or punctuation can finish a word, so letters don't need to ask the app for text
        if (typed.isEmpty() || typed[0].isLetterOrDigit()) return
        val word = finishedWord(connection.getTextBeforeCursor(SPELL_CONTEXT, 0) ?: return, typed) ?: return
        worker.execute {
            val words = dictionaryFor(language)
            if (words != null && isTypo(word, words) && !isInPersonalDictionary(word.text)) buzz()
        }
    }

    fun close() {
        worker.shutdown()
    }

    /** For tests: waits for the checks that were running at [close]. */
    internal fun awaitIdle() {
        worker.awaitTermination(10, TimeUnit.SECONDS)
    }

    private fun dictionaryFor(language: String): WordList? {
        if (language != loadedLanguage) {
            loadedLanguage = language
            dictionary = try {
                WordList(context.assets.open("dictionaries/$language.txt").use { it.readBytes() })
            } catch (e: FileNotFoundException) {
                null // not a supported language
            }
        }
        return dictionary
    }

    /** Android lets the keyboard in use read the words the user added in the system settings. */
    private fun isInPersonalDictionary(word: String): Boolean = try {
        context.contentResolver.query(
            UserDictionary.Words.CONTENT_URI,
            arrayOf(UserDictionary.Words.WORD),
            null, null, null
        )?.use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getString(0) else null }
                .any { it.equals(word, ignoreCase = true) }
        } ?: false
    } catch (e: Exception) {
        Log.w("TypoAlert", "Can't read the personal dictionary", e)
        false
    }

    /** Two pulses, after a pause that sets them apart from the single tick of the key itself. */
    private fun buzz() {
        try {
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(60, 45, 70, 45), -1))
        } catch (e: Exception) {
            Log.w("TypoAlert", "Can't vibrate", e)
        }
    }
}

/** Text fields meant for sentences, and not for addresses, codes or a terminal. */
internal fun isProse(inputType: Int): Boolean {
    if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
    if (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) return false
    return when (inputType and InputType.TYPE_MASK_VARIATION) {
        InputType.TYPE_TEXT_VARIATION_URI,
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_FILTER,
        InputType.TYPE_TEXT_VARIATION_PERSON_NAME -> false
        else -> true
    }
}

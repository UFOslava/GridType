package com.gridtype.keyboard

import android.text.InputType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks typing against the shipped English word list. */
class SpellCheckTest {

    private val dictionaryFile = File("src/main/assets/dictionaries/english.txt")
    private val english = WordList(dictionaryFile.readBytes())

    /** Types [text] one character at a time and returns the words that would buzz. */
    private fun typosIn(text: String): List<String> = text.indices.mapNotNull { i ->
        finishedWord(text.substring(maxOf(0, i - SPELL_CONTEXT), i), text[i].toString())
            ?.takeIf { isTypo(it, english) }?.text
    }

    private fun assertTypos(text: String, vararg typos: String) = assertEquals(text, typos.toList(), typosIn(text))

    @Test
    fun findsEveryWordOfTheList() {
        val words = dictionaryFile.readLines()
        assertTrue(words.size > 50_000)
        assertEquals(emptyList<String>(), words.filter { it !in english })
        assertFalse("" in english)
        assertFalse("zzzzzz" in english)
        assertFalse("AAAA" in english)
    }

    @Test
    fun buzzesOnceAfterSpaceOrPunctuation() {
        assertTypos("teh ", "teh")
        assertTypos("teh, adn. ", "teh", "adn")
        assertTypos("Is it taht? jsut!\n", "taht", "jsut")
        assertTypos("teh")
        assertTypos("(recieve) \"wierd\" ", "recieve", "wierd")
    }

    @Test
    fun acceptsOrdinaryText() {
        assertTypos("Hello there, I'm fine. Don't worry: it\u2019s Emma's dog, and we'll colour it. ")
        assertTypos("ok lol, i'm gonna send u the pdf on monday... sooo good hmmmm\n")
        assertTypos("a well-known re-entry, 'quoted' words and the dogs' beds. ")
    }

    @Test
    fun buzzesOnWordsThatLostASwipe() {
        // Also where a rare real word is left over
        assertTypos("yo wold tel me fro there ", "yo", "wold", "tel", "fro")
        assertTypos("goin hom tomorro ", "goin", "hom", "tomorro")
    }

    @Test
    fun buzzesOnSwipesThatBecameATapOrTheNextDirection() {
        assertTypos("oou hane rade jut ", "oou", "hane", "rade", "jut")
        assertTypos("kno* wha|ever a\\out ha-e ", "kno", "wha|ever", "a\\out", "ha-e")
        assertTypos("*hello* **bold** [note] at a b&b, R&B, 50% off, $20, e-mail ")
    }

    @Test
    fun checksPartsOfWords() {
        assertTypos("a well-knwon fact ", "well-knwon")
        assertTypos("hwo's teh's ", "hwo's", "teh's")
    }

    @Test
    fun namesOnlyBuzzWhereAnyWordHasACapital() {
        assertTypos("I asked Grzegorz about it. ")
        assertTypos("Teh dog. Adn the cat. ", "Teh", "Adn")
        assertTypos("then teh NASDAQ and McFoo ", "teh")
    }

    @Test
    fun leavesAddressesCodesAndOtherAlphabetsAlone() {
        assertTypos("mp3x, #teh @adn https://exmaple.cmo/adn foo_bra me@exmaple.cmo ")
        assertTypos("\u05E9\u05DC\u05D5\u05DD \u043F\u0440\u0438\u0432\u0435\u0442 ")
        // The start of a very long word is out of reach
        assertNull(finishedWord("x".repeat(SPELL_CONTEXT), " "))
    }

    @Test
    fun onlyFieldsForSentencesAreChecked() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(isProse(text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertTrue(isProse(text or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE))
        assertFalse(isProse(InputType.TYPE_NULL))
        assertFalse(isProse(InputType.TYPE_CLASS_NUMBER))
        assertFalse(isProse(text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        assertFalse(isProse(text or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(isProse(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
    }
}

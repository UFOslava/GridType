package com.gridtype.keyboard

import java.text.Normalizer

/** A word list held as the bytes of its file: one word per line, sorted by UTF-8 bytes. */
class WordList(private val bytes: ByteArray) {

    operator fun contains(word: String): Boolean {
        val wanted = word.toByteArray()
        if (wanted.isEmpty()) return false
        var low = 0
        var high = bytes.size
        while (low < high) {
            // Move from the middle to the start of its line, then compare that line
            var start = (low + high) ushr 1
            while (start > low && bytes[start - 1] != NEWLINE) start--
            var end = start
            while (end < high && bytes[end] != NEWLINE) end++
            val order = compareLine(start, end, wanted)
            when {
                order == 0 -> return true
                order < 0 -> low = end + 1
                else -> high = start
            }
        }
        return false
    }

    private fun compareLine(start: Int, end: Int, wanted: ByteArray): Int {
        for (i in 0 until minOf(end - start, wanted.size)) {
            val difference = (bytes[start + i].toInt() and 0xFF) - (wanted[i].toInt() and 0xFF)
            if (difference != 0) return difference
        }
        return (end - start) - wanted.size
    }

    private companion object {
        const val NEWLINE = '\n'.code.toByte()
    }
}

/** A word that was just completed. */
data class FinishedWord(val text: String, val startsSentence: Boolean)

/**
 * The word that typing [typed] right after [before] completes, or null if it completes none that can
 * be checked: part of an address, a hashtag, a number, and so on.
 */
internal fun finishedWord(before: CharSequence, typed: String): FinishedWord? {
    if (typed.isEmpty() || !endsWord(typed[0])) return null
    var start = before.length
    while (start > 0 && isTokenChar(before[start - 1])) start--
    // Cut off by the limit on how much text is read, so the beginning of the word is unknown
    if (start == 0 && before.length >= SPELL_CONTEXT) return null
    if (start > 0 && !canPrecedeWord(before[start - 1])) return null

    val word = before.substring(start).replace('\u2019', '\'').trim('\'', '-')
    if (word.isEmpty()) return null
    val previous = before.substring(0, start).trimEnd { it != '\n' && (it.isWhitespace() || it in OPENERS) }
    return FinishedWord(word, startsSentence = previous.isEmpty() || previous.last() in SENTENCE_ENDS)
}

/**
 * Whether [word] is misspelled. Leaves alone what a dictionary can't judge: names, words in capitals,
 * other alphabets, and letters stretched on purpose ("sooo").
 */
internal fun isTypo(word: FinishedWord, dictionary: WordList): Boolean {
    val text = Normalizer.normalize(word.text, Normalizer.Form.NFC)
    if (isKnown(text, dictionary)) return false
    if (text.any { !it.isLetter() && it != '\'' && it != '-' }) return false
    if (text.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) return false
    if (text[0].isUpperCase() && !word.startsSentence) return false
    if (text.drop(1).any { it.isUpperCase() }) return false
    if (STRETCHED.containsMatchIn(text)) return false

    val parts = text.split('-')
    // Short pieces of a compound are often prefixes: re-, co-, un-
    if (parts.size > 1) return parts.any { it.length > 3 && !isKnown(it, dictionary) }
    return text.length > 1
}

private fun isKnown(word: String, dictionary: WordList): Boolean {
    if (word in dictionary || word.lowercase() in dictionary) return true
    val stem = SUFFIXES.firstOrNull { word.endsWith(it) }?.let { word.removeSuffix(it) } ?: return false
    return stem.isNotEmpty() && (stem in dictionary || stem.lowercase() in dictionary)
}

/** How much text before the cursor [finishedWord] needs. */
internal const val SPELL_CONTEXT = 100

private const val OPENERS = "([{\"“”„«‘*•-–—"
private const val SENTENCE_ENDS = ".!?…\n"
private val SUFFIXES = listOf("'s", "'ll", "'d")
private val STRETCHED = Regex("(\\p{L})\\1\\1", RegexOption.IGNORE_CASE)

private fun endsWord(c: Char) = c.isWhitespace() || c in ".,!?;:…)]}\"”»"

private fun isTokenChar(c: Char) =
    c.isLetterOrDigit() || c in "'\u2019-_" || Character.getType(c) == Character.NON_SPACING_MARK.toInt()

private fun canPrecedeWord(c: Char) = c.isWhitespace() || c in OPENERS || c in ",;!?"

package com.gridtype.keyboard

import java.text.BreakIterator

/** Length of the last user-visible character of [text] (an emoji or a letter with marks is one). */
internal fun lastGraphemeLength(text: CharSequence): Int {
    if (text.isEmpty()) return 0
    val boundary = BreakIterator.getCharacterInstance()
    boundary.setText(text.toString())
    val last = boundary.last()
    val previous = boundary.previous()
    return if (previous == BreakIterator.DONE) text.length else last - previous
}

/** Length of the first user-visible character of [text]. */
internal fun firstGraphemeLength(text: CharSequence): Int {
    if (text.isEmpty()) return 0
    val boundary = BreakIterator.getCharacterInstance()
    boundary.setText(text.toString())
    val next = boundary.next()
    return if (next == BreakIterator.DONE) text.length else next
}

/** Length of the word that [text] ends with, or 0 if it doesn't end with one. */
internal fun trailingWordLength(text: CharSequence): Int {
    var i = text.length
    while (i > 0) {
        val cp = Character.codePointBefore(text, i)
        if (!isWordPart(cp) && !joinsWord(text, i - 1)) break
        i -= Character.charCount(cp)
    }
    return text.length - i
}

/** Length of the word that [text] starts with, or 0 if it doesn't start with one. */
internal fun leadingWordLength(text: CharSequence): Int {
    var i = 0
    while (i < text.length) {
        val cp = Character.codePointAt(text, i)
        if (!isWordPart(cp) && !joinsWord(text, i)) break
        i += Character.charCount(cp)
    }
    return i
}

/** What Ctrl+Backspace removes: spaces, then one word or run of symbols. A line break goes alone. */
internal fun wordBackLength(text: CharSequence): Int {
    if (text.isEmpty()) return 0
    if (text.last() == '\n') return 1
    val end = text.indexOfLast { !isSpace(it) } + 1
    if (end == 0 || text[end - 1] == '\n') return text.length - end
    val head = text.subSequence(0, end)
    val word = trailingWordLength(head)
    val symbols = head.length - (head.indexOfLast { !isSymbol(it) } + 1)
    val target = if (word > 0) word else if (symbols > 0) symbols else lastGraphemeLength(head)
    return text.length - end + target
}

/** What Ctrl+Delete removes; the mirror image of [wordBackLength]. */
internal fun wordForwardLength(text: CharSequence): Int {
    if (text.isEmpty()) return 0
    if (text.first() == '\n') return 1
    val start = text.indexOfFirst { !isSpace(it) }
    if (start < 0) return text.length
    if (text[start] == '\n') return start
    val tail = text.subSequence(start, text.length)
    val word = leadingWordLength(tail)
    val symbols = tail.indexOfFirst { !isSymbol(it) }.let { if (it < 0) tail.length else it }
    val target = if (word > 0) word else if (symbols > 0) symbols else firstGraphemeLength(tail)
    return start + target
}

private fun isSpace(c: Char) = c != '\n' && (c.isWhitespace() || c == '\u00A0')

/** Punctuation that is removed as a run ("..." or "?!"). Emoji are not included; they go one by one. */
private fun isSymbol(c: Char) =
    c.code < 0x2190 && !c.isWhitespace() && c != '\u00A0' && !isWordPart(c.code)

private fun isWordPart(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK -> cp !in 0xFE00..0xFE0F
    else -> Character.isLetterOrDigit(cp) || cp == '_'.code
}

/** An apostrophe (or Hebrew geresh/gershayim typed as quotes) between two letters: don't, צה"ל. */
private fun joinsWord(text: CharSequence, i: Int): Boolean {
    if (i <= 0 || i >= text.length - 1) return false
    val c = text[i]
    val hebrewQuote = c == '"' && text[i - 1] in '\u05D0'..'\u05EA' && text[i + 1] in '\u05D0'..'\u05EA'
    return (c == '\'' || c == '\u2019' || hebrewQuote) && text[i - 1].isLetter() && text[i + 1].isLetter()
}

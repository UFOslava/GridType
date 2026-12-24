package com.gridtype.keyboard

import java.text.Normalizer

/** Accents as typed on their own, and the combining mark each one stands for. */
private val combiningMarks = mapOf(
    '`' to '\u0300',
    '´' to '\u0301', '\'' to '\u0301',
    '^' to '\u0302',
    '~' to '\u0303',
    '¨' to '\u0308', '"' to '\u0308',
    '°' to '\u030A',
    ',' to '\u0327'
)

/** Pairs that Unicode doesn't compose by itself. */
private val pairs = mapOf(
    "o/" to "ø", "O/" to "Ø", "l/" to "ł", "L/" to "Ł", "d/" to "đ", "D/" to "Đ",
    "ae" to "æ", "AE" to "Æ", "oe" to "œ", "OE" to "Œ", "ss" to "ß",
    "co" to "©", "CO" to "©", "ro" to "®", "RO" to "®",
    "12" to "½", "14" to "¼", "34" to "¾",
    "+-" to "±", "<<" to "«", ">>" to "»", "??" to "¿", "!!" to "¡"
)

/** The one character that the two in [pair] make together (e and ^ make ê), or null if they don't combine. */
fun combineCharacters(pair: String): String? {
    if (pair.length != 2) return null
    pairs[pair]?.let { return it }
    val mark = combiningMarks[pair[1]] ?: return null
    if (!pair[0].isLetter()) return null
    return Normalizer.normalize("${pair[0]}$mark", Normalizer.Form.NFC).takeIf { it.length == 1 }
}

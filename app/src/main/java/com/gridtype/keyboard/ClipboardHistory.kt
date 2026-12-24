package com.gridtype.keyboard

/** A copied text. Android marks some as sensitive (e.g. from a password manager); those are shown masked. */
data class Clip(val text: String, val isSensitive: Boolean)

/** Recently copied texts, newest first. Kept in memory only, so it is gone when the keyboard stops. */
class ClipboardHistory(private val maxSize: Int = 20) {
    var clips: List<Clip> = emptyList()
        private set

    fun add(clip: Clip) {
        if (clip.text.isBlank()) return
        clips = (listOf(clip) + clips.filter { it.text != clip.text }).take(maxSize)
    }
}

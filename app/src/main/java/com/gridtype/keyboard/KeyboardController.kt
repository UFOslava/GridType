package com.gridtype.keyboard

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/**
 * Applies edits to the focused text field.
 *
 * @param sendKey sends a real key press (key code, meta state). Used where the app doesn't let the
 *   keyboard read its text, as in terminals.
 */
class KeyboardController(private val sendKey: (Int, Int) -> Unit = { _, _ -> }) {

    /**
     * Whether the next letter should be a capital. The text field decides: it says in [inputType]
     * whether it wants capitals per sentence, word or character, or not at all.
     */
    fun shouldCapitalize(inputType: Int, inputConnection: InputConnection?): Boolean {
        if (inputConnection == null || !allowsAutoCapitals(inputType)) return false
        val wantedModes = inputType and CAP_FLAGS
        return wantedModes != 0 && inputConnection.getCursorCapsMode(wantedModes) != 0
    }

    /** Addresses and passwords never get automatic capitals, even if the app asks for them by mistake. */
    private fun allowsAutoCapitals(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
            else -> true
        }
    }

    fun handleKeyPress(key: String, inputConnection: InputConnection?) {
        if (key.isNotEmpty()) {
            inputConnection?.commitText(key, 1)
        }
    }

    /**
     * Does what the text field asks of Enter: runs its action (search, go, send, next...) or starts
     * a new line. Single-line fields without an action, and terminals, get a real Enter key press,
     * because they would keep a typed line break as a character or drop it.
     */
    fun handleEnter(editor: EditorInfo?, inputConnection: InputConnection?) {
        if (inputConnection == null) return
        val inputType = editor?.inputType ?: InputType.TYPE_NULL
        val action = enterAction(editor)
        when {
            action != null -> inputConnection.performEditorAction(action)
            isMultiLine(inputType) -> inputConnection.commitText("\n", 1)
            else -> sendKey(KeyEvent.KEYCODE_ENTER, 0)
        }
    }

    /** The action Enter should run, or null if the field has none or wants Enter to stay Enter. */
    private fun enterAction(editor: EditorInfo?): Int? {
        if (editor == null || editor.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        if (editor.actionLabel != null) return editor.actionId // the app's own action
        return when (val action = editor.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_NONE -> null
            else -> action
        }
    }

    private fun isMultiLine(inputType: Int): Boolean =
        inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0

    /**
     * @param isRtl whether the active keyboard language is written right to left
     * @param clipText the text on the clipboard, or null if it holds something else
     */
    fun handleEdit(
        command: KeyboardCommand.Edit,
        inputConnection: InputConnection?,
        isRtl: Boolean = false,
        clipText: () -> String? = { null }
    ) {
        if (inputConnection == null) return
        when (command) {
            KeyboardCommand.SmartBackspace -> handleDelete(inputConnection)
            KeyboardCommand.DeleteForward -> deleteForward(inputConnection)
            KeyboardCommand.DeleteWordBack -> deleteWordBack(inputConnection)
            KeyboardCommand.DeleteWordForward -> deleteWordForward(inputConnection)
            KeyboardCommand.RemoveCurrentWord -> removeCurrentWord(inputConnection)
            KeyboardCommand.CursorBack -> moveCursor(inputConnection, forward = false, isRtl = isRtl)
            KeyboardCommand.CursorForward -> moveCursor(inputConnection, forward = true, isRtl = isRtl)
            KeyboardCommand.SelectAll -> inputConnection.performContextMenuAction(android.R.id.selectAll)
            KeyboardCommand.Copy -> inputConnection.performContextMenuAction(android.R.id.copy)
            KeyboardCommand.Cut -> inputConnection.performContextMenuAction(android.R.id.cut)
            KeyboardCommand.PasteLast -> paste(clipText(), inputConnection)
            KeyboardCommand.Tab -> inputConnection.commitText("\t", 1)
            KeyboardCommand.Combine -> combineLastTwo(inputConnection)
        }
    }

    fun handleDelete(inputConnection: InputConnection?) {
        if (inputConnection == null || deleteSelection(inputConnection)) return
        val text = inputConnection.getTextBeforeCursor(20, 0)
        if (text.isNullOrEmpty()) {
            inputConnection.deleteSurroundingText(1, 0)
            return
        }
        inputConnection.deleteSurroundingText(lastGraphemeLength(text), 0)
    }

    private fun deleteForward(inputConnection: InputConnection) {
        if (deleteSelection(inputConnection)) return
        val text = inputConnection.getTextAfterCursor(20, 0)
        if (text.isNullOrEmpty()) {
            sendKey(KeyEvent.KEYCODE_FORWARD_DEL, 0)
            return
        }
        inputConnection.deleteSurroundingText(0, firstGraphemeLength(text))
    }

    private fun deleteWordBack(inputConnection: InputConnection) {
        if (deleteSelection(inputConnection)) return
        val text = inputConnection.getTextBeforeCursor(WORD_CONTEXT, 0)
        if (text.isNullOrEmpty()) {
            sendKey(KeyEvent.KEYCODE_DEL, CTRL)
            return
        }
        inputConnection.deleteSurroundingText(wordBackLength(text), 0)
    }

    private fun deleteWordForward(inputConnection: InputConnection) {
        if (deleteSelection(inputConnection)) return
        val text = inputConnection.getTextAfterCursor(WORD_CONTEXT, 0)
        if (text.isNullOrEmpty()) {
            sendKey(KeyEvent.KEYCODE_FORWARD_DEL, CTRL)
            return
        }
        inputConnection.deleteSurroundingText(0, wordForwardLength(text))
    }

    /** Deletes the whole word the cursor is in or touching. Away from any word, deletes a word back. */
    private fun removeCurrentWord(inputConnection: InputConnection) {
        if (deleteSelection(inputConnection)) return
        val before = trailingWordLength(inputConnection.getTextBeforeCursor(WORD_CONTEXT, 0) ?: "")
        val after = leadingWordLength(inputConnection.getTextAfterCursor(WORD_CONTEXT, 0) ?: "")
        if (before + after > 0) {
            inputConnection.deleteSurroundingText(before, after)
        } else {
            deleteWordBack(inputConnection)
        }
    }

    /**
     * Moves by position in the text rather than with arrow keys, because arrow keys follow the text
     * under the cursor and would change direction inside mixed Hebrew/English text.
     */
    private fun moveCursor(inputConnection: InputConnection, forward: Boolean, isRtl: Boolean) {
        val extracted = inputConnection.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted == null || extracted.selectionStart < 0 || extracted.selectionEnd < 0) {
            sendKey(if (forward != isRtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, 0)
            return
        }
        val start = extracted.startOffset + minOf(extracted.selectionStart, extracted.selectionEnd)
        val end = extracted.startOffset + maxOf(extracted.selectionStart, extracted.selectionEnd)
        val target = when {
            start != end -> if (forward) end else start
            forward -> end + firstGraphemeLength(inputConnection.getTextAfterCursor(20, 0) ?: "")
            else -> start - lastGraphemeLength(inputConnection.getTextBeforeCursor(20, 0) ?: "")
        }
        if (target >= 0 && (start != end || target != start)) {
            inputConnection.setSelection(target, target)
        }
    }

    private fun combineLastTwo(inputConnection: InputConnection) {
        if (!inputConnection.getSelectedText(0).isNullOrEmpty()) return
        val pair = inputConnection.getTextBeforeCursor(2, 0)?.toString() ?: return
        val combined = combineCharacters(pair) ?: return
        inputConnection.beginBatchEdit()
        inputConnection.deleteSurroundingText(pair.length, 0)
        inputConnection.commitText(combined, 1)
        inputConnection.endBatchEdit()
    }

    /** Types [text]. Anything else on the clipboard, and very long text, goes through the app's own paste. */
    fun paste(text: String?, inputConnection: InputConnection?) {
        if (text.isNullOrEmpty() || text.length > MAX_COMMIT) {
            inputConnection?.performContextMenuAction(android.R.id.paste)
        } else {
            inputConnection?.commitText(text, 1)
        }
    }

    private fun deleteSelection(inputConnection: InputConnection): Boolean {
        if (inputConnection.getSelectedText(0).isNullOrEmpty()) return false
        inputConnection.commitText("", 1)
        return true
    }

    private companion object {
        const val CAP_FLAGS = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        const val WORD_CONTEXT = 256
        const val MAX_COMMIT = 50_000 // one call to the app can carry about 1 MB
        const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    }
}

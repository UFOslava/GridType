package com.gridtype.keyboard

import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

class KeyboardService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val controller = KeyboardController(::sendKey)
    private val typoAlert = TypoAlert(this)
    private val clipboardHistory = ClipboardHistory()
    private val clipboardManager by lazy { getSystemService(ClipboardManager::class.java) }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { recordClip() }
    private var clips by mutableStateOf<List<Clip>>(emptyList())
    private var isPrivateField by mutableStateOf(false)
    private var inputSession by mutableIntStateOf(0)
    private val lifecycleRegistry by lazy { LifecycleRegistry(this) }
    private val store by lazy { ViewModelStore() }
    private val savedStateRegistryController by lazy { SavedStateRegistryController.create(this) }

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        com.vanniktech.emoji.EmojiManager.install(com.vanniktech.emoji.google.GoogleEmojiProvider())
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        clipboardManager.addPrimaryClipChangedListener(clipListener)
        recordClip()
    }

    private fun currentClip(): Clip? {
        val clip = try {
            clipboardManager.primaryClip
        } catch (e: SecurityException) {
            null
        }
        if (clip == null || clip.itemCount == 0) return null
        val text = clip.getItemAt(0).text?.toString() ?: return null
        // The named constant for this key only exists from Android 13
        val isSensitive = clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        return Clip(text, isSensitive)
    }

    private fun recordClip() {
        if (isPrivateField) return
        currentClip()?.let { clipboardHistory.add(it) }
        clips = clipboardHistory.clips
    }

    private fun sendKey(keyCode: Int, metaState: Int) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            connection.sendKeyEvent(
                KeyEvent(
                    now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
                )
            )
        }
    }

    /**
     * Runs after every edit rather than only in [onUpdateSelection], which arrives a moment later:
     * someone typing fast would get the next letter in the wrong case.
     */
    private fun updateAutoCapitalize() {
        val inputType = currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL
        InteractionLookupEngine.setAutoCapitalize(controller.shouldCapitalize(inputType, currentInputConnection))
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeViewModelStoreOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@KeyboardService)
            setViewTreeViewModelStoreOwner(this@KeyboardService)
            setViewTreeSavedStateRegistryOwner(this@KeyboardService)
        }
        
        composeView.setContent {
            // Column 0 is always on the left, also when the phone itself is set to Hebrew or Arabic
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                KeyboardView(
                    onKeyClick = { text ->
                        typoAlert.beforeTyping(text, currentInputEditorInfo, currentInputConnection)
                        controller.handleKeyPress(text, currentInputConnection)
                        updateAutoCapitalize()
                    },
                    onEnter = {
                        typoAlert.beforeTyping("\n", currentInputEditorInfo, currentInputConnection)
                        controller.handleEnter(currentInputEditorInfo, currentInputConnection)
                        updateAutoCapitalize()
                    },
                    onSettingsClick = {
                        val intent = android.content.Intent(this, MainActivity::class.java).apply {
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                    },
                    onHideKeyboardClick = {
                        requestHideSelf(0)
                    },
                    onEdit = { command ->
                        controller.handleEdit(
                            command,
                            currentInputConnection,
                            isRtl = InteractionLookupEngine.isRtl,
                            clipText = { currentClip()?.text }
                        )
                        updateAutoCapitalize()
                    },
                    onPasteClip = { text ->
                        controller.handleKeyPress(text, currentInputConnection)
                        updateAutoCapitalize()
                    },
                    clips = clips,
                    isPrivateField = isPrivateField,
                    inputSession = inputSession
                )
            }
        }
        
        return composeView
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isPrivateField = info != null && isPrivate(info.inputType, info.imeOptions)
        if (!restarting) {
            inputSession++
            InteractionLookupEngine.mode = startingMode(info?.inputType ?: InputType.TYPE_NULL)
            InteractionLookupEngine.shiftState = ShiftState.OFF
        }
        updateAutoCapitalize()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    /** The cursor moved, or the app changed the text itself, as a chat does after sending a message. */
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (isInputViewShown) updateAutoCapitalize()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    override fun onDestroy() {
        super.onDestroy()
        clipboardManager.removePrimaryClipChangedListener(clipListener)
        typoAlert.close()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/** Fields that only take numbers, phone numbers, dates or times open in numbers. */
internal fun startingMode(inputType: Int): KeyboardMode = when (inputType and InputType.TYPE_MASK_CLASS) {
    InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> KeyboardMode.NUMBERS
    else -> KeyboardMode.LETTERS
}

/** Password fields, and fields that ask keyboards not to learn from them (e.g. incognito tabs). */
internal fun isPrivate(inputType: Int, imeOptions: Int): Boolean {
    if (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return true
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

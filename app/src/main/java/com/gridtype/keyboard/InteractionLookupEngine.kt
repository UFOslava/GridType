package com.gridtype.keyboard

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

sealed interface KeyboardCommand {
    data class TypeString(val text: String) : KeyboardCommand {
        val cleanText: String = sanitizeInputText(text)
    }
    object OpenEmojiDrawer : KeyboardCommand
    object OpenSettings : KeyboardCommand
    object HideKeyboard : KeyboardCommand
    object IncrementHeight : KeyboardCommand
    object DecrementHeight : KeyboardCommand
    object IncrementHorizontalOffset : KeyboardCommand
    object DecrementHorizontalOffset : KeyboardCommand
    object CarriageReturn : KeyboardCommand
    object CycleLayout : KeyboardCommand
    object OpenLanguagePicker : KeyboardCommand
    object ShowClipboard : KeyboardCommand
    object Shift : KeyboardCommand
    object CapsLock : KeyboardCommand
    object Unshift : KeyboardCommand
    data class SwitchMode(val mode: KeyboardMode) : KeyboardCommand
    /** Changes only which labels are drawn on the keys, never what the keys do. */
    object CycleLabelView : KeyboardCommand
    /** Shows what keys do instead of typing with them. */
    object OpenSpyglass : KeyboardCommand

    // Edits to the focused text field, carried out by KeyboardController.
    // "Back" and "forward" follow the writing direction: back is left in English, right in Hebrew.
    sealed interface Edit : KeyboardCommand
    object SmartBackspace : Edit
    object DeleteForward : Edit
    object DeleteWordBack : Edit
    object DeleteWordForward : Edit
    object RemoveCurrentWord : Edit
    object CursorBack : Edit
    object CursorForward : Edit
    object SelectAll : Edit
    object Copy : Edit
    object Cut : Edit
    object PasteLast : Edit
    object Tab : Edit
    /** Merges the two characters before the cursor into one: e then ^ becomes ê. */
    object Combine : Edit
}

data class LookupKey(
    val squareName: String,
    val type: InteractionType,
    val direction: CompassDirection?
)

/** A complete grid of its own, control cells included. */
enum class KeyboardMode { LETTERS, NUMBERS }

/**
 * Capitals for the next letter only, or until switched off. AUTO is ONCE switched on by the keyboard
 * itself, at the start of a sentence, and it goes away again when the cursor leaves that spot.
 */
enum class ShiftState { OFF, AUTO, ONCE, LOCKED }

object InteractionLookupEngine {
    /** Commands a layout file can put on a gesture, by the name used in its "command" field. */
    private val layoutCommands = mapOf(
        "shift" to KeyboardCommand.Shift,
        "unshift" to KeyboardCommand.Unshift,
        "tab" to KeyboardCommand.Tab,
        "combine" to KeyboardCommand.Combine
    )

    /** Compose state, so that the key labels switch between small and capital letters. */
    var shiftState by mutableStateOf(ShiftState.OFF)
        internal set

    /** Call after typing [text]: a single-letter shift ends with the first letter. */
    fun onTextTyped(text: String) {
        if (shiftState == ShiftState.ONCE && text.any { it.isLetter() }) shiftState = ShiftState.OFF
    }

    /** Call whenever the text or the cursor changed. A shift the user chose stays as it is. */
    fun setAutoCapitalize(capitalize: Boolean) {
        if (shiftState == ShiftState.OFF || shiftState == ShiftState.AUTO) {
            shiftState = if (capitalize) ShiftState.AUTO else ShiftState.OFF
        }
    }

    /** Compose state, so that the keys are redrawn when it changes. */
    var mode by mutableStateOf(KeyboardMode.LETTERS)
        internal set

    /** Hardcoded gestures of the letters mode. Other modes share them, apart from [hardcodedModeChanges]. */
    private val hardcodedTable = mutableMapOf<LookupKey, KeyboardCommand>()
    private val hardcodedModeChanges = mapOf(
        KeyboardMode.NUMBERS to mapOf(
            // The same key goes back
            LookupKey("01", InteractionType.TAP, null) to KeyboardCommand.SwitchMode(KeyboardMode.LETTERS),
            // 0 takes two thirds of the space bar, as on MessagEase. Cursor swipes still work on it.
            LookupKey("13", InteractionType.TAP, null) to KeyboardCommand.TypeString("0"),
            LookupKey("23", InteractionType.TAP, null) to KeyboardCommand.TypeString("0")
        )
    )
    private val activeLayoutTables =
        KeyboardMode.entries.associateWith { mutableMapOf<LookupKey, KeyboardCommand>() }

    /** Changes on every load. Compose state, so anything drawn from [commandAt] redraws with the layout. */
    private var layoutVersion by mutableIntStateOf(0)

    /** Cells whose W/E gestures mean back/forward, so they swap in right-to-left languages. */
    private val directionalSquares = setOf("02", "13", "23", "33")

    /** True when the active keyboard language is written right to left. */
    @Volatile
    var isRtl: Boolean = false
        internal set

    /** The language file in use, without ".lang": "english". Names the word list for spell checking. */
    @Volatile
    var baseLanguage: String? = null
        private set

    init {
        // 1. "00" tap hides the keyboard
        hardcodedTable[LookupKey("00", InteractionType.TAP, null)] = KeyboardCommand.HideKeyboard

        // 2. "00" long-press opens the settings
        hardcodedTable[LookupKey("00", InteractionType.LONG_PRESS, null)] = KeyboardCommand.OpenSettings

        // 3. "02" tap is smart backspace
        hardcodedTable[LookupKey("02", InteractionType.TAP, null)] = KeyboardCommand.SmartBackspace

        // Rest of the backspace cell, written for left-to-right (see directionalSquares)
        hardcodedTable[LookupKey("02", InteractionType.DRAG, CompassDirection.W)] = KeyboardCommand.SmartBackspace
        hardcodedTable[LookupKey("02", InteractionType.DRAG, CompassDirection.E)] = KeyboardCommand.DeleteForward
        hardcodedTable[LookupKey("02", InteractionType.DRAG_RETURN, CompassDirection.W)] = KeyboardCommand.DeleteWordBack
        hardcodedTable[LookupKey("02", InteractionType.DRAG_RETURN, CompassDirection.E)] = KeyboardCommand.DeleteWordForward
        hardcodedTable[LookupKey("02", InteractionType.LOOP, null)] = KeyboardCommand.RemoveCurrentWord

        // 4. "03" tap is carriage return
        hardcodedTable[LookupKey("03", InteractionType.TAP, null)] = KeyboardCommand.CarriageReturn

        // Up from it opens the emoji drawer, and so does the top right, where MessagEase has it
        hardcodedTable[LookupKey("03", InteractionType.DRAG, CompassDirection.N)] = KeyboardCommand.OpenEmojiDrawer
        hardcodedTable[LookupKey("03", InteractionType.DRAG, CompassDirection.NE)] = KeyboardCommand.OpenEmojiDrawer

        // 5. "13", "23", and "33" taps are space
        hardcodedTable[LookupKey("13", InteractionType.TAP, null)] = KeyboardCommand.TypeString(" ")
        hardcodedTable[LookupKey("23", InteractionType.TAP, null)] = KeyboardCommand.TypeString(" ")
        hardcodedTable[LookupKey("33", InteractionType.TAP, null)] = KeyboardCommand.TypeString(" ")

        // 6. "W" drag is cursor back, "E" drag is cursor forward in left-to-right languages (only for spacebar squares 13, 23, and 33)
        val spacebarSquares = listOf("13", "23", "33")
        for (sq in spacebarSquares) {
            hardcodedTable[LookupKey(sq, InteractionType.DRAG, CompassDirection.W)] = KeyboardCommand.CursorBack
            hardcodedTable[LookupKey(sq, InteractionType.DRAG, CompassDirection.E)] = KeyboardCommand.CursorForward
        }

        // Up from any spacebar square shows fewer labels, then none, then all again
        for (sq in spacebarSquares) {
            hardcodedTable[LookupKey(sq, InteractionType.DRAG, CompassDirection.N)] = KeyboardCommand.CycleLabelView
        }

        // Holding the spacebar looks at keys
        for (sq in spacebarSquares) {
            hardcodedTable[LookupKey(sq, InteractionType.LONG_PRESS, null)] = KeyboardCommand.OpenSpyglass
        }

        // 7. Height adjustment dragging: decrement on "00" S drag, increment on "00" N drag
        hardcodedTable[LookupKey("00", InteractionType.DRAG, CompassDirection.S)] = KeyboardCommand.DecrementHeight
        hardcodedTable[LookupKey("00", InteractionType.DRAG, CompassDirection.N)] = KeyboardCommand.IncrementHeight

        // 8. Horizontal position adjustment dragging: decrement (left) on "00" W drag, increment (right) on "00" E drag
        hardcodedTable[LookupKey("00", InteractionType.DRAG, CompassDirection.W)] = KeyboardCommand.DecrementHorizontalOffset
        hardcodedTable[LookupKey("00", InteractionType.DRAG, CompassDirection.E)] = KeyboardCommand.IncrementHorizontalOffset

        // 9. "01" square East drag-return cycles the layout
        hardcodedTable[LookupKey("01", InteractionType.DRAG_RETURN, CompassDirection.E)] = KeyboardCommand.CycleLayout

        // 10. "01" (globe) long-press opens the language picker
        hardcodedTable[LookupKey("01", InteractionType.LONG_PRESS, null)] = KeyboardCommand.OpenLanguagePicker

        // The picker opens on a swipe toward it too, which is where its label is
        hardcodedTable[LookupKey("01", InteractionType.DRAG, CompassDirection.E)] = KeyboardCommand.OpenLanguagePicker

        // 11. Clipboard on the globe cell: up takes text out (copy, with return: cut),
        // down brings it in (paste last, with return: pick from history)
        hardcodedTable[LookupKey("01", InteractionType.DRAG, CompassDirection.N)] = KeyboardCommand.Copy
        hardcodedTable[LookupKey("01", InteractionType.DRAG_RETURN, CompassDirection.N)] = KeyboardCommand.Cut
        hardcodedTable[LookupKey("01", InteractionType.DRAG, CompassDirection.NE)] = KeyboardCommand.Cut
        hardcodedTable[LookupKey("01", InteractionType.DRAG, CompassDirection.S)] = KeyboardCommand.PasteLast
        hardcodedTable[LookupKey("01", InteractionType.DRAG_RETURN, CompassDirection.S)] = KeyboardCommand.ShowClipboard
        hardcodedTable[LookupKey("01", InteractionType.LOOP, null)] = KeyboardCommand.SelectAll

        // 12. "01" tap switches to numbers
        hardcodedTable[LookupKey("01", InteractionType.TAP, null)] = KeyboardCommand.SwitchMode(KeyboardMode.NUMBERS)
    }

    fun loadLayout(context: Context) {
        synchronized(this) {
            activeLayoutTables.values.forEach { it.clear() }
            baseDirection = null
            baseLanguage = null

            // Numbers start from a pad shared by all languages. Each language and user can change it.
            activeLayoutTables.getValue(KeyboardMode.NUMBERS).putAll(loadSharedNumbers(context))

            val sharedPrefs = context.getSharedPreferences("gridtype_settings", Context.MODE_PRIVATE)
            val activeLayoutName = sharedPrefs.getString("active_layout", "English") ?: "English"

            if (activeLayoutName.endsWith(".lang")) {
                applyLayer(loadLayoutFileFromAssets(context, "layouts/$activeLayoutName"))
            } else {
                val layoutsDir = File(context.filesDir, "layouts")
                val userLayoutFile = File(layoutsDir, "$activeLayoutName.json")
                if (userLayoutFile.exists()) {
                    try {
                        val baseLayout = JSONObject(stripComments(userLayoutFile.readText()))
                            .optString("baseLayout", "english.lang")

                        // 1. Load the base layout first (lowest priority)
                        applyLayer(loadLayoutFileFromAssets(context, "layouts/$baseLayout"))

                        // 2. Apply user overrides (medium priority)
                        applyLayer(loadUserOverridesFromFile(userLayoutFile))
                    } catch (e: Exception) {
                        e.printStackTrace()
                        // Fallback to English template
                        applyLayer(loadLayoutFileFromAssets(context, "layouts/english.lang"))
                    }
                } else {
                    // Fallback to English template
                    applyLayer(loadLayoutFileFromAssets(context, "layouts/english.lang"))
                }
            }
            isRtl = isRtlLayout(
                baseDirection,
                activeLayoutTables.getValue(KeyboardMode.LETTERS).values
                    .filterIsInstance<KeyboardCommand.TypeString>().map { it.cleanText }
            )
            // AUTO depends on the text field, not on the layout
            if (shiftState != ShiftState.AUTO) shiftState = ShiftState.OFF
            layoutVersion++
        }
    }

    private fun applyLayer(layer: Map<KeyboardMode, Map<LookupKey, KeyboardCommand>>) {
        for ((mode, mappings) in layer) activeLayoutTables.getValue(mode).putAll(mappings)
    }

    /** The "writingDirection" ("ltr" or "rtl") of the language file being loaded, if it has one. */
    private var baseDirection: String? = null

    /** The declared direction if there is one, otherwise whichever direction most mapped letters use. */
    internal fun isRtlLayout(declared: String?, values: Collection<String>): Boolean {
        when (declared?.lowercase()) {
            "rtl" -> return true
            "ltr" -> return false
        }
        var rtl = 0
        var ltr = 0
        for (value in values) {
            when (value.codePoints().toArray().firstOrNull()?.let { Character.getDirectionality(it) }) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
            }
        }
        return rtl > ltr
    }

    private fun loadSharedNumbers(context: Context): Map<LookupKey, KeyboardCommand> = try {
        val json = context.assets.open("modes/numbers.json").bufferedReader().use { it.readText() }
        parseMappings(JSONObject(stripComments(json)).getJSONArray("mappings"))
    } catch (e: Exception) {
        e.printStackTrace()
        emptyMap()
    }

    private fun loadLayoutFileFromAssets(
        context: Context,
        assetPath: String
    ): Map<KeyboardMode, Map<LookupKey, KeyboardCommand>> {
        try {
            val filename = assetPath.substringAfterLast("/")
            val localFile = File(File(context.filesDir, "layouts"), filename)

            val jsonString = if (localFile.exists()) {
                localFile.readText()
            } else {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            }
            val jsonObject = JSONObject(stripComments(jsonString))
            baseDirection = jsonObject.optString("writingDirection").ifEmpty { null }
            baseLanguage = filename.removeSuffix(".lang")
            return parseLayer(jsonObject, "mappings")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return emptyMap()
    }

    private fun loadUserOverridesFromFile(file: File): Map<KeyboardMode, Map<LookupKey, KeyboardCommand>> {
        try {
            return parseLayer(JSONObject(stripComments(file.readText())), "overrides")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return emptyMap()
    }

    private fun stripComments(json: String) = json.replace(Regex("(?s)/\\*.*?\\*/|//.*?\r?\n"), "")

    /** Letters are listed under [lettersKey], the other modes under "modes" by name. */
    private fun parseLayer(json: JSONObject, lettersKey: String): Map<KeyboardMode, Map<LookupKey, KeyboardCommand>> {
        val layer = mutableMapOf(KeyboardMode.LETTERS to parseMappings(json.getJSONArray(lettersKey)))
        json.optJSONObject("modes")?.optJSONArray("numbers")?.let {
            layer[KeyboardMode.NUMBERS] = parseMappings(it)
        }
        return layer
    }

    private fun parseMappings(mappings: JSONArray): Map<LookupKey, KeyboardCommand> {
        val map = mutableMapOf<LookupKey, KeyboardCommand>()
        for (i in 0 until mappings.length()) {
            val mapObj = mappings.getJSONObject(i)
            val square = mapObj.getString("square")
            val gesture = parseGestureType(mapObj.getString("gesture")) ?: continue
            val direction = parseCompassDirection(if (mapObj.isNull("direction")) null else mapObj.getString("direction"))
            val value = sanitizeInputText(mapObj.getString("value")).take(255)

            // Text wins, so typing a value over a command in the layout editor replaces the command
            val command = if (value.isEmpty()) layoutCommands[mapObj.optString("command")] else null
            map[LookupKey(square, gesture, direction)] = command ?: KeyboardCommand.TypeString(value)
        }
        return map
    }

    private fun parseGestureType(gesture: String): InteractionType? {
        return try {
            InteractionType.valueOf(gesture.uppercase().replace("-", "_"))
        } catch (e: Exception) {
            when (gesture.lowercase().replace("-", "_")) {
                "tap" -> InteractionType.TAP
                "long_press", "longpress" -> InteractionType.LONG_PRESS
                "drag" -> InteractionType.DRAG
                "drag_return", "dragreturn" -> InteractionType.DRAG_RETURN
                "bolt" -> InteractionType.BOLT
                "loop" -> InteractionType.LOOP
                else -> null
            }
        }
    }

    private fun parseCompassDirection(dir: String?): CompassDirection? {
        if (dir.isNullOrEmpty()) return null
        return try {
            CompassDirection.valueOf(dir.uppercase())
        } catch (e: Exception) {
            null
        }
    }

    fun lookup(description: InteractionDescription): KeyboardCommand? {
        val type = description.interaction.type ?: return null
        return commandAt(description.squareName, type, description.interaction.direction)
    }

    /** What a gesture on a cell does right now, with the layers and the writing direction applied. */
    fun commandAt(square: String, type: InteractionType, direction: CompassDirection?): KeyboardCommand? {
        layoutVersion // read so that Compose callers are redrawn after a load
        val key = LookupKey(square, type, direction)

        // 1. Hardcoded items (first priority, cannot be overridden)
        val currentMode = mode
        val hardcodedKey = key.copy(direction = logicalDirection(square, direction))
        val hardcoded = hardcodedModeChanges[currentMode]?.get(hardcodedKey) ?: hardcodedTable[hardcodedKey]
        if (hardcoded != null) return hardcoded

        // 2. Active layout (contains overrides + base layout)
        val command = synchronized(this) { activeLayoutTables.getValue(currentMode)[key] }
        val shift = shiftState
        return when {
            // Shift is for letters: a unit like "kg" on the numbers grid stays as it is
            shift == ShiftState.OFF || currentMode != KeyboardMode.LETTERS -> command
            command is KeyboardCommand.TypeString -> KeyboardCommand.TypeString(command.text.uppercase(Locale.ROOT))
            // Shift again locks it. Once locked there is nothing further to switch on.
            // AUTO doesn't count as the first shift, so shifting out of habit can't lock capitals.
            command == KeyboardCommand.Shift -> when (shift) {
                ShiftState.ONCE -> KeyboardCommand.CapsLock
                ShiftState.LOCKED -> null
                else -> command
            }
            else -> command
        }
    }

    private fun logicalDirection(square: String, direction: CompassDirection?): CompassDirection? {
        if (!isRtl || square !in directionalSquares) return direction
        return when (direction) {
            CompassDirection.W -> CompassDirection.E
            CompassDirection.E -> CompassDirection.W
            else -> direction
        }
    }

    /** For the layout editor, which edits the letters mode. */
    fun isHardcoded(square: String, type: InteractionType, direction: CompassDirection?): Boolean {
        return hardcodedTable.containsKey(LookupKey(square, type, direction))
    }
}

package com.gridtype.keyboard

import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Loads the shipped files through the real engine and checks the numbers mode. */
class NumbersModeTest {

    @get:Rule
    val filesDir = TemporaryFolder()

    private val engine = InteractionLookupEngine

    @Before
    fun openNumbers() {
        load("english.lang")
        engine.mode = KeyboardMode.NUMBERS
    }

    @After
    fun reset() {
        engine.mode = KeyboardMode.LETTERS
    }

    private fun load(layoutName: String) {
        val prefs = mockk<SharedPreferences>()
        every { prefs.getString("active_layout", any()) } returns layoutName
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        every { context.filesDir } returns filesDir.root
        every { context.assets.open(any()) } answers { File("src/main/assets", firstArg<String>()).inputStream() }
        engine.loadLayout(context)
    }

    private fun writeLayout(fileName: String, json: String) {
        File(filesDir.root, "layouts").mkdirs()
        File(filesDir.root, "layouts/$fileName").writeText(json)
    }

    private fun typed(square: String, type: InteractionType, direction: CompassDirection? = null): String? =
        (engine.commandAt(square, type, direction) as? KeyboardCommand.TypeString)?.cleanText

    private fun tapped(vararg squares: String) =
        squares.joinToString("") { typed(it, InteractionType.TAP) ?: "·" }

    private val inputField = arrayOf("10", "20", "30", "11", "21", "31", "12", "22", "32")

    @Test
    fun taps_typeDigits_andZeroTakesPartOfTheSpaceBar() {
        assertEquals("123456789", tapped(*inputField))
        assertEquals("00 ", tapped("13", "23", "33"))
        assertEquals(KeyboardCommand.CursorBack, engine.commandAt("13", InteractionType.DRAG, CompassDirection.W))
    }

    @Test
    fun sameKey_switchesBothWays() {
        assertEquals(
            KeyboardCommand.SwitchMode(KeyboardMode.LETTERS), engine.commandAt("01", InteractionType.TAP, null)
        )
        assertEquals(KeyboardCommand.SelectAll, engine.commandAt("01", InteractionType.LOOP, null))
        engine.mode = KeyboardMode.LETTERS
        assertEquals(
            KeyboardCommand.SwitchMode(KeyboardMode.NUMBERS), engine.commandAt("01", InteractionType.TAP, null)
        )
        assertEquals("anihortes", tapped(*inputField))
        assertEquals("   ", tapped("13", "23", "33"))
    }

    @Test
    fun symbols_sitWhereTheyDoAmongTheLetters() {
        for (square in inputField) {
            for (direction in CompassDirection.entries) {
                engine.mode = KeyboardMode.LETTERS
                val inLetters = engine.commandAt(square, InteractionType.DRAG, direction)
                engine.mode = KeyboardMode.NUMBERS
                val isLetterOrCase = inLetters == KeyboardCommand.Shift || inLetters == KeyboardCommand.Unshift ||
                    (inLetters as? KeyboardCommand.TypeString)?.text?.single()?.isLetter() == true
                assertEquals(
                    "$square $direction",
                    if (isLetterOrCase) null else inLetters,
                    engine.commandAt(square, InteractionType.DRAG, direction)
                )
            }
        }
    }

    @Test
    fun languageAndUser_changeSingleGestures() {
        writeLayout(
            "hebrew.lang",
            """{ "mappings": [{ "square": "10", "gesture": "tap", "direction": null, "value": "א" }],
                "modes": { "numbers": [
                  { "square": "10", "gesture": "drag", "direction": "SW", "value": "₪" },
                  { "square": "30", "gesture": "drag", "direction": "SE", "value": "$" }] } }"""
        )
        writeLayout(
            "Mine.json",
            """{ "baseLayout": "hebrew.lang", "overrides": [],
                "modes": { "numbers": [{ "square": "30", "gesture": "drag", "direction": "SE", "value": "£" }] } }"""
        )
        load("Mine")
        assertEquals("1", typed("10", InteractionType.TAP))
        assertEquals("₪", typed("10", InteractionType.DRAG, CompassDirection.SW))
        assertEquals("£", typed("30", InteractionType.DRAG, CompassDirection.SE))
        assertEquals("%", typed("11", InteractionType.DRAG, CompassDirection.NE))
        engine.mode = KeyboardMode.LETTERS
        assertEquals("א", typed("10", InteractionType.TAP))
        assertNull(typed("10", InteractionType.DRAG, CompassDirection.SW))
    }

    @Test
    fun shift_leavesTheNumbersGridAlone() {
        writeLayout(
            "Mine.json",
            """{ "baseLayout": "english.lang", "overrides": [],
                "modes": { "numbers": [{ "square": "21", "gesture": "drag", "direction": "N", "value": "kg" }] } }"""
        )
        load("Mine")
        engine.shiftState = ShiftState.LOCKED
        assertEquals("kg", typed("21", InteractionType.DRAG, CompassDirection.N))
        engine.mode = KeyboardMode.LETTERS
        assertEquals("A", typed("10", InteractionType.TAP))
        engine.shiftState = ShiftState.OFF
    }

    @Test
    fun numberFields_openInNumbers() {
        assertEquals(KeyboardMode.NUMBERS, startingMode(InputType.TYPE_CLASS_NUMBER))
        assertEquals(KeyboardMode.NUMBERS, startingMode(InputType.TYPE_CLASS_PHONE))
        assertEquals(
            KeyboardMode.NUMBERS,
            startingMode(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        )
        assertEquals(KeyboardMode.LETTERS, startingMode(InputType.TYPE_CLASS_TEXT))
        assertEquals(KeyboardMode.LETTERS, startingMode(InputType.TYPE_NULL))
    }
}

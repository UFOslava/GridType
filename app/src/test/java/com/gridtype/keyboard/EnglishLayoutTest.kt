package com.gridtype.keyboard

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Loads the shipped english.lang through the real engine and checks what each gesture types. */
class EnglishLayoutTest {

    @get:Rule
    val filesDir = TemporaryFolder()

    @Before
    fun loadEnglish() {
        InteractionLookupEngine.shiftState = ShiftState.OFF
        load()
    }

    private fun load() {
        val prefs = mockk<SharedPreferences>()
        every { prefs.getString("active_layout", any()) } returns "english.lang"
        // The engine prefers a copy in filesDir over the bundled asset, so hand it the shipped file there.
        File("src/main/assets/layouts/english.lang").copyTo(File(filesDir.root, "layouts/english.lang"), overwrite = true)
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        every { context.filesDir } returns filesDir.root
        InteractionLookupEngine.loadLayout(context)
    }

    private fun typed(square: String, type: InteractionType, direction: CompassDirection? = null): String? {
        val description = InteractionDescription(square, emptyList(), Interaction(type, direction), emptyList())
        return (InteractionLookupEngine.lookup(description) as? KeyboardCommand.TypeString)?.cleanText
    }

    /** The eight drags around a cell, clockwise from N; '·' marks an unassigned gesture. */
    private fun drags(square: String): String =
        CompassDirection.entries.joinToString("") { typed(square, InteractionType.DRAG, it) ?: "·" }

    private val inputField = listOf("10", "20", "30", "11", "21", "31", "12", "22", "32")

    @Test
    fun taps_matchMessagEase() {
        assertEquals("anihortes", inputField.joinToString("") { typed(it, InteractionType.TAP) ?: "·" })
    }

    @Test
    fun drags_matchMessagEase() {
        val expected = mapOf(
            "10" to "ôâ-v•\$ä·",
            "20" to "^´!\\l/+`",
            "30" to "··î€=x?í",
            "11" to "ç%k_ø[({",
            "21" to "upbjdgcq",
            "31" to "·})]·@m|",
            "12" to "¨y*·ü·<~",
            "22" to "w'z:.,é\"",
            "32" to "&°>··;#f",
        )
        assertEquals(expected, inputField.associateWith { drags(it) })
    }

    @Test
    fun everyLetter_isTypableOnceInBothCases() {
        val lower = inputField.flatMap { square ->
            listOf(typed(square, InteractionType.TAP)) +
                CompassDirection.entries.map { typed(square, InteractionType.DRAG, it) }
        }.filterNotNull().filter { it.single() in 'a'..'z' }
        assertEquals(('a'..'z').map { it.toString() }, lower.sorted())

        for (square in inputField) {
            assertEquals(typed(square, InteractionType.TAP)?.uppercase(), typed(square, InteractionType.LOOP))
            for (direction in CompassDirection.entries) {
                val letter = typed(square, InteractionType.DRAG, direction)?.takeIf { it.single().isLetter() } ?: continue
                assertEquals(letter.uppercase(), typed(square, InteractionType.DRAG_RETURN, direction))
            }
        }
    }

    @Test
    fun dotDragReturn_typesThreeDots() {
        assertEquals("...", typed("22", InteractionType.DRAG_RETURN, CompassDirection.S))
    }

    private fun drag(square: String, direction: CompassDirection) =
        InteractionLookupEngine.commandAt(square, InteractionType.DRAG, direction)

    @Test
    fun commands_matchMessagEase() {
        assertEquals(KeyboardCommand.Combine, drag("10", CompassDirection.NW))
        assertEquals(KeyboardCommand.Tab, drag("12", CompassDirection.SE))
        assertEquals(KeyboardCommand.Shift, drag("31", CompassDirection.N))
        assertEquals(KeyboardCommand.Unshift, drag("31", CompassDirection.S))
    }

    @Test
    fun shift_capitalizesOneLetter_andLocksWhenRepeated() {
        InteractionLookupEngine.shiftState = ShiftState.ONCE
        assertEquals("A", typed("10", InteractionType.TAP))
        assertEquals("É", typed("22", InteractionType.DRAG, CompassDirection.W))
        assertEquals("?", typed("30", InteractionType.DRAG, CompassDirection.W))
        assertEquals(KeyboardCommand.CapsLock, drag("31", CompassDirection.N))

        InteractionLookupEngine.onTextTyped(" ")
        assertEquals(ShiftState.ONCE, InteractionLookupEngine.shiftState)
        InteractionLookupEngine.onTextTyped("A")
        assertEquals("a", typed("10", InteractionType.TAP))

        InteractionLookupEngine.shiftState = ShiftState.LOCKED
        InteractionLookupEngine.onTextTyped("A")
        assertEquals("A", typed("10", InteractionType.TAP))
    }

    @Test
    fun autoCapitalize_showsCapitals_andFollowsTheCursor() {
        InteractionLookupEngine.setAutoCapitalize(true)
        assertEquals("A", typed("10", InteractionType.TAP))
        InteractionLookupEngine.setAutoCapitalize(false)
        assertEquals("a", typed("10", InteractionType.TAP))
    }

    @Test
    fun autoCapitalize_survivesLoadingALayout() {
        // The first time the keyboard opens, the layout loads after the text field is known
        InteractionLookupEngine.setAutoCapitalize(true)
        load()
        assertEquals("A", typed("10", InteractionType.TAP))
    }

    @Test
    fun autoCapitalize_leavesTheUsersShiftAlone() {
        InteractionLookupEngine.setAutoCapitalize(true)
        assertEquals(KeyboardCommand.Shift, drag("31", CompassDirection.N))

        for (chosen in listOf(ShiftState.ONCE, ShiftState.LOCKED)) {
            InteractionLookupEngine.shiftState = chosen
            InteractionLookupEngine.setAutoCapitalize(true)
            InteractionLookupEngine.setAutoCapitalize(false)
            assertEquals(chosen, InteractionLookupEngine.shiftState)
        }
    }
}

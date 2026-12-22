package io.github.klaboukes.twangle.wear

import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.hypot

/** What the watch tunes (Phase 95): its list, its names and the bar the strings stand in. */
class WatchTuningTest {

    @Test
    fun `the list is Any note, then every preset of the phone's instruments in its order`() {
        val choices = WatchTunings.choices
        assertNull(choices.first().tuning)
        assertEquals(Instruments.all.flatMap { it.tunings }, choices.drop(1).map { it.tuning })
        for (choice in choices.drop(1)) assertEquals(choice.instrument, WatchTunings.instrumentOf(choice.tuning))
    }

    @Test
    fun `every instrument and preset has a name on the watch`() {
        for (instrument in Instruments.all) {
            WatchTunings.instrumentNameRes(instrument.id)
            for (tuning in instrument.tunings) WatchTunings.tuningNameRes(tuning.id)
        }
    }

    @Test
    fun `strings are named in their tuning's spelling`() {
        assertEquals(listOf("E♭", "A♭", "D♭", "G♭", "B♭", "E♭"), WatchTunings.stringNames(Tunings.HALF_STEP_DOWN, Notation.DEFAULT))
        assertEquals(listOf("D", "A", "D", "F♯", "A", "D"), WatchTunings.stringNames(Tunings.OPEN_D, Notation.DEFAULT))
    }

    /**
     * The bar that holds the strings sits under the word and above the page dots, its round ends on the round screen
     * with room to spare, and its touch area ends on the screen.
     */
    @Test
    fun `the tuning bar fits between the word and the page dots, on the round screen`() {
        val top = WatchDial.PICKER_Y - WatchDial.PICKER_HEIGHT / 2f
        val bottom = WatchDial.PICKER_Y + WatchDial.PICKER_HEIGHT / 2f
        // The word's line is about 1.4 times its size tall, about its own middle.
        assertTrue("under the word", top > WatchDial.WORD_Y + WatchDial.WORD_SIZE * 0.7f)
        assertTrue("above the page dots", bottom + 0.03f < WatchPageDots.Y - WatchPageDots.RADIUS)
        // A round end is half a circle about a point half the bar's height in from its end.
        val end = WatchDial.PICKER_HEIGHT / 2f
        val furthest = hypot(WatchDial.PICKER_WIDTH / 2f - end, WatchDial.PICKER_Y) + end
        assertTrue("its round ends are $furthest from the middle", furthest < 0.47f)
        val touchTop = WatchDial.PICKER_TOUCH_Y - WatchDial.PICKER_TOUCH_HEIGHT / 2f
        val touchBottom = WatchDial.PICKER_TOUCH_Y + WatchDial.PICKER_TOUCH_HEIGHT / 2f
        assertTrue("the touch area holds the bar", touchTop <= top && touchBottom >= bottom && WatchDial.PICKER_TOUCH_WIDTH >= WatchDial.PICKER_WIDTH)
        assertTrue("the touch area ends on the screen", touchBottom <= 0.5f)
        // Wide enough to hit: Wear asks for 48 dp, and the smallest round watch is about 170 dp across.
        assertTrue(WatchDial.PICKER_TOUCH_WIDTH * 170f >= 48f)
    }

    /** Every instrument's strings have room in the bar: a slot each, side by side inside it, wide enough for a letter well above the beads' 3.2 %. */
    @Test
    fun `every instrument's strings fit the bar, each letter with room`() {
        for (count in Instruments.all.map { it.stringCount }.toSet()) {
            val slot = WatchDial.pickerSlot(count)
            assertTrue("$count strings fit", slot * count <= WatchDial.PICKER_LETTERS + 0.0001f)
            assertTrue("$count strings: a slot of $slot", slot >= 0.05f)
            assertTrue(slot <= WatchDial.PICKER_SLOT_MAX)
        }
        assertEquals("six strings share the room evenly", WatchDial.PICKER_LETTERS / 6f, WatchDial.pickerSlot(6), 0.0001f)
        assertEquals("four sit together", WatchDial.PICKER_SLOT_MAX, WatchDial.pickerSlot(4), 0.0001f)
    }

    /** A tuned string's tick stands clear under its letter, inside the bar. */
    @Test
    fun `the tick fits between the letter and the bar's edge`() {
        val reach = (WatchDial.PICKER_TICK_HEIGHT + WatchDial.PICKER_TICK_LINE) / 2f
        // Nunito's capitals end about a third of their size under the line's middle.
        assertTrue(WatchDial.PICKER_TICK_Y - reach >= WatchDial.PICKER_TEXT * 0.33f)
        assertTrue(WatchDial.PICKER_TICK_Y + reach <= WatchDial.PICKER_HEIGHT / 2f)
        assertTrue(WatchDial.PICKER_TICK <= WatchDial.pickerSlot(8))
    }

    @Test
    fun `letters that fit stand in even slots at full size`() {
        val row = letterRow(floatArrayOf(8f, 9f, 9f, 9f, 8f, 8f), slot = 14f, room = 84f)
        assertEquals(1f, row.scale)
        assertTrue(row.slots.all { it == 14f })
    }

    /** Mi La Re Sol Si Mi: a slot as wide as each name asks sets them larger than even slots, in the same room. */
    @Test
    fun `Do Re Mi names share the room by their width and are set larger`() {
        val widths = floatArrayOf(17f, 14f, 15f, 20f, 11f, 17f)
        val room = 84f
        val row = letterRow(widths, slot = room / 6f, room = room)
        assertTrue("set at ${row.scale}", row.scale > room / 6f * WatchDial.PICKER_FILL / widths.max() * 1.15f)
        assertEquals("fills the room, no more", room, row.slots.sum(), 0.01f)
        for (i in widths.indices) assertTrue("name $i has room", row.slots[i] > widths[i] * row.scale)
    }

    /** The watch's instrument and tuning names are the phone's own, in every language the watch has them in. */
    @Test
    fun `the watch's instrument and tuning names match the phone's`() {
        val phone = values(File("../feature/tuner/src/main/res"), Regex("(instrument|tuning)_.*"), prefix = "")
        val watch = values(File("src/main/res"), Regex("wear_(instrument|tuning)_(?!title$|strings$).*"), prefix = "wear_")
        check(watch.isNotEmpty())
        for ((folder, names) in watch) {
            val phoneNames = phone[folder].orEmpty()
            for ((name, text) in names) assertEquals("$folder/$name", phoneNames[name], text)
        }
    }

    /**
     * The pitch of A's row and picker (Phase 95) in English and Dutch, checked here since the list is a window of its
     * own that the UI tests' language can't reach: the phone's title without "(A4)", and "A = 440 Hz".
     */
    @Test
    fun `the pitch of A is named as on the phone, in English and Dutch`() {
        val phone = values(File("../feature/settings/src/main/res"), Regex("settings_a4_title"), prefix = "settings_")
        val watch = values(File("src/main/res"), Regex("wear_(a4_.*|settings_header)"), prefix = "wear_")
        for (folder in listOf("values", "values-nl")) {
            assertEquals(folder, phone.getValue(folder).getValue("a4_title").removeSuffix(" (A4)"), watch.getValue(folder)["a4_title"])
            assertEquals(folder, "A = 440\\u00A0Hz", watch.getValue(folder).getValue("a4_value").format("A", 440))
        }
        assertEquals("Instellingen", watch.getValue("values-nl")["settings_header"])
        assertEquals("Stemtoon", watch.getValue("values-nl")["a4_title"])
        assertEquals("1\\u00A0Hz lager", watch.getValue("values-nl")["a4_lower"])
        assertEquals("1\\u00A0Hz hoger", watch.getValue("values-nl")["a4_raise"])
    }

    /** Folder → (name without [prefix] → text) of the strings whose name matches [names], in every values folder under [res]. */
    private fun values(res: File, names: Regex, prefix: String): Map<String, Map<String, String>> =
        res.listFiles { dir -> dir.name.startsWith("values") }.orEmpty().map { File(it, "strings.xml") }.filter { it.exists() }.associate { file ->
            val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            file.parentFile.name to (0 until strings.length).map { strings.item(it) }
                .filter { names.matches(it.attributes.getNamedItem("name").nodeValue) }
                .associate { it.attributes.getNamedItem("name").nodeValue.removePrefix(prefix) to it.textContent }
        }.filterValues { it.isNotEmpty() }
}

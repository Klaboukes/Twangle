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
import kotlin.math.abs

/** What the watch tunes (Phase 95): its list, its names and where the strings' beads sit. */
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
    fun `the chip names the instrument for its standard tuning, else the tuning`() {
        assertNull(WatchTunings.chipNameRes(null))
        assertEquals(R.string.wear_instrument_guitar, WatchTunings.chipNameRes(Tunings.STANDARD))
        assertEquals(R.string.wear_tuning_drop_d, WatchTunings.chipNameRes(Tunings.DROP_D))
        assertEquals(R.string.wear_instrument_bass_5, WatchTunings.chipNameRes(Instruments.BASS_5.defaultTuning))
        assertEquals(R.string.wear_tuning_low_g, WatchTunings.chipNameRes(Instruments.UKULELE.tuningById("ukulele_low_g")))
    }

    @Test
    fun `strings are named in their tuning's spelling`() {
        assertEquals(listOf("E♭", "A♭", "D♭", "G♭", "B♭", "E♭"), WatchTunings.stringNames(Tunings.HALF_STEP_DOWN, Notation.DEFAULT))
        assertEquals(listOf("D", "A", "D", "F♯", "A", "D"), WatchTunings.stringNames(Tunings.OPEN_D, Notation.DEFAULT))
    }

    /**
     * The beads sit in the scale's opening (±55° round 6 o'clock), in string order from the left, every instrument's
     * all of them clear of ♭ and ♯ (at ±137° from 12 o'clock, 43° from 6), of the page dots at 6 o'clock, of the chip
     * drawn above them at its widest, and apart from each other.
     */
    @Test
    fun `every instrument's beads fit the bottom of the ring, apart and clear of the signs, dots and chip`() {
        val opening = 180f - WatchDial.SPAN
        val signs = 180f - WatchDial.SIGN_DEGREES
        // The chip drawn at its widest: a rounded box from its top to its bottom, half as round as it is tall.
        val chipTop = WatchDial.CHIP_TOUCH_Y - WatchDial.CHIP_TOUCH_HEIGHT / 2f + WatchDial.CHIP_TOP
        val chipBottom = chipTop + WatchDial.CHIP_HEIGHT
        val corner = WatchDial.CHIP_HEIGHT / 2f
        val cornerX = WatchDial.CHIP_MAX_WIDTH / 2f - corner
        val cornerY = chipBottom - corner
        for (count in Instruments.all.map { it.stringCount }.toSet()) {
            val step = WatchDial.beadStep(count)
            val size = WatchDial.beadSize(count)
            // A bead's half-width in degrees at its radius.
            val half = Math.toDegrees((size / WatchDial.BEAD_RADIUS).toDouble()).toFloat()
            val angles = (0 until count).map { WatchDial.beadDegrees(it, count) }
            assertEquals("$count strings: in order from the left", angles.sortedDescending(), angles)
            for ((i, degrees) in angles.withIndex()) {
                val off = abs(degrees - 180f)
                assertTrue("$count strings, $i: inside the opening", off + half < opening)
                assertTrue("$count strings, $i: clear of the signs", off + half + SIGN_HALF_DEGREES < signs)
                val radians = Math.toRadians(degrees.toDouble())
                val x = abs(WatchDial.BEAD_RADIUS * kotlin.math.sin(radians)).toFloat()
                val y = (-WatchDial.BEAD_RADIUS * kotlin.math.cos(radians)).toFloat()
                assertTrue("$count strings, $i: clear of the page dots", x - size > WatchPageDots.GAP + WatchPageDots.RADIUS + 0.005f)
                val clearOfChip = when {
                    y - size > chipBottom -> true
                    x - size > WatchDial.CHIP_MAX_WIDTH / 2f -> true
                    x <= cornerX -> y - size > chipBottom
                    else -> kotlin.math.hypot(x - cornerX, y - cornerY) > corner + size + 0.003f
                }
                assertTrue("$count strings, $i at ($x, $y): clear of the chip", clearOfChip)
            }
            for (i in 1 until count) {
                val apart = 2f * WatchDial.BEAD_RADIUS * kotlin.math.sin(Math.toRadians(abs(angles[i] - angles[i - 1]) / 2.0)).toFloat()
                assertTrue("$count strings: a gap between beads ${i - 1} and $i ($apart for $size)", apart - 2f * size >= 0.012f)
            }
        }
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

    private companion object {
        /** About half the ♭'s width in degrees at its place (7 % of the screen at 43 % out). */
        const val SIGN_HALF_DEGREES = 4f
    }
}

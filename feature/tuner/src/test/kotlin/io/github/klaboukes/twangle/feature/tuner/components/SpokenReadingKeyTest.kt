package io.github.klaboukes.twangle.feature.tuner.components

import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import io.github.klaboukes.twangle.feature.tuner.TuneWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class SpokenReadingKeyTest {

    private fun readout(cents: Float, inTune: Boolean = false, note: String = "E") =
        NoteReadout(noteName = note, octave = 2, cents = cents, inTune = inTune)

    @Test
    fun `tighten, loosen and in tune are three situations`() {
        val flat = spokenReadingKey(readout(-12f), TuneWord.TIGHTEN)
        val sharp = spokenReadingKey(readout(5f), TuneWord.LOOSEN)
        val inTune = spokenReadingKey(readout(-2f, inTune = true), TuneWord.IN_TUNE)
        assertEquals(3, setOf(flat, sharp, inTune).size)
    }

    @Test
    fun `only the cents moving keeps the situation`() {
        assertEquals(spokenReadingKey(readout(-12f), TuneWord.TIGHTEN), spokenReadingKey(readout(-30f), TuneWord.TIGHTEN))
        assertEquals(spokenReadingKey(readout(-6f, inTune = true), TuneWord.IN_TUNE), spokenReadingKey(readout(4f, inTune = true), TuneWord.IN_TUNE))
    }

    /** The word is held near the note, so a reading wobbling across it (−2, 0, +1 cents, still "Tighten") is one situation. */
    @Test
    fun `a reading wobbling across the note under the same word keeps the situation`() {
        val keys = listOf(-2f, 0f, 1f).map { spokenReadingKey(readout(it), TuneWord.TIGHTEN) }
        assertEquals(1, keys.toSet().size)
    }

    @Test
    fun `the same direction in either mode's words is one situation`() {
        assertEquals(spokenReadingKey(readout(-12f), TuneWord.TIGHTEN), spokenReadingKey(readout(-12f), TuneWord.TOO_LOW))
        assertEquals(spokenReadingKey(readout(8f), TuneWord.LOOSEN), spokenReadingKey(readout(8f), TuneWord.TOO_HIGH))
    }

    @Test
    fun `a tip or the trail's motion is another situation`() {
        val plain = spokenReadingKey(readout(-12f), TuneWord.TIGHTEN)
        val tip = spokenReadingKey(readout(-12f), TuneWord.TIGHTEN, tip = "Play a bit louder")
        val wavering = spokenReadingKey(readout(-12f), TuneWord.TIGHTEN, motion = "wavering")
        assertEquals(3, setOf(plain, tip, wavering).size)
        assertEquals(wavering, spokenReadingKey(readout(-15f), TuneWord.TIGHTEN, motion = "wavering"))
    }

    @Test
    fun `another note or octave is another situation`() {
        assertNotEquals(spokenReadingKey(readout(-12f), TuneWord.TIGHTEN), spokenReadingKey(readout(-12f, note = "A"), TuneWord.TIGHTEN))
        assertNotEquals(spokenReadingKey(readout(-12f), TuneWord.TIGHTEN), spokenReadingKey(readout(-12f).copy(octave = 3), TuneWord.TIGHTEN))
    }

    @Test
    fun `turning past the note is said after 400 ms, the cents alone never`() {
        val throttle = SpokenReadingThrottle()
        throttle.publish("Tighten, E 2, 12 cents flat", spokenReadingKey(readout(-12f), TuneWord.TIGHTEN), 0)
        assertNull(throttle.delayFor("Tighten, E 2, 10 cents flat", spokenReadingKey(readout(-10f), TuneWord.TIGHTEN), 5_000))
        assertEquals(
            SpokenReadingThrottle.DEFAULT_SETTLE_MILLIS,
            throttle.delayFor("Loosen, E 2, 9 cents sharp", spokenReadingKey(readout(9f), TuneWord.LOOSEN), 6_000),
        )
    }

    /** Phase 99: far off its string, each count of half steps is its own situation, said again at the steady pace. */
    @Test
    fun `a far-off string's half steps are a situation of their own, said no oftener than every 2 s`() {
        val seven = spokenReadingKey(readout(-700f), TuneWord.TIGHTEN, farOff = 7)
        val six = spokenReadingKey(readout(-590f), TuneWord.TIGHTEN, farOff = 6)
        assertEquals(seven, spokenReadingKey(readout(-660f), TuneWord.TIGHTEN, farOff = 7))
        assertNotEquals(seven, six)
        val throttle = SpokenReadingThrottle()
        throttle.publish("Tighten, E 2, about 7 half steps flat", seven, 0)
        assertEquals(1_500L, throttle.delayFor("Tighten, E 2, about 6 half steps flat", six, 500))
    }

    /** The owner's guitar check, 2026-12-15: "Tighten, 2 cents sharp", and "In tune" as the needle passed 0. */
    @Test
    fun `a word the number disagrees with is not said, nor in tune before the string stayed there`() {
        fun readout(cents: Float, stayed: Boolean = false) = NoteReadout("E", 2, cents, inTune = stayed, stayedInTune = stayed)
        assertTrue(mayBeSaid(readout(-5f), TuneWord.TIGHTEN))
        assertFalse(mayBeSaid(readout(2f), TuneWord.TIGHTEN))
        assertFalse("0 cents", mayBeSaid(readout(-0.3f), TuneWord.TIGHTEN))
        assertTrue(mayBeSaid(readout(5f), TuneWord.LOOSEN))
        assertFalse(mayBeSaid(readout(-2f), TuneWord.LOOSEN))
        assertFalse(mayBeSaid(readout(0f), TuneWord.IN_TUNE))
        assertTrue(mayBeSaid(readout(0f, stayed = true), TuneWord.IN_TUNE))
        // With the sound guide on its sounds say which way; in tune and a far-off string's half steps are still said.
        assertFalse(mayBeSaid(readout(-5f), TuneWord.TIGHTEN, soundGuide = true))
        assertTrue(mayBeSaid(readout(-700f), TuneWord.TIGHTEN, soundGuide = true, farOff = 7))
        assertTrue(mayBeSaid(readout(0f, stayed = true), TuneWord.IN_TUNE, soundGuide = true))
    }
}

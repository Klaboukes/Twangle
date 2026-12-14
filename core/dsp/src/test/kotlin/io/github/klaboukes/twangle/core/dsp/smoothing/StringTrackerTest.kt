package io.github.klaboukes.twangle.core.dsp.smoothing

import io.github.klaboukes.twangle.core.dsp.allocatedBytes
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.pitch.YinPitchDetector
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringTrackerTest {

    private val tracker = StringTracker()
    private val standard = Tunings.STANDARD

    @Test
    fun `each open string of standard tuning is its own string`() {
        for ((index, note) in standard.strings.withIndex()) {
            tracker.reset()
            assertEquals(note.toString(), index, tracker.track(note.midi + 0.2f, standard))
        }
    }

    /** Half-way between A2 and D3 the target stays where it was, rather than flickering with each frame. */
    @Test
    fun `a note between two strings keeps the string it was on`() {
        assertEquals(1, tracker.track(45f, standard)) // A2
        // A semitone and a little above A2: still nearer to A2's side of the hysteresis.
        assertEquals(1, tracker.track(47.55f, standard))
        // Clearly nearer to D3 (50) now: past the 15-cent margin.
        assertEquals(2, tracker.track(48.9f, standard))
    }

    @Test
    fun `a string read an octave high stays its string`() {
        val g = 3 // G3, midi 55
        assertEquals(g, tracker.track(55f, standard))
        // G4 (67) is nearest to the high E (64) by three semitones, but is the G string an octave up.
        assertEquals(g, tracker.track(67.1f, standard))
        assertEquals(55.1f, StringTracker.onString(67.1f, standard.strings[g].midi), 1e-4f)
    }

    @Test
    fun `a 12-string's octave string is its course from the first pluck`() {
        val twelve = Instruments.GUITAR_12.defaultTuning
        // E3, the low E course's octave string, not the D string two semitones away.
        assertEquals(0, tracker.track(52f, twelve))
        assertEquals(40f, StringTracker.onString(52f, twelve.strings[0].midi), 1e-4f)
    }

    @Test
    fun `another tuning or a reset starts afresh at the nearest string`() {
        assertEquals(1, tracker.track(45f, standard))
        // Drop D's low string is D2 (38): a D2 is its string 0 at once.
        assertEquals(0, tracker.track(38.2f, Tunings.DROP_D))
        tracker.reset()
        assertEquals(5, tracker.track(64f, Tunings.DROP_D))
    }

    @Test
    fun `away from every octave a note is left as it is`() {
        assertEquals(50.3f, StringTracker.onString(50.3f, 40), 0f)
    }

    /** Synthetic plucks through YIN (hard rule 6): a slightly flat A string and a sharp B string land on their strings, within a cent. */
    @Test
    fun `synthetic strings through the detector land on their strings with their cents`() {
        val mapper = NoteMapper()
        val detector = YinPitchDetector(48_000, 4096)
        for ((index, cents) in listOf(1 to -18f, 4 to 12f)) {
            val target = mapper.frequencyOf(standard.strings[index])
            val hz = target * Math.pow(2.0, cents / 1200.0).toFloat()
            val pitch = detector.detect(TestSignals.sawtooth(hz, length = 4096))
            val midi = mapper.midiOf(pitch.frequencyHz)
            tracker.reset()
            val string = tracker.track(midi, standard)
            assertEquals(index, string)
            val read = standard.centsFromString(StringTracker.onString(midi, standard.strings[string].midi), string)
            assertEquals("string $index", cents, read, 1f)
        }
    }

    /**
     * Phase 99, *A string far off*: a string a whole octave slack (a new string being wound up, the D string at D2) is not
     * that string in tune. Until then a reading within 50 cents of the octave below was folded onto the string as well as
     * the one above, so with the string picked (one string at a time) it read 0 cents and the word said *In tune*. Only an
     * octave up is folded now (a weak fundamental read high, a 12-string's octave string, a 12th-fret harmonic); an
     * octave down reads its true 1,200 cents flat. Synthetic plucks through YIN (hard rule 6), within a cent.
     */
    @Test
    fun `a string an octave slack reads an octave flat, not in tune`() {
        val mapper = NoteMapper()
        val detector = YinPitchDetector(48_000, 4096)
        for (index in listOf(2, 3, 4, 5)) { // D3, G3, B3, E4: an octave down is still in the standard range (from 62 Hz)
            for (cents in listOf(-1200f, -1190f, -1215f)) {
                val hz = mapper.frequencyOf(standard.strings[index]) * Math.pow(2.0, cents / 1200.0).toFloat()
                val midi = mapper.midiOf(detector.detect(TestSignals.sawtooth(hz, length = 4096)).frequencyHz)
                val read = standard.centsFromString(StringTracker.onString(midi, standard.strings[index].midi), index)
                assertEquals("string $index at $cents", cents, read, 1f)
            }
        }
    }

    @Test
    fun `a reading an octave below a string is left as it is, one above is folded`() {
        assertEquals(38.1f, StringTracker.onString(38.1f, 50), 0f)
        assertEquals(50.1f, StringTracker.onString(62.1f, 50), 1e-4f)
    }

    @Test
    fun `tracking allocates nothing`() {
        val bytes = allocatedBytes {
            repeat(1000) { tracker.track(40f + (it % 24), standard) }
        }
        assertTrue("allocated $bytes bytes", bytes == 0L)
    }
}

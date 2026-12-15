package io.github.klaboukes.twangle.core.dsp.guide

import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.pitch.YinPitchDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.round
import kotlin.math.roundToInt

/** The sound guide's beats ([GuideSounds]): a sixth above the string's note, an octave apart, soft and without a click. */
class GuideSoundsTest {
    private val rates = intArrayOf(22_050, 44_100, 48_000)
    private val e2 = 82.4069f

    private fun cents(hz: Float, reference: Float) = 1200f * log2(hz / reference)

    private fun everySound(rate: Int, hz: Float = e2): Map<String, FloatArray> = buildMap {
        for (level in 0 until GuideSounds.BEAT_LEVELS) {
            put("low $level", GuideSounds.low(hz, rate, level))
            put("high $level", GuideSounds.high(hz, rate, level))
        }
        for (seconds in floatArrayOf(0.3f, 1f, 2f)) put("rest $seconds", GuideSounds.rest(hz, seconds, rate))
    }

    @Test
    fun `the beats are a sixth above the string's note, clear of its partials, where a phone's speaker carries them`() {
        for (tuning in Instruments.all.flatMap { it.tunings }) {
            for (string in tuning.strings) {
                val hz = NoteMapper().frequencyOf(string)
                val low = GuideSounds.lowHz(hz)
                val octaves = log2(low / hz * 3 / 5)
                assertEquals("$string", round(octaves), octaves, 1e-3f)
                for (beat in floatArrayOf(low, 2 * low, 4 * low)) {
                    if (beat > hz) assertEquals("$string: $beat Hz is ${beat / hz} times it", 0.333f, abs(beat / hz - round(beat / hz)), 0.01f)
                }
                assertTrue("$string at $low Hz", low in GuideSounds.LOWEST_HZ..2 * GuideSounds.LOWEST_HZ)
            }
        }
        assertEquals("the low E's beat is C sharp 5", 549.38f, GuideSounds.lowHz(e2), 0.05f)
    }

    @Test
    fun `what sounds is that pitch, at every rate`() {
        for (rate in rates) {
            val low = pitchOf(GuideSounds.low(e2, rate, level = 4), rate)
            val high = pitchOf(GuideSounds.high(e2, rate, level = 4), rate)
            assertEquals("$rate: low $low Hz", 0f, cents(low, 549.38f), 5f)
            assertEquals("$rate: high $high Hz", 0f, cents(high, 1_098.76f), 5f)
        }
    }

    private fun pitchOf(x: FloatArray, rate: Int): Float {
        val detector = YinPitchDetector(rate, FRAME)
        return detector.detect(x.copyOfRange(x.size / 2 - FRAME / 2, x.size / 2 + FRAME / 2)).frequencyHz
    }

    @Test
    fun `a beat gets a little longer towards the note, the chord is as long as the player picked`() {
        val lengths = (0 until GuideSounds.BEAT_LEVELS).map { GuideSounds.beatSeconds(it) }
        assertEquals(0.2f, lengths.first(), 1e-6f)
        assertEquals(0.34f, lengths.last(), 1e-6f)
        assertEquals(lengths.sorted(), lengths)
        assertEquals(0, GuideSounds.beatLevel(0f))
        assertEquals(0, GuideSounds.beatLevel(Float.NaN))
        assertEquals(GuideSounds.BEAT_LEVELS - 1, GuideSounds.beatLevel(1f))
        for (rate in rates) {
            assertEquals((0.2f * rate).roundToInt(), GuideSounds.low(e2, rate).size)
            for (seconds in floatArrayOf(0.3f, 1f, 2f)) assertEquals((seconds * rate).roundToInt(), GuideSounds.rest(e2, seconds, rate).size)
        }
    }

    @Test
    fun `each pulse has its sound`() {
        assertEquals(0, GuideSounds.of(GuidePulse.NONE, e2, 48_000).size)
        assertTrue(GuideSounds.low(e2, 48_000, 2).contentEquals(GuideSounds.of(GuidePulse.TIGHTEN, e2, 48_000, level = 2)))
        assertTrue(GuideSounds.high(e2, 48_000, 2).contentEquals(GuideSounds.of(GuidePulse.LOOSEN, e2, 48_000, level = 2)))
        assertTrue(GuideSounds.rest(e2, 2f, 48_000).contentEquals(GuideSounds.of(GuidePulse.IN_TUNE, e2, 48_000, inTuneSeconds = 2f)))
    }

    @Test
    fun `every sound starts and ends on 0 with no jump, peaks where it should and has no DC`() {
        for (rate in rates) for ((name, x) in everySound(rate)) {
            assertEquals(name, 0f, x.first(), 0f)
            assertEquals(name, 0f, x.last(), 0f)
            // No step larger than the sound's own: its highest partial at the peak, with some to spare.
            val steepest = (1 until x.size).maxOf { abs(x[it] - x[it - 1]) }
            assertTrue("$name at $rate: $steepest", steepest < 8f * 2_200f / rate * x.maxOf { abs(it) })
            val peak = if (name.startsWith("high")) GuideSounds.HIGH_PEAK_DB else GuideSounds.PEAK_DB
            assertEquals("$name at $rate", peak, 20 * log10(x.maxOf { abs(it) }), 0.01f)
            assertTrue("$name at $rate", abs(x.average()) < 0.002)
        }
    }

    private companion object {
        const val FRAME = 2_048
    }
}

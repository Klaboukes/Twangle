package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.strum.StrumChords
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The yardstick checked before anything is held against it: [SimulatedStrobe] on synthetic strings
 * whose fundamental is known, within 0.1 cent. A stiff string's partial k sits at `k·f·√(1 + B·k²)`
 * (Fletcher 1964), so its fundamental is `f·√(1 + B)` and its upper partials are sharp of whole
 * multiples of it: a strobe shows the fundamental alone, whatever the partials above it do.
 */
internal class SimulatedStrobeTest {

    private val mapper = NoteMapper()
    private val strings = Tunings.STANDARD.strings.map { mapper.frequencyOf(it) }

    private fun cents(hz: Double, noteHz: Float): Double = 1200 * log2(hz / noteHz)

    /** A stiff string [detuneCents] off its [noteHz], plucked at sample 0. */
    private fun stiffPluck(noteHz: Float, detuneCents: Double, b: Double, seconds: Float = 2.6f, gain: (Int) -> Double): FloatArray =
        StrumChords.stiffStrum(
            floatArrayOf((noteHz * 2.0.pow(detuneCents / 1200)).toFloat()), length = (seconds * RATE).toInt(), inharmonicity = doubleArrayOf(b),
            harmonicGain = { _, k -> gain(k) }, fromSeconds = 0.0,
        )

    /** Where the fundamental of [stiffPluck] is, in cents from the note (the frequency as the `Float` the signal was made from). */
    private fun fundamentalCents(noteHz: Float, detuneCents: Double, b: Double): Double =
        cents((noteHz * 2.0.pow(detuneCents / 1200)).toFloat() * sqrt(1 + b), noteHz)

    private fun assertStrobeShows(at: String, expected: Double, strobe: SimulatedStrobe) {
        // The whole note, the stretches the recordings are held over, and a short look.
        for ((from, to) in listOf(0.5f to 2.5f, 0.5f to 1f, 1f to 2f, 1.25f to 1.5f)) {
            assertEquals("$at, $from-$to s", expected, strobe.cents(from, to).toDouble(), WITHIN_CENTS)
        }
    }

    @Test
    fun `a stiff string a known amount off the note reads its fundamental within a tenth of a cent`() {
        // Every string of the standard tuning, at the edge-case tests' stiffness and three times
        // it, picked (partials at 1/k) and plucked with a finger (1/k²), each a different amount
        // off its note: from a hair to most of the way to the next note.
        for ((string, note) in strings.withIndex()) for (stiffer in listOf(1.0, 3.0)) for ((touch, gain) in TOUCHES) {
            val b = STIFFNESS[string] * stiffer
            val detune = DETUNES[(string + if (stiffer > 1.0) 3 else 0) % DETUNES.size] * if (touch == "picked") 1 else -1
            val strobe = SimulatedStrobe(stiffPluck(note, detune, b, gain = gain), RATE, note)
            assertStrobeShows("$touch ${Tunings.STANDARD.strings[string]} at B = $b, $detune cents off", fundamentalCents(note, detune, b), strobe)
        }
    }

    @Test
    fun `a 2nd partial louder than the fundamental does not move it`() {
        // A low string through a phone: its fundamental 10 dB under its 2nd partial and 7 under its
        // 3rd (TestSignals.WEAK_FUNDAMENTAL_HARMONICS, what the owner's low E, A and D look like),
        // and those partials sharp of twice and three times it. On the guitar's strings and on the
        // low range's (a 5-string bass's low B, the bass's E and A, the cello's C), where the
        // strobe's window grows to keep the 2nd partial out.
        val weak: (Int) -> Double = { k -> TestSignals.WEAK_FUNDAMENTAL_HARMONICS.getOrNull(k - 1)?.toDouble() ?: (1.0 / k) }
        for ((string, note) in strings.withIndex()) {
            val detune = DETUNES[(string + 2) % DETUNES.size]
            for (stiffer in listOf(1.0, 3.0)) {
                val b = STIFFNESS[string] * stiffer
                val strobe = SimulatedStrobe(stiffPluck(note, detune, b, gain = weak), RATE, note)
                assertStrobeShows("${Tunings.STANDARD.strings[string]} with a weak fundamental at B = $b, $detune cents off", fundamentalCents(note, detune, b), strobe)
            }
        }
        for ((index, note) in LOW_RANGE.withIndex()) {
            val detune = -DETUNES[index % DETUNES.size]
            val b = STIFFNESS[0]
            val strobe = SimulatedStrobe(stiffPluck(note, detune, b, gain = weak), RATE, note)
            assertStrobeShows("$note Hz with a weak fundamental, $detune cents off", fundamentalCents(note, detune, b), strobe)
        }
    }

    @Test
    fun `the pluck's place in the recording and the recording's rate change nothing`() {
        // A take starts some time before its pluck, and the times asked count from the pluck.
        val note = strings[0]
        val b = STIFFNESS[0]
        for (rate in listOf(44_100, 48_000)) {
            val pluck = StrumChords.stiffStrum(floatArrayOf((note * 2.0.pow(6.2 / 1200)).toFloat()), length = 3 * rate, inharmonicity = doubleArrayOf(b), fromSeconds = 0.0, sampleRate = rate)
            val before = (0.73f * rate).toInt()
            val take = FloatArray(before) + pluck
            val strobe = SimulatedStrobe(take, rate, note, originSample = before)
            assertStrobeShows("the low E at $rate Hz, plucked 0.73 s in", fundamentalCents(note, 6.2, b), strobe)
            assertEquals("the take's end, seconds after the pluck", 3f, strobe.endSeconds, 0.011f)
            assertTrue("before the take there is no reading", strobe.cents(-1f, 1f).isNaN())
            assertTrue("past the take there is no reading", strobe.cents(1f, 3.2f).isNaN())
        }
    }

    @Test
    fun `the level is the fundamental's own`() {
        // A steady note whose fundamental is at −26 dBFS under a 2nd partial 10 dB louder.
        val note = strings[3]
        val signal = FloatArray(RATE) { n ->
            val t = n.toDouble() / RATE
            (0.05 * sin(2 * PI * note * t) + 0.158 * sin(2 * PI * 2 * note * t + 1)).toFloat()
        }
        val strobe = SimulatedStrobe(signal, RATE, note)
        assertEquals(-26.0f, strobe.levelDbfs(0.5f), 0.1f)
    }

    @Test
    fun `two fundamentals beating read their power-weighted mean`() {
        // A real string's fundamental is often two lines a hertz or less apart (its two planes of
        // vibration, or the guitar's body ringing with it), so its level swells and fades. Two
        // steady lines 1 Hz apart, the upper at half, at nine tenths and at eleven tenths of the
        // lower, each under a 2nd partial louder than itself, over whole beats: the centre of
        // weight of their powers. At nine tenths the level falls 26 dB every second, and there the
        // pattern swings half a turn: unweighted, the figure is the stronger line alone, 1 to 9
        // cents from this one. Measured within 0.05 cent with the lines within a hertz or so of the
        // note, as a string being tuned is; the strobe's window, centred on the note, weighs the
        // nearer line a little more, 0.16 cent's worth with both 31 cents off.
        for ((string, note) in strings.withIndex()) for (ratio in listOf(0.5, 0.9, 1.1)) {
            val lower = note * 2.0.pow(NEAR_DETUNES[string] / 1200)
            val upper = lower + 1.0
            val signal = FloatArray((3.2f * RATE).toInt()) { n ->
                val t = n.toDouble() / RATE
                (0.2 * sin(2 * PI * lower * t) + 0.2 * ratio * sin(2 * PI * upper * t + 0.7) +
                    0.3 * sin(2 * PI * 2.001 * lower * t) + 0.3 * sin(2 * PI * 2.001 * upper * t)).toFloat()
            }
            val mean = (lower + ratio * ratio * upper) / (1 + ratio * ratio)
            val strobe = SimulatedStrobe(signal, RATE, note)
            val at = "${Tunings.STANDARD.strings[string]}, two lines 1 Hz apart, the upper at $ratio"
            assertEquals("$at, 1-3 s", cents(mean, note), strobe.cents(1f, 3f).toDouble(), WITHIN_CENTS)
            assertEquals("$at, 0.5-1.5 s", cents(mean, note), strobe.cents(0.5f, 1.5f).toDouble(), WITHIN_CENTS)
        }
    }

    @Test
    fun `a fundamental that fades into a dip and comes back reads where it is strong`() {
        // What the owner's G string does (2026-12-05): two lines 1 Hz apart, the stronger dying
        // faster, so 1.7 s after the pluck they are equal and cancel, over a room's noise 50 dB
        // under the pluck. Unweighted, the pattern's swing through the dip counts as much as its
        // turn at full strength: -0.6 cents from 1 to 3 s here, where the signal's own mean
        // frequency, each moment weighed by its power, is -3.2. That truth is worked out below from
        // the two lines. The stretch's edges are soft (each window reaches 85 ms back) and the
        // stronger line loses a fifth of its power in half a window, so it is known to 0.3 cent.
        val note = strings[3]
        val lower = note * 2.0.pow(-4.9 / 1200)
        val upper = lower + 1.0
        val length = (3.2f * RATE).toInt()
        val noise = TestSignals.noise(length, rms = 0.0005f, seed = 3L)
        fun lowerLevel(t: Double) = 0.2 * exp(-t / 0.35)
        fun upperLevel(t: Double) = 0.2 * exp(-1.7 / 0.35) * exp(-(t - 1.7) / 1.5)
        val signal = FloatArray(length) { n ->
            val t = n.toDouble() / RATE
            (lowerLevel(t) * sin(2 * PI * lower * t) + upperLevel(t) * sin(2 * PI * upper * t) + noise[n]).toFloat()
        }
        val strobe = SimulatedStrobe(signal, RATE, note)
        for ((from, to) in listOf(1f to 3f, 1f to 2f, 2f to 3f)) {
            // The mean frequency of a(t)·e^{iωa·t} + b(t)·e^{iωb·t}, each moment weighed by its
            // power |a·e^{iωa·t} + b·e^{iωb·t}|², over the stretch moved back by half a window.
            var power = 0.0
            var weighted = 0.0
            var t = from - WINDOW_SECONDS / 2
            while (t < to - WINDOW_SECONDS / 2) {
                val a = lowerLevel(t)
                val b = upperLevel(t)
                val cross = a * b * cos(2 * PI * (upper - lower) * t)
                power += a * a + b * b + 2 * cross
                weighted += a * a * lower + b * b * upper + cross * (lower + upper)
                t += 1.0 / RATE
            }
            assertEquals("$from-$to s", cents(weighted / power, note), strobe.cents(from, to).toDouble(), 0.3)
        }
        assertTrue("unweighted, the dip's swing moves the figure", abs(strobe.cents(1f, 3f, weighted = false) - strobe.cents(1f, 3f)) > 1f)
    }

    private companion object {
        const val RATE = TestSignals.SAMPLE_RATE
        const val WITHIN_CENTS = 0.1
        const val WINDOW_SECONDS = 4096.0 / RATE

        /** Inharmonicity B of the standard tuning's strings, low E to high E, as `EdgeCaseTest` and the strum tests assume. */
        val STIFFNESS = doubleArrayOf(1.5e-4, 1e-4, 6e-5, 4e-5, 3e-5, 2e-5)

        val DETUNES = doubleArrayOf(0.3, -7.3, 12.5, -1.1, 31.0, 4.6, -22.0)

        /** How far each string's lower line is from its note where two beat: a string nearly in tune. */
        val NEAR_DETUNES = doubleArrayOf(0.3, -7.3, 4.6, -1.1, 2.0, -3.0)

        val TOUCHES: List<Pair<String, (Int) -> Double>> = listOf("picked" to { k -> 1.0 / k }, "finger-plucked" to { k -> 1.0 / (k * k) })

        /** The low range's own strings: a 5-string bass's low B, the bass's E and A, the cello's C. */
        val LOW_RANGE = listOf(30.87f, 41.2f, 55f, 65.41f)
    }
}

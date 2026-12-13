package io.github.klaboukes.twangle.core.dsp.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The sound guide's stand-in sounds (Phase 94): round 2's pair C and its bell, as `scripts/guide-sounds.py` makes them.
 * Their lengths, the pitch of each blip and the bell, up for sharp and down for flat, the step narrowing as the string
 * nears (Phase 98), no clicks at the ends, the peak, no DC, and no note of the far step or the bell on an open string's
 * pitch.
 */
class GuideSoundsTest {

    @Test
    fun `pair C is two 60 ms blips 85 ms apart, 145 ms in all, at any rate`() {
        for (rate in RATES) {
            for (level in 0 until GuideSounds.STEP_LEVELS) {
                for (sound in listOf(GuideSounds.sharp(rate, level), GuideSounds.flat(rate, level))) {
                    assertEquals(samples(0.085f, rate) + samples(0.06f, rate), sound.size)
                }
            }
            for (sound in listOf(GuideSounds.sharp(rate), GuideSounds.flat(rate))) {
                assertEquals(samples(0.085f, rate) + samples(0.06f, rate), sound.size)
                assertEquals(0.145, sound.size.toDouble() / rate, 1.0 / rate)
            }
        }
    }

    @Test
    fun `the bell is as long as the player picked`() {
        for (seconds in listOf(0.3f, 1f, 2f)) {
            assertEquals(samples(seconds, RATE), GuideSounds.inTune(seconds, RATE).size)
        }
    }

    @Test
    fun `sharp steps up from F sharp 5 to A sharp 5, flat steps down`() {
        val sharp = GuideSounds.sharp(RATE)
        assertPitch(GuideSounds.FS5_HZ, firstBlip(sharp), "sharp's first blip")
        assertPitch(GuideSounds.AS5_HZ, secondBlip(sharp), "sharp's second blip")
        val flat = GuideSounds.flat(RATE)
        assertPitch(GuideSounds.AS5_HZ, firstBlip(flat), "flat's first blip")
        assertPitch(GuideSounds.FS5_HZ, secondBlip(flat), "flat's second blip")
    }

    @Test
    fun `the step narrows from a major third far off to a semitone near, the lower blip staying on F sharp 5`() {
        // Far off (level 0): F♯5 and A♯5. Half way (level 3): 250 cents, between G♯5 and A5. Near (the last): G5.
        val near = GuideSounds.STEP_LEVELS - 1
        val middle = near / 2
        val expectedUpper = mapOf(0 to GuideSounds.AS5_HZ, middle to GuideSounds.FS5_HZ * 1.155353f, near to 783.99f)
        for ((level, upper) in expectedUpper) {
            val sharp = GuideSounds.sharp(RATE, level)
            assertPitch(GuideSounds.FS5_HZ, firstBlip(sharp), "level $level, sharp's first blip")
            assertPitch(upper, secondBlip(sharp), "level $level, sharp's second blip")
            val flat = GuideSounds.flat(RATE, level)
            assertPitch(upper, firstBlip(flat), "level $level, flat's first blip")
            assertPitch(GuideSounds.FS5_HZ, secondBlip(flat), "level $level, flat's second blip")
        }
    }

    @Test
    fun `the step's width goes evenly from 400 to 100 cents, and closeness picks the nearest level`() {
        assertEquals(400f, GuideSounds.stepCents(0), 0.001f)
        assertEquals(100f, GuideSounds.stepCents(GuideSounds.STEP_LEVELS - 1), 0.001f)
        for (level in 1 until GuideSounds.STEP_LEVELS) {
            assertEquals(300f / (GuideSounds.STEP_LEVELS - 1), GuideSounds.stepCents(level - 1) - GuideSounds.stepCents(level), 0.001f)
        }
        assertEquals(0, GuideSounds.stepLevel(0f))
        assertEquals(GuideSounds.STEP_LEVELS - 1, GuideSounds.stepLevel(1f))
        assertEquals(3, GuideSounds.stepLevel(0.5f))
        assertEquals("further than far", 0, GuideSounds.stepLevel(-0.5f))
        assertEquals("nearer than near", GuideSounds.STEP_LEVELS - 1, GuideSounds.stepLevel(2f))
        assertEquals("no reading", 0, GuideSounds.stepLevel(Float.NaN))
        // Through the guide's closeness: 30 cents off or more is the widest step, the in-tune edge (2 cents) the narrowest.
        assertEquals(0, GuideSounds.stepLevel(VibrationGuide.closeness(-45f)))
        assertEquals(0, GuideSounds.stepLevel(VibrationGuide.closeness(30f)))
        assertEquals(3, GuideSounds.stepLevel(VibrationGuide.closeness(16f)))
        assertEquals(GuideSounds.STEP_LEVELS - 1, GuideSounds.stepLevel(VibrationGuide.closeness(-2f)))
    }

    @Test
    fun `the bell rings on C5 at every length`() {
        for (seconds in listOf(0.3f, 1f, 2f)) {
            val bell = GuideSounds.inTune(seconds, RATE)
            assertPitch(GuideSounds.C5_HZ, bell.copyOfRange(0, samples(0.25f, RATE)), "the $seconds s bell")
        }
    }

    @Test
    fun `each pulse has its sound`() {
        assertTrue(GuideSounds.of(GuidePulse.LOOSEN, RATE).contentEquals(GuideSounds.sharp(RATE)))
        assertTrue(GuideSounds.of(GuidePulse.TIGHTEN, RATE).contentEquals(GuideSounds.flat(RATE)))
        assertTrue(GuideSounds.of(GuidePulse.LOOSEN, RATE, level = 4).contentEquals(GuideSounds.sharp(RATE, 4)))
        assertTrue(GuideSounds.of(GuidePulse.TIGHTEN, RATE, level = 4).contentEquals(GuideSounds.flat(RATE, 4)))
        assertTrue(GuideSounds.of(GuidePulse.IN_TUNE, RATE, 1f).contentEquals(GuideSounds.inTune(1f, RATE)))
        assertEquals(0, GuideSounds.of(GuidePulse.NONE, RATE).size)
    }

    @Test
    fun `every sound starts and ends on 0 with no jump, so nothing clicks`() {
        for ((name, x) in allSounds()) {
            assertEquals("$name's first sample", 0f, x.first())
            assertEquals("$name's last sample", 0f, x.last())
            // The script's check: the step off 0 at either end is a hair, not a jump.
            val edge = maxOf(abs(x[1] - x[0]), abs(x[x.size - 1] - x[x.size - 2]))
            assertTrue("$name: a jump of $edge at an end", edge < 0.002f)
        }
    }

    @Test
    fun `every sound peaks at -12 dBFS and has no DC`() {
        for ((name, x) in allSounds()) {
            val peak = x.maxOf { abs(it) }
            assertEquals("$name's peak", GuideSounds.PEAK_DB, 20f * log10(peak), 0.05f)
            val dc = x.sum() / x.size
            assertTrue("$name: DC $dc", abs(dc) < 0.001f)
        }
    }

    @Test
    fun `no note of the far step or the bell sits on an open string's pitch`() {
        // E2 A2 D3 G3 B3 E4 and their octaves: these notes are at least half a semitone from one. (The narrower steps'
        // upper blips pass A5 and end on G5: 60 ms each, set aside by the tuner like every guide sound.)
        val strings = listOf(82.41f, 110f, 146.83f, 196f, 246.94f, 329.63f)
        for (note in listOf(GuideSounds.FS5_HZ, GuideSounds.AS5_HZ, GuideSounds.C5_HZ)) {
            val nearest = strings.flatMap { s -> (0..5).map { s * (1 shl it) } }.minOf { abs(1200f * log2(note / it)) }
            assertTrue("$note Hz is $nearest cents from an open string", nearest >= 50f)
        }
    }

    private fun allSounds(): List<Pair<String, FloatArray>> = RATES.flatMap { rate ->
        listOf(
            "sharp at $rate Hz" to GuideSounds.sharp(rate),
            "flat at $rate Hz" to GuideSounds.flat(rate),
            "near sharp at $rate Hz" to GuideSounds.sharp(rate, GuideSounds.STEP_LEVELS - 1),
            "near flat at $rate Hz" to GuideSounds.flat(rate, GuideSounds.STEP_LEVELS - 1),
            "middle sharp at $rate Hz" to GuideSounds.sharp(rate, 3),
            "short bell at $rate Hz" to GuideSounds.inTune(0.3f, rate),
            "1 s bell at $rate Hz" to GuideSounds.inTune(1f, rate),
            "2 s bell at $rate Hz" to GuideSounds.inTune(2f, rate),
        )
    }

    private fun firstBlip(x: FloatArray) = x.copyOfRange(0, samples(GuideSounds.BLIP_SECONDS, RATE))

    private fun secondBlip(x: FloatArray) = x.copyOfRange(samples(GuideSounds.STEP_SECONDS, RATE), x.size)

    /**
     * The strongest frequency in [x] between 300 and 1,500 Hz, by the magnitude of its discrete-time Fourier transform
     * (Goertzel's sum at each candidate, 0.25 Hz apart): one dominant partial's peak sits at its frequency.
     */
    private fun strongestHz(x: FloatArray): Float {
        var best = 0f
        var bestPower = -1.0
        var f = 300f
        while (f <= 1500f) {
            var re = 0.0
            var im = 0.0
            val w = 2 * PI * f / RATE
            for (i in x.indices) {
                re += x[i] * cos(w * i)
                im -= x[i] * sin(w * i)
            }
            val power = re * re + im * im
            if (power > bestPower) {
                bestPower = power
                best = f
            }
            f += 0.25f
        }
        return best
    }

    /** [x]'s pitch within 5 cents of [expectedHz]. */
    private fun assertPitch(expectedHz: Float, x: FloatArray, what: String) {
        val heard = strongestHz(x)
        val cents = 1200f * log2(heard / expectedHz)
        assertTrue("$what: $heard Hz, $cents cents from $expectedHz", abs(cents) < 5f)
    }

    private fun samples(seconds: Float, rate: Int) = (seconds.toDouble() * rate).roundToInt()

    private companion object {
        const val RATE = 48_000
        val RATES = listOf(22_050, 44_100, 48_000)
    }
}

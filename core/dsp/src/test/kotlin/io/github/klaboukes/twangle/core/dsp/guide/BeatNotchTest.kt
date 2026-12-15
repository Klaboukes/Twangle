package io.github.klaboukes.twangle.core.dsp.guide

import io.github.klaboukes.twangle.core.dsp.allocatedBytes
import io.github.klaboukes.twangle.core.dsp.pitch.PitchChain
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.recordings.RealPlucks
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow

/** The sound guide's beats taken out of what the tuner hears ([BeatNotch]), and the string left as it was. */
class BeatNotchTest {
    private val rate = 48_000
    private val strings = floatArrayOf(41.2f, 82.407f, 110f, 146.83f, 196f, 246.94f, 329.63f)

    private fun notched(x: FloatArray, target: Float, sampleRate: Int = rate): FloatArray = x.copyOf().also { y ->
        val notch = BeatNotch(sampleRate).apply { tuneTo(target) }
        var at = 0
        while (at < y.size) {
            val n = minOf(1_024, y.size - at)
            notch.process(y, at, n)
            at += n
        }
    }

    private fun db(x: FloatArray) = 20 * log10(TestSignals.rms(x) + 1e-12)

    private fun readings(x: FloatArray, sampleRate: Int = rate): List<Float> {
        val chain = PitchChain(sampleRate)
        val out = ArrayList<Float>()
        var at = 0
        while (at < x.size) {
            at += chain.push(x, at, x.size - at)
            if (chain.analyse()) out += chain.pitch.frequencyHz
        }
        return out
    }

    @Test
    fun `a beat as it swells and dies goes down by 13 dB and more on a guitar`() {
        for (string in strings) for (level in listOf(0, GuideSounds.BEAT_LEVELS - 1)) {
            for (beat in listOf(GuideSounds.low(string, rate, level), GuideSounds.high(string, rate, level))) {
                val x = beat + FloatArray(rate / 4)
                val less = db(x) - db(notched(x, string))
                assertTrue("$string Hz, level $level: $less dB less", less > if (string < 60) 8 else 13)
            }
        }
    }

    /**
     * The room's echo of the beats as the tuner listens again, 0.1 s after one, 30 dB under it. Without the notches a
     * string reads an octave and a fifth low in it at times: the beat, 3⅓ times its pitch, and the string repeat together
     * at a third of it. (A string as faint as the echo still does now and then, with them too; never near its note, and
     * the tuner's smoothing leaves such a jump out: `SoundGuideTunerTest`, *an echo of the beat never…*.)
     */
    @Test
    fun `a string reads the same over the beats' echo`() {
        var without = 0
        for (string in strings.filter { it > 60 }) for (off in floatArrayOf(-30f, -5f, 12f)) {
            val hz = string * 2f.pow(off / 1200f)
            val x = TestSignals.sawtooth(hz, length = rate * 3, amplitude = 0.1f)
            var at = rate
            while (at < x.size - rate / 2) {
                for ((i, v) in GuideSounds.low(string, rate).withIndex()) x[at + i] += 0.032f * v
                at += (0.6f * rate).toInt()
            }
            fun far(y: FloatArray) = readings(y).drop(50).count { it <= 0f || abs(1200f * log2(it / hz)) > 1f }
            without += far(x)
            assertEquals("$string at $off cents: readings over a cent off", 0, far(notched(x, string)))
        }
        assertTrue("without the notches $without", without > 20)
    }

    /** Accuracy first: with the notches in, the real recordings read as without. */
    @Test
    fun `the real plucks read as they did`() {
        var off = 0
        var frames = 0
        for (pluck in RealPlucks.all) {
            val target = NoteMapper().frequencyOf(pluck.string)
            val plain = readings(pluck.samples, pluck.sampleRate)
            val notched = readings(notched(pluck.samples, target, pluck.sampleRate), pluck.sampleRate)
            val moved = plain.zip(notched).filter { (a, b) -> a > 0f && b > 0f }.map { (a, b) -> 1200f * log2(b / a) }.sorted()
            // With a TV on the low partials lean on the room, so their balance shows a little more.
            assertEquals("${pluck.name}: the pluck's reading", 0f, moved[moved.size / 2], if ("noisy" in pluck.name) 0.3f else 0.1f)
            for (i in plain.indices) {
                if (plain[i] <= 0f || notched[i] <= 0f) continue
                frames++
                if (abs(1200f * log2(notched[i] / plain[i])) > 0.5f) off++
            }
        }
        println("The beats' notches on the real plucks: $off of $frames frames over half a cent otherwise")
        assertTrue("$off of $frames", off <= frames / 30)
    }

    @Test
    fun `off it changes nothing, and it allocates nothing`() {
        val x = TestSignals.sawtooth(110f, length = 4_096)
        assertTrue(x.contentEquals(notched(x, Float.NaN)))
        val notch = BeatNotch(rate)
        notch.tuneTo(110f)
        assertEquals(0L, allocatedBytes { repeat(50) { notch.process(x, 0, 1_024) } })
    }
}

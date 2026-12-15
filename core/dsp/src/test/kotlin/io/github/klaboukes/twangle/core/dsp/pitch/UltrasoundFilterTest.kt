package io.github.klaboukes.twangle.core.dsp.pitch

import io.github.klaboukes.twangle.core.dsp.allocatedBytes
import io.github.klaboukes.twangle.core.dsp.recordings.RealPlucks
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.log2

class UltrasoundFilterTest {
    private val rate = 48_000

    /** The Xiaomi's proximity sensor as its microphone hears it: a comb 187.5 Hz apart from 20.6 to 22.5 kHz. */
    private fun sensor(length: Int, rms: Float = 0.007f): FloatArray {
        val out = FloatArray(length)
        for (k in 0..10) {
            val tone = TestSignals.sine(20_625f + 187.5f * k, length = length, amplitude = 1f, phase = 1.7 * k * k)
            for (i in out.indices) out[i] += tone[i]
        }
        val scale = rms / TestSignals.rms(out).toFloat()
        return FloatArray(length) { out[it] * scale }
    }

    private fun filtered(x: FloatArray, sampleRate: Int = rate): FloatArray =
        x.copyOf().also { y ->
            val filter = UltrasoundFilter(sampleRate)
            var at = 0
            while (at < y.size) {
                val n = minOf(1024, y.size - at)
                filter.process(y, at, n)
                at += n
            }
        }

    private fun db(x: FloatArray) = 20 * log10(TestSignals.rms(x.copyOfRange(x.size / 2, x.size)) + 1e-12)

    @Test
    fun `an instrument's range passes, ultrasound doesn't`() {
        for (hz in floatArrayOf(31f, 82.4f, 440f, 1_500f, 5_000f)) {
            val tone = TestSignals.sine(hz, length = rate)
            assertEquals("$hz Hz", db(tone), db(filtered(tone)), 0.05)
        }
        assertTrue("${db(filtered(sensor(rate)))} dBFS", db(filtered(sensor(rate))) < -95)
    }

    @Test
    fun `a low E in a quiet room is no longer near the room with the sensor on`() {
        fun last(filter: Boolean): PitchChain {
            val room = TestSignals.noise(rate * 4, rms = 0.0005f)
            val note = TestSignals.sawtooth(82.407f, length = rate * 2, amplitude = 0.027f)
            val sound = FloatArray(rate * 4) { room[it] + if (it >= rate * 2) note[it - rate * 2] else 0f }
            val ultra = sensor(sound.size)
            for (i in sound.indices) sound[i] += ultra[i]
            val chain = PitchChain(rate)
            val x = if (filter) filtered(sound) else sound
            var at = 0
            while (at < x.size) {
                at += chain.push(x, at, x.size - at)
                chain.analyse()
            }
            return chain
        }
        val before = last(filter = false)
        assertTrue("the room as it was heard: ${before.noiseFloorDbfs}, the note ${before.snrDb} dB over it", before.noiseFloorDbfs > -45 && before.snrDb < 8)
        val now = last(filter = true)
        assertTrue("the room ${now.noiseFloorDbfs}, the note ${now.snrDb} dB over it", now.noiseFloorDbfs < -60 && now.snrDb > 20)
        assertEquals(0f, 1200f * log2(now.pitch.frequencyHz / 82.407f), 0.5f)
    }

    /** The accuracy first: on the real recordings the reading stays the same, frame by frame. */
    @Test
    fun `the real plucks read as they did`() {
        var worst = 0f
        var changed = 0
        var frames = 0
        for (pluck in RealPlucks.all) {
            val plain = readings(pluck.samples, pluck.sampleRate)
            val filtered = readings(filtered(pluck.samples, pluck.sampleRate), pluck.sampleRate)
            assertEquals(plain.size, filtered.size)
            for (i in plain.indices) {
                if (plain[i] <= 0f && filtered[i] <= 0f) continue
                frames++
                if (plain[i] <= 0f || filtered[i] <= 0f) {
                    changed++
                    continue
                }
                val off = abs(1200f * log2(filtered[i] / plain[i]))
                if (off > 50f) changed++ else worst = maxOf(worst, off)
                if (off > 0.5f) changed++
            }
        }
        println("The ultrasound filter on the real plucks: $frames frames, the furthest $worst cents apart, $changed read otherwise (over half a cent, or a pitch in one only)")
        assertTrue("$changed of $frames", changed <= frames / 50)
    }

    private fun readings(x: FloatArray, sampleRate: Int): List<Float> {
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
    fun `a slow microphone is left alone, a bad sample doesn't stay, and nothing is allocated`() {
        val voice = TestSignals.sine(440f, length = 4_096)
        assertArrayEquals(voice, filtered(voice, sampleRate = 16_000), 0f)
        val bad = TestSignals.sine(440f, length = rate).also { it[100] = Float.NaN }
        assertTrue(filtered(bad).all { it.isFinite() })
        val filter = UltrasoundFilter(rate)
        val chunk = FloatArray(1024)
        filter.process(chunk, 0, chunk.size)
        assertEquals(0L, allocatedBytes { repeat(100) { filter.process(chunk, 0, chunk.size) } })
    }
}

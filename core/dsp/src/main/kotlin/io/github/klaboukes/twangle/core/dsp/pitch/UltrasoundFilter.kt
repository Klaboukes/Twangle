package io.github.klaboukes.twangle.core.dsp.pitch

import io.github.klaboukes.twangle.core.dsp.buffer.SampleFilter
import kotlin.math.PI
import kotlin.math.cos

/**
 * Takes what no one hears out of the microphone's sound, before anything listens to it.
 *
 * Some phones have no real proximity sensor: they play ultrasound from the speaker and listen for its echo. The Xiaomi 12X
 * does so for as long as an app asks for the sensor, and TalkBack asks for it all the time (covering it silences its
 * speech). Its microphone then carries a comb from 20 to 24 kHz at −43 dBFS in all, 20 dB over a quiet room's −65: the
 * signal gate stood open, a low E at −36 dBFS rose 4 dB out of "the room", and the tuner said "Too noisy, move the phone
 * closer" in silence (the owner's guitar check, 2026-12-15).
 *
 * A 4th-order Butterworth low-pass at [CUTOFF_HZ] ([LowPassSection]s, R. Bristow-Johnson's "Audio EQ Cookbook") running on
 * over the whole stream: flat where an instrument's partials are (−0.02 dB at 5 kHz), −55 dB at 20 kHz at 48 kHz. It moves
 * every partial of a steady note by a fixed phase, so its period, the pitch, stays what it was. Below [MIN_SAMPLE_RATE]
 * the microphone can't carry ultrasound and nothing is changed. Allocates nothing; a sample that is no number counts as 0,
 * so it can't stay in the filter.
 */
class UltrasoundFilter(sampleRate: Int) : SampleFilter {
    private val first: LowPassSection?
    private val second: LowPassSection?

    init {
        val needed = sampleRate >= MIN_SAMPLE_RATE
        first = if (needed) LowPassSection(sampleRate, CUTOFF_HZ, q = 1.0 / (2 * cos(PI / 8))) else null
        second = if (needed) LowPassSection(sampleRate, CUTOFF_HZ, q = 1.0 / (2 * cos(3 * PI / 8))) else null
    }

    override fun process(samples: FloatArray, offset: Int, length: Int) {
        val a = first ?: return
        val b = second ?: return
        for (i in offset until offset + length) {
            val x = samples[i]
            samples[i] = b.next(a.next(if (x.isFinite()) x.toDouble() else 0.0)).toFloat()
        }
    }

    override fun reset() {
        first?.reset()
        second?.reset()
    }

    companion object {
        /** Well over what the tuner, the strum check and the tempo detector use, well under the ultrasound. */
        const val CUTOFF_HZ = 10_000f

        /** From here up a microphone can carry sound over 16 kHz. */
        const val MIN_SAMPLE_RATE = 32_000
    }
}

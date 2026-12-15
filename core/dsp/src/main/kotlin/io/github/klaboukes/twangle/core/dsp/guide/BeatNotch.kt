package io.github.klaboukes.twangle.core.dsp.guide

import io.github.klaboukes.twangle.core.dsp.buffer.SampleFilter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Takes the sound guide's own beats out of what the tuner hears (the owner, 2026-12-15: "is it possible to use a specific
 * frequency for the feedback sound that the microphone can ignore?"). Twangle knows the tones it plays ([GuideSounds]:
 * the low beat, the high one an octave up and that one's octave), so a narrow notch at each leaves them out and the
 * string around them alone: they lie between the string's partials, a third of its pitch from the nearest.
 *
 * A beat swells and dies too quickly for a narrow notch to take it out whole, so the tuner still sets the frames with a
 * beat in them aside; the notches take out the echo it leaves in the room, under which a fading string would be lost.
 *
 * Three notch biquads (R. Bristow-Johnson's "Audio EQ Cookbook") in a row, running on over the stream. A notch moves the
 * partials' phases by a fixed amount, not their period, so the pitch stays what it was (`BeatNotchTest`, on the real
 * recordings too). [tuneTo] another string changes the tones; NaN takes the notches out. Allocates nothing.
 */
class BeatNotch(private val sampleRate: Int) : SampleFilter {
    private val notches = Array(3) { Notch() }
    private var targetHz = Float.NaN

    /** The pitch the string is tuned to, whose beats are left out; NaN for none. */
    fun tuneTo(targetHz: Float) {
        if (targetHz == this.targetHz || (targetHz.isNaN() && this.targetHz.isNaN())) return
        this.targetHz = targetHz
        if (targetHz.isNaN()) return
        val low = GuideSounds.lowHz(targetHz)
        val width = (targetHz * WIDTH_OF_PITCH).coerceAtMost(WIDEST_HZ)
        for (i in notches.indices) notches[i].set((low * (1 shl i)).toDouble(), width.toDouble(), sampleRate)
    }

    override fun process(samples: FloatArray, offset: Int, length: Int) {
        if (targetHz.isNaN()) return
        for (notch in notches) if (notch.on) for (i in offset until offset + length) samples[i] = notch.next(samples[i])
    }

    override fun reset() {
        for (notch in notches) notch.reset()
    }

    /** One notch, transposed direct form II (the Cookbook's, normalised by a0). */
    private class Notch {
        var on = false
            private set
        private var b0 = 1.0
        private var b1 = 0.0
        private var a2 = 0.0
        private var z1 = 0.0
        private var z2 = 0.0

        fun set(hz: Double, widthHz: Double, sampleRate: Int) {
            on = hz < 0.45 * sampleRate
            if (!on) return
            val w0 = 2 * PI * hz / sampleRate
            val alpha = sin(w0) * widthHz / (2 * hz)
            b0 = 1 / (1 + alpha)
            b1 = -2 * cos(w0) * b0
            a2 = (1 - alpha) * b0
            reset()
        }

        fun next(sample: Float): Float {
            val x = if (sample.isFinite()) sample.toDouble() else 0.0
            val y = b0 * x + z1
            z1 = b1 * x - b1 * y + z2
            z2 = b0 * x - a2 * y
            return y.toFloat()
        }

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }
    }

    companion object {
        /**
         * A notch's width as a share of the string's pitch, and the widest it gets. Wider takes more of a beat out and
         * more of the string's partials beside it: measured at 0.25 to 0.45 and 40 to 120 Hz, this takes 14 to 16 dB out
         * of a whole beat on a guitar and leaves the real plucks' readings as they were.
         */
        const val WIDTH_OF_PITCH = 0.35f
        const val WIDEST_HZ = 40f
    }
}

package io.github.klaboukes.twangle.core.dsp.recordings

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A strobe tuner's view of a recording: the yardstick the tuner's reading is held against
 * (docs/architecture/signal-pipeline.md, *Edge cases*, **Against a strobe tuner**). A strobe tuner
 * set to a note shows a pattern that turns at the difference between the string's fundamental and
 * that note, and stands still when they agree; a player tunes until it does.
 *
 * Simulated: the recording is multiplied by a pointer turning at [noteHz] and summed under a Hann
 * window, every 10 ms. The window is the tuner's own 85 ms, or seven periods of the note where
 * that is longer (below 82 Hz), so the 2nd partial lies 7 bins or more away, 60 dB down. The sum's
 * angle is the pattern's position, its length how strongly the pattern shows. Windows end at the
 * times asked, as the tuner's frames do.
 *
 * Where the pattern is over a stretch of time ([cents]) is its turn per step, each step weighed by
 * the fundamental's strength there (the product of the two sums' lengths, its power): the
 * power-weighted mean frequency, which is the centre of weight of the fundamental's line or lines
 * in the spectrum of that stretch (the pulse-pair estimate of a mean Doppler shift: Rummler 1968;
 * Zrnić 1977). A steady partial reads to a few hundredths of a cent, and two close ones (a real
 * string's fundamental is often two, a hertz or less apart, beating) read their power-weighted
 * mean. Unweighted, the pattern's whole turn from the stretch's start to its end, the figure is
 * wrong on a beating fundamental: where the two lines cancel, the pattern all but fades and swings
 * up to half a turn, and that swing counts as much as the turn at full strength (found on the
 * owner's G string, 2026-12-05: up to 2 cents over two seconds). An eye on a strobe does not count
 * a pattern it cannot see.
 *
 * A measuring tool for tests and reports, never part of the tuner: it knows the note beforehand
 * and looks at whole seconds at once.
 */
class SimulatedStrobe(
    samples: FloatArray,
    private val sampleRate: Int,
    /** The note the strobe is set to. */
    private val noteHz: Float,
    /** The sample the times asked count from: the pluck's onset. */
    originSample: Int = 0,
) {
    private val step = sampleRate / STEPS_PER_SECOND

    /** The step whose window is the first to lie wholly inside the recording; steps count from the origin. */
    private val firstStep: Int

    // The pointer's sum for the window ending at originSample + (firstStep + i) · step.
    private val re: DoubleArray
    private val im: DoubleArray

    /** Hann's sum, to turn a pointer's length into the partial's amplitude. */
    private val windowSum: Double

    init {
        require(sampleRate % STEPS_PER_SECOND == 0) { "a step of 10 ms must be a whole number of samples, the rate was $sampleRate" }
        require(noteHz > 0f && noteHz < sampleRate / 2f) { "the note must be under half the sample rate, was $noteHz Hz" }
        val window = maxOf((TUNER_WINDOW_SECONDS * sampleRate).roundToInt(), ceil(MIN_PERIODS * sampleRate / noteHz).toInt())
        firstStep = ceil((window - originSample) / step.toDouble()).toInt()
        val count = if (originSample + firstStep * step > samples.size) 0 else (samples.size - originSample - firstStep * step) / step + 1
        val omega = 2 * PI * noteHz / sampleRate
        val hann = DoubleArray(window) { 0.5 - 0.5 * cos(2 * PI * it / (window - 1)) }
        windowSum = hann.sum()
        re = DoubleArray(count)
        im = DoubleArray(count)
        for (i in 0 until count) {
            val start = originSample + (firstStep + i) * step - window
            var sumRe = 0.0
            var sumIm = 0.0
            for (j in 0 until window) {
                val n = start + j
                val v = hann[j] * samples[n]
                sumRe += v * cos(omega * n)
                sumIm -= v * sin(omega * n)
            }
            re[i] = sumRe
            im[i] = sumIm
        }
    }

    private fun indexAt(seconds: Float): Int = (seconds * STEPS_PER_SECOND).roundToInt() - firstStep

    /** The first moment (seconds after the origin) the strobe has a window for. */
    val startSeconds: Float get() = firstStep / STEPS_PER_SECOND.toFloat()

    /** The last moment (seconds after the origin) the recording reaches. */
    val endSeconds: Float get() = (firstStep + re.size - 1) / STEPS_PER_SECOND.toFloat()

    /**
     * Where the strobe shows the string from [from] to [to] seconds after the origin, in cents from
     * the note: the fundamental's mean frequency over that stretch, each 10 ms weighed by the
     * fundamental's power there. With [weighted] false, the pattern's whole turn from [from] to
     * [to] instead, every moment counting alike (see the class: wrong where the fundamental
     * beats; kept to show by how much). NaN outside the recording.
     */
    fun cents(from: Float, to: Float, weighted: Boolean = true): Float {
        val a = indexAt(from)
        val b = indexAt(to)
        if (a < 0 || b >= re.size || b <= a) return Float.NaN
        var sumRe = 0.0
        var sumIm = 0.0
        var turn = 0.0
        for (i in a until b) {
            // This step's turn as a pointer of its own: z[i + 1] · conj(z[i]).
            val stepRe = re[i + 1] * re[i] + im[i + 1] * im[i]
            val stepIm = im[i + 1] * re[i] - re[i + 1] * im[i]
            sumRe += stepRe
            sumIm += stepIm
            turn += atan2(stepIm, stepRe)
        }
        val radiansPerStep = if (weighted) atan2(sumIm, sumRe) else turn / (b - a)
        val hz = noteHz + radiansPerStep * STEPS_PER_SECOND / (2 * PI)
        return (1200 * log2(hz / noteHz)).toFloat()
    }

    /** The fundamental's level in the window ending [seconds] after the origin, in dBFS (a full-scale sine is 0); NaN outside the recording. */
    fun levelDbfs(seconds: Float): Float {
        val i = indexAt(seconds)
        if (i < 0 || i >= re.size) return Float.NaN
        return (20 * log10(2 * sqrt(re[i] * re[i] + im[i] * im[i]) / windowSum + 1e-12)).toFloat()
    }

    /**
     * The pattern as a player sees it move: [cents] over the last [over] seconds, every 20 ms from
     * [from] to [to] (or the recording's end), as (seconds, cents).
     */
    fun series(from: Float, to: Float, over: Float = 0.2f): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        var i = 0
        while (true) {
            val t = from + i * 0.02f
            if (t > minOf(to, endSeconds) + 1e-4f) break
            val c = cents(t - over, t)
            if (!c.isNaN()) out += t to c
            i++
        }
        return out
    }

    private companion object {
        const val STEPS_PER_SECOND = 100

        /** The tuner's analysis window, 4096 samples at 48 kHz. */
        const val TUNER_WINDOW_SECONDS = 4096.0 / 48_000

        /** The window holds at least this many periods of the note, so the 2nd partial is this many bins away. */
        const val MIN_PERIODS = 7.0
    }
}

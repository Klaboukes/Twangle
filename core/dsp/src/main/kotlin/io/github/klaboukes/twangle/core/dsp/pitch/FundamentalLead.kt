package io.github.klaboukes.twangle.core.dsp.pitch

import io.github.klaboukes.twangle.core.dsp.smoothing.MedianFilter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Leads the detector's reading with the string's fundamental once the note rings (Phase 97).
 *
 * The detector reads a frame's whole waveform, refined on partials 1 to 3. Through a phone a wound
 * string's partials 2 and 3 are louder than its fundamental and sharp of it, so on the owner's guitar
 * the low E read 5 to 6 cents and the D 3 to 4 cents sharp of a strobe tuner, which shows the
 * fundamental alone (docs/architecture/signal-pipeline.md, *Edge cases*, **Against a strobe tuner**).
 * One 85 ms window is too short to read the fundamental by itself (it strays 10 to 20 cents), but
 * its phase from window to window is not.
 *
 * **The pair.** Each frame, one pass over the newest window and the one a hop before it gives the
 * fundamental's complex amplitude in each, `A` and `B` (Hann-windowed Fourier sums at the detector's
 * frequency `f`). The phase `B` has gained on `A` beyond what `f` itself turns in a hop is the
 * fundamental's own frequency over that hop: `f + arg(B · conj(A)) · rate / (2π · hop)`. This is
 * the pulse-pair estimate of weather radar (Rummler 1968; Zrnić 1977, "Spectral moment estimates
 * from correlated pulse pairs", IEEE Trans. AES-13) and the phase vocoder's instantaneous frequency
 * (Flanagan & Golden 1966, "Phase vocoder", Bell Syst. Tech. J. 45). It is unambiguous within
 * `rate / (2 · hop)` ≈ 23 Hz of `f`, far more than the detector is ever off. A neighbouring partial
 * 7 or more bins of the window away (the low E's 2nd) leaks less than 1/1000 into it. Nearer a
 * range's bottom (drop C's at 5.6 bins, a bass's low B's at 5.3 through the long window) a loud 2nd
 * partial scatters single pairs by a cent or more, a cent being 0.018 Hz at 31 Hz. What it adds to
 * one pair it takes from the next, so the pairs' mean stays and only the look is sure later.
 *
 * **The look.** The last [LOOK_FRAMES] pairs (half a second), each weighed by its power `|A| · |B|`
 * as a strobe weighs its pattern: their mean is the fundamental's reading and their scatter says how
 * sure it is. A look with too much scatter (the attack, a noisy room) starts over with its newest
 * [MIN_PAIRS] pairs. The look's middle lies a quarter of a second back, so while a fundamental
 * glides (the low E's and A's fall 2 to 3 cents in their first second) its mean runs up to a cent
 * behind.
 *
 * **Which reading.** Decided on the signal alone, never by the string's name:
 * - The look **leads** (its mean is the reading) while it is *sure* (scatter within
 *   [SHORT_LOOK_CENTS] for the shortest look, [LONG_LOOK_CENTS] from [SURE_FRAMES] pairs on, and
 *   [TRUSTED_CENTS] once it has been sure), *still* (its newest pairs' mean within [STILL_CENTS] of
 *   the whole look's) and the fundamental *carries its part of the sound*: at least
 *   [SHARE_FLOOR_DB] of the frame's power, no more than [SHARE_DIP_DB] under its best share so far,
 *   and not growing (a plucked string's fundamental only fades, so one [RISE_DB] louder than within
 *   the last [RISE_FRAMES] pairs is coming out of a beat's dip, where its frequency is anywhere).
 * - Otherwise the **detector's reading** stands: as it is until the look has led once, and from then
 *   on moved by the *usual offset*, where the fundamental sat from the detector's reading over the
 *   last second (each pair by the fundamental's share of the sound, the yardstick's own weighing).
 *   That is the reading where a fundamental beats (a G or B string's two polarisations move it up to
 *   11 cents inside half a second, and its share dips as it does) and while a peg turns.
 * - After the detector's reading the look leads again once it is sure and still and sits within
 *   [REJOIN_CENTS] of the usual offset, so not at the far end of a beat.
 *
 * A change between the two readings fades in ([FADE_KEEP] of the step left each frame) instead of
 * stepping; only a note's very first change steps, into the smoother's median.
 *
 * **Plucked again.** More than [MAX_MISSED] frames without a pitch are a new pluck of the string (an
 * attack leaves 5 to 7 on the recordings): the look starts over, and the usual offset stays, so
 * the new pluck starts on the corrected reading and not on the detector's own. More than
 * [MAX_PAUSE] of them end the note, and so do [NOTE_FRAMES] frames in a row more than [NOTE_CENTS]
 * from the last reading (fewer are the detector's slip and pass as they are): everything starts
 * over.
 *
 * The figures below are bounds measured on the 30 recorded takes and on synthetic notes
 * (`StrobeYardstickTest`, `FundamentalLeadTest`, `EdgeCaseTest`): with them every quiet-room take
 * reads within 1.5 cents of the strobe from half a second on, and a note in white noise from 3 dB
 * up reads as it did.
 *
 * Nothing allocates after construction. One caller at a time.
 */
class FundamentalLead(
    private val sampleRate: Int,
    private val windowSize: Int,
    private val hopSize: Int,
) {

    init {
        require(hopSize in 1 until windowSize) { "hopSize must be in 1 until windowSize $windowSize, was $hopSize" }
    }

    /** Samples [lead] reads: the newest window and the one a hop before it. */
    val frameSize: Int = windowSize + hopSize

    /** Whether the last frame's reading was the fundamental's own; false where the detector's stood. */
    var isLeading: Boolean = false
        private set

    // Hann, so the partials next to the fundamental stay out of its sum (Harris 1978, "On the use of windows for harmonic analysis").
    private val window = FloatArray(windowSize) { (0.5 - 0.5 * cos(2 * PI * it / (windowSize - 1))).toFloat() }
    private val windowSum = window.sumOf { it.toDouble() }
    private val hopSeconds = hopSize.toDouble() / sampleRate

    // The last MEMORY_FRAMES pairs, newest at next - 1: cents, power, cents from the detector's reading, the fundamental's share of the sound's power.
    private val pairs = DoubleArray(MEMORY_FRAMES)
    private val powers = DoubleArray(MEMORY_FRAMES)
    private val offsets = DoubleArray(MEMORY_FRAMES)
    private val shares = DoubleArray(MEMORY_FRAMES)
    private val levels = DoubleArray(MEMORY_FRAMES)
    private var next = 0
    private var stored = 0

    // The look: its length in pairs, whether it has been sure since it started, its mean and scatter (set by look()).
    private var count = 0
    private var trusted = false
    private var mean = 0.0
    private var scatter = 0.0

    private val recent = MedianFilter(RECENT_FRAMES)
    private var lastCents = Double.NaN
    private var offNote = 0
    private var missed = 0
    private var skipped = 0
    private var leading = false

    // Whether the fundamental has led this note (the usual offset is known), and this pluck of it.
    private var hasLed = false
    private var ledThisPluck = false
    private var usual = 0.0

    // Pairs stored since the pluck.
    private var run = 0
    private var peakShareDb = Double.NEGATIVE_INFINITY
    private var fade = 0.0
    private var lastCalm = Double.NaN

    // The pair of the last frame (set by measure()).
    private var pairCents = 0.0
    private var pairPower = 0.0
    private var shareDb = 0.0

    /** Forgets the note: the next frame starts as a first one. */
    fun reset() {
        next = 0
        stored = 0
        lastCents = Double.NaN
        offNote = 0
        missed = 0
        hasLed = false
        usual = 0.0
        pluckedAgain()
    }

    // The same string plucked again: the look starts over with the new attack, the usual offset stays.
    private fun pluckedAgain() {
        isLeading = false
        leading = false
        ledThisPluck = false
        count = 0
        trusted = false
        run = 0
        skipped = 0
        recent.reset()
        peakShareDb = Double.NEGATIVE_INFINITY
        fade = 0.0
        lastCalm = Double.NaN
    }

    /**
     * A frame without a pitch. More than [MAX_MISSED] in a row and the next pitch is a new pluck; more
     * than [MAX_PAUSE] and the note is over.
     */
    fun noPitch() {
        isLeading = false
        if (missed > MAX_PAUSE) return
        missed++
        if (missed == MAX_MISSED + 1) {
            pluckedAgain()
        } else if (missed > MAX_PAUSE) {
            reset()
            // Stays here until a pitch comes, so silence costs nothing.
            missed = MAX_PAUSE + 1
        }
    }

    /**
     * The reading for a frame the detector read as [detected] (a pitch): the fundamental's where it
     * leads, else the detector's, moved by the usual offset once the fundamental has led.
     * [samples] holds the newest [frameSize] samples, oldest first, the frame's window last;
     * [levelDbfs] is that window's RMS level. The confidence stays the detector's.
     */
    fun lead(samples: FloatArray, detected: PitchResult, levelDbfs: Float): PitchResult {
        require(samples.size >= frameSize) { "samples must hold $frameSize, was ${samples.size}" }
        if (!detected.isPitched) {
            noPitch()
            return detected
        }
        missed = 0
        val cents = centsOf(detected.frequencyHz.toDouble())
        if (!lastCents.isNaN() && abs(cents - lastCents) > NOTE_CENTS) {
            if (++offNote < NOTE_FRAMES) {
                isLeading = false
                return detected
            }
            reset()
        }
        offNote = 0
        lastCents = cents
        // The detector's reading without one frame's slip, to measure the fundamental against.
        val now = recent.add(cents.toFloat()).toDouble()

        if (!measure(samples, detected.frequencyHz.toDouble(), levelDbfs)) return detectors(detected, cents, now)
        if (skipped < SKIP_PAIRS) {
            skipped++
            return detectors(detected, cents, now)
        }
        peakShareDb = maxOf(shareDb, peakShareDb - SHARE_LEAK_DB_PER_SECOND * hopSeconds)
        pairs[next] = pairCents
        powers[next] = pairPower
        offsets[next] = pairCents - now
        // A pair far from the detector's reading is not this note's fundamental: nothing for the usual offset.
        shares[next] = if (abs(pairCents - now) <= MAX_OFFSET_CENTS) 10.0.pow(shareDb / 10) else 0.0
        levels[next] = shareDb + levelDbfs
        next = (next + 1) % MEMORY_FRAMES
        if (stored < MEMORY_FRAMES) stored++
        if (run < MEMORY_FRAMES) run++
        if (count < LOOK_FRAMES) count++

        look(count)
        var still = true
        if (count > MIN_PAIRS) {
            val wholeMean = mean
            val wholeScatter = scatter
            look(MIN_PAIRS)
            if (wholeScatter > (if (trusted) TRUSTED_CENTS else LONG_LOOK_CENTS)) {
                // The look holds the attack, or noise: it starts over with its newest pairs.
                count = MIN_PAIRS
                trusted = false
            } else {
                still = abs(mean - wholeMean) <= STILL_CENTS
                mean = wholeMean
                scatter = wholeScatter
            }
        }
        // A short look's scatter says less about how sure its mean is: it has to be smaller.
        val sureCents = SHORT_LOOK_CENTS + (LONG_LOOK_CENTS - SHORT_LOOK_CENTS) * minOf(1.0, (count - MIN_PAIRS).toDouble() / (SURE_FRAMES - MIN_PAIRS))
        val sure = count >= MIN_PAIRS && scatter <= (if (trusted) TRUSTED_CENTS else sureCents)
        if (sure) trusted = true
        val offset = mean - now
        updateUsual()
        val carries = shareDb >= SHARE_FLOOR_DB && shareDb >= peakShareDb - SHARE_DIP_DB && !rises()
        val leads = sure && still && carries && abs(offset) <= MAX_OFFSET_CENTS &&
            // Back from the detector's reading only where the fundamental usually sits: not at the far end of a beat.
            (leading || !ledThisPluck || abs(offset - usual) <= REJOIN_CENTS)
        if (!leads) return detectors(detected, cents, now)
        if (hasLed && !leading && !lastCalm.isNaN()) fade = lastCalm - mean
        leading = true
        isLeading = true
        hasLed = true
        ledThisPluck = true
        return faded(mean, mean, detected)
    }

    // The detector's reading: as it is until the fundamental has led, then moved by the usual offset.
    private fun detectors(detected: PitchResult, cents: Double, now: Double): PitchResult {
        isLeading = false
        if (!hasLed) return detected
        if (leading) fade = lastCalm - (now + usual)
        leading = false
        return faded(cents + usual, now + usual, detected)
    }

    // [cents] with what the last change between the two readings left over, fading. [calm] is the same
    // reading without the detector's frame-to-frame scatter, so the next change takes none of that along.
    private fun faded(cents: Double, calm: Double, detected: PitchResult): PitchResult {
        fade *= FADE_KEEP
        if (abs(fade) < FADE_DONE_CENTS) fade = 0.0
        lastCalm = calm + fade
        return PitchResult.of(2.0.pow((cents + fade) / CENTS_PER_OCTAVE).toFloat(), detected.confidence)
    }

    /**
     * The fundamental in the newest window (B) and the one a hop before it (A), at [hz]: sets
     * [pairCents], [pairPower] and [shareDb]. False when there is nothing at [hz] to read.
     */
    private fun measure(samples: FloatArray, hz: Double, levelDbfs: Float): Boolean {
        // e^(-iωn) by rotation, one multiplication a sample; over a frame its rounding stays under 1e-12.
        val omega = 2 * PI * hz / sampleRate
        val stepRe = cos(omega)
        val stepIm = -sin(omega)
        var re = 1.0
        var im = 0.0
        var aRe = 0.0
        var aIm = 0.0
        var bRe = 0.0
        var bIm = 0.0
        val first = samples.size - frameSize
        var j = 0
        // Three stretches: the older window alone, both, the newer window alone.
        while (j < hopSize) {
            val v = window[j] * samples[first + j].toDouble()
            aRe += v * re
            aIm += v * im
            val turned = re * stepRe - im * stepIm
            im = re * stepIm + im * stepRe
            re = turned
            j++
        }
        while (j < windowSize) {
            val x = samples[first + j].toDouble()
            val xRe = x * re
            val xIm = x * im
            aRe += window[j] * xRe
            aIm += window[j] * xIm
            bRe += window[j - hopSize] * xRe
            bIm += window[j - hopSize] * xIm
            val turned = re * stepRe - im * stepIm
            im = re * stepIm + im * stepRe
            re = turned
            j++
        }
        while (j < frameSize) {
            val v = window[j - hopSize] * samples[first + j].toDouble()
            bRe += v * re
            bIm += v * im
            val turned = re * stepRe - im * stepIm
            im = re * stepIm + im * stepRe
            re = turned
            j++
        }
        val a = sqrt(aRe * aRe + aIm * aIm)
        val b = sqrt(bRe * bRe + bIm * bIm)
        if (a <= 0.0 || b <= 0.0) return false
        // arg(B · conj(A)): both sums count their phase from the same sample, so f's own turn is already out.
        val advance = atan2(bIm * aRe - bRe * aIm, bRe * aRe + bIm * aIm)
        val pairHz = hz + advance * sampleRate / (2 * PI * hopSize)
        if (pairHz <= 0.0) return false
        pairCents = centsOf(pairHz)
        pairPower = a * b
        // The fundamental's RMS level, amplitude 2|B| / Σw, against the frame's.
        shareDb = 20 * log10(SQRT_2 * b / windowSum) - levelDbfs
        return true
    }

    // The power-weighted mean and scatter of the newest [n] pairs.
    private fun look(n: Int) {
        var sumPower = 0.0
        var sum = 0.0
        for (k in 1..n) {
            val i = (next - k + MEMORY_FRAMES) % MEMORY_FRAMES
            sumPower += powers[i]
            sum += powers[i] * pairs[i]
        }
        mean = sum / sumPower
        var squares = 0.0
        for (k in 1..n) {
            val i = (next - k + MEMORY_FRAMES) % MEMORY_FRAMES
            squares += powers[i] * (pairs[i] - mean) * (pairs[i] - mean)
        }
        scatter = sqrt(squares / sumPower)
    }

    // Whether the fundamental is louder than it was within the last RISE_FRAMES pairs: a plucked string's only fades, so it is coming out of a beat's dip.
    private fun rises(): Boolean {
        val newest = (next - 1 + MEMORY_FRAMES) % MEMORY_FRAMES
        var lowest = levels[newest]
        for (k in 2..minOf(run, RISE_FRAMES)) lowest = minOf(lowest, levels[(next - k + MEMORY_FRAMES) % MEMORY_FRAMES])
        return levels[newest] - lowest > RISE_DB
    }

    // Where the fundamental sat from the detector's reading over the last second, each pair by its share of the sound.
    private fun updateUsual() {
        var sumShare = 0.0
        var sum = 0.0
        for (k in 1..stored) {
            val i = (next - k + MEMORY_FRAMES) % MEMORY_FRAMES
            sumShare += shares[i]
            sum += shares[i] * offsets[i]
        }
        if (sumShare > 0.0) usual = sum / sumShare
    }

    // Cents above 1 Hz.
    private fun centsOf(hz: Double): Double = CENTS_PER_OCTAVE * ln(hz) / LN_2

    companion object {
        /** The look: half a second of pairs at 47 frames a second. */
        const val LOOK_FRAMES = 24

        /** The shortest look that can lead, 0.13 s. */
        const val MIN_PAIRS = 6

        /** The memory for the usual offset: one second. */
        const val MEMORY_FRAMES = 47

        /** A note's first pairs are the attack's: passed by. */
        const val SKIP_PAIRS = 3

        /**
         * The scatter a look of [MIN_PAIRS] pairs may have to lead, in cents. Overlapping windows make
         * six pairs hardly three readings, and in white noise 6 dB under a low D their scatter (6.5
         * cents) falls under 3 by chance every few tenths of a second, under 1.5 seldom.
         */
        const val SHORT_LOOK_CENTS = 1.5

        /** The scatter a look of [SURE_FRAMES] pairs or more may have to lead; above it a look that hasn't led starts over. */
        const val LONG_LOOK_CENTS = 2.5

        /** From this many pairs a look counts as long (0.25 s). */
        const val SURE_FRAMES = 12

        /** The scatter a look that has been sure may grow to (a string dying away) before it starts over. */
        const val TRUSTED_CENTS = 5.0

        /** The newest [MIN_PAIRS] pairs' mean this far from the whole look's: the fundamental moves. */
        const val STILL_CENTS = 1.0

        /** How far from the usual offset the look may sit to lead again after the detector's reading. */
        const val REJOIN_CENTS = 1.5

        /** A fundamental under this share of the frame's power leads nothing (a headset that cuts it off, a room's rumble). */
        const val SHARE_FLOOR_DB = -18.0

        /** The fundamental's share this far under its best so far: it beats, or it is sinking into the room. */
        const val SHARE_DIP_DB = 2.0

        /**
         * The fundamental this much louder than at its lowest in the last [RISE_FRAMES] pairs: it is
         * coming out of a beat's dip. Without it a look that began in the dip of two lines 1 Hz apart
         * led 2.9 cents flat of their mean (`FundamentalLeadTest`); the recordings read the same.
         */
        const val RISE_DB = 1.0

        /** How far back a rise is looked for: a quarter of a second. */
        const val RISE_FRAMES = 12

        /** The best share so far gives way this fast, so a string whose fundamental outlasts its partials is not held to its start. */
        const val SHARE_LEAK_DB_PER_SECOND = 1.0

        /** A pair or a look further than this from the detector's reading is not this note's fundamental. */
        const val MAX_OFFSET_CENTS = 30.0

        /** Of a step between the two readings, what is left after each frame: a tenth after 0.2 s. */
        const val FADE_KEEP = 0.8

        /** A reading this far from the last one is another note, or the detector's slip. */
        const val NOTE_CENTS = 50.0

        /** That many such frames in a row: another note. */
        const val NOTE_FRAMES = 3

        /** More frames without a pitch than this and the next pitch is a new pluck (the smoother's own patience, [io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother.DEFAULT_MAX_MISSED_FRAMES]). */
        const val MAX_MISSED = 4

        /** More frames without a pitch than this (half a second) end the note: its usual offset is forgotten. */
        const val MAX_PAUSE = 24

        private const val RECENT_FRAMES = 5
        private const val FADE_DONE_CENTS = 1e-3
        private const val CENTS_PER_OCTAVE = 1200.0
        private val LN_2 = ln(2.0)
        private val SQRT_2 = sqrt(2.0)
    }
}

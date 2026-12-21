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
 * - Otherwise the **detector's reading** stands, moved by the *usual offset*: where the fundamental
 *   sat from the detector's reading over the last second of pairs in which it carried (a share of
 *   at least [SHARE_FLOOR_DB], no more than [USUAL_DIP_DB] under its best; each pair by the
 *   fundamental's share of the sound, the yardstick's own weighing). Pairs from a beat's dip or a
 *   dying string teach it nothing, so it stays where it was through them. That is the reading where
 *   a fundamental beats (a G or B string's two polarisations move it up to 11 cents inside half a
 *   second, and its share dips as it does) and while a peg turns.
 * - The offset comes in once the look has led, or, [EARLY_PAIRS] pairs into the pluck, once the
 *   look is sure and the fundamental carries though it is not still (a fundamental that glides is
 *   sure long before it is still). Until then the detector's reading stands as it is.
 * - After the detector's reading the look leads again once it is sure and still and sits within
 *   [REJOIN_CENTS] of the usual offset, so not at the far end of a beat.
 *
 * A change between the two readings fades in ([FADE_KEEP] of the step left each frame) instead of
 * stepping, and so does the offset where it comes in before the look leads; only the very first
 * change of a note whose attack was not heard steps when it is the look's, into the smoother's median.
 *
 * **A pluck's first reading** (the calm start, 2026-12-06). Until then the first reading shown was
 * the detector's own of the attack, and the fundamental's came 0.3 s after the pluck: the needle
 * swept by what the detector was wrong by, 5 to 24 cents on fourteen of the 24 quiet-room takes.
 * - **The attack** is heard in every frame's level, pitched or not: a frame [ATTACK_DB] over the
 *   quietest of the [ATTACK_LOOKBACK_FRAMES] before it and [CLIMB_DB] over the last one (the
 *   smoother's own measure of an attack, and the climb so the frames after it, which still see the
 *   quiet before it, are not a second one). It starts the look over as a new pluck does. After
 *   quiet the attack began in that frame; over a note still ringing the level needs a few frames
 *   to rise that far, and the attack began where it began to climb (another string plucked 10 dB
 *   louder than the ringing one showed 0.29 s after its pluck without this, 0.21 to 0.24 with it).
 *   A pluck that rises less than [ATTACK_DB] over the ringing string is no attack here: its first
 *   frames move the reading as they did (a low E plucked again 3 dB louder, 9 cents for 0.3 s).
 * - For [SETTLE_FRAMES] frames from the attack the reading is **settling** ([isSettling]): the
 *   detector reads the whole waveform of a string that is not periodic yet (the low E 15 to 25 cents
 *   sharp until 0.26 s), and a smoother starts no reading there and holds one it shows.
 * - Pairs count from the frame whose two windows are clear of the attack ([CLEAR_EXTRA_FRAMES]
 *   after the first such frame), by the attack's own time and no longer by [SKIP_PAIRS].
 * - At the first settled frame the reading is the **opening look**: the power-weighted mean of
 *   every pair since, [OPEN_MIN_PAIRS] at least, however much they scatter. One early pair is
 *   anywhere (the low E's swing 20 to 30 cents about every fifth frame for a quarter second, its
 *   body's air resonance beating with the string), but their mean is within 4 cents of where the
 *   string is at half a second. It stays the reading, growing by each pair, until the look proper
 *   leads, the usual offset comes in, or [OPEN_MAX_PAIRS]; each of those changes fades. Pairs older
 *   than the newest [OPEN_FULL_PAIRS] fade out of it: the attack's are the loudest and the sharpest.
 * - Where the fundamental is most of the sound (a share of [OPEN_OWN_SHARE_DB] or more: the A, G
 *   and B plucked with a finger) the detector reads it already, and its reading without one
 *   frame's slip (the median of [RECENT_FRAMES]) is the first reading: there the fundamental
 *   itself still swings in its first quarter second, and a mean over it lags. The same where the
 *   fundamental stands less than [OPEN_OVER_ROOM_DB] over the room (a wound string with a TV on):
 *   its pairs are the room's as much as the string's.
 * - A note that comes without an attack (the microphone opened on a ringing string, a note swelling
 *   in) is read as before, and so is one in the low range, whose long window is clear of the
 *   attack only after the reading has settled: its first reading is the detector's median.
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
    /** False: no attack is heard, so no reading settles and none opens with the look; tests turn it off to compare. */
    private val calmStart: Boolean = true,
    /**
     * Which partials the pairs read, each divided by its number (an experiment, 2026-12-12): 1..1
     * the fundamental alone, as the tuner has it; 2..4 the low overtones, which a Peterson clip-on
     * and the ear follow where a guitar's body pulls the fundamental (signal-pipeline.md, *Scored
     * against the clip's zero*). Their pairs' frequencies are averaged by power.
     */
    private val partials: IntRange = 1..1,
) {

    init {
        require(hopSize in 1 until windowSize) { "hopSize must be in 1 until windowSize $windowSize, was $hopSize" }
        require(partials.first >= 1 && partials.last >= partials.first) { "partials must be a range from 1 up, was $partials" }
    }

    private val firstPartial = partials.first
    private val lastPartial = partials.last

    /** Samples [lead] reads: the newest window and the one a hop before it. */
    val frameSize: Int = windowSize + hopSize

    /** Whether the last frame's reading was the fundamental's own; false where the detector's stood. */
    var isLeading: Boolean = false
        private set

    /**
     * Whether the last frame's reading is still the attack's: a pluck was heard no more than
     * [SETTLE_FRAMES] frames ago. A smoother starts no reading on such a frame and moves none by it
     * (`PitchSmoother.update`'s `settling`). Always false for a frame without a pitch.
     */
    var isSettling: Boolean = false
        private set

    // Frames after an attack's first from which a pair's two windows are clear of it.
    private val clearFrames = (frameSize + hopSize - 1) / hopSize + CLEAR_EXTRA_FRAMES

    // Hann, so the partials next to the fundamental stay out of its sum (Harris 1978, "On the use of windows for harmonic analysis").
    private val window = FloatArray(windowSize) { (0.5 - 0.5 * cos(2 * PI * it / (windowSize - 1))).toFloat() }
    private val windowSum = window.sumOf { it.toDouble() }
    private val hopSeconds = hopSize.toDouble() / sampleRate

    // The last MEMORY_FRAMES pairs, newest at next - 1: cents, power, the fundamental's level.
    private val pairs = DoubleArray(MEMORY_FRAMES)
    private val powers = DoubleArray(MEMORY_FRAMES)
    private val levels = DoubleArray(MEMORY_FRAMES)
    private var next = 0

    // The last MEMORY_FRAMES pairs in which the fundamental carried, for the usual offset: cents from the
    // detector's reading and the fundamental's share of the sound's power. A ring; their order doesn't matter.
    private val carriedOffsets = DoubleArray(MEMORY_FRAMES)
    private val carriedShares = DoubleArray(MEMORY_FRAMES)
    private var carriedNext = 0
    private var carried = 0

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

    // Whether the detector's reading is moved by the usual offset (the fundamental has led this note, or
    // its look was sure of it while it glided), and whether the fundamental has led this pluck of it.
    private var corrects = false
    private var ledThisPluck = false
    private var usual = 0.0

    // Pairs stored since the pluck.
    private var run = 0
    private var peakShareDb = Double.NEGATIVE_INFINITY
    private var fade = 0.0
    private var lastCalm = Double.NaN

    // The attack: the last frames' levels (a ring), the last one, how many frames ago the last attack
    // began (far back when none was heard), and the room's level before it.
    private val recentLevels = FloatArray(ATTACK_LOOKBACK_FRAMES)
    private var levelCount = 0
    private var levelNext = 0
    private var lastLevel = Float.NaN
    private var sinceAttack = NO_ATTACK
    private var roomDbfs = Float.NaN

    // How many frames in a row, the last one included, each stood CLIMB_DB over the one before.
    private var climbed = 0

    // This pluck: whether its first pitched frame is in, whether its first pairs are skipped by count
    // (no attack was heard before it), whether its reading has settled, and whether the opening look
    // is the reading.
    private var started = false
    private var skipsByCount = true
    private var settled = false
    private var openLed = false

    // The pair of the last frame (set by measure()).
    private var pairCents = 0.0
    private var pairPower = 0.0
    private var shareDb = 0.0

    /** Forgets the note and the attack before it: the next frame starts as a first one. */
    fun reset() {
        forgetNote()
        levelCount = 0
        levelNext = 0
        lastLevel = Float.NaN
        sinceAttack = NO_ATTACK
        roomDbfs = Float.NaN
        climbed = 0
    }

    // Another note, or a long pause: everything about the note is forgotten, the attack's time is not.
    private fun forgetNote() {
        next = 0
        carriedNext = 0
        carried = 0
        lastCents = Double.NaN
        offNote = 0
        missed = 0
        corrects = false
        usual = 0.0
        pluckedAgain()
    }

    // The same string plucked again: the look starts over with the new attack, the usual offset stays.
    private fun pluckedAgain() {
        isLeading = false
        isSettling = false
        leading = false
        ledThisPluck = false
        started = false
        settled = false
        openLed = false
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
     * A frame without a pitch, at [levelDbfs] (its level tells an attack; NaN when the caller has
     * none). More than [MAX_MISSED] in a row and the next pitch is a new pluck; more than [MAX_PAUSE]
     * and the note is over.
     */
    fun noPitch(levelDbfs: Float = Float.NaN) {
        hear(levelDbfs)
        isLeading = false
        isSettling = false
        if (missed > MAX_PAUSE) return
        missed++
        if (missed == MAX_MISSED + 1) {
            pluckedAgain()
        } else if (missed > MAX_PAUSE) {
            forgetNote()
            // Stays here until a pitch comes, so silence costs nothing.
            missed = MAX_PAUSE + 1
        }
    }

    // Every frame's level, pitched or not: hears a pluck's attack and counts the frames since. An
    // attack is a level ATTACK_DB over the quietest of the last ATTACK_LOOKBACK_FRAMES frames that
    // also climbs CLIMB_DB over the last frame's; for as many frames after it no other is heard (they
    // still see the quiet before it). It starts the look over as a new pluck does.
    private fun hear(levelDbfs: Float) {
        if (!calmStart || levelDbfs.isNaN()) return
        var lowest = Float.MAX_VALUE
        for (i in 0 until levelCount) lowest = minOf(lowest, recentLevels[i])
        val climbs = !lastLevel.isNaN() && levelDbfs >= lastLevel + CLIMB_DB
        climbed = if (climbs) climbed + 1 else 0
        if (sinceAttack < NO_ATTACK) sinceAttack++
        if (climbs && levelDbfs - lowest >= ATTACK_DB && sinceAttack > ATTACK_LOOKBACK_FRAMES) {
            // Over a note still ringing the level takes a few frames to rise that far: the attack
            // began where it began to climb. After quiet it is this frame (a hand on the string
            // climbs too, a frame or two before the pluck).
            val ringing = !lastCents.isNaN() && missed <= MAX_MISSED
            sinceAttack = if (ringing) climbed - 1 else 0
            // The quiet before a note's first attack is the room; a pluck over the ringing string keeps it.
            roomDbfs = if (lastCents.isNaN() || roomDbfs.isNaN()) lowest else minOf(roomDbfs, lowest)
            pluckedAgain()
        }
        recentLevels[levelNext] = levelDbfs
        levelNext = (levelNext + 1) % ATTACK_LOOKBACK_FRAMES
        if (levelCount < ATTACK_LOOKBACK_FRAMES) levelCount++
        lastLevel = levelDbfs
    }

    /**
     * The reading for a frame the detector read as [detected] (a pitch): the fundamental's where it
     * leads, else the detector's, moved by the usual offset once that is known.
     * [samples] holds the newest [frameSize] samples, oldest first, the frame's window last;
     * [levelDbfs] is that window's RMS level. The confidence stays the detector's.
     */
    fun lead(samples: FloatArray, detected: PitchResult, levelDbfs: Float): PitchResult {
        require(samples.size >= frameSize) { "samples must hold $frameSize, was ${samples.size}" }
        if (!detected.isPitched) {
            noPitch(levelDbfs)
            return detected
        }
        hear(levelDbfs)
        missed = 0
        val cents = centsOf(detected.frequencyHz.toDouble())
        if (!lastCents.isNaN() && abs(cents - lastCents) > NOTE_CENTS) {
            if (++offNote < NOTE_FRAMES) {
                isLeading = false
                isSettling = !settled && sinceAttack < SETTLE_FRAMES
                return detected
            }
            forgetNote()
        }
        offNote = 0
        lastCents = cents
        // The detector's reading without one frame's slip, to measure the fundamental against.
        val now = recent.add(cents.toFloat()).toDouble()

        if (!started) {
            started = true
            // An attack still in the windows is waited out by its own time; without one, by count.
            skipsByCount = sinceAttack >= clearFrames
        }
        val nowSettled = !settled && sinceAttack >= SETTLE_FRAMES
        if (nowSettled) settled = true
        isSettling = !settled
        // The first frame after the attack's frames, where a smoother starts its reading.
        val firstSettled = nowSettled && !skipsByCount

        if (!measure(samples, detected.frequencyHz.toDouble(), levelDbfs)) return detectors(detected, cents, now, calm = firstSettled)
        if (skipsByCount) {
            if (skipped < SKIP_PAIRS) {
                skipped++
                return detectors(detected, cents, now, calm = firstSettled)
            }
        } else if (sinceAttack < clearFrames) {
            return detectors(detected, cents, now, calm = firstSettled)
        }
        peakShareDb = maxOf(shareDb, peakShareDb - SHARE_LEAK_DB_PER_SECOND * hopSeconds)
        pairs[next] = pairCents
        powers[next] = pairPower
        levels[next] = shareDb + levelDbfs
        next = (next + 1) % MEMORY_FRAMES
        if (run < MEMORY_FRAMES) run++
        // The usual offset learns only where the fundamental carries its part of the sound; a pair far
        // from the detector's reading is not this note's fundamental.
        if (abs(pairCents - now) <= MAX_OFFSET_CENTS && shareDb >= SHARE_FLOOR_DB && shareDb >= peakShareDb - USUAL_DIP_DB) {
            carriedOffsets[carriedNext] = pairCents - now
            carriedShares[carriedNext] = 10.0.pow(shareDb / 10)
            carriedNext = (carriedNext + 1) % MEMORY_FRAMES
            if (carried < MEMORY_FRAMES) carried++
            updateUsual()
        }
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
        val carries = shareDb >= SHARE_FLOOR_DB && shareDb >= peakShareDb - SHARE_DIP_DB && !rises()
        val leads = sure && still && carries && abs(offset) <= MAX_OFFSET_CENTS &&
            // Back from the detector's reading only where the fundamental usually sits: not at the far end of a beat.
            (leading || !ledThisPluck || abs(offset - usual) <= REJOIN_CENTS)
        if (!leads) {
            // All it takes to lead but stillness, a quarter of a second into the pluck: the offset may come in.
            val offsetKnown = sure && carries && run >= EARLY_PAIRS && carried > 0 && abs(offset) <= MAX_OFFSET_CENTS
            // The opening look: every pair since the attack left the windows. It opens at the first
            // settled frame unless the fundamental is most of the sound, and ends where the offset comes in.
            val opens = openLed || (firstSettled && shareDb < OPEN_OWN_SHARE_DB && shareDb + levelDbfs >= roomDbfs + OPEN_OVER_ROOM_DB)
            if (opens && run in OPEN_MIN_PAIRS..OPEN_MAX_PAIRS && !(offsetKnown && !corrects)) {
                openingLook()
                if (shareDb >= OPEN_SHARE_FLOOR_DB && abs(mean - now) <= MAX_OFFSET_CENTS) {
                    if (!openLed) fade = 0.0
                    openLed = true
                    leading = false
                    isLeading = true
                    return faded(mean, mean, detected)
                }
            }
            return detectors(detected, cents, now, offsetKnown, calm = firstSettled)
        }
        // After a heard attack a reading stands already (the opening look or the detector's), so the first lead fades in too.
        if ((corrects || openLed || !skipsByCount) && !leading && !lastCalm.isNaN()) fade = lastCalm - mean
        leading = true
        openLed = false
        isLeading = true
        corrects = true
        ledThisPluck = true
        return faded(mean, mean, detected)
    }

    // The detector's reading: as it is until the fundamental has led or its offset is known ([offsetKnown]),
    // then moved by the usual offset. [calm]: its median instead, a pluck's first settled frame.
    private fun detectors(detected: PitchResult, cents: Double, now: Double, offsetKnown: Boolean = false, calm: Boolean = false): PitchResult {
        isLeading = false
        val wasLook = leading || openLed
        if (!corrects && offsetKnown) {
            // The look is sure of the fundamental but can't lead while it glides: the offset comes
            // in, fading, from the detector's own reading.
            corrects = true
            if (!wasLook) fade = -usual
        }
        val move = if (corrects) usual else 0.0
        if (wasLook) fade = lastCalm - (now + move)
        leading = false
        openLed = false
        // A pluck's first reading is the detector's without one frame's slip.
        if (calm) {
            fade = 0.0
            return faded(now + move, now + move, detected)
        }
        if (!corrects && fade == 0.0) {
            lastCalm = now
            return detected
        }
        return faded(cents + move, now + move, detected)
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
     * [pairCents], [pairPower] and [shareDb]. False when there is nothing at [hz] to read. With
     * [partials] other than 1..1, each partial k at k·[hz] the same way, its frequency over k, by power.
     */
    private fun measure(samples: FloatArray, hz: Double, levelDbfs: Float): Boolean {
        var sumPower = 0.0
        var sumCents = 0.0
        var sumSquares = 0.0
        for (k in firstPartial..lastPartial) {
            val partialHz = hz * k
            if (partialHz >= sampleRate / 2.0) break
            if (!measureOne(samples, partialHz)) continue
            val power = oneA * oneB
            sumPower += power
            sumCents += power * centsOf(oneHz / k)
            sumSquares += oneB * oneB
        }
        if (sumPower <= 0.0) return false
        pairCents = sumCents / sumPower
        pairPower = sumPower
        // The partials' RMS level, each amplitude 2|B| / Σw, against the frame's.
        shareDb = 10 * log10(2 * sumSquares / (windowSum * windowSum)) - levelDbfs
        return true
    }

    // One partial at [hz] in both windows: sets [oneA], [oneB] (its magnitudes) and [oneHz] (its frequency over the hop).
    private var oneA = 0.0
    private var oneB = 0.0
    private var oneHz = 0.0

    private fun measureOne(samples: FloatArray, hz: Double): Boolean {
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
        oneA = sqrt(aRe * aRe + aIm * aIm)
        oneB = sqrt(bRe * bRe + bIm * bIm)
        if (oneA <= 0.0 || oneB <= 0.0) return false
        // arg(B · conj(A)): both sums count their phase from the same sample, so f's own turn is already out.
        val advance = atan2(bIm * aRe - bRe * aIm, bRe * aRe + bIm * aIm)
        oneHz = hz + advance * sampleRate / (2 * PI * hopSize)
        return oneHz > 0.0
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

    // The opening look's mean: every pair since the attack by its power, those older than the newest
    // OPEN_FULL_PAIRS fading out, so the attack's loud, sharp ones let go before the look ends.
    private fun openingLook() {
        var sumWeight = 0.0
        var sum = 0.0
        for (k in 1..run) {
            val i = (next - k + MEMORY_FRAMES) % MEMORY_FRAMES
            val weight = powers[i] * minOf(1.0, (OPEN_MAX_PAIRS + 1.0 - k) / (OPEN_MAX_PAIRS - OPEN_FULL_PAIRS))
            sumWeight += weight
            sum += weight * pairs[i]
        }
        mean = sum / sumWeight
    }

    // Whether the fundamental is louder than it was within the last RISE_FRAMES pairs: a plucked string's only fades, so it is coming out of a beat's dip.
    private fun rises(): Boolean {
        val newest = (next - 1 + MEMORY_FRAMES) % MEMORY_FRAMES
        var lowest = levels[newest]
        for (k in 2..minOf(run, RISE_FRAMES)) lowest = minOf(lowest, levels[(next - k + MEMORY_FRAMES) % MEMORY_FRAMES])
        return levels[newest] - lowest > RISE_DB
    }

    // Where the fundamental sat from the detector's reading over the last second of pairs in which it carried, each by its share of the sound.
    private fun updateUsual() {
        var sumShare = 0.0
        var sum = 0.0
        for (i in 0 until carried) {
            sumShare += carriedShares[i]
            sum += carriedShares[i] * carriedOffsets[i]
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

        /** The memory for the usual offset: one second of pairs. */
        const val MEMORY_FRAMES = 47

        /**
         * The usual offset learns from pairs whose share is no more than this under the best so far.
         * Wider than [SHARE_DIP_DB], so it keeps learning where the look just stops leading, and
         * narrow enough to stay out of a beat's dip and a dying string, where a pair is anywhere:
         * with every pair counted, the offset moved half a cent in a D string's last third of a second.
         * Its price: a beat's pairs near its top alone lie a little to the weaker line's side of the
         * two lines' power-weighted mean, which a strobe shows (a G beating 1 Hz, the upper line at
         * half the lower: 0.87 cents from the strobe's figure at most, 0.77 with every pair counted).
         */
        const val USUAL_DIP_DB = 4.0

        /**
         * This many pairs into a pluck (a quarter of a second after the first pair), a look that is
         * sure of a fundamental that carries moves the detector's reading by the usual offset already,
         * though it is not still and so cannot lead. On a finger-plucked B the fundamental glided 5
         * cents a second for a second: never still, so the first lead came 1.07 s after the pluck
         * and stepped 1.5 cents. Sure and carrying, not merely sure once: where a fundamental beats
         * (with its own other plane, with mains hum 4 Hz from it) a look is sure for a moment in the
         * beat's calm part, and the offset of that moment is not the note's (a G beating 1 Hz read
         * 2.8 cents from a strobe's figure with it, 0.9 without).
         */
        const val EARLY_PAIRS = 12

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

        /** A level this far over the quietest of the last [ATTACK_LOOKBACK_FRAMES] frames is a pluck's attack (the smoother's own figure, `PitchSmoother.ATTACK_DB`). */
        const val ATTACK_DB = 10f

        /** How far back the quiet before an attack is looked for, and for how long after one no other is heard: 0.21 s. */
        const val ATTACK_LOOKBACK_FRAMES = 10

        /**
         * An attack's frame is also this much louder than the frame before it. Without it the frame
         * [ATTACK_LOOKBACK_FRAMES] + 1 after a pluck, falling but still 10 dB over the quiet before
         * it, was a second attack, and the reading started over a quarter second into the note.
         */
        const val CLIMB_DB = 1f

        /**
         * This many frames from the attack's first (0.19 s) the reading is settling. Measured on the
         * 24 quiet-room takes: with 9 the first reading shows 0.21 to 0.24 s after the pluck (the
         * attack's first frame ends up to a hop and a half after it) and sweeps 2.8 cents at most to
         * half a second; with 8 the picked low E sweeps 6.0, the detector still reading its attack;
         * with 10 the first reading shows up to 0.26 s after the pluck.
         */
        const val SETTLE_FRAMES = 9

        /**
         * Pairs count from this many frames after the first whose two windows hold nothing from
         * before the attack. That first one still holds the attack itself at its start, where the
         * Hann window is near nothing but a pick's click is not: with 0 the low E swept 8.3 cents,
         * with 1 it sweeps 1.7. With 2 one pair fewer is in the opening look and the low E swept 7.2:
         * its pairs swing, so which ones are in matters, and one frame either way is that much.
         */
        const val CLEAR_EXTRA_FRAMES = 1

        /** The opening look needs this many pairs; with fewer the detector's median is the first reading. */
        const val OPEN_MIN_PAIRS = 3

        /** The opening look ends with this many pairs (half a second) at the latest; the look proper or the offset mostly ends it within a quarter second. */
        const val OPEN_MAX_PAIRS = 24

        /**
         * The opening look's newest pairs that count in full, a quarter of a second; older ones fade
         * out evenly, to nothing at [OPEN_MAX_PAIRS]. Its pairs are weighed by power, and a string is
         * loudest and sharpest just after its attack: with every pair counted in full until the look
         * ended (until 2026-12-21), the first three or four held it 3 to 6 cents sharp for 0.7 s on
         * soft plucks whose look proper couldn't lead (a fundamental that fades faster than its
         * partials, or swings). Set on the nylon-string's recordings alone and checked on the other
         * sets (signal-pipeline.md, *Soft plucks in their first second*); forgetting sooner, or all at
         * once, swung the needle as the loud pairs left.
         */
        const val OPEN_FULL_PAIRS = 12

        /**
         * A fundamental with this share of the frame's power or more is what the detector reads: no
         * opening look. Measured: a finger-plucked G (−1.6 dB) swept 3.2 cents and settled in 0.46 s
         * with the look, 1.1 and 0.25 without; at −6 dB instead of −3 the takes read the same.
         */
        const val OPEN_OWN_SHARE_DB = -3.0

        /**
         * The opening look reads a fundamental down to this share, lower than [SHARE_FLOOR_DB]: a
         * picked D's is at −19 dB in its first quarter second, and with the look's floor its first
         * reading was the detector's, 4 cents sharp.
         */
        const val OPEN_SHARE_FLOOR_DB = -24.0

        /**
         * The opening look reads only a fundamental this far over the room, the quietest frame before
         * the note's first attack (a pluck over the ringing string keeps that figure). Its pairs have
         * no scatter to be judged by, since a clean low E's swing as a noisy one's do, so the room's
         * level decides. Measured: with a TV on, the low E's fundamental stood 1 dB over the room and
         * its opening look read 15 cents under the detector for half a second, the D's 6 dB and 7
         * cents; there the detector's median is the first reading now. The picked G, B and high E
         * stood 13 to 19 dB over that room and kept the look; in the quiet room every string stands
         * 20 to 40 dB over it.
         */
        const val OPEN_OVER_ROOM_DB = 10.0

        private const val NO_ATTACK = 1_000_000

        private const val RECENT_FRAMES = 5
        private const val FADE_DONE_CENTS = 1e-3
        private const val CENTS_PER_OCTAVE = 1200.0
        private val LN_2 = ln(2.0)
        private val SQRT_2 = sqrt(2.0)
    }
}

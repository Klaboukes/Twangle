package io.github.klaboukes.twangle.core.dsp.smoothing

import kotlin.math.abs

/**
 * Whether a string has *stayed* in tune: within [InTuneDetector]'s window ([update]'s `enterCents`) for [STAY_SECONDS]
 * in all. *In tune* itself shows after 0.3 s, which a peg turned slowly past the note gives too; that is right for the
 * green and the buzz ("stop here"), but not for saying the string is done, ticking it off or going on to the next one
 * (the owner's guitar check, 2026-12-15: "when the needle passes 0 it snaps to the next string").
 *
 * - A reading outside the window for more than [SLIP_SECONDS] starts it over; a shorter slip only doesn't count.
 * - A pluck starts sharp: for [InTuneDetector.DEFAULT_PLUCK_SECONDS] after its attack a reading outside doesn't start
 *   it over either.
 * - Silence keeps it, so a string that dies within a second gets there in two or three plucks.
 * - Time the tuner couldn't hear the string, for the sound guide's own sound ([unheard]), counts when the string is
 *   within the window before and after it; at most [UNHEARD_SECONDS] of it at a time.
 * - Once stayed it holds until the reading is past the window's exit margin (`exitCents`) for more than [SLIP_SECONDS].
 *
 * Counted in frames, allocation-free, not thread-safe.
 */
class StayInTune {
    private var insideSeconds = 0f
    private var outsideSeconds = 0f
    private var pluckSecondsLeft = 0f
    private var unheardSeconds = 0f
    private var lastInside = false

    /** Whether the string has stayed in tune. */
    var stayed = false
        private set

    /** The tuner's own sound kept it from hearing the string for [seconds] more. */
    fun unheard(seconds: Float) {
        unheardSeconds = minOf(unheardSeconds + seconds, UNHEARD_SECONDS)
    }

    /** Feeds one smoothed reading [cents] off the string, lasting [frameSeconds]; [settling]: a pluck's attack. */
    fun update(cents: Float, frameSeconds: Float, enterCents: Float, exitCents: Float, settling: Boolean = false): Boolean {
        if (settling) pluckSecondsLeft = InTuneDetector.DEFAULT_PLUCK_SECONDS
        val off = abs(cents)
        val inside = off <= enterCents
        if (inside) insideSeconds += frameSeconds + if (lastInside) unheardSeconds else 0f
        lastInside = inside
        unheardSeconds = 0f
        if (off <= (if (stayed) exitCents else enterCents)) {
            outsideSeconds = 0f
            // A small epsilon so a time made of float frame durations still reaches the limit.
            if (insideSeconds >= STAY_SECONDS - EPSILON_SECONDS) stayed = true
        } else if (pluckSecondsLeft <= 0f) {
            outsideSeconds += frameSeconds
            if (outsideSeconds > SLIP_SECONDS) reset()
        }
        if (!settling && pluckSecondsLeft > 0f) pluckSecondsLeft -= frameSeconds
        return stayed
    }

    /** Starts over: another string. */
    fun reset() {
        insideSeconds = 0f
        outsideSeconds = 0f
        unheardSeconds = 0f
        lastInside = false
        stayed = false
    }

    companion object {
        /** How long a string is within the window before it counts as tuned. */
        const val STAY_SECONDS = 1f

        /** A reading outside no longer than this is a wobble. */
        const val SLIP_SECONDS = 0.15f

        /** The most of one sound's time that counts: the in-tune bell can ring for 2 s. */
        const val UNHEARD_SECONDS = 0.6f

        private const val EPSILON_SECONDS = 1e-4f
    }
}

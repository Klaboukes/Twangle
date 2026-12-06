package io.github.klaboukes.twangle.core.dsp.smoothing

import kotlin.math.abs

/**
 * Decides when a note counts as "in tune": within [enterCents] of the target, held for at least
 * [holdSeconds] (docs/architecture/signal-pipeline.md, *The in-tune window*: |cents| ≤ 2 for
 * ≥ 300 ms; ≤ 5 with the phone's *Relaxed tuning* on).
 * Once in tune it stays in tune until the reading drifts past [exitCents], so a note hovering right
 * at the edge doesn't flicker between the two states; a missing reading (NaN) is never in tune and
 * starts the hold over. The phone's tuner and the watch both use it.
 *
 * **A string plucked again while it is in tune** starts a few cents sharp of where it rings (the
 * harder it is plucked, the more: up to 6.6 cents on the real recordings), which is the string and
 * not a string out of tune. So from the new pluck's attack ([update]'s `settling`, the chain's calm
 * start) and for [pluckSeconds] after it, in tune is let go only past [pluckExitCents]. A string
 * that was not in tune at its pluck earns it the usual way: the wider edge never lets one in.
 *
 * Time is counted in analysis frames ([update] takes the frame duration), so it is exact and
 * doesn't depend on the clock. Allocation-free and not thread-safe.
 */
class InTuneDetector(
    val enterCents: Float = DEFAULT_ENTER_CENTS,
    val exitCents: Float = DEFAULT_EXIT_CENTS,
    val holdSeconds: Float = DEFAULT_HOLD_SECONDS,
    val pluckExitCents: Float = exitCents + PLUCK_EXTRA_CENTS,
    val pluckSeconds: Float = DEFAULT_PLUCK_SECONDS,
) {
    init {
        require(enterCents > 0f) { "enterCents must be positive, was $enterCents" }
        require(exitCents >= enterCents) { "exitCents must be at least enterCents, was $exitCents" }
        require(holdSeconds >= 0f) { "holdSeconds must not be negative, was $holdSeconds" }
        require(pluckExitCents >= exitCents) { "pluckExitCents must be at least exitCents, was $pluckExitCents" }
        require(pluckSeconds >= 0f) { "pluckSeconds must not be negative, was $pluckSeconds" }
    }

    private var heldSeconds = 0f

    // How much longer the wider edge of a string plucked again counts.
    private var pluckSecondsLeft = 0f

    var inTune: Boolean = false
        private set

    /**
     * Feeds one smoothed reading lasting [frameSeconds] and returns [inTune]. [settling] says the
     * frame is in a pluck's attack, the reading held meanwhile (`TunerChain.isSettling`).
     */
    fun update(cents: Float, frameSeconds: Float, settling: Boolean = false): Boolean {
        val deviation = abs(cents)
        // NaN compares false with everything, so it would neither leave in tune nor reset the hold.
        if (deviation.isNaN()) {
            reset()
        } else if (inTune) {
            if (settling) pluckSecondsLeft = pluckSeconds
            if (deviation > (if (pluckSecondsLeft > 0f) pluckExitCents else exitCents)) reset()
            if (!settling && pluckSecondsLeft > 0f) pluckSecondsLeft -= frameSeconds
        } else if (deviation <= enterCents) {
            heldSeconds += frameSeconds
            // A small epsilon so 300 ms made of float frame durations still counts as 300 ms.
            if (heldSeconds >= holdSeconds - EPSILON_SECONDS) inTune = true
        } else {
            heldSeconds = 0f
        }
        return inTune
    }

    /** Starts over, e.g. when the note stops or the target changes. */
    fun reset() {
        heldSeconds = 0f
        pluckSecondsLeft = 0f
        inTune = false
    }

    companion object {
        /**
         * The window everyone has (Phase 97; the owner, 2026-12-06): in tune within 2 cents, let go
         * past 4. Measured on the real recordings against a strobe (`InTuneWindowTest`): at 5 cents
         * a string 5 to 7 cents off showed in tune on 58 % of plucks, at 2 on 4 %; and with the
         * release at 3 an in-tune string dropped out on 7 of 192 plucks, at 4 on none.
         */
        const val DEFAULT_ENTER_CENTS = 2f
        const val DEFAULT_EXIT_CENTS = 4f
        const val DEFAULT_HOLD_SECONDS = 0.3f

        /** The phone's *Relaxed tuning* (Relaxed), a choice: in tune within 5 cents, let go past 7. What everyone had before Phase 97. */
        const val RELAXED_ENTER_CENTS = 5f
        const val RELAXED_EXIT_CENTS = 7f

        /**
         * A string plucked again while in tune: let go this much further out, for this long after
         * its attack. Measured (`InTuneWindowTest`): of 192 in-tune strings plucked again, in tune
         * blinked on 45, and on 28 with these, of which 24 are a reading that itself went for a
         * moment; no string 3 cents or more off shows in tune that didn't before.
         */
        const val PLUCK_EXTRA_CENTS = 3f
        const val DEFAULT_PLUCK_SECONDS = 0.5f

        private const val EPSILON_SECONDS = 1e-4f
    }
}

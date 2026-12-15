package io.github.klaboukes.twangle.core.dsp.guide

import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import kotlin.math.abs

/**
 * What the tuner tells the player about the note now, as the vibration guide needs it (Phase 85): the same held-steady
 * cue as the word under the meter, so the buzz, the word and the colour always agree.
 */
enum class GuideCue {
    /** No note is heard. */
    NONE,

    /** A note is heard, but which way to turn isn't settled yet (its first 0.2 s). */
    WAIT,

    /** The note is flat: tighten the string (in Any note: too low). */
    TIGHTEN,

    /** The note is sharp: loosen the string (in Any note: too high). */
    LOOSEN,

    /** In tune. */
    IN_TUNE,
}

/** What the phone plays now: nothing, or one of the guide's three patterns ([VibrationGuide] has their lengths). */
enum class GuidePulse {
    NONE,

    /** One short tap: too low, tighten. */
    TIGHTEN,

    /** Two short taps: too high, loosen. */
    LOOSEN,

    /** One long buzz: in tune. */
    IN_TUNE,
}

/**
 * The vibration guide's rule (Phase 85): from the tuner's cue and cents, frame by frame, to the next thing the
 * vibration motor plays, so a player who can't see the screen tunes by feel while the string rings.
 *
 * - While the note is flat, one short tap ([GuidePulse.TIGHTEN]); while it is sharp, two ([GuidePulse.LOOSEN]). The
 *   first comes as soon as the direction is known; then one group every [intervalSeconds], from
 *   [FAR_INTERVAL_SECONDS] 30 cents off or more down to [NEAR_INTERVAL_SECONDS] at the in-tune window's edge, so the
 *   taps come quicker as the string nears pitch. When the direction swaps, the next group comes as soon as two groups
 *   can still be told apart ([NEAR_INTERVAL_SECONDS] after the last).
 * - On becoming in tune, one long buzz ([GuidePulse.IN_TUNE]), then nothing while it holds. Leaving in tune starts the
 *   taps again. The buzz follows *Vibrate when in tune*'s rule (`InTuneTickRule`): the same note in tune again less
 *   than [QUIET_SECONDS] after it last was (a reading that dropped out for a moment) doesn't buzz again.
 * - Nothing while no note is heard ([GuideCue.NONE]) or its direction isn't settled ([GuideCue.WAIT]); a new note
 *   ([update]'s target changing) or a silence starts the taps afresh.
 *
 * The lengths and times are [timing]'s: the phone's by default ([GuideTiming.PHONE], the numbers below), the watch's
 * longer ones on the wrist ([GuideTiming.WATCH]).
 *
 * Time is counted in analysis frames (each [update] adds its frame's duration), as [GuideCue]'s source does, so it
 * needs no clock. Allocation-free and not thread-safe.
 */
class VibrationGuide(
    /** How long and how far apart; the tuner changes it as the sound guide is turned on or off. */
    var timing: GuideTiming = GuideTiming.PHONE,
) {
    private var nowSeconds = 0.0

    /** The note the taps are about, or [NO_TARGET]. */
    private var target = NO_TARGET

    /** When the last tap group or buzz started ([NEVER] before a note's first), which group it was, when the buzz ends. */
    private var lastStart = NEVER
    private var direction = GuidePulse.NONE
    private var buzzEndsAt = NEVER

    private var wasInTune = false
    private var lastInTuneTarget = NO_TARGET
    private var lastInTuneAt = NEVER

    /**
     * Feeds one frame of [frameSeconds]: the tuner's [cue], the reading's [cents] off the target note [targetMidi], and
     * the in-tune window's [edgeCents] (2, or 5 with *Relaxed tuning*). Returns what to play now, usually [GuidePulse.NONE].
     */
    fun update(cue: GuideCue, cents: Float, targetMidi: Int, frameSeconds: Float, edgeCents: Float = DEFAULT_EDGE_CENTS): GuidePulse {
        nowSeconds += frameSeconds
        val heard = cue != GuideCue.NONE
        if (!heard || targetMidi != target) {
            // A silence or a new note: its first direction taps at once.
            target = if (heard) targetMidi else NO_TARGET
            lastStart = NEVER
            direction = GuidePulse.NONE
            // A new note has to become in tune on its own.
            if (heard) wasInTune = false
        }
        val buzz = inTuneBuzz(cue == GuideCue.IN_TUNE)
        return when (cue) {
            GuideCue.NONE, GuideCue.WAIT -> GuidePulse.NONE
            GuideCue.IN_TUNE -> {
                direction = GuidePulse.NONE
                if (buzz) {
                    lastStart = nowSeconds
                    buzzEndsAt = nowSeconds + timing.buzzSeconds
                    GuidePulse.IN_TUNE
                } else {
                    GuidePulse.NONE
                }
            }
            GuideCue.TIGHTEN, GuideCue.LOOSEN -> taps(if (cue == GuideCue.TIGHTEN) GuidePulse.TIGHTEN else GuidePulse.LOOSEN, cents, edgeCents)
        }
    }

    /**
     * Lets one frame of [frameSeconds] pass with nothing new heard: the sound guide's own sound plays (or has only just
     * stopped) and the tuner sets its frames aside (Phase 94). Plays nothing and forgets nothing: the note, its
     * direction and whether it was in tune all hold, so the guide goes on at its pace when the tuner hears again, and an
     * in-tune bell never rings twice for one note in tune because it had covered the string for a while.
     */
    fun hold(frameSeconds: Float) {
        nowSeconds += frameSeconds
    }

    /** Starts over, as at the start: nothing played, no note. */
    fun reset() {
        nowSeconds = 0.0
        target = NO_TARGET
        lastStart = NEVER
        direction = GuidePulse.NONE
        buzzEndsAt = NEVER
        wasInTune = false
        lastInTuneTarget = NO_TARGET
        lastInTuneAt = NEVER
    }

    /** The next tap group for [wanted], if it is due now. */
    private fun taps(wanted: GuidePulse, cents: Float, edgeCents: Float): GuidePulse {
        val gap = when {
            lastStart == NEVER -> 0.0
            wanted != direction -> timing.swapSeconds.toDouble()
            else -> timing.intervalSeconds(cents, edgeCents).toDouble()
        }
        // Never over the buzz: its last part would hide the first tap.
        val due = maxOf(lastStart + gap, buzzEndsAt + timing.buzzGapSeconds)
        if (nowSeconds < due - EPSILON_SECONDS) return GuidePulse.NONE
        lastStart = nowSeconds
        direction = wanted
        return wanted
    }

    /**
     * Whether becoming in tune now earns the long buzz: every rise does, except the same note in tune again less than
     * [QUIET_SECONDS] after it last was (`InTuneTickRule`'s rule, so the buzz comes exactly when the click would).
     */
    private fun inTuneBuzz(inTune: Boolean): Boolean {
        val rose = inTune && !wasInTune
        val buzz = rose && (target != lastInTuneTarget || nowSeconds - lastInTuneAt >= QUIET_SECONDS - EPSILON_SECONDS)
        if (inTune) lastInTuneTarget = target
        if (inTune || wasInTune) lastInTuneAt = nowSeconds
        wasInTune = inTune
        return buzz
    }

    companion object {
        /** How long one tap lasts on the motor. Short enough to feel as a tap, long enough for a weak motor to start. */
        const val TAP_SECONDS = 0.025f

        /** From one tap's start to the next's in the loosen pair: two taps, not one long one, with 65 ms between. */
        const val PAIR_SECONDS = 0.09f

        /** The in-tune buzz: clearly longer than any tap, so it can't be mistaken for one. */
        const val IN_TUNE_BUZZ_SECONDS = 0.375f

        /** The time between two groups 30 cents off or more: calm, so a string far off doesn't nag. */
        const val FAR_INTERVAL_SECONDS = 0.7f

        /**
         * The time between two groups at the in-tune window's edge: quick, yet still more than three times the pair's
         * length, so two single taps are never felt as a double (at least 0.28 s).
         */
        const val NEAR_INTERVAL_SECONDS = 0.3f

        /** Where the time between groups stops growing. */
        const val FAR_CENTS = 30f

        /** The in-tune window's edge (2 cents since Phase 97; the phone passes 5 with *Relaxed tuning*). */
        const val DEFAULT_EDGE_CENTS = InTuneDetector.DEFAULT_ENTER_CENTS

        /** The same note in tune again within this long doesn't buzz again (`InTuneTickRule.DEFAULT_QUIET_MILLIS`). */
        const val QUIET_SECONDS = 1.5f

        /** After the buzz, this much stillness before a tap, so the two are felt apart. */
        const val BUZZ_GAP_SECONDS = 0.15f

        /**
         * How close [cents] is to the target whose in-tune window ends at [edgeCents], for the sound guide's narrowing
         * step (Phase 98): 0 at [FAR_CENTS] off or further (or no reading), 1 at the edge or nearer, a straight line
         * between, the same line the taps' pace follows ([GuideTiming.intervalSeconds]).
         */
        fun closeness(cents: Float, edgeCents: Float = DEFAULT_EDGE_CENTS): Float {
            val off = abs(cents)
            if (off.isNaN()) return 0f
            val span = FAR_CENTS - edgeCents
            if (span <= 0f) return 0f
            return 1f - ((off - edgeCents) / span).coerceIn(0f, 1f)
        }

        /** The phone's time between tap groups [cents] off ([GuideTiming.intervalSeconds] with [GuideTiming.PHONE]). */
        fun intervalSeconds(cents: Float, edgeCents: Float = DEFAULT_EDGE_CENTS): Float =
            GuideTiming.PHONE.intervalSeconds(cents, edgeCents)

        private const val NO_TARGET = Int.MIN_VALUE
        private const val NEVER = -1e9
        private const val EPSILON_SECONDS = 1e-4
    }
}

/**
 * How long the guide's pulses last and how far apart its groups come, in seconds: [tapSeconds] for a tap, the loosen
 * pair's second tap [pairSeconds] after its first (onset to onset), the in-tune buzz [buzzSeconds] with [buzzGapSeconds]
 * of stillness after it, and the groups [farIntervalSeconds] apart [VibrationGuide.FAR_CENTS] off or more, easing to
 * [nearIntervalSeconds] at the in-tune window's edge. [nearIntervalSeconds] stays more than three times [pairSeconds],
 * so two single taps are never felt as a double.
 */
data class GuideTiming(
    val tapSeconds: Float,
    val pairSeconds: Float,
    val buzzSeconds: Float,
    val buzzGapSeconds: Float,
    val farIntervalSeconds: Float,
    val nearIntervalSeconds: Float,
    /** How soon after a group the other direction may come: a player who turned too far hears it soon. */
    val swapSeconds: Float = nearIntervalSeconds,
) {
    /** How long a loosen pair keeps the motor busy, from its first tap's start to its second's end. */
    val pairLengthSeconds: Float get() = pairSeconds + tapSeconds

    /**
     * The time between tap groups [cents] off a target whose in-tune window ends at [edgeCents]: a straight line from
     * [nearIntervalSeconds] at the edge (or nearer) to [farIntervalSeconds] at [VibrationGuide.FAR_CENTS] (or further),
     * a Geiger counter's way of saying "closer" (the mock-up's rule, docs/design/tuning-guide-preview.html).
     */
    fun intervalSeconds(cents: Float, edgeCents: Float = VibrationGuide.DEFAULT_EDGE_CENTS): Float {
        val t = 1f - VibrationGuide.closeness(cents, edgeCents)
        return nearIntervalSeconds + t * (farIntervalSeconds - nearIntervalSeconds)
    }

    companion object {
        /** The phone's: a 25 ms tap, the pair 90 ms apart, a 375 ms buzz, the groups 700 ms easing to 300 ms apart. */
        val PHONE = GuideTiming(
            tapSeconds = VibrationGuide.TAP_SECONDS,
            pairSeconds = VibrationGuide.PAIR_SECONDS,
            buzzSeconds = VibrationGuide.IN_TUNE_BUZZ_SECONDS,
            buzzGapSeconds = VibrationGuide.BUZZ_GAP_SECONDS,
            farIntervalSeconds = VibrationGuide.FAR_INTERVAL_SECONDS,
            nearIntervalSeconds = VibrationGuide.NEAR_INTERVAL_SECONDS,
        )

        /**
         * With the sound guide on (2026-12-15, [GuideSounds]): beats that slow down as the string nears and come to rest
         * in tune, as a strobe's bars do, 0.6 s apart far off easing to 1.3 s at the window's edge. Between two the tuner
         * hears the string for about 0.2 s far off and 0.8 s near it, the most where it counts most. The taps, when the
         * vibration guide is on too, come with the beats, so one hand never feels another pace than the ear hears.
         */
        val BEATS = PHONE.copy(farIntervalSeconds = 0.6f, nearIntervalSeconds = 1.3f, swapSeconds = 0.6f)

        /**
         * The watch's (Phase 85): its motor must run far longer to be felt while playing. On the owner's Galaxy Watch 5
         * with a guitar (2026-10-31) a 40 ms pulse wasn't felt at all, 80 ms only with the arm still, a double of 80 ms
         * not while playing, and 150 ms came through (the in-tune tap's length). So a tap is 150 ms, the pair's two
         * 100 ms apart (the watch metronome's least stillness for two taps to be felt as two), the buzz 600 ms, four
         * taps long, with 200 ms of stillness after it, and the groups 1.5 s easing to 0.8 s apart (more than three
         * pairs' onsets). Slower than the phone's, which also leaves the watch's microphone, in the same case as the
         * motor, time to listen between the groups.
         */
        val WATCH = GuideTiming(
            tapSeconds = 0.15f,
            pairSeconds = 0.25f,
            buzzSeconds = 0.6f,
            buzzGapSeconds = 0.2f,
            farIntervalSeconds = 1.5f,
            nearIntervalSeconds = 0.8f,
        )
    }
}

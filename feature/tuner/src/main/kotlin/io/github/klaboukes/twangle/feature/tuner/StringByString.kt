package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.music.Tuning
import kotlin.math.abs
import kotlin.math.log2

/**
 * String by string (Phase 98, *Settings → One string at a time*; the owner's design of 2026-12-13): the trap a blind
 * player falls into is a slack new string that sounds closest to another string, so the guides say "loosen" or even
 * "in tune" for the wrong one. In guitar mode the tuner locks itself to the lowest string not yet ticked off since it
 * opened ([AllStringsInTune]'s strings), reads every note against it, and once that string is in tune moves the lock
 * to the next string not yet ticked off: the next one up, after the highest back to the lowest left. With every string
 * ticked off the lock lets go (the tuner picks the string again, and "In tune. Play." shows); a string that loses its
 * tick later is locked again.
 *
 * It moves on only after the locked string was heard in tune since the lock came to it, so a player's tap on a string
 * ticked off already (to check it) locks it as before, and the order goes on from it once it is in tune again. It
 * moves on as soon as the tuner no longer shows that string in tune (the string fell quiet, or TalkBack began saying
 * "In tune, E 2, 1 of 6 tuned", whose frames the tuner sets aside), or after [MOVE_ON_SECONDS] in tune: by then the in-tune
 * reading has been given to TalkBack (it is said once it has lasted 0.3 s), and a sighted player has seen it.
 *
 * Fed every tuner state on the DSP thread ([TunerViewModel]); [update] says what the lock should be. The player's own
 * changes come from the screen: a tap on a peg locks it as before and the order goes on from it, and a tap on the
 * locked peg ("Pick strings automatically") lets the lock go, and the order then rests (`resting`) until the next tap,
 * a new tuning or the tuner opening again. Allocates nothing. Not thread-safe.
 */
internal class StringOrder(private val frameSeconds: Float) {
    /** The string the order moved on from at the last [update] that moved the lock on, else [NO_STRING]. */
    var movedFrom = NO_STRING
        private set

    // The first state of a listening session or of a tuning: the lock goes to the lowest string not yet in tune.
    private var first = true
    private var tuning: Tuning? = null

    // The lock being watched (the order's own or a tap's), whether it was heard in tune since, and for how long.
    private var watched = NO_STRING
    private var heardInTune = false
    private var inTuneSeconds = 0f

    // The lock the order set itself, which it lets go while the strum check is in play.
    private var own = NO_STRING

    /** A new listening session: the strings ticked off start afresh, so the order starts from the lowest. */
    fun start() {
        first = true
        tuning = null
        watched = NO_STRING
        own = NO_STRING
        heardInTune = false
        inTuneSeconds = 0f
    }

    /**
     * What the lock should be after [state], the tuner's state this frame in guitar mode: [KEEP] as it is, [NO_LOCK]
     * none, or the string to lock (lowest = 0). [tuning] is the tuning in use, [locked] the lock now, [tuned] the strings
     * ticked off in [tuning] (one bit each, bit 0 the lowest), [resting] whether the player let the lock go by hand.
     */
    fun update(state: TunerUiState, tuning: Tuning, locked: Int?, tuned: Long, resting: Boolean): Int {
        movedFrom = NO_STRING
        val count = tuning.stringCount
        if (tuning != this.tuning) {
            this.tuning = tuning
            first = true
        }
        if (first) {
            first = false
            return lockTo(nextNotTuned(tuned, count, after = NO_STRING), locked)
        }
        if (locked == null) {
            if (resting) return KEEP
            // The first lock, or a string that lost its tick after every string was in tune.
            val lowest = nextNotTuned(tuned, count, after = NO_STRING)
            return if (lowest == NO_STRING) KEEP else lockTo(lowest, null)
        }
        if (locked != watched) {
            watched = locked
            heardInTune = false
            inTuneSeconds = 0f
        }
        val inTuneHere = state is TunerUiState.Detected && state.targetString == locked && state.inTune
        if (inTuneHere) {
            heardInTune = true
            inTuneSeconds += frameSeconds
        }
        if (!heardInTune || (inTuneHere && inTuneSeconds < MOVE_ON_SECONDS - EPSILON_SECONDS)) return KEEP
        if (locked >= count || tuned and (1L shl locked) == 0L) {
            // Its tick went again (played clearly out of tune): the order waits for it to come back.
            heardInTune = false
            inTuneSeconds = 0f
            return KEEP
        }
        movedFrom = locked
        watched = NO_STRING
        return lockTo(nextNotTuned(tuned, count, after = locked), locked)
    }

    /**
     * The strum check is in play (its button on, or a strum shown): it reads every string at once and the strings tuned
     * one by one after it, so the order lets its own [locked] string go ([NO_LOCK]) and starts again from the lowest
     * string not yet in tune once the strum check is closed. A string the player locked stays locked ([KEEP]).
     */
    fun pause(locked: Int?): Int {
        movedFrom = NO_STRING
        watched = NO_STRING
        heardInTune = false
        inTuneSeconds = 0f
        if (locked == null || locked != own) return KEEP
        own = NO_STRING
        return NO_LOCK
    }

    /** [string] as the lock ([NO_STRING]: none) when it differs from [locked], else [KEEP]. */
    private fun lockTo(string: Int, locked: Int?): Int {
        own = string
        val wanted = if (string == NO_STRING) null else string
        return when {
            wanted == locked -> KEEP
            wanted == null -> NO_LOCK
            else -> wanted
        }
    }

    companion object {
        /** [update]: leave the lock as it is. */
        const val KEEP = -2

        /** [update]: no lock (the tuner picks the string). */
        const val NO_LOCK = -1

        /** No string. */
        const val NO_STRING = -1

        /** In tune this long, the order moves on even while the string still rings in tune. */
        const val MOVE_ON_SECONDS = 1f

        private const val EPSILON_SECONDS = 1e-4f

        /**
         * The next string of [count] not in [tuned] after [after]: the next one up, else from the lowest; [NO_STRING]
         * once every string is ticked off.
         */
        fun nextNotTuned(tuned: Long, count: Int, after: Int): Int {
            for (step in 1..count) {
                val string = (after + step).mod(count)
                if (string >= Long.SIZE_BITS || tuned and (1L shl string) == 0L) return string
            }
            return NO_STRING
        }
    }
}

/**
 * The string just tuned, still ringing after the order moved the lock on ([StringOrder]): read against the next string
 * it would be "Tighten, A 2, 500 cents flat", so the tuner waits (shows listening) while it rings on, and reads again
 * once something else is heard: a new pluck's attack ([PitchReading.settling]), a note more than [NEAR_CENTS] from the
 * string's in every octave (YIN reads a ringing string an octave off at times), or [QUIET_SECONDS] without a pitch (the
 * string fell quiet). Allocates nothing. Not thread-safe.
 */
internal class RingingString(frameSeconds: Float) {
    private val quietFrames = (QUIET_SECONDS / frameSeconds).toInt().coerceAtLeast(1)
    private var hz = Float.NaN
    private var quiet = 0

    /** Whether the tuner still waits for the string to stop ringing. */
    val holding: Boolean get() = !hz.isNaN()

    /** The string at [hz] was just tuned and may ring on. */
    fun start(hz: Float) {
        this.hz = hz
        quiet = 0
    }

    /** Stops waiting (a new session, the setting off, another lock). */
    fun stop() {
        hz = Float.NaN
    }

    /** Whether [reading] is still the string just tuned ringing on; false, and no longer [holding], once it isn't. */
    fun holds(reading: PitchReading): Boolean {
        if (!holding) return false
        when {
            reading.settling -> stop()
            !reading.isPitched -> if (++quiet >= quietFrames) stop()
            abs(octaveCents(reading.frequencyHz, hz)) > NEAR_CENTS -> stop()
            else -> quiet = 0
        }
        return holding
    }

    companion object {
        /** A note this close to the string just tuned, in any octave, is that string ringing on. */
        const val NEAR_CENTS = 50f

        /** This long without a pitch, the string just tuned has fallen quiet. */
        const val QUIET_SECONDS = 0.3f

        /** How far [hz] is from [reference] in cents, folded into one octave (−600..600). */
        fun octaveCents(hz: Float, reference: Float): Float {
            val cents = 1200f * log2(hz / reference)
            return cents - 1200f * Math.round(cents / 1200f)
        }
    }
}

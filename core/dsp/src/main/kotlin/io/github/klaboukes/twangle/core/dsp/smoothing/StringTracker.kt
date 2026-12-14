package io.github.klaboukes.twangle.core.dsp.smoothing

import io.github.klaboukes.twangle.core.dsp.music.Tuning
import kotlin.math.abs

/**
 * Which string of a tuning is being played, picked by itself from the smoothed pitch: the phone's tuner in guitar mode
 * (`TunerInterpreter`) and the watch's with a tuning picked (`WatchPitchPipeline`, Phase 95) share it, so a fix lands
 * once. The nearest string ([Tuning.nearestStringIndex]), but sticky: the current string is kept until another one is
 * closer by more than [STRING_HYSTERESIS_SEMITONES], so a note half-way between two strings doesn't make the target
 * flicker (the same idea and margin as the note hysteresis in [PitchSmoother]). A course's octave string
 * ([Tuning.octaveCourses], a 12-string's) is that string from the first pluck: distances are to the nearer of its two
 * strings ([Tuning.distanceToString]). A string read an octave high stays that string ([onString]).
 *
 * Start afresh with [reset] when the note is lost. One per listener; it keeps state, allocates nothing and is not
 * thread-safe.
 */
class StringTracker {
    private var stringIndex = NO_STRING
    private var stringTuning: Tuning? = null

    /** The string of [tuning] that [midi] (a fractional MIDI note, smoothed) is on now. */
    fun track(midi: Float, tuning: Tuning): Int {
        val nearest = tuning.nearestStringIndex(midi)
        if (tuning == stringTuning && stringIndex != NO_STRING && nearest != stringIndex) {
            val stringMidi = tuning.strings[stringIndex].midi
            val awayFromStrings = tuning.distanceToString(midi, nearest) > OCTAVE_MATCH_SEMITONES
            // The current string read an octave high: keep it (see onString).
            if (awayFromStrings && onString(midi, stringMidi) != midi) return stringIndex
        }
        if (tuning != stringTuning || stringIndex == NO_STRING) {
            stringTuning = tuning
            stringIndex = nearest
        } else if (nearest != stringIndex) {
            val currentDistance = tuning.distanceToString(midi, stringIndex)
            val nearestDistance = tuning.distanceToString(midi, nearest)
            if (currentDistance - nearestDistance > STRING_HYSTERESIS_SEMITONES) stringIndex = nearest
        }
        return stringIndex
    }

    /** Forgets the string: the next [track] takes the nearest one. */
    fun reset() {
        stringIndex = NO_STRING
    }

    companion object {
        /** 15 cents, matching [PitchSmoother.DEFAULT_HYSTERESIS_CENTS]. */
        const val STRING_HYSTERESIS_SEMITONES = 0.15f

        /** How near an octave of a string a reading must be to count as that string: 50 cents. */
        const val OCTAVE_MATCH_SEMITONES = 0.5f

        private const val OCTAVE_SEMITONES = 12f
        private const val NO_STRING = -1

        /**
         * [midi] moved down an octave onto the string at [stringMidi] when it is within [OCTAVE_MATCH_SEMITONES] of the
         * octave above it, otherwise [midi] itself. A string whose fundamental the microphone barely hears (the G
         * string, through a phone's mic) can read an octave high, and a 12th-fret harmonic is an octave high by design.
         * Its cents are the same either way; without this the reading, nearest to no string, jumped to another string far
         * off (G4 to high E, +300 cents). [track] keeps the string, so only one octave away, and only while no other
         * string is near the reading (in open D, D3 after D2 is the D3 string). A 12-string's octave string is moved onto
         * its course the same way, so it reads with the course's name.
         *
         * An octave *below* is left as it is (Phase 99, *A string far off*): nothing reads a string an octave low (YIN
         * takes the first dip, `PitchSmoother` drops octave glitches, and a course's second string is always the one
         * above), but a string a whole octave slack is that low, and folded up it read 0 cents, *In tune*, with the string
         * picked. Unfolded it reads its true 1,200 cents flat.
         */
        fun onString(midi: Float, stringMidi: Int): Float {
            val moved = midi - OCTAVE_SEMITONES
            return if (abs(moved - stringMidi) <= OCTAVE_MATCH_SEMITONES) moved else midi
        }
    }
}

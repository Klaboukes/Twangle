package io.github.klaboukes.twangle.core.dsp.guide

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The sound guide's sounds: what the phone plays for each of the guide's pulses ([GuidePulse]) when the player hears the
 * guide instead of (or besides) feeling it. Made by the player the first time each is asked for, never in the audio loop.
 *
 * **Beats that come to rest** (the owner, 2026-12-15, "can we simulate the strobe effect with a sound that keeps still when
 * in tune?", picked by ear as F of round 2 in docs/design/tuning-strobe-sound-preview.html; until then two steps up or
 * down, docs/architecture/history.md):
 * - [low] for a string too low ([GuidePulse.TIGHTEN]), [high], an octave above it, for one too high
 *   ([GuidePulse.LOOSEN]): the beat is where the string is.
 * - They come slower the nearer the string is ([GuideTiming.BEATS]), each a little longer, as a strobe's bars slow down.
 * - [rest] in tune: the two together, once, and then it is quiet.
 *
 * All a major sixth above the note being tuned ([lowHz]: C♯ for an E string), so they go with the string instead of against
 * it, yet lie between its partials in every octave (3⅓, 6⅔, 13⅓ times its pitch). The mock-up had the string's own
 * note, whose echo the tuner would read as the string in tune; a fifth falls on the third partial and pulled a flat
 * string's reading towards the note by 7 cents (`SoundGuideTunerTest`). Between the partials the beats can be taken out
 * of what the tuner hears ([BeatNotch]); it also sets each sound's frames and its echo aside (`TunerViewModel`).
 *
 * Each is a sine with a touch of its octave, swelling in over its first quarter and dying away over the rest (raised
 * cosines), so it starts and ends on exactly 0 and never clicks. Mono in −1..1.
 */
object GuideSounds {

    /** The low beat's and the resting chord's loudest sample, in dB below full scale. */
    const val PEAK_DB = -12f

    /** The high beat's: softer, as the ear and a phone's speaker make more of the higher note. */
    const val HIGH_PEAK_DB = -15.7f

    /** The low beat sits in the octave from here up: E♭4 to D5, where a phone's speaker still carries it. */
    const val LOWEST_HZ = 305f

    /** A beat's length far off and at the in-tune window's edge. */
    const val FAR_BEAT_SECONDS = 0.2f
    const val NEAR_BEAT_SECONDS = 0.34f

    /** How many lengths the beats come in, evenly apart, so the player can keep each one ready. */
    const val BEAT_LEVELS = 5

    /** The resting chord's shortest and default length, as Settings offers them (`InTuneSoundLength`). */
    const val SHORT_IN_TUNE_SECONDS = 0.3f
    const val IN_TUNE_SECONDS = 1f

    /** The beat's level for a [closeness] from 0 (30 cents off or further, [VibrationGuide.closeness]) to 1. */
    fun beatLevel(closeness: Float): Int =
        if (closeness.isNaN()) 0 else (closeness.coerceIn(0f, 1f) * (BEAT_LEVELS - 1)).roundToInt()

    /** How long a beat at [level] lasts. */
    fun beatSeconds(level: Int): Float {
        require(level in 0 until BEAT_LEVELS) { "level must be 0 to ${BEAT_LEVELS - 1}, was $level" }
        return FAR_BEAT_SECONDS + (NEAR_BEAT_SECONDS - FAR_BEAT_SECONDS) * level / (BEAT_LEVELS - 1)
    }

    /** The low beat's pitch for a string tuned to [targetHz]: a major sixth above its note (5:3), in the octave from [LOWEST_HZ] up. */
    fun lowHz(targetHz: Float): Float {
        require(targetHz > 0f && targetHz.isFinite()) { "targetHz must be a frequency, was $targetHz" }
        var hz = targetHz * 5 / 3
        while (hz < LOWEST_HZ) hz *= 2
        while (hz >= 2 * LOWEST_HZ) hz /= 2
        return hz
    }

    /** "Too low, tighten" for a string tuned to [targetHz], at [level]. */
    fun low(targetHz: Float, sampleRate: Int, level: Int = 0): FloatArray =
        made(beatSeconds(level), sampleRate, PEAK_DB, lowHz(targetHz), BEAT)

    /** "Too high, loosen" for a string tuned to [targetHz], at [level]: an octave above [low]. */
    fun high(targetHz: Float, sampleRate: Int, level: Int = 0): FloatArray =
        made(beatSeconds(level), sampleRate, HIGH_PEAK_DB, 2 * lowHz(targetHz), BEAT)

    /** "In tune" for a string tuned to [targetHz], [lengthSeconds] long: both beats at once, coming to rest. */
    fun rest(targetHz: Float, lengthSeconds: Float, sampleRate: Int): FloatArray {
        require(lengthSeconds > 0f) { "lengthSeconds must be positive, was $lengthSeconds" }
        return made(lengthSeconds, sampleRate, PEAK_DB, lowHz(targetHz), REST)
    }

    /** The sound for [pulse] ([GuidePulse.NONE] has none: an empty array). */
    fun of(pulse: GuidePulse, targetHz: Float, sampleRate: Int, inTuneSeconds: Float = IN_TUNE_SECONDS, level: Int = 0): FloatArray =
        when (pulse) {
            GuidePulse.NONE -> FloatArray(0)
            GuidePulse.LOOSEN -> high(targetHz, sampleRate, level)
            GuidePulse.TIGHTEN -> low(targetHz, sampleRate, level)
            GuidePulse.IN_TUNE -> rest(targetHz, inTuneSeconds, sampleRate)
        }

    /** [partials] (ratio, amplitude pairs) over [hz], [seconds] long under the swell, its peak at [peakDb]. */
    private fun made(seconds: Float, sampleRate: Int, peakDb: Float, hz: Float, partials: DoubleArray): FloatArray {
        val n = (seconds.toDouble() * sampleRate).roundToInt()
        val rise = minOf(0.25 * seconds, MAX_RISE_SECONDS) * sampleRate
        val x = DoubleArray(n)
        var peak = 0.0
        for (i in 1 until n - 1) {
            val swell = if (i < rise) 0.5 - 0.5 * cos(PI * i / rise) else 0.5 + 0.5 * cos(PI * (i - rise) / (n - 1 - rise))
            var v = 0.0
            for (p in partials.indices step 2) v += partials[p + 1] * sin(2 * PI * hz * partials[p] * i / sampleRate)
            x[i] = swell * v
            peak = maxOf(peak, abs(x[i]))
        }
        val k = if (peak > 0.0) 10.0.pow(peakDb / 20.0) / peak else 1.0
        return FloatArray(n) { (x[it] * k).toFloat() }
    }

    /** A beat: the note and a touch of its octave. */
    private val BEAT = doubleArrayOf(1.0, 1.0, 2.0, 0.12)

    /** The resting chord: the low beat's note and the high beat's. */
    private val REST = doubleArrayOf(1.0, 0.13, 2.0, 0.08)

    /** A long chord swells in no slower than this. */
    private const val MAX_RISE_SECONDS = 0.3
}

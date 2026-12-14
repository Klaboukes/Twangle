package io.github.klaboukes.twangle.core.dsp.speech

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How far off a reading is said once it is more than about a half step from its string (Phase 99, *A string far off*):
 * a new or slack string, wound up with one string at a time, reads hundreds of cents flat, and "700 cents flat" said
 * once told a blind player nothing more until the last 30 cents. Beyond [FROM_CENTS] the spoken reading says half
 * steps instead ("about 7 half steps flat", an octave as "about an octave flat"), and each new count is a new situation
 * for [SpokenReadingThrottle] ([SpokenReadingKey.farOff]), said again at its steady rate as the string comes nearer.
 *
 * The count is held steady like the note ([of] takes the count before it): it moves on only once the reading is
 * [MARGIN_CENTS] past the middle between two counts, and back to cents only below [BACK_CENTS], so a reading wobbling
 * across a line (a pluck's pitch sinking as it dies away) never says the reading again. The needle, the cents on screen
 * and what counts as in tune are untouched: only the words change. Pure and allocation-free.
 */
object FarOffSteps {
    /** From this many cents off (a half step) a reading is said in half steps. */
    const val FROM_CENTS = 100f

    /** Back below this many cents off, a reading said in half steps is said in cents again. */
    const val BACK_CENTS = 85f

    /** How far past the middle between two counts a reading must go before the count changes: the note hysteresis's 15 cents. */
    const val MARGIN_CENTS = 15f

    /** The count said as an octave. */
    const val OCTAVE = 12

    private const val CENTS_PER_HALF_STEP = 100f

    /**
     * How many half steps a reading [cents] off its string is said as, 0 for "say the cents": [previous] is the count
     * said for the same string's reading before it (0 for none, or for another string).
     */
    fun of(cents: Float, previous: Int): Int {
        val off = abs(cents)
        if (off.isNaN()) return 0
        if (previous <= 0) return if (off >= FROM_CENTS) nearest(off) else 0
        if (off < BACK_CENTS) return 0
        val stays = abs(off - previous * CENTS_PER_HALF_STEP) <= CENTS_PER_HALF_STEP / 2 + MARGIN_CENTS
        return if (stays) previous else nearest(off)
    }

    private fun nearest(off: Float): Int = max(1, (off / CENTS_PER_HALF_STEP).roundToInt())
}

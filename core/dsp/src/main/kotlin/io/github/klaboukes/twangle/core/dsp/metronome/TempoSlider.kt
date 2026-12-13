package io.github.klaboukes.twangle.core.dsp.metronome

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A tempo as a screen reader's slider (Phase 99), the phone's ruler and the watch's tempo alike: a swipe moves it by
 * [STEP] BPM, along the multiples of 5, so 120 to 92 is five swipes and three presses rather than 28 swipes.
 */
object TempoSlider {

    /** How far a screen reader's swipe moves the tempo. */
    const val STEP = 5

    /** The steps between 30 and 250 that makes, for the slider's range: Compose's slider actions move one step of it. */
    const val STEPS = (ClickTrack.MAX_BPM - ClickTrack.MIN_BPM) / STEP - 1

    /**
     * The tempo a screen reader's [target] for the slider at [current] sets. A swipe asks for [current] ± [STEP]
     * (Compose's slider actions add one step of the range to the value), and goes to the next multiple of 5 that way
     * instead, so 92 goes to 95 and 90, then by fives; any other target (a value set outright) is taken as it is,
     * rounded. Always within 30–250.
     */
    fun target(current: Int, target: Float): Int {
        val delta = target - current
        val to = when {
            abs(abs(delta) - STEP) > SWIPE_TOLERANCE -> target.roundToInt()
            delta > 0f -> (Math.floorDiv(current, STEP) + 1) * STEP
            else -> (Math.floorDiv(current + STEP - 1, STEP) - 1) * STEP
        }
        return ClickTrack.clampBpm(to)
    }

    /** A swipe's target is [STEP] from the tempo, give or take float rounding. */
    private const val SWIPE_TOLERANCE = 0.01f
}

package io.github.klaboukes.twangle.core.dsp.recordings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Phase 97's yardstick: the tuner's reading on the 24 quiet-room takes against a strobe tuner's
 * ([SimulatedStrobe], itself checked by `SimulatedStrobeTest`), held at what it measures today so
 * each change to the tuner tightens a figure here instead of claiming one. The goal is 2 cents from
 * the strobe from half a second after the pluck and a sweep of no more than 5 cents before it, on
 * every string; the limits below say how far today's tuner is from that on the owner's guitar
 * through the Xiaomi 12X (`StrobeCompareReport`'s `yardstick` prints the figures). They are bounds
 * on these recordings, never constants in the detector.
 */
internal class StrobeYardstickTest {

    private val takes: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it) } }

    @Test
    fun `every quiet-room take is measured from half a second to two seconds after its pluck at least`() {
        assertEquals(24, takes.size)
        for (take in takes) {
            val stretches = take.stretches.map { it.from }
            assertTrue("${take.pluck.name}: stretches from $stretches", stretches.containsAll(listOf(0.5f, 1f)))
            assertTrue("${take.pluck.name}: no reading in the first half second", !take.sweep.isNaN())
        }
        // One take's pluck came 1.9 s into its 4 s; the others reach past 2 s after it.
        assertEquals(23, takes.count { take -> take.stretches.any { it.from == 2f } })
    }

    @Test
    fun `from half a second on the reading is no further from the strobe than today`() {
        for (take in takes) {
            val limit = SHARP_OF_STROBE_CENTS.getValue(take.pluck.string.toString() to take.pluck.touch)
            for (stretch in take.stretches) {
                assertTrue(
                    "${take.pluck.name}, ${stretch.from}-${stretch.to} s: the reading is ${stretch.sharp} cents from the strobe's ${stretch.strobe} (limit $limit)",
                    abs(stretch.sharp) <= limit,
                )
            }
        }
    }

    @Test
    fun `the first half second's sweep is no wider than today`() {
        for (take in takes) {
            val limit = SWEEP_CENTS.getValue(take.pluck.string.toString() to take.pluck.touch)
            assertTrue("${take.pluck.name}: the reading sweeps ${take.sweep} cents in its first half second (limit $limit)", take.sweep <= limit)
        }
    }

    private companion object {
        /** Phase 97's goal for every string: the reading within this of the strobe from half a second on. */
        const val GOAL_CENTS = 2f

        /** Phase 97's goal for every string: the reading moves no more than this before half a second. */
        const val GOAL_SWEEP_CENTS = 5f

        /**
         * How far the median reading of a stretch may be from the strobe's figure for it, per open
         * string and touch: the goal where it holds today, else the measured worst of the two takes'
         * stretches (2026-12-05, all of them sharp) plus a margin: E2 pick +6.15, finger +2.24;
         * D3 pick +3.02, finger +4.06; G3 pick +2.78. Within the goal: A2 pick +1.54, finger +0.54;
         * G3 finger +1.95; B3 pick −0.91, finger −1.82; E4 pick −1.19, finger −0.78.
         */
        val SHARP_OF_STROBE_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 6.6f, ("E2" to Touch.FINGER) to 2.7f,
            ("A2" to Touch.PICK) to GOAL_CENTS, ("A2" to Touch.FINGER) to GOAL_CENTS,
            ("D3" to Touch.PICK) to 3.5f, ("D3" to Touch.FINGER) to 4.5f,
            ("G3" to Touch.PICK) to 3.2f, ("G3" to Touch.FINGER) to GOAL_CENTS,
            ("B3" to Touch.PICK) to GOAL_CENTS, ("B3" to Touch.FINGER) to GOAL_CENTS,
            ("E4" to Touch.PICK) to GOAL_CENTS, ("E4" to Touch.FINGER) to GOAL_CENTS,
        )

        /**
         * How far the reading may move from the first one shown to half a second after the pluck,
         * per open string and touch: the goal where it holds today, else the measured wider of the
         * two takes (2026-12-05) plus a margin: E2 pick 16.3, finger 24.4; A2 pick 6.0, finger 19.0;
         * G3 pick 8.0, finger 9.1; B3 pick 11.1. Within the goal: D3 pick 1.6, finger 1.1; B3 finger
         * 2.5; E4 pick 4.6, finger 0.9.
         */
        val SWEEP_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 17.5f, ("E2" to Touch.FINGER) to 26f,
            ("A2" to Touch.PICK) to 7f, ("A2" to Touch.FINGER) to 20.5f,
            ("D3" to Touch.PICK) to GOAL_SWEEP_CENTS, ("D3" to Touch.FINGER) to GOAL_SWEEP_CENTS,
            ("G3" to Touch.PICK) to 9f, ("G3" to Touch.FINGER) to 10f,
            ("B3" to Touch.PICK) to 12f, ("B3" to Touch.FINGER) to GOAL_SWEEP_CENTS,
            ("E4" to Touch.PICK) to GOAL_SWEEP_CENTS, ("E4" to Touch.FINGER) to GOAL_SWEEP_CENTS,
        )
    }
}

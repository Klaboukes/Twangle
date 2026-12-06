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
 * every string, on the owner's guitar through the Xiaomi 12X (`StrobeCompareReport`'s `yardstick`
 * and `theLead` print the figures). They are bounds on these recordings, never constants in the
 * detector.
 *
 * Since the fundamental leads the reading (`FundamentalLead`, the phase's second step, 2026-12-06)
 * the first goal holds on every take: the furthest stretch is 1.44 cents from the strobe, where the
 * detector's own reading was up to 6.15. The second is the next step's: the first reading shown is
 * still the detector's own, so on a string's first pluck the correction arrives inside the first
 * half second and the sweep grew by it on the wound strings (the D from 1.6 to 5.3 cents). A string
 * plucked again starts on the corrected reading and sweeps no more than it did. From half a second
 * on the needle is calmer than it was on most takes and within 0.05 cents rms of it on the rest.
 */
internal class StrobeYardstickTest {

    private val takes: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it) } }

    /** The same takes by the detector's own reading, the tuner until the fundamental led it: what "as it was" means below. */
    private val own: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it, it.frames(leadWithFundamental = false)) } }

    @Test
    fun `every quiet-room take is measured from half a second to two seconds after its pluck at least`() {
        assertEquals(24, takes.size)
        for (take in takes) {
            val stretches = take.stretches.map { it.from }
            assertTrue("${take.pluck.name}: stretches from $stretches", stretches.containsAll(listOf(0.5f, 1f)))
            assertTrue("${take.pluck.name}: no reading in the first half second", !take.sweep.isNaN())
            assertTrue("${take.pluck.name}: no wobble", !take.wobble.isNaN())
        }
        // One take's pluck came 1.9 s into its 4 s; the others reach past 2 s after it.
        assertEquals(23, takes.count { take -> take.stretches.any { it.from == 2f } })
    }

    @Test
    fun `from half a second on every take reads within two cents of the strobe`() {
        for (take in takes) {
            val limit = SHARP_OF_STROBE_CENTS.getValue(take.pluck.string.toString() to take.pluck.touch)
            assertTrue("the limit for ${take.pluck.name} is $limit", limit <= GOAL_CENTS)
            for (stretch in take.stretches) {
                assertTrue(
                    "${take.pluck.name}, ${stretch.from}-${stretch.to} s: the reading is ${stretch.sharp} cents from the strobe's ${stretch.strobe} (limit $limit)",
                    abs(stretch.sharp) <= limit,
                )
            }
        }
    }

    @Test
    fun `without the fundamental's lead the wound strings read sharp of the strobe`() {
        // What the lead is for, so the test above can't pass by the recordings changing: the
        // detector's own reading, 2026-12-05, the furthest stretch of each string's two picked takes.
        fun furthest(string: String, touch: Touch) = own.filter { it.pluck.string.toString() == string && it.pluck.touch == touch }.maxOf { it.furthest.sharp }
        assertEquals(6.15f, furthest("E2", Touch.PICK), 0.1f)
        assertEquals(3.02f, furthest("D3", Touch.PICK), 0.1f)
        assertEquals(4.06f, furthest("D3", Touch.FINGER), 0.1f)
        assertEquals(2.78f, furthest("G3", Touch.PICK), 0.1f)
        assertEquals(15, own.count { abs(it.furthest.sharp) <= GOAL_CENTS })
    }

    @Test
    fun `the first half second's sweep is no wider than measured`() {
        for (take in takes) {
            val limit = SWEEP_CENTS.getValue(take.pluck.string.toString() to take.pluck.touch)
            assertTrue("${take.pluck.name}: the reading sweeps ${take.sweep} cents in its first half second (limit $limit)", take.sweep <= limit)
        }
    }

    @Test
    fun `once the note rings the needle is about as calm as it was`() {
        // The roadmap asked that no take wobble more than with the detector's own reading. Measured
        // (2026-12-06, the glide taken out at both ends too, see StrobeYardstick): the mean over the
        // takes fell from 0.119 to 0.066 cents rms and the liveliest take's from 0.55 to 0.22. Nine
        // of the 24 still wobble more, by 0.001 to 0.05 cents: both finger-plucked D's in their last
        // third of a second, where the string is damped and its fundamental and partials part ways
        // (0.16, were 0.15 and 0.11), a picked D (0.08, was 0.04) and a finger-plucked A (0.05, was
        // 0.03) at a change between the two readings, which lie some tenths of a cent apart while a
        // string glides (the look runs a quarter of a second behind, the detector's reading doesn't),
        // and five by 0.012 or less. Slower changes and a look without its lag were measured and
        // cost more than that elsewhere (signal-pipeline.md, *Edge cases*). Held here: none by more
        // than 0.06, none over 0.25, the mean lower by 0.04.
        for ((take, was) in takes.zip(own)) {
            assertTrue("${take.pluck.name}: wobbles ${take.wobble} cents rms, the detector's own reading ${was.wobble}", take.wobble <= was.wobble + WOBBLE_MARGIN_CENTS)
            assertTrue("${take.pluck.name}: wobbles ${take.wobble} cents rms", take.wobble <= WOBBLE_CENTS)
        }
        val mean = takes.map { it.wobble }.average()
        val meanWas = own.map { it.wobble }.average()
        assertTrue("the takes wobble $mean cents rms on average, the detector's own reading $meanWas", mean <= meanWas - 0.04)
    }

    @Test
    fun `a string plucked again reads within two cents of the strobe and sweeps no more than it did`() {
        // Each take plucked again a second and a half after its pluck, as a player does while tuning.
        // The fundamental's offset from the detector's reading is remembered from the first pluck, so
        // the second starts on the corrected reading (`FundamentalLead`, the usual offset). The sweep
        // counts from the reading held through the new attack. Measured: within 1.3 cents of the
        // strobe, and the sweep at most 0.4 cents wider than the detector's own (the low E's 12 cents
        // are its attack's: the string itself is that sharp for a quarter of a second).
        for (pluck in RealPlucks.quietRoom) {
            val again = pluck.pluckedAgain()
            val led = StrobeYardstick(again)
            val was = StrobeYardstick(again, again.frames(leadWithFundamental = false))
            assertTrue("${again.name}: measured over ${led.stretches.map { it.from }}", led.stretches.size >= 2)
            for (stretch in led.stretches) {
                assertTrue("${again.name}, ${stretch.from}-${stretch.to} s: the reading is ${stretch.sharp} cents from the strobe's", abs(stretch.sharp) <= GOAL_CENTS)
            }
            assertTrue("${again.name}: sweeps ${led.sweep} cents in its first half second, the detector's own reading ${was.sweep}", led.sweep <= was.sweep + AGAIN_SWEEP_MARGIN_CENTS)
        }
    }

    private companion object {
        /** Phase 97's goal for every string: the reading within this of the strobe from half a second on. */
        const val GOAL_CENTS = 2f

        /** Phase 97's goal for every string: the reading moves no more than this before half a second. */
        const val GOAL_SWEEP_CENTS = 5f

        /**
         * How far the median reading of a stretch may be from the strobe's figure for it, per open
         * string and touch: the measured furthest of the two takes' stretches (2026-12-06, the
         * fundamental leading) plus a margin, all within the goal. Measured: E2 pick +1.39, finger
         * +1.02; A2 pick −1.21, finger +0.92; D3 pick −0.66, finger +0.48; G3 pick +1.00, finger
         * +0.67; B3 pick +1.18, finger −0.63; E4 pick −0.96, finger +0.45. Most of what is left is
         * sharp and in the first second: the look is half a second long, so while a string's
         * fundamental still glides down the reading runs up to a cent behind it. By the detector's
         * own reading (2026-12-05): E2 pick +6.15, finger +2.24; D3 pick +3.02, finger +4.06; G3 pick
         * +2.78, the rest within the goal.
         */
        val SHARP_OF_STROBE_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 1.7f, ("E2" to Touch.FINGER) to 1.4f,
            ("A2" to Touch.PICK) to 1.6f, ("A2" to Touch.FINGER) to 1.3f,
            ("D3" to Touch.PICK) to 0.9f, ("D3" to Touch.FINGER) to 0.8f,
            ("G3" to Touch.PICK) to 1.4f, ("G3" to Touch.FINGER) to 1.1f,
            ("B3" to Touch.PICK) to 1.6f, ("B3" to Touch.FINGER) to 1.1f,
            ("E4" to Touch.PICK) to 1.3f, ("E4" to Touch.FINGER) to 0.9f,
        )

        /**
         * How far the reading may move from the first one shown to half a second after the pluck,
         * per open string and touch: the goal where it holds, else the measured wider of the two
         * takes (2026-12-06) plus a margin: E2 pick 17.7, finger 24.4; A2 pick 5.8, finger 19.0;
         * D3 pick 5.3; G3 pick 9.0, finger 9.1; B3 pick 9.5. Within the goal: D3 finger 4.7; B3
         * finger 2.5; E4 pick 3.8, finger 1.6.
         *
         * **Three of these went up when the fundamental began to lead** (by the detector's own
         * reading, 2026-12-05: E2 pick 16.3, limit 17.5; D3 pick 1.6 and finger 1.1, within the goal;
         * G3 pick 7.9, limit 9): on a first pluck the first reading shown is the detector's own and
         * the fundamental's arrives about 0.3 s after the pluck, so the needle moves by what the
         * detector was wrong by (the D 3 to 4 cents, the low E 5 to 6 with its attack's glide on
         * top) inside the first half second instead of staying wrong. Being right from half a second
         * on costs that until the first reading itself is right, the phase's next step. The picked
         * B came down (11.1).
         */
        val SWEEP_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 18.2f, ("E2" to Touch.FINGER) to 26f,
            ("A2" to Touch.PICK) to 6.5f, ("A2" to Touch.FINGER) to 20.5f,
            ("D3" to Touch.PICK) to 5.8f, ("D3" to Touch.FINGER) to GOAL_SWEEP_CENTS,
            ("G3" to Touch.PICK) to 9.5f, ("G3" to Touch.FINGER) to 10f,
            ("B3" to Touch.PICK) to 10f, ("B3" to Touch.FINGER) to GOAL_SWEEP_CENTS,
            ("E4" to Touch.PICK) to GOAL_SWEEP_CENTS, ("E4" to Touch.FINGER) to GOAL_SWEEP_CENTS,
        )

        /** How much more than with the detector's own reading a take may wobble from half a second on (measured: 0.05 at most, a finger-plucked D). */
        const val WOBBLE_MARGIN_CENTS = 0.06f

        /** The liveliest take's wobble from half a second on (measured: 0.22, a finger-plucked low E, 0.55 by the detector's own reading). */
        const val WOBBLE_CENTS = 0.25f

        /** How much wider than with the detector's own reading a second pluck may sweep (measured: 0.4 at most). */
        const val AGAIN_SWEEP_MARGIN_CENTS = 0.5f
    }
}

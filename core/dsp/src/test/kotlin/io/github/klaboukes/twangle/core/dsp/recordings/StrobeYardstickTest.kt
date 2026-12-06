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
 * the first goal holds on every take: the furthest stretch is 1.33 cents from the strobe, where the
 * detector's own reading was up to 6.15. Since the calm start (its third step, the same day: a
 * pluck's first reading waits for its attack to pass and is the fundamental's already, `FundamentalLead`
 * and `PitchSmoother`) the second holds too: no take sweeps more than 2.8 cents, where fourteen
 * swept 5.6 to 24.4. The first reading shows 0.21 to 0.24 s after the pluck (`RealPluckTest`). A
 * string plucked again holds its reading through the new attack and sweeps 3.7 cents at most, but
 * the picked B (7.2), whose fundamental really is that far from where it was. From half a second
 * on the needle is calmer than by the detector's own reading on most takes and within 0.06 cents
 * rms of it on the rest.
 */
internal class StrobeYardstickTest {

    private val takes: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it) } }

    /** The same takes by the detector's own reading, the tuner until the fundamental led it: what "as it was" means below. */
    private val own: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it, it.frames(leadWithFundamental = false)) } }

    /** The same takes led by the fundamental but without the calm start: the first reading the detector's own of the attack. */
    private val uncalmed: List<StrobeYardstick> by lazy { RealPlucks.quietRoom.map { StrobeYardstick(it, it.frames(calmStart = false)) } }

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
    fun `no take sweeps more than five cents in its first half second`() {
        for (take in takes) {
            val limit = SWEEP_CENTS.getValue(take.pluck.string.toString() to take.pluck.touch)
            assertTrue("the limit for ${take.pluck.name} is $limit", limit <= GOAL_SWEEP_CENTS)
            assertTrue("${take.pluck.name}: the reading sweeps ${take.sweep} cents in its first half second (limit $limit)", take.sweep <= limit)
        }
    }

    @Test
    fun `without the calm start fourteen takes swept more than five cents`() {
        // What the calm start is for, so the test above can't pass by the recordings changing: the
        // tuner of 2026-12-06 before it, the wider of each string's two takes.
        fun widest(string: String, touch: Touch) = uncalmed.filter { it.pluck.string.toString() == string && it.pluck.touch == touch }.maxOf { it.sweep }
        assertEquals(17.7f, widest("E2", Touch.PICK), 0.1f)
        assertEquals(24.4f, widest("E2", Touch.FINGER), 0.1f)
        assertEquals(19.0f, widest("A2", Touch.FINGER), 0.1f)
        assertEquals(5.3f, widest("D3", Touch.PICK), 0.1f)
        assertEquals(9.1f, widest("G3", Touch.FINGER), 0.1f)
        assertEquals(9.5f, widest("B3", Touch.PICK), 0.1f)
        assertEquals(14, uncalmed.count { it.sweep > GOAL_SWEEP_CENTS })
        assertEquals(0, takes.count { it.sweep > GOAL_SWEEP_CENTS })
        // What it costs the reading from half a second on: the picked B's furthest stretches lie 0.33
        // and 0.15 cents further from the strobe (+1.19 and +1.33, were +0.85 and +1.18; its first
        // reading is the fundamental's now, 2 cents over the detector's, and the reading comes down
        // from there with the string), no other take more than 0.08, and the picked low E's and one
        // picked high E's are 0.16 to 0.33 nearer.
        for ((take, was) in takes.zip(uncalmed)) {
            val further = abs(take.furthest.sharp) - abs(was.furthest.sharp)
            val limit = if (take.pluck.string.toString() == "B3" && take.pluck.touch == Touch.PICK) 0.4f else 0.1f
            assertTrue("${take.pluck.name}: ${take.furthest.sharp} cents from the strobe, without the calm start ${was.furthest.sharp}", further <= limit)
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
        // The needle holds its reading through the new attack (`PitchSmoother`, settling) and goes
        // on from the fundamental's opening look, so the sweep, which counts from the held reading,
        // is what the string itself moved between the two plucks and little more. Measured: within
        // 1.2 cents of the strobe, and sweeps of 0.4 to 3.7 cents where the detector's own reading
        // swept up to 11.5 (the low E, its attack's glide) and the tuner before the calm start as much.
        // **But the picked B: 5.6 and 7.2 cents, over the goal, and the second wider than it was**
        // (5.9; the limit was the detector's own 5.7 plus 0.5). By the strobe the string itself is
        // 6.5 and 7.3 cents sharper a fifth of a second after the second pluck than it was before it:
        // the B's fundamental starts that sharp and falls for a second, and the first reading now
        // says so, where the detector read 2 cents under it there.
        for (pluck in RealPlucks.quietRoom) {
            val again = pluck.pluckedAgain()
            val led = StrobeYardstick(again)
            val was = StrobeYardstick(again, again.frames(leadWithFundamental = false))
            assertTrue("${again.name}: measured over ${led.stretches.map { it.from }}", led.stretches.size >= 2)
            for (stretch in led.stretches) {
                assertTrue("${again.name}, ${stretch.from}-${stretch.to} s: the reading is ${stretch.sharp} cents from the strobe's", abs(stretch.sharp) <= GOAL_CENTS)
            }
            val limit = AGAIN_SWEEP_CENTS.getValue(pluck.string.toString() to pluck.touch)
            assertTrue("${again.name}: sweeps ${led.sweep} cents in its first half second (limit $limit), the detector's own reading ${was.sweep}", led.sweep <= limit)
            if (pluck.string.toString() == "B3" && pluck.touch == Touch.PICK) {
                // The string's own step, by the strobe: from the 0.3 s before the second pluck to the 0.1 s before its first reading.
                val first = again.secondsOf(again.frames().first { it.isShown && !it.settling && again.secondsOf(it) > 0.1f })
                val string = pluck.strobe.cents(first - 0.1f, first) - pluck.strobe.cents(1.2f, 1.5f)
                assertTrue("${again.name}: sweeps ${led.sweep} cents, the string itself moved $string", led.sweep <= string + AGAIN_SWEEP_MARGIN_CENTS)
            } else {
                assertTrue("the limit for ${again.name} is $limit", limit <= GOAL_SWEEP_CENTS)
                assertTrue("${again.name}: sweeps ${led.sweep} cents, the detector's own reading ${was.sweep}", led.sweep <= was.sweep + AGAIN_SWEEP_MARGIN_CENTS)
            }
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
         * fundamental leading, with the calm start) plus a margin, all within the goal. Measured: E2
         * pick +1.07, finger +1.02; A2 pick −1.18, finger +0.92; D3 pick −0.66, finger +0.48; G3 pick
         * +1.04, finger +0.68; B3 pick +1.33, finger −0.71; E4 pick −0.96, finger +0.45. Most of what
         * is left is sharp and in the first second: the look is half a second long, so while a
         * string's fundamental still glides down the reading runs up to a cent behind it. Before the
         * calm start the picked low E's was +1.39 (its limit came down from 1.7) and the B's +1.18
         * and −0.63: its first reading is the fundamental's now, 2 cents over the detector's, and
         * the reading comes down from there with the string. By the detector's own reading
         * (2026-12-05): E2 pick +6.15, finger +2.24; D3 pick +3.02, finger +4.06; G3 pick +2.78, the
         * rest within the goal.
         */
        val SHARP_OF_STROBE_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 1.4f, ("E2" to Touch.FINGER) to 1.4f,
            ("A2" to Touch.PICK) to 1.6f, ("A2" to Touch.FINGER) to 1.3f,
            ("D3" to Touch.PICK) to 0.9f, ("D3" to Touch.FINGER) to 0.8f,
            ("G3" to Touch.PICK) to 1.4f, ("G3" to Touch.FINGER) to 1.1f,
            ("B3" to Touch.PICK) to 1.6f, ("B3" to Touch.FINGER) to 1.1f,
            ("E4" to Touch.PICK) to 1.3f, ("E4" to Touch.FINGER) to 0.9f,
        )

        /**
         * How far the reading may move from the first one shown to half a second after the pluck,
         * per open string and touch: the measured wider of the two takes (2026-12-06, with the calm
         * start) plus half a cent, all within the goal: E2 pick 0.7, finger 1.7; A2 pick 2.3, finger
         * 1.5; D3 pick 0.7, finger 0.3; G3 pick 2.8, finger 1.1; B3 pick 2.6, finger 1.0; E4 pick
         * 0.6, finger 0.7. What is left on the A, G and B is the string: by the strobe their
         * fundamentals fall 2 to 4 cents between a fifth and a half of a second after the pluck.
         *
         * Before the calm start (the same day, the first reading the detector's own of the attack):
         * E2 pick 17.7, finger 24.4; A2 pick 5.8, finger 19.0; D3 pick 5.3, finger 4.7; G3 pick 9.0,
         * finger 9.1; B3 pick 9.5, finger 2.5; E4 pick 3.8, finger 1.6. By the detector's own
         * reading (2026-12-05): E2 pick 16.3, D3 pick 1.6 and finger 1.1, G3 pick 7.9, B3 pick 11.1.
         * The limits were 18.2 and 26, 6.5 and 20.5, 5.8 and 5, 9.5 and 10, 10 and 5, 5 and 5.
         */
        val SWEEP_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 1.2f, ("E2" to Touch.FINGER) to 2.2f,
            ("A2" to Touch.PICK) to 2.8f, ("A2" to Touch.FINGER) to 2f,
            ("D3" to Touch.PICK) to 1.2f, ("D3" to Touch.FINGER) to 0.8f,
            ("G3" to Touch.PICK) to 3.3f, ("G3" to Touch.FINGER) to 1.6f,
            ("B3" to Touch.PICK) to 3.1f, ("B3" to Touch.FINGER) to 1.5f,
            ("E4" to Touch.PICK) to 1.1f, ("E4" to Touch.FINGER) to 1.2f,
        )

        /**
         * How far a second pluck's reading may sweep, from the reading held through its attack to
         * half a second after it, per open string and touch: the measured wider of the two takes
         * (2026-12-06) plus half a cent: E2 pick 2.1, finger 2.0; A2 pick 3.7, finger 2.9; D3 pick
         * 1.6, finger 0.8; G3 pick 3.5, finger 0.8; B3 pick 7.2, finger 3.5; E4 pick 2.4, finger
         * 1.1. Before the calm start: E2 11.5 and 11.0, A2 3.3 and 7.5, D3 3.1 and 1.4, G3 5.1 and
         * 9.5, B3 5.9 and 4.5, E4 3.5 and 1.1. **The picked B's is over the goal and went up** (the
         * test says why: it is the string's own step); the picked A's went up 0.4, within the goal.
         */
        val AGAIN_SWEEP_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 2.6f, ("E2" to Touch.FINGER) to 2.5f,
            ("A2" to Touch.PICK) to 4.2f, ("A2" to Touch.FINGER) to 3.4f,
            ("D3" to Touch.PICK) to 2.1f, ("D3" to Touch.FINGER) to 1.3f,
            ("G3" to Touch.PICK) to 4f, ("G3" to Touch.FINGER) to 1.3f,
            ("B3" to Touch.PICK) to 7.7f, ("B3" to Touch.FINGER) to 4f,
            ("E4" to Touch.PICK) to 2.9f, ("E4" to Touch.FINGER) to 1.6f,
        )

        /** How much more than with the detector's own reading a take may wobble from half a second on (measured: 0.05 at most, a finger-plucked D). */
        const val WOBBLE_MARGIN_CENTS = 0.06f

        /** The liveliest take's wobble from half a second on (measured: 0.22, a finger-plucked low E, 0.55 by the detector's own reading). */
        const val WOBBLE_CENTS = 0.25f

        /**
         * How much wider than with the detector's own reading a second pluck may sweep (measured: 0.1
         * at most, a finger-plucked high E), and the picked B's than its string's own step by the
         * strobe (measured: 0.1 under it).
         */
        const val AGAIN_SWEEP_MARGIN_CENTS = 0.5f
    }
}

package io.github.klaboukes.twangle.core.dsp.smoothing

import io.github.klaboukes.twangle.core.dsp.allocatedBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InTuneDetectorTest {

    /** One hop at 48 kHz, as on the phone. */
    private val frame = 1024f / 48_000f

    private var detector = InTuneDetector()

    /** Feeds [cents] for [seconds] worth of frames and returns the last result. */
    private fun hold(cents: Float, seconds: Float, settling: Boolean = false): Boolean {
        var result = false
        repeat((seconds / frame).toInt()) { result = detector.update(cents, frame, settling) }
        return result
    }

    @Test
    fun `needs 300 ms within 2 cents`() {
        repeat(14) { assertFalse(detector.update(1.9f, frame)) } // 14 frames ≈ 299 ms
        assertTrue(detector.update(1.9f, frame))
    }

    @Test
    fun `just outside 2 cents is never in tune`() {
        assertFalse(hold(2.1f, 2f))
        assertFalse(hold(-3.9f, 2f))
    }

    @Test
    fun `exactly the hold time counts`() {
        val exact = InTuneDetector(holdSeconds = 10 * frame)
        repeat(9) { assertFalse(exact.update(0f, frame)) }
        assertTrue(exact.update(0f, frame))
    }

    @Test
    fun `leaving the window before 300 ms starts the wait over`() {
        hold(-1.5f, 0.25f)
        detector.update(3f, frame)
        assertFalse(hold(-1.5f, 0.25f))
        assertTrue(hold(-1.5f, 0.1f))
    }

    @Test
    fun `hovering between 2 and 4 cents stays in tune once reached`() {
        hold(0f, 0.4f)
        assertTrue(hold(3.5f, 1f))
        assertTrue(hold(-3.9f, 1f))
    }

    @Test
    fun `drifting past 4 cents ends it, and it has to be earned again`() {
        hold(0f, 0.4f)
        assertFalse(detector.update(4.5f, frame))
        assertFalse(hold(1f, 0.2f))
        assertTrue(hold(1f, 0.15f))
    }

    // Until Phase 89 a NaN compared false with both edges: once in tune it stayed in tune.
    @Test
    fun `a missing reading is not in tune and starts the hold over`() {
        hold(0f, 0.4f)
        assertFalse(detector.update(Float.NaN, frame))
        assertFalse(detector.inTune)
        assertFalse("the hold starts over", hold(1f, 0.25f))
        assertTrue(hold(1f, 0.1f))
    }

    @Test
    fun `reset clears the state`() {
        hold(0f, 0.4f)
        detector.reset()
        assertFalse(detector.inTune)
        assertFalse(detector.update(0f, frame))
    }

    @Test
    fun `the default window is 2 cents in, 4 out, 300 ms, and the relaxed one 5 in, 7 out`() {
        val default = InTuneDetector()
        assertEquals(2f, default.enterCents)
        assertEquals(4f, default.exitCents)
        assertEquals(0.3f, default.holdSeconds)
        assertEquals(7f, default.pluckExitCents)
        assertEquals(0.5f, default.pluckSeconds)
        assertEquals(5f, InTuneDetector.RELAXED_ENTER_CENTS)
        assertEquals(7f, InTuneDetector.RELAXED_EXIT_CENTS)
        assertEquals("a relaxed window's edge after a pluck is as much wider", 10f, InTuneDetector(5f, 7f).pluckExitCents)
    }

    // ---- A string plucked again while in tune (Phase 97): its sharp start is the string, not a string out of tune.

    @Test
    fun `a string plucked again while in tune stays in tune up to 7 cents for half a second after its attack`() {
        hold(0.5f, 0.4f)
        // The attack: the reading holds still (the chain's calm start), nine frames.
        repeat(9) { assertTrue(detector.update(0.5f, frame, settling = true)) }
        assertTrue("6.5 cents just after the attack", hold(6.5f, 0.2f))
        assertTrue("falling back inside the release", hold(3.9f, 2f))
        // The half second is long over: now 6.5 cents is out.
        assertFalse(detector.update(6.5f, frame))
    }

    @Test
    fun `the wider edge ends half a second after the attack, and past 7 cents it never holds`() {
        hold(0f, 0.4f)
        hold(0f, 0.2f, settling = true)
        assertTrue(hold(6f, 0.45f))
        assertFalse("0.55 s after the attack", hold(6f, 0.1f))
        detector.reset()
        hold(0f, 0.4f)
        hold(0f, 0.2f, settling = true)
        assertFalse(detector.update(7.2f, frame))
    }

    @Test
    fun `the half second counts from the attack's end, however long the attack`() {
        hold(0f, 0.4f)
        hold(0f, 1f, settling = true)
        assertTrue(hold(6f, 0.45f))
        assertFalse(hold(6f, 0.1f))
    }

    @Test
    fun `without a new pluck nothing is wider, and a pluck lets no string in`() {
        hold(0f, 0.4f)
        assertFalse(detector.update(4.5f, frame))
        // Not in tune at its pluck: 3 cents is as far out after it as before.
        detector.reset()
        hold(3f, 0.2f, settling = true)
        assertFalse(hold(3f, 2f))
        // And an attack before in tune is earned gives nothing later.
        detector.reset()
        hold(1f, 0.2f, settling = true)
        assertTrue(hold(1f, 0.4f))
        assertFalse(detector.update(4.5f, frame))
    }

    @Test
    fun `a detector made without the wider edge lets go past its exit after a pluck too`() {
        detector = InTuneDetector(2f, 3f, pluckExitCents = 3f)
        hold(0f, 0.4f)
        hold(0f, 0.2f, settling = true)
        assertFalse(detector.update(3.5f, frame))
    }

    @Test
    fun `allocates nothing per frame`() {
        val bytes = allocatedBytes { repeat(1_000) { detector.update(if (it % 50 < 25) 1f else 9f, frame, it % 7 == 0) } }
        assertEquals(0L, bytes)
    }
}

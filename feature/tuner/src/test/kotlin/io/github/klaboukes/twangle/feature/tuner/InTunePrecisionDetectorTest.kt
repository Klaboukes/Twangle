package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's two in-tune windows ([forPrecision]); the detector itself is tested in :core:dsp. */
class InTunePrecisionDetectorTest {

    /** One hop at 48 kHz, as on the phone. */
    private val frame = 1024f / 48_000f

    private var detector = InTuneDetector()

    /** Feeds [cents] for [seconds] worth of frames and returns the last result. */
    private fun hold(cents: Float, seconds: Float): Boolean {
        var result = false
        repeat((seconds / frame).toInt()) { result = detector.update(cents, frame) }
        return result
    }

    @Test
    fun `precise is the window everyone has, the detector's own`() {
        val precise = InTuneDetector.forPrecision(InTunePrecision.PRECISE)
        assertEquals(2f, precise.enterCents)
        assertEquals(4f, precise.exitCents)
        assertEquals(0.3f, precise.holdSeconds)
        assertEquals(InTunePrecision.PRECISE, InTunePrecision.DEFAULT)
        val own = InTuneDetector()
        assertEquals(own.enterCents, precise.enterCents)
        assertEquals(own.exitCents, precise.exitCents)
        assertEquals(own.pluckExitCents, precise.pluckExitCents)
        assertEquals(2f, InTuneDetector.enterCentsFor(InTunePrecision.DEFAULT))
        assertEquals(4f, InTuneDetector.exitCentsFor(InTunePrecision.DEFAULT))
    }

    @Test
    fun `relaxed is the choice, 5 cents let go past 7`() {
        val relaxed = InTuneDetector.forPrecision(InTunePrecision.RELAXED)
        assertEquals(5f, relaxed.enterCents)
        assertEquals(7f, relaxed.exitCents)
        assertEquals(0.3f, relaxed.holdSeconds)
        assertEquals(5f, InTuneDetector.enterCentsFor(InTunePrecision.RELAXED))
        assertEquals(7f, InTuneDetector.exitCentsFor(InTunePrecision.RELAXED))
    }

    @Test
    fun `relaxed counts 4 cents as in tune`() {
        detector = InTuneDetector.forPrecision(InTunePrecision.RELAXED)
        assertTrue(hold(4f, 0.4f))
        assertTrue(hold(-4.9f, 1f))
    }

    @Test
    fun `precise needs 300 ms within 2 cents`() {
        detector = InTuneDetector.forPrecision(InTunePrecision.PRECISE)
        repeat(14) { assertFalse(detector.update(-1.9f, frame)) }
        assertTrue(detector.update(-1.9f, frame))
    }

    @Test
    fun `precise never counts 4 cents as in tune`() {
        detector = InTuneDetector.forPrecision(InTunePrecision.PRECISE)
        assertFalse(hold(4f, 2f))
        assertFalse(hold(-2.1f, 2f))
    }

    @Test
    fun `precise holds between 2 and 4 cents once reached`() {
        detector = InTuneDetector.forPrecision(InTunePrecision.PRECISE)
        hold(0f, 0.4f)
        assertTrue(hold(2.5f, 1f))
        assertTrue(hold(-4f, 1f))
    }

    @Test
    fun `precise drifting past 4 cents ends it, and it has to be earned again`() {
        detector = InTuneDetector.forPrecision(InTunePrecision.PRECISE)
        hold(0f, 0.4f)
        assertFalse(detector.update(4.2f, frame))
        assertFalse(hold(1f, 0.2f))
        assertTrue(hold(1f, 0.15f))
    }
}

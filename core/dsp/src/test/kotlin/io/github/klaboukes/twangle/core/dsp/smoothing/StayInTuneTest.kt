package io.github.klaboukes.twangle.core.dsp.smoothing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StayInTuneTest {
    private val frame = 0.02f
    private val stay = StayInTune()

    private fun feed(cents: Float, seconds: Float, settling: Boolean = false): Boolean {
        repeat((seconds / frame).roundToInt()) { stay.update(cents, frame, 2f, 4f, settling) }
        return stay.stayed
    }

    @Test
    fun `a second within the window, and not sooner`() {
        assertFalse(feed(1.5f, 0.98f))
        assertTrue(feed(-1.5f, 0.02f))
    }

    @Test
    fun `a peg turned slowly past the note never stays`() {
        // 5 cents a second, so 0.8 s within the window: in tune shows (0.3 s), but the string isn't done.
        val detector = InTuneDetector()
        var shown = false
        for (i in 0..200) {
            val cents = -10f + i * 5f * frame
            shown = detector.update(cents, frame) || shown
            assertFalse("at $cents", stay.update(cents, frame, 2f, 4f))
        }
        assertTrue(shown)
    }

    @Test
    fun `a short slip doesn't start it over, a longer one does`() {
        feed(0f, 0.6f)
        feed(2.8f, 0.1f)
        assertTrue(feed(0f, 0.4f))
        stay.reset()
        feed(0f, 0.9f)
        feed(2.8f, 0.3f)
        assertFalse(feed(0f, 0.9f))
        assertTrue(feed(0f, 0.1f))
    }

    @Test
    fun `a pluck's sharp start doesn't start it over, so short notes add up`() {
        feed(0f, 0.6f)
        // Plucked again: the attack, then 5 cents sharp for 0.4 s, then where it rings.
        feed(0f, 0.2f, settling = true)
        feed(5f, 0.4f)
        assertTrue(feed(0.5f, 0.4f))
    }

    @Test
    fun `time the sound guide sounded counts between two readings in the window only`() {
        feed(0f, 0.3f)
        repeat(100) { stay.unheard(frame) }
        assertFalse("0.6 s of the bell's 2 s", feed(0f, 0.08f))
        assertTrue(feed(0f, 0.02f))
        stay.reset()
        feed(0f, 0.3f)
        repeat(30) { stay.unheard(frame) }
        feed(3f, 0.02f)
        assertFalse("off after it", feed(0f, 0.6f))
    }

    @Test
    fun `once stayed it holds to the exit margin`() {
        assertTrue(feed(0f, 1f))
        assertTrue(feed(3.5f, 2f))
        assertTrue("a moment past it", feed(5f, 0.1f))
        assertFalse(feed(5f, 0.2f))
        assertEquals(false, feed(3.5f, 2f))
    }
}

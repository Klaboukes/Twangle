package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.TunerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [StringOrder] and [RingingString] (Phase 98, *One string at a time*). */
class StringByStringTest {

    private val frame = 0.02f
    private val tuning = Tunings.STANDARD
    private val listening = TunerUiState.Listening(TunerMode.AUTO, tuning)

    private fun detected(string: Int, inTune: Boolean) = TunerUiState.Detected(
        mode = TunerMode.AUTO,
        tuning = tuning,
        noteName = "E",
        octave = 2,
        frequencyHz = 82.4f,
        cents = if (inTune) 0f else -30f,
        targetString = string,
        lockedString = string,
        inTune = inTune,
    )

    @Test
    fun `the next string is the next one up not ticked off, then from the lowest`() {
        assertEquals(0, StringOrder.nextNotTuned(0L, 6, after = StringOrder.NO_STRING))
        assertEquals(1, StringOrder.nextNotTuned(0b1L, 6, after = 0))
        assertEquals(4, StringOrder.nextNotTuned(0b001111L, 6, after = 2))
        // After the highest, back to the lowest left: a tap on the 4th string, then 5 and 6, then 1 to 3.
        assertEquals(0, StringOrder.nextNotTuned(0b111000L, 6, after = 5))
        assertEquals(2, StringOrder.nextNotTuned(0b111011L, 6, after = 5))
        assertEquals(StringOrder.NO_STRING, StringOrder.nextNotTuned(0b111111L, 6, after = 3))
    }

    private val pauseFrames = (StringOrder.PAUSE_SECONDS / frame).toInt()

    /** Feeds [state] for the whole pause but its last frame: the lock stays. */
    private fun StringOrder.waitsOut(state: TunerUiState, locked: Int, tuned: Long) =
        repeat(pauseFrames - 1) { assertEquals("frame $it", StringOrder.KEEP, update(state, tuning, locked, tuned, false)) }

    @Test
    fun `it locks the lowest string first, and moves on a pause after that one was in tune`() {
        val order = StringOrder(frame)
        assertEquals(0, order.update(listening, tuning, locked = null, tuned = 0L, resting = false))
        assertEquals(StringOrder.KEEP, order.update(detected(0, inTune = false), tuning, 0, 0L, false))
        assertFalse(order.pausing)
        assertEquals(StringOrder.KEEP, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
        assertTrue(order.pausing)
        repeat(pauseFrames - 2) { assertEquals("quiet, in the pause", StringOrder.KEEP, order.update(listening, tuning, 0, 0b1L, false)) }
        assertEquals(1, order.update(listening, tuning, 0, 0b1L, false))
        assertFalse(order.pausing)
        assertEquals(0, order.movedFrom)
        assertEquals(StringOrder.KEEP, order.update(listening, tuning, 1, 0b1L, false))
        assertEquals(StringOrder.NO_STRING, order.movedFrom)
    }

    @Test
    fun `a string still ringing in tune is moved on from after the same pause`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        order.waitsOut(detected(0, inTune = true), 0, 0b1L)
        assertEquals(1, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
    }

    @Test
    fun `the pause starts once the voice has finished, and ends when the string is turned out of tune`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        order.waitsOut(detected(0, inTune = true), 0, 0b1L)
        order.voiceSpeaks()
        order.waitsOut(detected(0, inTune = true), 0, 0b1L)
        // Turned again: a pluck's sharp start isn't that, 0.6 s is.
        val off = Math.round(StringOrder.OFF_SECONDS / frame)
        repeat(off - 1) { assertFalse(order.hearsOff(detected(0, inTune = false), 4f)) }
        assertFalse("back in tune", order.hearsOff(detected(0, inTune = true), 4f))
        repeat(off - 1) {
            assertFalse(order.hearsOff(detected(0, inTune = false), 4f))
            assertEquals("the pause doesn't run on", StringOrder.KEEP, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
        }
        assertTrue(order.hearsOff(detected(0, inTune = false), 4f))
        assertFalse(order.pausing)
        // Fallen quiet off its note: the order waits for this string.
        repeat(3 * pauseFrames) { assertEquals(StringOrder.KEEP, order.update(listening, tuning, 0, 0b1L, false)) }
        order.waitsOut(detected(0, inTune = true), 0, 0b1L)
        assertEquals(1, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
    }

    @Test
    fun `in tune for a moment only, it doesn't move on`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        val passing = detected(0, inTune = true).copy(stayedInTune = false)
        repeat(pauseFrames * 2) { assertEquals(StringOrder.KEEP, order.update(passing, tuning, 0, 0L, false)) }
        repeat(pauseFrames * 2) { assertEquals(StringOrder.KEEP, order.update(listening, tuning, 0, 0L, false)) }
    }

    @Test
    fun `another string played ends the pause, the same string plucked again doesn't`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        order.update(detected(0, inTune = true), tuning, 0, 0b1L, false)
        val hz = 82.41f
        repeat(20) {
            assertFalse("the attack", order.hearsAnother(reading(110f, settling = true), hz))
            assertFalse("a little sharp", order.hearsAnother(reading(83f), hz))
            assertFalse("nothing", order.hearsAnother(reading(0f), hz))
        }
        val frames = Math.round(StringOrder.ANOTHER_SECONDS / frame)
        repeat(frames - 1) {
            assertTrue(order.hearsAnother(reading(110f), hz))
            assertEquals(StringOrder.KEEP, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
        }
        assertTrue(order.hearsAnother(reading(110f), hz))
        assertEquals(1, order.update(detected(0, inTune = true), tuning, 0, 0b1L, false))
    }

    @Test
    fun `a tapped string ticked off already moves on only once it is in tune again`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        // The player taps the 4th string, ticked off already, to check it: it stays locked while nothing is heard.
        assertEquals(StringOrder.KEEP, order.update(listening, tuning, 3, 0b001111L, false))
        assertEquals(StringOrder.KEEP, order.update(detected(3, inTune = false), tuning, 3, 0b001111L, false))
        order.waitsOut(detected(3, inTune = true), 3, 0b001111L)
        assertEquals("the order goes on from it", 4, order.update(listening, tuning, 3, 0b001111L, false))
    }

    @Test
    fun `with every string in tune the lock lets go, and a string that lost its tick is locked again`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0b011111L, false)
        order.waitsOut(detected(5, inTune = true), 5, 0b111111L)
        assertEquals(StringOrder.NO_LOCK, order.update(listening, tuning, 5, 0b111111L, false))
        assertEquals(StringOrder.KEEP, order.update(listening, tuning, null, 0b111111L, false))
        assertEquals(2, order.update(listening, tuning, null, 0b111011L, false))
    }

    @Test
    fun `let go by hand, it rests until the player taps a string`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        assertEquals(StringOrder.KEEP, order.update(listening, tuning, null, 0L, resting = true))
        assertEquals(StringOrder.KEEP, order.update(detected(1, inTune = true), tuning, null, 0b10L, resting = true))
    }

    @Test
    fun `the strum check lets the order's own lock go, never the player's`() {
        val order = StringOrder(frame)
        assertEquals(0, order.update(listening, tuning, null, 0L, false))
        assertEquals(StringOrder.NO_LOCK, order.pause(0))
        assertEquals(StringOrder.KEEP, order.pause(null))
        assertEquals(0, order.update(listening, tuning, null, 0L, false))
        assertEquals("a tapped string", StringOrder.KEEP, order.pause(3))
    }

    @Test
    fun `a new session or tuning starts from the lowest string`() {
        val order = StringOrder(frame)
        order.update(listening, tuning, null, 0L, false)
        order.start()
        assertEquals(0, order.update(listening, tuning, 4, 0L, false))
        assertEquals(0, order.update(listening, Tunings.DROP_D, 2, 0L, false))
        assertEquals(StringOrder.KEEP, order.update(listening, Tunings.DROP_D, 0, 0L, false))
    }

    private fun reading(hz: Float, settling: Boolean = false) =
        PitchReading(frequencyHz = hz, confidence = if (hz > 0f) 0.9f else 0f, levelDbfs = -30f, gateOpen = hz > 0f, settling = settling)

    @Test
    fun `the string just tuned is set aside while it rings, in any octave`() {
        val ringing = RingingString(frame)
        ringing.start(82.41f)
        assertTrue(ringing.holds(reading(82.5f)))
        assertTrue("read an octave up", ringing.holds(reading(164.6f)))
        assertTrue("a frame without a pitch", ringing.holds(reading(0f)))
        assertTrue(ringing.holds(reading(82.3f)))
    }

    @Test
    fun `another note, a new pluck or a quiet string ends the wait`() {
        val ringing = RingingString(frame)
        ringing.start(82.41f)
        assertFalse("the A string", ringing.holds(reading(110f)))
        assertFalse(ringing.holding)

        ringing.start(82.41f)
        assertFalse("a new pluck's attack", ringing.holds(reading(82.41f, settling = true)))

        ringing.start(82.41f)
        val quiet = (RingingString.QUIET_SECONDS / frame).toInt()
        repeat(quiet - 1) { assertTrue(ringing.holds(reading(0f))) }
        assertFalse("fallen quiet", ringing.holds(reading(0f)))
    }

    @Test
    fun `cents are folded into one octave`() {
        assertEquals(0f, RingingString.octaveCents(220f, 110f), 0.01f)
        assertEquals(500f, RingingString.octaveCents(110f, 82.407f), 0.5f)
        assertEquals(-500f, RingingString.octaveCents(82.407f, 110f), 0.5f)
    }
}

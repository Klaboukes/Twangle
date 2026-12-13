package io.github.klaboukes.twangle.feature.metronome.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaidTempoTest {

    @Test
    fun `presses are said once, at the tempo they stopped on`() {
        val said = SaidTempo(96)
        for (bpm in 95 downTo 92) {
            said.pressed(TempoPress.STEP)
            said.followed(bpm)
            assertEquals("nothing said while the presses go on", 96, said.said)
        }
        said.settled(92)
        assertEquals(92, said.said)
        assertTrue(said.live)
        assertEquals(4, said.presses)
    }

    @Test
    fun `another change is stated without being announced`() {
        val said = SaidTempo(96)
        said.pressed(TempoPress.STEP)
        said.settled(97)
        assertTrue(said.live)
        // The ruler, a used Listen tempo, the trainer climbing.
        said.followed(110)
        assertEquals(110, said.said)
        assertFalse(said.live)
    }

    @Test
    fun `presses that end where they began say nothing new`() {
        val said = SaidTempo(96)
        said.pressed(TempoPress.STEP)
        said.followed(97)
        said.pressed(TempoPress.STEP)
        said.followed(96)
        said.settled(96)
        assertEquals(96, said.said)
        assertFalse(said.live)
        // And the next change by another way is followed again.
        said.followed(100)
        assertEquals(100, said.said)
    }

    @Test
    fun `a stepper waits a second, a tap a beat and a half`() {
        assertEquals(STEP_QUIET_MILLIS, quietMillis(TempoPress.STEP, 92))
        assertEquals(1_500L, quietMillis(TempoPress.TAP, 60))
        assertEquals("never sooner than a stepper", STEP_QUIET_MILLIS, quietMillis(TempoPress.TAP, 200))
        assertEquals("never past the taps' own reset", 2_100L, quietMillis(TempoPress.TAP, 30))
    }
}

package io.github.klaboukes.twangle.feature.settings.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A4's value said for TalkBack (Phase 99): the player's presses once they stop, anything else stated silently. */
class SaidValueTest {

    @Test
    fun `presses are said once they stop, not each step`() {
        val said = SaidValue(440)
        said.pressed()
        said.followed(441)
        said.pressed()
        said.followed(442)
        assertEquals("kept while the presses go on", 440, said.said)
        assertFalse(said.live)
        said.settled(442)
        assertEquals(442, said.said)
        assertTrue(said.live)
    }

    @Test
    fun `the slider is stated without being announced`() {
        val said = SaidValue(440)
        said.followed(445)
        assertEquals(445, said.said)
        assertFalse(said.live)
        said.pressed()
        said.settled(446)
        assertTrue(said.live)
        said.followed(450)
        assertEquals(450, said.said)
        assertFalse("the slider after a press says itself", said.live)
    }

    @Test
    fun `the region is quiet from a press until the presses stop, so the last value isn't said again`() {
        val said = SaidValue(440)
        said.pressed()
        said.settled(442)
        assertTrue(said.live)
        said.pressed()
        assertFalse("the slider moves under the press, still stating 442", said.live)
        assertEquals(442, said.said)
        said.settled(440)
        assertTrue(said.live)
        assertEquals(440, said.said)
    }

    @Test
    fun `presses that end where they started say nothing`() {
        val said = SaidValue(440)
        said.pressed()
        said.pressed()
        said.settled(440)
        assertFalse(said.live)
        assertEquals(2, said.presses)
    }
}

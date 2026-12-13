package io.github.klaboukes.twangle.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchSaidTempoTest {

    @Test
    fun `turns are said once, at the tempo they stopped on`() {
        val said = WatchSaidTempo(120)
        for (bpm in 121..126) {
            said.turned()
            said.followed(bpm)
            assertEquals("nothing said while the turns go on", 120, said.shown(bpm))
            assertFalse(said.live)
        }
        said.settled(126)
        assertEquals(126, said.shown(126))
        assertTrue(said.live)
        assertEquals(6, said.turns)
    }

    @Test
    fun `the slider and the page opening are stated at once without being announced`() {
        val said = WatchSaidTempo(120)
        said.turned()
        said.settled(121)
        assertTrue(said.live)
        // TalkBack's swipe: it says the slider's value itself.
        said.followed(125)
        assertEquals(125, said.shown(125))
        assertFalse(said.live)
    }

    @Test
    fun `without turns the words follow the tempo shown`() {
        val said = WatchSaidTempo(120)
        assertEquals(96, said.shown(96))
        assertFalse(said.live)
    }

    @Test
    fun `turns that end where they began say nothing new`() {
        val said = WatchSaidTempo(120)
        said.turned()
        said.followed(121)
        said.turned()
        said.followed(120)
        said.settled(120)
        assertEquals(120, said.shown(120))
        assertFalse(said.live)
    }
}

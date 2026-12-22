package io.github.klaboukes.twangle.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The spoken guide's queue (Phase 98): never cuts the voice off, never falls more than one text behind. */
class SpokenQueueTest {

    @Test
    fun `a text waits for the engine, then is said as it gets ready`() {
        val queue = SpokenQueue()
        assertNull(queue.offer("Play the E 2 string"))
        assertEquals("Play the E 2 string", queue.ready())
        assertTrue(queue.busy)
    }

    @Test
    fun `while the voice speaks only the newest text waits, said once it is done`() {
        val queue = SpokenQueue()
        queue.ready()
        assertEquals("Tighten, E 2, 12 cents flat", queue.offer("Tighten, E 2, 12 cents flat"))
        assertNull(queue.offer("Tighten, 8 cents"))
        assertNull(queue.offer("In tune"))
        assertEquals("the newest, not the one before it", "In tune", queue.finished())
        assertNull("nothing more waits", queue.finished())
        assertFalse(queue.busy)
    }

    @Test
    fun `a free voice says a text at once`() {
        val queue = SpokenQueue()
        queue.ready()
        assertEquals("In tune", queue.offer("In tune"))
        assertNull(queue.finished())
        assertEquals("Next: A 2", queue.offer("Next: A 2"))
    }

    @Test
    fun `an engine that died has its text said by the next one, unless a newer one waits`() {
        val queue = SpokenQueue()
        queue.ready()
        queue.offer("Tighten, 12 cents")
        queue.lost("Tighten, 12 cents")
        assertFalse(queue.ready)
        assertFalse(queue.busy)
        assertEquals("Tighten, 12 cents", queue.ready())

        assertNull(queue.offer("In tune"))
        queue.lost("Tighten, 12 cents")
        assertEquals("the newer text", "In tune", queue.ready())

        queue.lost(null)
        assertNull("nothing left to say", queue.ready())
        assertEquals("the voice is free again", "Next: A 2", queue.offer("Next: A 2"))
    }

    @Test
    fun `cleared, nothing waits and the engine must get ready again`() {
        val queue = SpokenQueue()
        queue.ready()
        queue.offer("Tighten, 12 cents")
        queue.offer("In tune")
        queue.clear()
        assertFalse(queue.ready)
        assertFalse(queue.busy)
        assertNull(queue.waiting)
        assertNull(queue.ready())
    }
}

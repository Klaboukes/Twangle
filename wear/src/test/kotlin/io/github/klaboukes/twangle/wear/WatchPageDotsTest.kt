package io.github.klaboukes.twangle.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page dots stand in the pages' order as the pager swipes. */
class WatchPageDotsTest {

    @Test
    fun `the tuner's dot is on the left, and on the right in a right-to-left language`() {
        val tuner = WatchPage.TUNER.ordinal
        val metronome = WatchPage.METRONOME.ordinal
        assertTrue(WatchPageDots.offset(tuner, rtl = false) < 0f && WatchPageDots.offset(metronome, rtl = false) > 0f)
        assertTrue(WatchPageDots.offset(tuner, rtl = true) > 0f && WatchPageDots.offset(metronome, rtl = true) < 0f)
        assertEquals("the pair is centred", 0f, WatchPageDots.offset(tuner, rtl = true) + WatchPageDots.offset(metronome, rtl = true), 0f)
    }
}

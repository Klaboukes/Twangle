package io.github.klaboukes.twangle.wear

import io.github.klaboukes.twangle.core.designsystem.paletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchDialTest {

    @Test
    fun `in tune the needle stands at 12 o'clock`() {
        assertEquals(0f, WatchDial.needleDegrees(0f), 0.001f)
    }

    @Test
    fun `sharp turns it clockwise, flat anticlockwise, 50 cents at the scale's ends`() {
        assertEquals(125f, WatchDial.needleDegrees(50f), 0.001f)
        assertEquals(-125f, WatchDial.needleDegrees(-50f), 0.001f)
        // Evenly, as the phone's Classic: 2.5° a cent.
        assertEquals(25f, WatchDial.needleDegrees(10f), 0.001f)
        assertEquals(-WatchDial.needleDegrees(7f), WatchDial.needleDegrees(-7f), 0.001f)
    }

    @Test
    fun `a cent turns the needle as far near the note as near the ends, so a small wobble stays small`() {
        val nearNote = WatchDial.needleDegrees(1f) - WatchDial.needleDegrees(0f)
        val nearEnd = WatchDial.needleDegrees(50f) - WatchDial.needleDegrees(49f)
        assertEquals(2.5f, nearNote, 0.001f)
        assertEquals(nearNote, nearEnd, 0.001f)
        // A wobble of 2 cents either side of the note, as a ringing string's, turns it at most 10° in all.
        assertTrue(WatchDial.needleDegrees(2f) - WatchDial.needleDegrees(-2f) <= 10f + 0.001f)
        // And it always turns the same way as the cents grow.
        for (cents in -50 until 50) {
            assertTrue(WatchDial.needleDegrees(cents + 1f) > WatchDial.needleDegrees(cents.toFloat()))
        }
    }

    @Test
    fun `beyond the scale the needle stays at its end`() {
        assertEquals(WatchDial.needleDegrees(50f), WatchDial.needleDegrees(80f), 0.001f)
        assertEquals(WatchDial.needleDegrees(-50f), WatchDial.needleDegrees(-200f), 0.001f)
        assertEquals(0f, WatchDial.needleDegrees(Float.NaN), 0.001f)
    }

    @Test
    fun `the scale has fine ticks every 2 cents up to 10, then every 5, the tens numbered`() {
        assertNull("the note's mark is at 0", WatchDial.tickAt(0))
        for (cents in listOf(2, 4, 6, 8, -2, -8)) assertEquals(WatchTick.FINE, WatchDial.tickAt(cents))
        for (cents in listOf(1, 3, 7, 9, 11, 12, 13, 48, -1, -49)) assertNull("$cents", WatchDial.tickAt(cents))
        for (cents in listOf(5, 15, 25, 35, 45, -5, -45)) assertEquals(WatchTick.FIVE, WatchDial.tickAt(cents))
        for (cents in listOf(10, 20, 30, 40, 50, -10, -50)) assertEquals(WatchTick.TEN, WatchDial.tickAt(cents))
        assertNull(WatchDial.tickAt(55))
        assertEquals(28, (-50..50).count { WatchDial.tickAt(it) != null })
    }

    @Test
    fun `the tens are numbered up to 40, and the flat and sharp signs stand in the 50s' places`() {
        for (cents in listOf(10, 20, 30, 40, -10, -40)) assertTrue("$cents", WatchDial.numbered(cents))
        for (cents in listOf(0, 5, 15, 50, -50, 60)) assertTrue("$cents", !WatchDial.numbered(cents))
        // The signs sit about where the numbers do, a little further out, inside the ticks.
        assertTrue(WatchDial.SIGN_RADIUS >= WatchDial.NUMBER_RADIUS)
        assertTrue(WatchDial.SIGN_RADIUS + WatchDial.SIGN_SIZE / 2f < WatchDial.RIM - WatchDial.TEN_TICK)
    }

    @Test
    fun `the needle starts inside the numbers, by the note, and crosses the rim`() {
        assertTrue(WatchDial.NEEDLE_TO / 2f > WatchDial.RIM)
        assertTrue(WatchDial.NEEDLE_FROM / 2f < WatchDial.NUMBER_RADIUS)
        assertTrue(WatchDial.NEEDLE_TO < 1f)
    }

    @Test
    fun `the watch's colours are the phone's Ink, dark`() {
        val phone = paletteFor(dark = true)
        assertEquals(phone.ink, WatchColors.ink)
        assertEquals(phone.muted, WatchColors.muted)
        assertEquals(phone.track, WatchColors.track)
        assertEquals(phone.accent, WatchColors.accent)
        assertEquals(phone.onAccent, WatchColors.onAccent)
        assertEquals(phone.inTune, WatchColors.inTune)
        assertEquals(phone.farOff, WatchColors.farOff)
    }
}

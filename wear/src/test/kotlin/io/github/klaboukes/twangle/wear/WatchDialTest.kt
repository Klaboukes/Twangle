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
        // The mock-up's stretch: 125 · 0.2^0.8.
        assertEquals(34.49f, WatchDial.needleDegrees(10f), 0.01f)
        assertEquals(-WatchDial.needleDegrees(7f), WatchDial.needleDegrees(-7f), 0.001f)
    }

    @Test
    fun `a cent near the note turns the needle further than one near the ends`() {
        val nearNote = WatchDial.needleDegrees(2f) - WatchDial.needleDegrees(0f)
        val nearEnd = WatchDial.needleDegrees(50f) - WatchDial.needleDegrees(48f)
        assertTrue("near the note $nearNote°, near the end $nearEnd°", nearNote > 2 * nearEnd)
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
    fun `the flat and sharp signs sit beyond the scale's ends, in its opening at the bottom`() {
        assertTrue(WatchDial.SIGN_DEGREES > WatchDial.SPAN)
        assertTrue(WatchDial.SIGN_DEGREES < 180f)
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

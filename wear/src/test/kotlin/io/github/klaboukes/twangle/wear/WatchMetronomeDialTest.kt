package io.github.klaboukes.twangle.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.PI

/** Where the watch metronome's beat lights sit for each meter the watch offers (Phase 95). */
class WatchMetronomeDialTest {

    @Test
    fun `four four keeps the lights it always had, round 12, 3, 6 and 9 o'clock`() {
        assertEquals(listOf(-90f, 0f, 90f, 180f), (0 until 4).map { WatchMetronomeDial.lightMiddle(it, 4) })
        assertEquals(34f, WatchMetronomeDial.lightHalfDegrees(4), 0.001f)
    }

    @Test
    fun `every meter's lights start at 12 o'clock and share the ring evenly`() {
        for (meter in WatchMetronomeChoices.METERS) {
            val beats = meter.beatsPerBar
            assertEquals(meter.name, -90f, WatchMetronomeDial.lightMiddle(0, beats), 0.001f)
            for (i in 1 until beats) {
                assertEquals(meter.name, 360f / beats, WatchMetronomeDial.lightMiddle(i, beats) - WatchMetronomeDial.lightMiddle(i - 1, beats), 0.001f)
            }
        }
        // 6/8's group (its fourth beat) sits opposite the downbeat, at 6 o'clock: two groups of three, left and right.
        assertEquals(90f, WatchMetronomeDial.lightMiddle(3, 6), 0.001f)
    }

    @Test
    fun `six eight's lights stay apart even lit at their widest, on a small watch`() {
        val half = WatchMetronomeDial.lightHalfDegrees(6)
        assertTrue("an arc long enough to read ($half°)", half >= 15f)
        // The gap between two arcs along the ring, less the round caps of the widest lit light (the downbeat's) either side.
        val dial = 170f
        val radius = dial * (0.5f - WatchMetronomeDial.LIGHT_INSET)
        val gap = (360f / 6 - 2 * half) / 360f * 2f * PI.toFloat() * radius
        val caps = dial * WatchMetronomeDial.LIGHT_STROKE * WatchMetronomeDial.DOWNBEAT_WIDTH
        assertTrue("$gap dp between the arcs, $caps dp of caps", gap - caps > 0.08f * dial)
    }

    @Test
    fun `the meter is written in the language's digits`() {
        val threeFour = WatchMetronomeChoices.METERS.first { it.beatsPerBar == 3 }
        assertEquals("3/4", WatchMetronomeDial.meterLabel(threeFour, Locale.ENGLISH))
        assertEquals("٣/٤", WatchMetronomeDial.meterLabel(threeFour, Locale.forLanguageTag("ar-u-nu-arab")))
    }
}

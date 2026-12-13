package io.github.klaboukes.twangle.feature.metronome.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TempoRulerTest {

    @Test
    fun `marks fade out at the ruler's ends`() {
        assertEquals(1f, tempoEdgeFade(200f, 400f, 40f), 0f)
        assertEquals(0.5f, tempoEdgeFade(20f, 400f, 40f), 1e-6f)
        assertEquals(0.5f, tempoEdgeFade(380f, 400f, 40f), 1e-6f)
        assertEquals(0f, tempoEdgeFade(-1f, 400f, 40f), 0f)
    }

    @Test
    fun `in high contrast a mark at the ends shows whole or not at all`() {
        for (x in listOf(0f, 10f, 19.9f, 380.1f, 400f)) {
            assertEquals("hidden at $x", 0f, tempoEdgeFade(x, 400f, 40f, hard = true), 0f)
        }
        for (x in listOf(20f, 30f, 200f, 380f)) {
            assertEquals("whole at $x, never grey", 1f, tempoEdgeFade(x, 400f, 40f, hard = true), 0f)
        }
    }

    @Test
    fun `a number under the cursor fades in Ink and steps aside wholly in high contrast`() {
        assertEquals(0.25f, tempoNumberShown(0f), 1e-6f)
        assertEquals(1f, tempoNumberShown(1f), 1e-6f)
        assertEquals(0f, tempoNumberShown(0f, hard = true), 0f)
        assertEquals("not half grey while the cursor passes", 0f, tempoNumberShown(0.6f, hard = true), 0f)
        assertEquals(1f, tempoNumberShown(1f, hard = true), 0f)
    }

    @Test
    fun `a screen reader's swipe goes to the next multiple of five that way`() {
        assertEquals(95, sliderTarget(92, 97f))
        assertEquals(90, sliderTarget(92, 87f))
        assertEquals(100, sliderTarget(95, 100f))
        assertEquals(90, sliderTarget(95, 90f))
        // 120 to 92: five swipes down to 95, then three presses of Slower (28 swipes before Phase 99).
        var bpm = 120
        repeat(5) { bpm = sliderTarget(bpm, bpm - 5f) }
        assertEquals(95, bpm)
    }

    @Test
    fun `a swipe stops at 30 and 250`() {
        assertEquals(30, sliderTarget(30, 25f))
        assertEquals(30, sliderTarget(33, 28f))
        assertEquals(250, sliderTarget(250, 255f))
        assertEquals(250, sliderTarget(247, 252f))
    }

    @Test
    fun `a tempo set outright is taken as it is`() {
        assertEquals(121, sliderTarget(96, 121f))
        assertEquals(93, sliderTarget(92, 93f))
        assertEquals(250, sliderTarget(96, 400f))
    }
}

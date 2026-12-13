package io.github.klaboukes.twangle.core.dsp.metronome

import org.junit.Assert.assertEquals
import org.junit.Test

class TempoSliderTest {

    @Test
    fun `a screen reader's swipe goes to the next multiple of five that way`() {
        assertEquals(95, TempoSlider.target(92, 97f))
        assertEquals(90, TempoSlider.target(92, 87f))
        assertEquals(100, TempoSlider.target(95, 100f))
        assertEquals(90, TempoSlider.target(95, 90f))
        // 120 to 92: five swipes down to 95, then three presses of Slower (28 swipes before Phase 99).
        var bpm = 120
        repeat(5) { bpm = TempoSlider.target(bpm, bpm - 5f) }
        assertEquals(95, bpm)
    }

    @Test
    fun `a swipe stops at 30 and 250`() {
        assertEquals(30, TempoSlider.target(30, 25f))
        assertEquals(30, TempoSlider.target(33, 28f))
        assertEquals(250, TempoSlider.target(250, 255f))
        assertEquals(250, TempoSlider.target(247, 252f))
    }

    @Test
    fun `a tempo set outright is taken as it is`() {
        assertEquals(121, TempoSlider.target(96, 121f))
        assertEquals(93, TempoSlider.target(92, 93f))
        assertEquals(250, TempoSlider.target(96, 400f))
    }

    @Test
    fun `one step of the slider's range is five`() {
        val range = ClickTrack.MAX_BPM - ClickTrack.MIN_BPM
        assertEquals(TempoSlider.STEP.toFloat(), range.toFloat() / (TempoSlider.STEPS + 1), 0f)
    }
}

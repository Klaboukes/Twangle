package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.hypot

/**
 * The watch metronome's page on a watch or the Wear OS emulator (English): the tempo, ▶ / ■, the speaker, the bezel,
 * TalkBack (Phase 80; the tempo's words and slider, Phase 99), the beats per bar (Phase 95).
 */
@RunWith(AndroidJUnit4::class)
class WatchMetronomeTest {

    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(WatchMetronomeState(bpm = 120, playing = false, click = false))
    private var dial by mutableStateOf(198.dp)
    private val turns = mutableListOf<Int>()
    private val tempos = mutableListOf<Int>()
    private var plays = 0
    private var clicks = 0
    private var meters = 0

    private fun show(language: String? = null) {
        compose.setContent {
            val page = @Composable {
                WatchTheme {
                    Box(Modifier.size(dial).background(Color.Black)) {
                        WatchMetronome(
                            state,
                            onTurn = { turns += it },
                            onTempo = { tempos += it },
                            onPlay = { plays++ },
                            onClick = { clicks++ },
                            onMeter = { meters++ },
                            pixelsPerStep = STEP,
                        )
                    }
                }
            }
            if (language == null) {
                page()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) { page() }
            }
        }
    }

    private val tempo get() = compose.onNodeWithTag(WatchMetronomeDial.TEMPO_TAG)
    private val play get() = compose.onNodeWithTag(WatchMetronomeDial.PLAY_TAG)
    private val speaker get() = compose.onNodeWithTag(WatchMetronomeDial.SPEAKER_TAG)

    private fun description(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
            .joinToString()

    private fun stateOf(tag: String): String? =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.StateDescription) { null }

    @Test
    fun theTempoShowsLargeWithBpmUnderIt() {
        show()
        compose.onNodeWithText("120").assertIsDisplayed()
        compose.onNodeWithText("BPM", useUnmergedTree = true).assertIsDisplayed()
        val number = tempo.fetchSemanticsNode().boundsInRoot
        val bpm = compose.onNodeWithText("BPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("BPM under the tempo", bpm.top >= number.center.y)
    }

    private fun isLive(tag: String): Boolean =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.contains(SemanticsProperties.LiveRegion)

    /** The tempo is a slider "Tempo" with the tempo in words as its value (Phase 99: "Stopped" or "Playing" until then). */
    @Test
    fun talkBackHearsTheTempoAsASliderInWords() {
        show()
        assertEquals("Tempo", description(WatchMetronomeDial.TEMPO_TAG))
        assertEquals("120 beats per minute", stateOf(WatchMetronomeDial.TEMPO_TAG))
        assertFalse("nothing to announce yet", isLive(WatchMetronomeDial.TEMPO_TAG))
        assertEquals("Start", description(WatchMetronomeDial.PLAY_TAG))
        play.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        // A tempo from elsewhere (the page opening with the one kept) is stated, not announced.
        state = state.copy(bpm = 96, playing = true)
        compose.waitForIdle()
        assertEquals("96 beats per minute", stateOf(WatchMetronomeDial.TEMPO_TAG))
        assertFalse(isLive(WatchMetronomeDial.TEMPO_TAG))
        assertEquals("Stop", description(WatchMetronomeDial.PLAY_TAG))
    }

    /** TalkBack's swipes move the tempo by fives (Phase 99; 1 BPM until then), and a value set outright is taken. */
    @Test
    fun talkBackSetsTheTempoAsASliderByFives() {
        show()
        val range = tempo.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(30f..250f, range.range)
        assertEquals("one step of the range is 5 BPM", 5f, (range.range.endInclusive - range.range.start) / (range.steps + 1), 0f)
        tempo.performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        assertEquals(listOf(150), tempos)

        state = state.copy(bpm = 92)
        compose.waitForIdle()
        tempo.performSemanticsAction(SemanticsActions.SetProgress) { it(97f) }
        tempo.performSemanticsAction(SemanticsActions.SetProgress) { it(87f) }
        assertEquals("a swipe goes to the next multiple of 5", listOf(150, 95, 90), tempos)

        // TalkBack says its slider's value itself: the words follow at once, and no live region says them again.
        state = state.copy(bpm = 95)
        compose.waitForIdle()
        assertEquals("95 beats per minute", stateOf(WatchMetronomeDial.TEMPO_TAG))
        assertFalse(isLive(WatchMetronomeDial.TEMPO_TAG))
    }

    /** The bezel's turns are said once, a second after the last, never as a count running past (Phase 99). */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun bezelTurnsAreSaidOnceTheyStop() {
        show()
        compose.mainClock.autoAdvance = false
        repeat(6) {
            compose.onNodeWithTag(WatchMetronomeDial.TAG).performRotaryScrollInput { rotateToScrollVertically(STEP) }
            state = state.copy(bpm = state.bpm + 1)
            compose.mainClock.advanceTimeBy(300)
            assertEquals("held while the turns go on", "120 beats per minute", stateOf(WatchMetronomeDial.TEMPO_TAG))
            assertFalse(isLive(WatchMetronomeDial.TEMPO_TAG))
        }
        compose.mainClock.advanceTimeBy(WatchSaidTempo.QUIET_MILLIS + 100)
        assertEquals("126 beats per minute", stateOf(WatchMetronomeDial.TEMPO_TAG))
        tempo.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.mainClock.autoAdvance = true
    }

    /** "BPM" and "4/4" under the tempo are no stops of their own: the listen on the watch heard both (2026-12-13). */
    @Test
    fun bpmAndTheMeterUnderTheTempoAreForTheEyeOnly() {
        show()
        for (node in listOf(
            compose.onNodeWithText("BPM", useUnmergedTree = true),
            compose.onNodeWithTag(WatchMetronomeDial.METER_TAG, useUnmergedTree = true),
        )) {
            assertTrue(node.fetchSemanticsNode().config.contains(SemanticsProperties.HideFromAccessibility))
        }
    }

    @Test
    fun playAndStopTap() {
        show()
        play.performClick()
        assertEquals(1, plays)
    }

    @Test
    fun theSpeakerIsASwitch() {
        show()
        assertEquals("Click sound", description(WatchMetronomeDial.SPEAKER_TAG))
        speaker.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        speaker.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        speaker.performClick()
        assertEquals(1, clicks)
        state = state.copy(click = true)
        compose.waitForIdle()
        speaker.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theBezelTurnsTheTempoAStepAClick() {
        show()
        compose.onNodeWithTag(WatchMetronomeDial.TAG).performRotaryScrollInput {
            rotateToScrollVertically(STEP)
            rotateToScrollVertically(STEP)
            rotateToScrollVertically(-STEP)
            rotateToScrollVertically(STEP / 2)
            rotateToScrollVertically(STEP / 2)
        }
        compose.waitForIdle()
        assertEquals(listOf(1, 1, -1, 1), turns)
    }

    @Test
    fun theButtonsSitAboveAndBelowTheTempoInsideTheLights() {
        for (size in listOf(170, 198, 227)) {
            dial = size.dp
            if (size == 170) show() else compose.waitForIdle()
            state = state.copy(bpm = 250)
            compose.waitForIdle()
            val root = compose.onNodeWithTag(WatchMetronomeDial.TAG).fetchSemanticsNode().boundsInRoot
            val d = root.width
            val c = root.center
            val number = tempo.fetchSemanticsNode().boundsInRoot
            val playAt = play.fetchSemanticsNode().boundsInRoot.center
            val speakerAt = speaker.fetchSemanticsNode().boundsInRoot.center
            assertEquals("$size dp: ▶ below the middle", c.y + d * WatchMetronomeDial.BUTTON_Y, playAt.y, 1.5f)
            assertEquals("$size dp: the speaker above it", c.y - d * WatchMetronomeDial.BUTTON_Y, speakerAt.y, 1.5f)
            assertTrue("$size dp: the speaker above the tempo", speakerAt.y < number.top + number.height * 0.25f)
            assertTrue("$size dp: ▶ below the tempo", playAt.y > number.bottom)
            for (button in listOf(play, speaker)) {
                val area = button.fetchSemanticsNode().boundsInRoot
                assertTrue("$size dp: a touch area $area under 48 dp", with(compose.density) { area.height.toDp() } >= 47.5.dp)
            }
            // The widest tempo stays clear of the beat lights at 3 and 9 o'clock.
            val inner = d * (0.5f - WatchMetronomeDial.LIGHT_INSET - WatchMetronomeDial.LIGHT_STROKE)
            val reach = maxOf(hypot(number.left - c.x, number.center.y - c.y), hypot(number.right - c.x, number.center.y - c.y))
            assertTrue("$size dp: 250 inside the lights ($reach of $inner)", reach < inner)
        }
    }

    @Test
    fun theMeterShowsBesideBpmAndNothingMovesWhenItChanges() {
        show()
        val meter = compose.onNodeWithTag(WatchMetronomeDial.METER_TAG, useUnmergedTree = true)
        meter.assertIsDisplayed()
        compose.onNodeWithText("4/4", useUnmergedTree = true).assertIsDisplayed()
        val bpm = compose.onNodeWithText("BPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val at = meter.fetchSemanticsNode().boundsInRoot
        assertTrue("beside BPM, on its right", at.left > bpm.right)
        assertEquals("on BPM's line", bpm.center.y, at.center.y, 1.5f)
        val number = tempo.fetchSemanticsNode().boundsInRoot
        val playAt = play.fetchSemanticsNode().boundsInRoot

        for ((m, label) in listOf(Meter.TWO_FOUR to "2/4", Meter.THREE_FOUR to "3/4", Meter.SIX_EIGHT to "6/8")) {
            state = state.copy(meter = m)
            compose.waitForIdle()
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            assertEquals(label, at.left, meter.fetchSemanticsNode().boundsInRoot.left, 0.5f)
            assertEquals(label, bpm, compose.onNodeWithText("BPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot)
            assertEquals(label, number, tempo.fetchSemanticsNode().boundsInRoot)
            assertEquals(label, playAt, play.fetchSemanticsNode().boundsInRoot)
        }
    }

    @Test
    fun aTapOnTheRingOfLightsIsTheNextMeterAndNowhereElse() {
        show()
        val lights = compose.onNodeWithTag(WatchMetronomeDial.LIGHTS_TAG)
        // On the ring: at 12, 4 and 9 o'clock, a little in from the edge.
        lights.performTouchInput { click(Offset(center.x, height * 0.08f)) }
        lights.performTouchInput { click(Offset(width * 0.82f, height * 0.72f)) }
        lights.performTouchInput { click(Offset(width * 0.07f, center.y)) }
        compose.waitForIdle()
        assertEquals(3, meters)

        // The tempo in the middle, ▶ and the speaker aren't the meter.
        lights.performTouchInput { click(center) }
        play.performClick()
        speaker.performClick()
        compose.waitForIdle()
        assertEquals(3, meters)
        assertEquals(1, plays)
        assertEquals(1, clicks)
    }

    @Test
    fun talkBackHearsTheBeatsPerBarAsAButtonThatChangesThem() {
        show()
        val lights = compose.onNodeWithTag(WatchMetronomeDial.LIGHTS_TAG)
        assertEquals("Beats per bar", description(WatchMetronomeDial.LIGHTS_TAG))
        assertEquals("Four-four time", stateOf(WatchMetronomeDial.LIGHTS_TAG))
        lights.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        lights.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, meters)

        for ((m, spoken) in listOf(Meter.TWO_FOUR to "Two-four time", Meter.THREE_FOUR to "Three-four time", Meter.SIX_EIGHT to "Six-eight time")) {
            state = state.copy(meter = m)
            compose.waitForIdle()
            assertEquals(spoken, stateOf(WatchMetronomeDial.LIGHTS_TAG))
        }
        // The meter's label itself is left to the lights: TalkBack doesn't hear "6/8" as a date.
        val label = compose.onNodeWithTag(WatchMetronomeDial.METER_TAG, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("hidden from TalkBack", label.config.contains(SemanticsProperties.HideFromAccessibility))
    }

    @Test
    fun theLitBeatOfEachMeterDrawsWithoutTrouble() {
        show()
        for (m in listOf(Meter.TWO_FOUR, Meter.THREE_FOUR, Meter.FOUR_FOUR, Meter.SIX_EIGHT)) {
            for (beat in 0 until m.beatsPerBar) {
                state = state.copy(meter = m, playing = true, litBeat = beat)
                compose.waitForIdle()
            }
        }
        compose.onNodeWithTag(WatchMetronomeDial.LIGHTS_TAG).assertIsDisplayed()
    }

    @Test
    fun inDutchTheTempoIsSaidInDutch() {
        show(language = "nl")
        assertEquals("Tempo", description(WatchMetronomeDial.TEMPO_TAG))
        assertEquals("120 slagen per minuut", stateOf(WatchMetronomeDial.TEMPO_TAG))
        assertEquals("Klikgeluid", description(WatchMetronomeDial.SPEAKER_TAG))
        assertEquals("Tellen per maat", description(WatchMetronomeDial.LIGHTS_TAG))
        assertEquals("Vierkwartsmaat", stateOf(WatchMetronomeDial.LIGHTS_TAG))
        state = state.copy(meter = Meter.SIX_EIGHT)
        compose.waitForIdle()
        assertEquals("Zesachtstemaat", stateOf(WatchMetronomeDial.LIGHTS_TAG))
    }

    /** The tempo and the meter in the language's own digits, as on the phone. */
    @Test
    fun inArabicTheNumbersAreInItsDigits() {
        show(language = "ar-EG")
        compose.onNodeWithText("١٢٠").assertIsDisplayed()
        compose.onNodeWithText("٤/٤", useUnmergedTree = true).assertIsDisplayed()
    }

    /**
     * In every script with digits of its own the tempo's ink stays between the speaker and "BPM", whatever its digits:
     * Burmese's 2 hangs far below the line and ran through "BPM" into the button (2026-12-23).
     */
    @Test
    fun theTemposInkKeepsClearOfItsNeighboursInEveryScript() {
        var language by mutableStateOf("en")
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) {
                WatchTheme { Box(Modifier.size(dial).background(Color.Black)) { WatchMetronome(state, {}, {}, {}, {}, {}, STEP) } }
            }
        }
        for (said in listOf("en", "ar-EG", "bn", "mr", "my")) {
            language = said
            for (bpm in listOf(120, 236, 249, 78)) {
                state = state.copy(bpm = bpm)
                compose.waitForIdle()
                val pixels = compose.onRoot().captureToImage().toPixelMap()
                val size = with(compose.density) { dial.toPx() }
                // Where nothing but the tempo is drawn in ink: the column inside the ring, from the speaker to the button.
                val rows = (0 until pixels.height).filter { y ->
                    (y / size - 0.5f) in -WatchMetronomeDial.BUTTON_Y..WatchMetronomeDial.BUTTON_Y &&
                        (0 until pixels.width).any { x -> (x / size - 0.5f) in -0.33f..0.33f && isInk(pixels[x, y]) }
                }
                val top = rows.first() / size - 0.5f
                val bottom = rows.last() / size - 0.5f
                assertTrue("$said $bpm: from $top, over the speaker", top >= WatchMetronomeDial.TEMPO_TOP - SLACK)
                assertTrue("$said $bpm: to $bottom, into BPM", bottom <= WatchMetronomeDial.TEMPO_BOTTOM + SLACK)
                assertTrue("$said $bpm: still large, $top to $bottom", bottom - top > 0.12f)
            }
        }
    }

    /** The tempo's near white, which the muted "BPM" and the accent are not. */
    private fun isInk(colour: Color) = colour.red > 0.85f && colour.green > 0.85f && colour.blue > 0.85f

    private companion object {
        /** A pixel or so of rounding and smoothing, as a share of the screen. */
        const val SLACK = 0.008f


        /** The pixels of one bezel click in these tests. */
        const val STEP = 48f
    }
}

package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.hypot

/** The watch tuner's screen on a watch or the Wear OS emulator (English): the note, the Classic face's needle (Phase 95), the word (2.0, Phase 75). */
@RunWith(AndroidJUnit4::class)
class WatchTunerTest {

    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf<WatchTunerState>(WatchTunerState.Listening)
    private var dial by mutableStateOf(225.dp)
    private var retries = 0
    private var guideOn by mutableStateOf(false)
    private val guideFlips = mutableListOf<Boolean>()

    /** The tuner's pacing of what TalkBack hears, kept here so a wait on the test's clock can read it. */
    private val speech = WatchPacedSpeech()

    private fun show(first: WatchTunerState, language: String? = null) {
        state = first
        compose.setContent {
            val tuner = @Composable {
                WatchTheme {
                    Box(Modifier.size(dial).background(Color.Black)) {
                        WatchTuner(state, onRetry = { retries++ }, speech = speech, guideOn = guideOn, onGuide = { guideFlips += it })
                    }
                }
            }
            if (language == null) {
                tuner()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) { tuner() }
            }
        }
    }

    private val hiddenFromTalkBack = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    private val word get() = compose.onNodeWithTag(WatchDial.WORD_TAG, useUnmergedTree = true)

    /** What the spoken layer gives TalkBack, "" if nothing. */
    private fun spoken(): String =
        compose.onNodeWithTag(WatchDial.SPOKEN_TAG).fetchSemanticsNode().config
            .getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString()

    /**
     * TalkBack is given [text] within the throttle's longest wait, as a polite live region if [announced]. The wait is
     * on the test's clock, which the pacing's delays run on: counted in real time, a slow watch (the Galaxy Watch 5)
     * took longer than that to step the clock through 1.5 s of frames. It watches [speech], since the screen can't be
     * read from the main thread the clock's wait runs on, then checks the screen.
     */
    private fun assertSpoken(text: String, announced: Boolean = true) {
        awaitSpoken(SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS + 1_000, text)
        assertEquals(text, spoken())
        val node = compose.onNodeWithTag(WatchDial.SPOKEN_TAG)
        if (announced) node.assert(polite) else node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
    }

    /** Listening: "Play a note" in the word's place, no note. */
    @Test
    fun listeningAsksForANoteInTheWordsPlace() {
        show(WatchTunerState.Listening)
        word.assertTextEquals("Play a note").assertIsDisplayed()
        compose.onNodeWithText("E", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aFlatStringShowsTheNoteTightenAndTheCentsUnderIt() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12))
        compose.onNodeWithText("A♯", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        word.assertTextEquals("Tighten")
        compose.onNodeWithText("12 cents flat", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aSharpStringSaysLoosen() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 9))
        word.assertTextEquals("Loosen")
        compose.onNodeWithText("9 cents sharp", useUnmergedTree = true).assertIsDisplayed()
    }

    /** In tune the word says so, and the cents under it only how far, as on the phone. */
    @Test
    fun inTuneSaysInTuneWithTheAmountUnderIt() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 1, inTune = true))
        word.assertTextEquals("In tune")
        compose.onNodeWithText("1 cent", useUnmergedTree = true).assertIsDisplayed()
        assertSpoken("In tune, E 2")
    }

    /** A reading wobbling to the other side near the note keeps its word: it never swaps Tighten and Loosen there. */
    @Test
    fun nearTheNoteTheWordKeepsItsDirection() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        word.assertTextEquals("Tighten")
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), 2)
        compose.waitForIdle()
        word.assertTextEquals("Tighten")
        compose.onNodeWithText("2 cents sharp", useUnmergedTree = true).assertIsDisplayed()
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), 8)
        compose.waitForIdle()
        word.assertTextEquals("Loosen")
    }

    /** TalkBack hears the reading in words from one polite live region, with the word on screen. */
    @Test
    fun talkBackHearsFlatAndTheWord() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12))
        assertSpoken("Tighten, A sharp 2, 12 cents flat")
        compose.onAllNodes(polite).assertCountEquals(1)
        compose.onNodeWithText("A♯").assert(hiddenFromTalkBack)
        word.assert(hiddenFromTalkBack)
    }

    @Test
    fun talkBackHearsSharpAndLoosen() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 7))
        assertSpoken("Loosen, E 2, 7 cents sharp")
    }

    @Test
    fun rightOnTheNoteBeforeItCountsSaysNoWord() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 0))
        assertSpoken("E 2, 0 cents")
        word.assertTextEquals("")
        compose.onNodeWithText("0 cents", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Turning the peg past the note is said after 400 ms, like a new note, not 2 s later as the cents alone. */
    @Test
    fun turningPastTheNoteIsSaidSoon() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        assertSpoken("Tighten, E 2, 12 cents flat")
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), 6)
        awaitSpoken(SpokenReadingThrottle.DEFAULT_SETTLE_MILLIS + 900, "Loosen, E 2, 6 cents sharp")
        assertEquals("Loosen, E 2, 6 cents sharp", spoken())
    }

    /**
     * A reading is said once (Phase 81): its cents moving, near the note across it too, never change what TalkBack was
     * given, however long, so a reading it misheard can't set off the next one.
     */
    @Test
    fun onlyTheCentsMovingIsNeverSaidAgain() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        assertSpoken("Tighten, E 2, 12 cents flat")
        for (cents in listOf(-9, -14, -3, 2, -1)) {
            state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), cents)
            compose.mainClock.advanceTimeBy(SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS + 500)
            compose.waitForIdle()
            assertEquals("$cents cents", "Tighten, E 2, 12 cents flat", spoken())
        }
    }

    /** "Play a note" is said at first, but not again after every note dies away: TalkBack reads it on touch. */
    @Test
    fun playANoteAfterANoteIsHeldForATouch() {
        show(WatchTunerState.Listening)
        assertSpoken("Play a note")
        state = WatchTunerState.Detected(Note.of(PitchClass.G, 3), 0, inTune = true)
        assertSpoken("In tune, G 3")
        state = WatchTunerState.Listening
        assertSpoken("Play a note", announced = false)
        word.assert(hiddenFromTalkBack)
    }

    /** In Dutch the note is said the Dutch way, the cents as on the phone and the word in Dutch. */
    @Test
    fun dutchSaysAisTeLaagAndStrakker() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12), language = "nl")
        assertSpoken("Strakker, ais 2, 12 cent te laag")
        word.assertTextEquals("Strakker")
    }

    @Test
    fun theNoteComesAndGoesAndPlayANoteReturns() {
        show(WatchTunerState.Listening)
        state = WatchTunerState.Detected(Note.of(PitchClass.G, 3), 0, inTune = true)
        compose.waitForIdle()
        word.assertTextEquals("In tune")
        compose.onNodeWithText("G", useUnmergedTree = true).assertIsDisplayed()

        state = WatchTunerState.Listening
        compose.waitForIdle()
        word.assertTextEquals("Play a note")
        compose.onNodeWithText("G", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aFailureOffersTryAgain() {
        show(WatchTunerState.Failed(WatchTunerError.MICROPHONE_BUSY))
        compose.onNodeWithText("Another app is using the microphone.").assertIsDisplayed().assert(polite)
        compose.onNodeWithText("Try again").performClick()
        assertTrue(retries == 1)
    }

    /**
     * On round screens from small to large the widest note fits inside the scale's numbers, and the word and the
     * longest cents fit on the screen inside the numbers or in the scale's opening at the bottom, clear of them.
     */
    @Test
    fun theReadingFitsOnSmallAndLargeRoundScreens() {
        show(WatchTunerState.Detected(Note.of(PitchClass.C_SHARP, 3), -48))
        // Up to 225 dp: the emulator's large round screen is 227 dp. The box can't be bigger than the screen, so on a
        // smaller one (the Galaxy Watch 5's 198 dp) the larger sizes are the screen's own, measured from the dial.
        for (size in listOf(170.dp, 192.dp, 210.dp, 225.dp)) {
            dial = size
            compose.waitForIdle()
            val shown = compose.onNodeWithTag(WatchDial.TAG).fetchSemanticsNode().boundsInRoot
            for (text in listOf("C♯", "3")) {
                assertInsideNumbers(compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot, shown, text)
            }
            for (bounds in listOf(word.fetchSemanticsNode().boundsInRoot, compose.onNodeWithText("48 cents flat", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot)) {
                assertClearOfTheScale(bounds, shown)
            }
        }
    }

    /** The tuner's one setting (Phase 85): a switch TalkBack names "Vibration guide", with its state, that flips. */
    @Test
    fun theVibrationGuideIsASwitchTalkBackNames() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        val switch = compose.onNodeWithTag(WatchDial.GUIDE_TAG)
        switch
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Vibration guide")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        switch.performClick()
        assertEquals(listOf(true), guideFlips)

        guideOn = true
        compose.waitForIdle()
        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        switch.performClick()
        assertEquals(listOf(true, false), guideFlips)
    }

    @Test
    fun theVibrationGuideIsNamedInDutch() {
        show(WatchTunerState.Listening, language = "nl")
        compose.onNodeWithTag(WatchDial.GUIDE_TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Stemmen op gevoel")))
    }

    /** The switch sits in the scale's opening, under the longest cents and clear of them, on small and large screens. */
    @Test
    fun theGuideSwitchSitsUnderTheCentsInTheArcsOpening() {
        show(WatchTunerState.Detected(Note.of(PitchClass.C_SHARP, 3), -48))
        for (size in listOf(170.dp, 192.dp, 210.dp, 225.dp)) {
            dial = size
            compose.waitForIdle()
            val shown = compose.onNodeWithTag(WatchDial.TAG).fetchSemanticsNode().boundsInRoot
            val cents = compose.onNodeWithText("48 cents flat", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val switch = compose.onNodeWithTag(WatchDial.GUIDE_TAG).fetchSemanticsNode().boundsInRoot
            assertTrue("at ${shown.dp()}: the switch $switch runs into the cents $cents", switch.top >= cents.bottom - 0.5f)
            val c = shown.center
            for (corner in listOf(switch.topLeft, switch.topRight)) {
                val dx = corner.x - c.x
                val dy = corner.y - c.y
                assertTrue("at ${shown.dp()}: corner $corner is outside the scale's opening", dy > 0 && kotlin.math.abs(dx) < dy)
            }
            assertTrue("at ${shown.dp()}: the switch reaches below the screen", switch.bottom <= shown.bottom + 0.5f)
        }
    }

    /** The cents line keeps its place while the number changes, so it doesn't shift sideways. */
    @Test
    fun theCentsLineKeepsItsPlaceAsTheNumberChanges() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -48))
        val readings = listOf(-48 to "48 cents flat", -12 to "12 cents flat", -7 to "7 cents flat", -1 to "1 cent flat")
        val places = readings.map { (cents, text) ->
            state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), cents)
            compose.waitForIdle()
            compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        }
        for (place in places) assertEquals(places.first(), place)
    }

    /** Steps the test's clock until the pacing has given TalkBack [text], at most [millis] of it. */
    private fun awaitSpoken(millis: Long, text: String) {
        compose.mainClock.advanceTimeUntil(millis) { speech.spoken == text }
        compose.waitForIdle()
    }

    /** The dial's size as shown, in dp, for the messages. */
    private fun Rect.dp(): Dp = with(compose.density) { minDimension.toDp() }

    /** How far from the middle the scale's numbers begin on a [dial] this many px across. */
    private fun numbersInside(dial: Float): Float = dial * (WatchDial.NUMBER_RADIUS - WatchDial.NUMBER_SIZE / 2f)

    /** Every corner of [bounds] lies inside the scale's numbers on the [dial] as shown. */
    private fun assertInsideNumbers(bounds: Rect, dial: Rect, what: String) {
        val c = dial.center
        val size = dial.dp()
        val inner = numbersInside(dial.minDimension)
        for (corner in listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight)) {
            val distance = hypot(corner.x - c.x, corner.y - c.y)
            assertTrue("$what at $size: corner $corner is ${distance}px from the centre, the numbers begin at ${inner}px", distance <= inner)
        }
    }

    /**
     * [bounds] lies on the round screen (a small margin in from its edge) and, where it is beside the scale, inside its
     * numbers: its corners are either in the scale's open bottom (50° either side of straight down, clear of the 50s
     * at the scale's ends) or inside the numbers.
     */
    private fun assertClearOfTheScale(bounds: Rect, dial: Rect) {
        val px = dial.minDimension
        val c = dial.center
        val size = dial.dp()
        val inner = numbersInside(px)
        val opening = kotlin.math.tan(Math.toRadians(50.0)).toFloat()
        for (corner in listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight)) {
            val dx = corner.x - c.x
            val dy = corner.y - c.y
            val distance = hypot(dx, dy)
            assertTrue("at $size: corner $corner is off the screen", distance <= px * 0.47f)
            val inOpening = dy > 0 && kotlin.math.abs(dx) < dy * opening
            assertTrue("at $size: corner $corner runs into the scale", inOpening || distance <= inner)
        }
    }
}

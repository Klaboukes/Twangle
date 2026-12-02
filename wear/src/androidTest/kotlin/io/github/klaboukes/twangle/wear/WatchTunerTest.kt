package io.github.klaboukes.twangle.wear

import android.view.ViewConfiguration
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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewConfigurationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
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
    private var tuning by mutableStateOf<Tuning?>(null)
    private var tuned by mutableStateOf(emptySet<Int>())
    private val picks = mutableListOf<Tuning?>()
    private var a4 by mutableStateOf(440f)
    private val a4Steps = mutableListOf<Int>()

    /** The tuner's pacing of what TalkBack hears, kept here so a wait on the test's clock can read it. */
    private val speech = WatchPacedSpeech()

    private fun show(first: WatchTunerState, language: String? = null) {
        state = first
        compose.setContent {
            val tuner = @Composable {
                WatchTheme {
                    Box(Modifier.size(dial).background(Color.Black)) {
                        WatchTuner(
                            state,
                            onRetry = { retries++ },
                            speech = speech,
                            guideOn = guideOn,
                            onGuide = { guideFlips += it },
                            tuning = tuning,
                            tunedStrings = tuned,
                            onPickTuning = { picks += it },
                            a4Hz = a4,
                            onStepA4 = { steps ->
                                a4Steps += steps
                                a4 = watchA4(a4 + steps)
                            },
                        )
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

    // Phase 95: what the watch tunes, the chip, its list and the strings' beads.

    private val chip get() = compose.onNodeWithTag(WatchDial.CHIP_TAG)

    /** Opens the list from the chip and brings [tag]'s row into view. */
    private fun openListAt(tag: String) = compose.run {
        chip.performClick()
        waitForIdle()
        onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(tag))
        onNodeWithTag(tag)
    }

    /** The chip TalkBack hears as a button: "Any note", or the instrument and tuning as the phone's chip says them. */
    @Test
    fun theChipSaysWhatIsTunedAsAButton() {
        show(WatchTunerState.Listening)
        chip.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Any note")))
        compose.onNodeWithText("Any note", useUnmergedTree = true).assertIsDisplayed()
        word.assertTextEquals("Play a note")

        tuning = Tunings.DROP_D
        compose.waitForIdle()
        chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Guitar, Drop D")))
        compose.onNodeWithText("Drop D", useUnmergedTree = true).assertIsDisplayed()
        // With a tuning picked the watch asks for a string, as the phone does.
        word.assertTextEquals("Play a string")
    }

    /** The chip sits in the scale's opening, under the longest cents and clear of them, on small and large screens. */
    @Test
    fun theChipSitsUnderTheCentsInTheScalesOpening() {
        tuning = Instruments.GUITAR_12.defaultTuning
        show(WatchTunerState.Detected(Note.of(PitchClass.C_SHARP, 3), -48, string = 2))
        for (size in listOf(170.dp, 192.dp, 210.dp, 225.dp)) {
            dial = size
            compose.waitForIdle()
            val shown = compose.onNodeWithTag(WatchDial.TAG).fetchSemanticsNode().boundsInRoot
            val cents = compose.onNodeWithText("48 cents flat", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            // The chip drawn: its longest name, "12-string guitar", set smaller to fit.
            val name = compose.onNodeWithText("12-string guitar", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("at ${shown.dp()}: the chip's name $name runs into the cents $cents", name.top >= cents.bottom - 0.5f)
            assertClearOfTheScale(name, shown)
            val touch = chip.fetchSemanticsNode().boundsInRoot
            assertTrue("at ${shown.dp()}: the chip reaches below the screen", touch.bottom <= shown.bottom + 0.5f)
        }
    }

    /** The chip opens the list; a pick goes to the view model and closes it. */
    @Test
    fun theListOffersAnyNoteAndThePhonesTuningsAndAPickClosesIt() {
        show(WatchTunerState.Listening)
        // The title first: on a small watch (the Galaxy Watch 5) it leaves the list once Drop D is scrolled to.
        chip.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("What are you tuning?").assertExists()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id))
        val dropD = compose.onNodeWithTag(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id)
        dropD.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Guitar, Drop D, D, A, D, G, B, E")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
            .performClick()
        compose.waitForIdle()
        assertEquals(listOf<Tuning?>(Tunings.DROP_D), picks)
        compose.onNodeWithTag(WatchDial.LIST_TAG).assertDoesNotExist()

        // Picked, it shows as picked; Any note takes it back.
        tuning = Tunings.DROP_D
        openListAt(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.LIST_ROW_TAG + WatchDial.ANY_NOTE_ID))
        compose.onNodeWithTag(WatchDial.LIST_ROW_TAG + WatchDial.ANY_NOTE_ID).performClick()
        compose.waitForIdle()
        assertEquals(listOf(Tunings.DROP_D, null), picks)
    }

    /** The list turns with the crown or bezel, without a touch first. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theListTurnsWithTheCrown() {
        show(WatchTunerState.Listening)
        chip.performClick()
        compose.waitForIdle()
        val title = compose.onNodeWithText("What are you tuning?")
        title.assertIsDisplayed()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performRotaryScrollInput { rotateToScrollVertically(800f) }
        compose.waitForIdle()
        title.assertIsNotDisplayed()
    }

    /** The vibration guide's switch (Phase 85), at the end of the list since Phase 95: named, with its state, and it flips. */
    @Test
    fun theVibrationGuideIsASwitchAtTheEndOfTheList() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        val switch = openListAt(WatchDial.GUIDE_TAG)
        switch
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(hasText("Vibration guide"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        switch.performClick()
        assertEquals(listOf(true), guideFlips)

        guideOn = true
        compose.waitForIdle()
        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        switch.performClick()
        assertEquals(listOf(true, false), guideFlips)
        // The dial itself has no switch any more: the chip and the beads have its place.
        compose.onNodeWithTag(WatchDial.TAG).assert(hasAnyDescendant(hasTestTag(WatchDial.GUIDE_TAG)).not())
    }

    /**
     * The list ends with a small settings part (Phase 95): a quiet "Settings" header, the pitch of A as a button showing
     * its value, then the vibration guide's switch.
     */
    @Test
    fun theListEndsWithSettingsThePitchOfAAndTheGuide() {
        show(WatchTunerState.Listening)
        openListAt(WatchDial.GUIDE_TAG)
        val row = compose.onNodeWithTag(WatchDial.A4_TAG)
        row.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasText("Reference pitch"))
            .assert(hasText("A = 440\u00A0Hz"))
        val header = compose.onNodeWithText("Settings").fetchSemanticsNode().boundsInRoot
        val a4Row = row.fetchSemanticsNode().boundsInRoot
        val guide = compose.onNodeWithTag(WatchDial.GUIDE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("header $header, then A $a4Row, then the guide $guide", header.bottom <= a4Row.top + 0.5f && a4Row.bottom <= guide.top + 0.5f)

        // The row follows the value kept.
        a4 = 442f
        compose.waitForIdle()
        row.assert(hasText("A = 442\u00A0Hz"))
    }

    /** The pitch of A's picker: one adjustable value for TalkBack, + and − a hertz each, and the crown 1 Hz a click. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun thePitchOfAStepsWithItsButtonsTheCrownAndTalkBack() {
        show(WatchTunerState.Listening)
        openListAt(WatchDial.A4_TAG).performClick()
        compose.waitForIdle()
        val value = compose.onNodeWithTag(WatchDial.A4_VALUE_TAG)
        value.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Reference pitch")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "A = 440\u00A0Hz"))

        compose.onNodeWithContentDescription("Raise by 1\u00A0Hz", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        value.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "A = 441\u00A0Hz"))
        compose.onNodeWithContentDescription("Lower by 1\u00A0Hz", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf(1, -1), a4Steps)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val click = ViewConfigurationCompat.getScaledVerticalScrollFactor(ViewConfiguration.get(context), context)
        compose.onNodeWithTag(WatchDial.A4_PICKER_TAG).performRotaryScrollInput {
            rotateToScrollVertically(click)
            rotateToScrollVertically(click)
            rotateToScrollVertically(-click)
        }
        compose.waitForIdle()
        assertEquals(listOf(1, -1, 1, 1, -1), a4Steps)
        assertEquals(441f, a4)

        value.performSemanticsAction(SemanticsActions.SetProgress) { it(432f) }
        compose.waitForIdle()
        assertEquals(432f, a4)
        // Held in the phone's range.
        value.performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        compose.waitForIdle()
        assertEquals(466f, a4)
    }

    /**
     * The chip in Dutch. (The list is a window of its own, which takes the watch's language rather than the test's
     * override, so its Dutch is checked by `WatchTuningTest` against the phone's words.)
     */
    @Test
    fun theChipIsNamedInDutch() {
        show(WatchTunerState.Listening, language = "nl")
        chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Elke noot")))
        tuning = Tunings.HALF_STEP_DOWN
        compose.waitForIdle()
        chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Gitaar, Halve toon lager")))
        word.assertTextEquals("Speel een snaar")
    }

    /** With a tuning picked: the string's note in the tuning's spelling, and its words for TalkBack as the phone says them. */
    @Test
    fun aStringIsNamedInItsTuningsSpellingAndSaidAsOnThePhone() {
        tuning = Tunings.HALF_STEP_DOWN
        show(WatchTunerState.Detected(Note.of(PitchClass.G_SHARP, 2), -18, string = 1))
        compose.onNodeWithText("A♭", useUnmergedTree = true).assertIsDisplayed()
        word.assertTextEquals("Tighten")
        assertSpoken("Tighten, A flat 2, 18 cents flat")
    }

    /** The beads are drawn only; TalkBack hears the strings as one line, the tuned ones marked. */
    @Test
    fun talkBackHearsTheStringsAndWhichAreTuned() {
        tuning = Tunings.STANDARD
        tuned = setOf(0)
        show(WatchTunerState.Detected(Note.of(PitchClass.A, 2), -18, string = 1))
        compose.onNodeWithTag(WatchDial.BEADS_TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Strings: E 2 tuned, A 2, D 3, G 3, B 3, E 4")))
        tuning = null
        compose.waitForIdle()
        compose.onNodeWithTag(WatchDial.BEADS_TAG).assertDoesNotExist()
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

    /**
     * Another note stands in its own place from the first frame: centred and whole, not sliding in from the side and cut
     * off by a box still growing to its width (until 2026-12-02 the note's box sized itself with a spring and clipped).
     */
    @Test
    fun aNewNoteIsCentredAndWholeAtOnce() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A, 2), -12))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            state = WatchTunerState.Detected(Note.of(PitchClass.G, 3), 20)
            val letter = compose.onNodeWithText("G", useUnmergedTree = true)
            // Every frame of the first 0.4 s, when a spring would be under way.
            val frames = List(24) {
                compose.mainClock.advanceTimeByFrame()
                letter.fetchSemanticsNode().boundsInRoot
            }
            compose.mainClock.advanceTimeBy(2_000)
            val settled = letter.fetchSemanticsNode().boundsInRoot
            frames.forEachIndexed { i, bounds -> assertEquals("the letter ${i + 1} frames after the change, against where it settles", settled, bounds) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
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

package io.github.klaboukes.twangle.wear

import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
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
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewConfigurationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private var language by mutableStateOf<String?>(null)
    private var retries = 0
    private var guideOn by mutableStateOf(false)
    private val guideFlips = mutableListOf<Boolean>()
    private var guideOffered by mutableStateOf(true)
    private var tuning by mutableStateOf<Tuning?>(null)
    private var tuned by mutableStateOf(emptySet<Int>())
    private val picks = mutableListOf<Tuning?>()
    private var a4 by mutableStateOf(440f)
    private val a4Steps = mutableListOf<Int>()

    /** The tuner's pacing of what TalkBack hears, kept here so a wait on the test's clock can read it. */
    private val speech = WatchPacedSpeech()

    private fun show(first: WatchTunerState, language: String? = null, reduceMotion: Boolean = false, fontScale: Float? = null) {
        state = first
        this.language = language
        compose.setContent {
            val tuner = @Composable {
                WatchTheme {
                    Box(Modifier.size(dial).background(Color.Black).testTag(SCREEN_TAG)) {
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
                            guideOffered = guideOffered,
                        )
                    }
                }
            }
            val said = this.language
            val locale = if (said == null) DeviceConfigurationOverride { it() } else DeviceConfigurationOverride.Locales(LocaleList(said))
            val font = if (fontScale == null) DeviceConfigurationOverride { it() } else DeviceConfigurationOverride.FontScale(fontScale)
            CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                DeviceConfigurationOverride(locale then font) { tuner() }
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

    /** The note and the word; no cents line since 2026-12-02 (the needle on the numbered scale says how far). */
    @Test
    fun aFlatStringShowsTheNoteAndTightenAndNoCentsLine() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12))
        compose.onNodeWithText("A♯", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        word.assertTextEquals("Tighten")
        compose.onNodeWithText("12 cents flat", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aSharpStringSaysLoosen() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 9))
        word.assertTextEquals("Loosen")
    }

    /** In tune the word says so. */
    @Test
    fun inTuneSaysInTune() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 1, inTune = true))
        word.assertTextEquals("In tune")
        assertSpoken("In tune, E 2", announced = false)
    }

    /** A reading wobbling to the other side near the note keeps its word: it never swaps Tighten and Loosen there. */
    @Test
    fun nearTheNoteTheWordKeepsItsDirection() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        word.assertTextEquals("Tighten")
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), 2)
        compose.waitForIdle()
        word.assertTextEquals("Tighten")
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), 8)
        compose.waitForIdle()
        word.assertTextEquals("Loosen")
    }

    /** TalkBack hears the reading in words from one polite live region, with the word on screen. */
    @Test
    fun talkBackHearsFlatAndTheWord() {
        show(WatchTunerState.Listening)
        assertSpoken("Play a note", announced = false)
        state = WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12)
        assertSpoken("Tighten, A sharp 2, 12 cents flat")
        compose.onAllNodes(polite).assertCountEquals(1)
        compose.onNodeWithText("A♯").assert(hiddenFromTalkBack)
        word.assert(hiddenFromTalkBack)
    }

    @Test
    fun talkBackHearsSharpAndLoosen() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 7))
        assertSpoken("Loosen, E 2, 7 cents sharp", announced = false)
    }

    @Test
    fun rightOnTheNoteBeforeItCountsSaysNoWord() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), 0))
        assertSpoken("E 2, 0 cents", announced = false)
        word.assertTextEquals("")
    }

    /** Turning the peg past the note is said after 400 ms, like a new note, not 2 s later as the cents alone. */
    @Test
    fun turningPastTheNoteIsSaidSoon() {
        show(WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))
        assertSpoken("Tighten, E 2, 12 cents flat", announced = false)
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
        assertSpoken("Tighten, E 2, 12 cents flat", announced = false)
        for (cents in listOf(-9, -14, -3, 2, -1)) {
            state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), cents)
            compose.mainClock.advanceTimeBy(SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS + 500)
            compose.waitForIdle()
            assertEquals("$cents cents", "Tighten, E 2, 12 cents flat", spoken())
        }
    }

    /**
     * "Play a note" is said at first, but not again after every note dies away: TalkBack, its focus on this layer, says
     * every change of it, announced or not, so the last reading stays. The same reading of the next pluck is said again.
     */
    @Test
    fun playANoteAfterANoteIsLeftOut() {
        show(WatchTunerState.Listening)
        assertSpoken("Play a note", announced = false)
        state = WatchTunerState.Detected(Note.of(PitchClass.G, 3), 0, inTune = true)
        assertSpoken("In tune, G 3")
        state = WatchTunerState.Listening
        compose.mainClock.advanceTimeBy(SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS + 1_000)
        compose.waitForIdle()
        word.assertTextEquals("Play a note")
        assertEquals("In tune, G 3", spoken())
        word.assert(hiddenFromTalkBack)

        state = WatchTunerState.Detected(Note.of(PitchClass.G, 3), 0, inTune = true)
        assertSpoken("In tune, G 3 ")

        // Off the screen the layer is given the waiting line, which TalkBack's focus finds on coming back.
        state = WatchTunerState.Listening
        compose.mainClock.advanceTimeBy(SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS + 1_000)
        compose.runOnUiThread { speech.restate("Play a note") }
        compose.waitForIdle()
        assertSpoken("Play a note", announced = false)
    }

    /**
     * The tuner's first words are stated, not announced: TalkBack's focus lands on the spoken layer as the page appears
     * and says them, so a live region too said "Play a string" twice as the watch tuner opened (2026-12-14). The layer
     * holds them from the first frame (never empty, "Unlabelled"), and the next reading is announced as before.
     */
    @Test
    fun theFirstWordsAreLeftToTalkBacksFocusAndTheNextAreAnnounced() {
        tuning = Tunings.STANDARD
        show(WatchTunerState.Listening)
        assertEquals("Play a string", spoken())
        assertSpoken("Play a string", announced = false)
        state = WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12, string = 0)
        assertSpoken("Tighten, E 2, 12 cents flat")
    }

    /** In Dutch the note is said the Dutch way, the cents as on the phone and the word in Dutch. */
    @Test
    fun dutchSaysAisTeLaagAndStrakker() {
        show(WatchTunerState.Detected(Note.of(PitchClass.A_SHARP, 2), -12), language = "nl")
        assertSpoken("Strakker, ais 2, 12 cent te laag", announced = false)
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
     * The messages, the first thing a new player sees, lie wholly on round screens from small to large, every line of the
     * text and the button, in languages with long words for them and at a watch's largest text too.
     */
    @Test
    fun theMessagesFitOnRoundScreens() = messagesFit(fontScale = 1f)

    @Test
    fun theMessagesFitOnRoundScreensAtTheLargestText() = messagesFit(fontScale = 1.24f)

    private fun messagesFit(fontScale: Float) {
        show(WatchTunerState.Failed(WatchTunerError.PERMISSION_MISSING), fontScale = fontScale)
        for (said in listOf("en", "nl", "de", "fr", "el", "ru", "ta", "my", "km")) {
            language = said
            for (size in listOf(192.dp, 225.dp)) {
                dial = size
                compose.waitForIdle()
                val screen = compose.onNodeWithTag(SCREEN_TAG).fetchSemanticsNode().boundsInRoot
                val text = compose.onNodeWithTag(WatchDial.MESSAGE_TAG)
                val at = text.fetchSemanticsNode().boundsInRoot
                val layout = mutableListOf<TextLayoutResult>().also { found ->
                    text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
                }.single()
                assertFalse("$said at $size: the text doesn't fit its room", layout.hasVisualOverflow)
                for (line in 0 until layout.lineCount) {
                    val bounds = Rect(layout.getLineLeft(line), layout.getLineTop(line), layout.getLineRight(line), layout.getLineBottom(line))
                    assertOnRoundScreen(bounds.translate(at.topLeft), screen, 0f, "$said at $size, line ${line + 1}")
                }
                val button = compose.onNodeWithTag(WatchDial.MESSAGE_ACTION_TAG).fetchSemanticsNode().boundsInRoot
                assertOnRoundScreen(button, screen, corner(button), "$said at $size, the button")
                assertTrue("$said at $size: the button lies over the text", at.bottom <= button.top + 0.5f)
            }
        }
    }

    /**
     * On round screens from small to large the widest note fits inside the scale's numbers, and the word fits on the
     * screen inside the numbers or in the scale's opening at the bottom, clear of them.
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
            assertClearOfTheScale(word.fetchSemanticsNode().boundsInRoot, shown)
        }
    }

    // Phase 95: what the watch tunes; since 2026-12-02 one bar that holds the strings and opens the list.

    private val bar get() = compose.onNodeWithTag(WatchDial.PICKER_TAG)

    /** Opens the list from the bar and brings [tag]'s row into view. */
    private fun openListAt(tag: String) = compose.run {
        bar.performClick()
        waitForIdle()
        onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(tag))
        onNodeWithTag(tag)
    }

    /** The bar TalkBack hears as a button: "Any note", or the instrument and tuning as the phone's chip says them. */
    @Test
    fun theBarSaysWhatIsTunedAsAButton() {
        show(WatchTunerState.Listening)
        bar.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Any note")))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        word.assertTextEquals("Play a note")

        tuning = Tunings.DROP_D
        compose.waitForIdle()
        bar.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Guitar, Drop D")))
        // With a tuning picked the watch asks for a string, as the phone does.
        word.assertTextEquals("Play a string")
    }

    /**
     * The bar sits in the scale's opening, under the word and clear of it, above the page dots' place, and its touch
     * area stays on the screen, on small and large screens and with the most strings.
     */
    @Test
    fun theBarSitsUnderTheWordInTheScalesOpening() {
        tuning = Instruments.GUITAR_8.defaultTuning
        show(WatchTunerState.Detected(Note.of(PitchClass.C_SHARP, 3), -48, string = 2))
        for (size in listOf(170.dp, 192.dp, 210.dp, 225.dp)) {
            dial = size
            compose.waitForIdle()
            val shown = compose.onNodeWithTag(WatchDial.TAG).fetchSemanticsNode().boundsInRoot
            val px = shown.minDimension
            val wordBounds = word.fetchSemanticsNode().boundsInRoot
            val touch = bar.fetchSemanticsNode().boundsInRoot
            // The bar drawn, from the sizes it is laid out with.
            val drawn = Rect(
                left = shown.center.x - px * WatchDial.PICKER_WIDTH / 2f,
                top = shown.center.y + px * (WatchDial.PICKER_Y - WatchDial.PICKER_HEIGHT / 2f),
                right = shown.center.x + px * WatchDial.PICKER_WIDTH / 2f,
                bottom = shown.center.y + px * (WatchDial.PICKER_Y + WatchDial.PICKER_HEIGHT / 2f),
            )
            assertTrue("at ${shown.dp()}: the bar $drawn runs into the word $wordBounds", drawn.top >= wordBounds.bottom - 0.5f)
            assertTrue("at ${shown.dp()}: the touch area $touch doesn't hold the bar $drawn", touch.top <= drawn.top + 1f && touch.bottom >= drawn.bottom - 1f)
            assertTrue("at ${shown.dp()}: the bar reaches below the screen", touch.bottom <= shown.bottom + 0.5f)
            assertTrue("at ${shown.dp()}: a touch area $touch under 48 dp", with(compose.density) { touch.height.toDp() } >= 47.5.dp)
            val dotsTop = shown.center.y + px * (WatchPageDots.Y - WatchPageDots.RADIUS)
            assertTrue("at ${shown.dp()}: the bar runs into the page dots", drawn.bottom < dotsTop)
        }
    }

    /** The bar opens the list; a pick goes to the view model and closes it. */
    @Test
    fun theListOffersAnyNoteAndThePhonesTuningsAndAPickClosesIt() {
        show(WatchTunerState.Listening)
        // The title first: on a small watch (the Galaxy Watch 5) it leaves the list once Drop D is scrolled to.
        bar.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("What are you tuning?").assertExists()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id))
        val dropD = compose.onNodeWithTag(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id)
        dropD.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Guitar, Drop D, D, A, D, G, B, E")))
            // Said once: the texts on the row are not said after its description (2026-12-14).
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
            .performClick()
        compose.waitForIdle()
        assertEquals(listOf<Tuning?>(Tunings.DROP_D), picks)
        compose.onNodeWithTag(WatchDial.LIST_TAG).assertDoesNotExist()

        // Picked, it shows as picked; Any note takes it back.
        tuning = Tunings.DROP_D
        openListAt(WatchDial.LIST_ROW_TAG + Tunings.DROP_D.id).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.LIST_ROW_TAG + WatchDial.ANY_NOTE_ID))
        compose.onNodeWithTag(WatchDial.LIST_ROW_TAG + WatchDial.ANY_NOTE_ID)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Any note")))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .performClick()
        compose.waitForIdle()
        assertEquals(listOf(Tunings.DROP_D, null), picks)
    }

    /** The list turns with the crown or bezel, without a touch first. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theListTurnsWithTheCrown() {
        show(WatchTunerState.Listening)
        bar.performClick()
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
            // Its name and what its taps mean, said once (Phase 99); Wear's switch inside gives TalkBack the role.
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Vibration guide. One tap: tighten. Two: loosen. Long: in tune")))
            .assert(hasText("Vibration guide").not())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        val isSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        compose.onNodeWithTag(WatchDial.GUIDE_TAG, useUnmergedTree = true).assert(isSwitch or hasAnyDescendant(isSwitch))
        switch.performClick()
        assertEquals(listOf(true), guideFlips)

        guideOn = true
        compose.waitForIdle()
        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        switch.performClick()
        assertEquals(listOf(true, false), guideFlips)
        // The dial itself has no switch any more.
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

    /** On a watch that can't vibrate the list has no guide, and ends whole with the pitch of A. */
    @Test
    fun withoutAMotorTheListEndsWithThePitchOfA() {
        guideOffered = false
        show(WatchTunerState.Listening)
        val row = openListAt(WatchDial.A4_TAG)
        val list = compose.onNodeWithTag(WatchDial.LIST_TAG)
        list.performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithTag(WatchDial.GUIDE_TAG).assertDoesNotExist()
        val bounds = row.fetchSemanticsNode().boundsInRoot
        assertOnRoundScreen(bounds, list.fetchSemanticsNode().boundsInRoot, corner(bounds), WatchDial.A4_TAG)
    }

    /**
     * Scrolled to its end, the list's settings are whole on the round screen, and at its start the title: Google turned
     * the watch app of 2.4.0 away because the vibration guide's corners were cut off (its picture of it had no edge
     * scaling: the watch's reduced motion).
     */
    @Test
    fun theListsEndsAreWholeOnTheRoundScreen() = listsEndsAreWhole(reduceMotion = false)

    @Test
    fun theListsEndsAreWholeOnTheRoundScreenWithReducedMotion() = listsEndsAreWhole(reduceMotion = true)

    /** And at the watch's largest text (Phase 99: a line drawn under the guide's name failed this, so TalkBack alone says it). */
    @Test
    fun theListsEndsAreWholeAtTheLargestText() = listsEndsAreWhole(reduceMotion = true, fontScale = 1.24f)

    private fun listsEndsAreWhole(reduceMotion: Boolean, fontScale: Float? = null) {
        show(WatchTunerState.Listening, reduceMotion = reduceMotion, fontScale = fontScale)
        openListAt(WatchDial.GUIDE_TAG)
        val list = compose.onNodeWithTag(WatchDial.LIST_TAG)
        list.performTouchInput { swipeUp() }
        compose.waitForIdle()
        // The list fills its window, the whole screen.
        val screen = list.fetchSemanticsNode().boundsInRoot
        for (tag in listOf(WatchDial.A4_TAG, WatchDial.GUIDE_TAG)) {
            val row = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertOnRoundScreen(row, screen, corner(row), tag)
        }

        list.performScrollToIndex(0)
        list.performTouchInput { swipeDown() }
        compose.waitForIdle()
        val title = compose.onNodeWithText("What are you tuning?", useUnmergedTree = true)
        val at = title.fetchSemanticsNode().boundsInRoot
        val layout = mutableListOf<TextLayoutResult>().also { found ->
            title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
        }.single()
        for (line in 0 until layout.lineCount) {
            val bounds = Rect(layout.getLineLeft(line), layout.getLineTop(line), layout.getLineRight(line), layout.getLineBottom(line))
            assertOnRoundScreen(bounds.translate(at.topLeft), screen, 0f, "the title's line ${line + 1}")
        }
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
        // Shown at once, said once the steps stop, as a polite live region.
        value.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "A = 440\u00A0Hz"))
        compose.mainClock.advanceTimeBy(WatchSaidTempo.QUIET_MILLIS + 100)
        compose.waitForIdle()
        value.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "A = 441\u00A0Hz")).assert(polite)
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
        compose.mainClock.advanceTimeBy(WatchSaidTempo.QUIET_MILLIS + 100)
        compose.waitForIdle()

        // A swipe on the value, which TalkBack says itself: stated, not announced.
        value.performSemanticsAction(SemanticsActions.SetProgress) { it(432f) }
        compose.waitForIdle()
        assertEquals(432f, a4)
        value.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "A = 432\u00A0Hz"))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        // Held in the phone's range.
        value.performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        compose.waitForIdle()
        assertEquals(466f, a4)
    }

    /**
     * The bar in Dutch. (The list is a window of its own, which takes the watch's language rather than the test's
     * override, so its Dutch is checked by `WatchTuningTest` against the phone's words.)
     */
    @Test
    fun theBarIsNamedInDutch() {
        show(WatchTunerState.Listening, language = "nl")
        bar.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Elke noot")))
        tuning = Tunings.HALF_STEP_DOWN
        compose.waitForIdle()
        bar.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Gitaar, Halve toon lager")))
        word.assertTextEquals("Speel een snaar")
    }

    /** With a tuning picked: the string's note in the tuning's spelling, and its words for TalkBack as the phone says them. */
    @Test
    fun aStringIsNamedInItsTuningsSpellingAndSaidAsOnThePhone() {
        tuning = Tunings.HALF_STEP_DOWN
        show(WatchTunerState.Detected(Note.of(PitchClass.G_SHARP, 2), -18, string = 1))
        compose.onNodeWithText("A♭", useUnmergedTree = true).assertIsDisplayed()
        word.assertTextEquals("Tighten")
        assertSpoken("Tighten, A flat 2, 18 cents flat", announced = false)
    }

    /** The strings' letters are drawn only; TalkBack hears them as the bar's state, one line, the tuned ones marked. */
    @Test
    fun talkBackHearsTheStringsAndWhichAreTuned() {
        tuning = Tunings.STANDARD
        tuned = setOf(0)
        show(WatchTunerState.Detected(Note.of(PitchClass.A, 2), -18, string = 1))
        bar.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Guitar, Standard")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Strings: E 2 tuned, A 2, D 3, G 3, B 3, E 4"))
        tuning = null
        compose.waitForIdle()
        bar.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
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

    /** The radius of a Wear button's corners (its large shape, 26 dp), in px, at most half its height. */
    private fun corner(button: Rect): Float = minOf(with(compose.density) { 26.dp.toPx() }, button.height / 2f)

    /** The whole of [bounds], its corners rounded by [corner] px, lies on the round [screen]. */
    private fun assertOnRoundScreen(bounds: Rect, screen: Rect, corner: Float, what: String) {
        val c = screen.center
        val inner = bounds.deflate(corner)
        for (p in listOf(inner.topLeft, inner.topRight, inner.bottomLeft, inner.bottomRight)) {
            val distance = hypot(p.x - c.x, p.y - c.y) + corner
            val radius = screen.minDimension / 2f
            assertTrue("$what: $bounds reaches ${distance}px from the middle of a round screen of ${radius}px", distance <= radius + 0.5f)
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
     * numbers: its corners are either in the scale's open bottom (50° either side of straight down, clear of ♭ and ♯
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

    private companion object {
        /** The box the test shows the tuner in, as a round screen of its size. */
        const val SCREEN_TAG = "screen"
    }
}

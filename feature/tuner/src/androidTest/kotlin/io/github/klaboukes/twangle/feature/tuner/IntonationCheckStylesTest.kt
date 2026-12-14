package io.github.klaboukes.twangle.feature.tuner

import android.Manifest
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.klaboukes.twangle.core.audio.AudioConfig
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.designsystem.StyleBackdrop
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.intonation.IntonationResult
import io.github.klaboukes.twangle.core.dsp.intonation.IntonationVerdict
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.synth.PluckSynth
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.core.settings.ToolSwitches
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.testing.checkedLanguages
import io.github.klaboukes.twangle.core.testing.onPhoneScreen
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.SystemBars
import io.github.klaboukes.twangle.core.testing.EveryLanguage
import io.github.klaboukes.twangle.core.testing.assertEveryTextWhollyShown
import io.github.klaboukes.twangle.core.testing.assertWhollyShown
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.core.testing.timeLimitSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.pow

/**
 * The 12th-fret check (Phase 29) in Ink, opened from the picker sheet (2.0, Phase 71, the owner's pick B of
 * 2026-11-03): its row ends the sheet in guitar mode while the check is off, for an instrument the ViewModel offers it
 * for ([TunerTool.INTONATION_CHECK]), and is gone in Any note and with the build's switch off. Its panel in the meter's
 * place (the summary drawn as the pegs, its one control the × in its corner, which ends the check, as Back does), the
 * line (and the verdict's buttons) under it, the pegs picking the string and carrying each result. Upright every step
 * fits without scrolling and nothing moves between steps; at 2× text in Dutch every part is wholly shown (every
 * language in the full check). TalkBack hears the steps, the verdict, each string's result and the ×'s name. On the real
 * screen the sheet's row starts the check and the × ends it, and synthetic plucks through a fake microphone give a
 * verdict.
 */
@RunWith(AndroidJUnit4::class)
class IntonationCheckStylesTest {

    val compose = createSharedActivityComposeRule()

    /** No test may hang: one that does would leave its window frozen on the phone. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(timeLimitSeconds(TEST_TIMEOUT_SECONDS), TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()

    private val shownState = mutableStateOf<TunerUiState>(check(IntonationStep.CHOOSE))
    private val shownSize = mutableStateOf(PHONE_UPRIGHT)
    private val shownFontScale = mutableStateOf(1f)
    private val shownLocale = mutableStateOf("en")
    /** What the ViewModel offers for a guitar. */
    private val shownTools = mutableStateOf(listOf(TunerTool.INTONATION_CHECK))
    private val shownIntonation = mutableStateOf(true)
    private val shownMode = mutableStateOf(TunerMode.AUTO)
    private val shownPickerOpen = mutableStateOf(false)
    private var backDispatcher: OnBackPressedDispatcher? = null

    /** False: a build without the check (`ToolSwitches.intonationCheck` off), which gives the screen no callback. */
    private val shownIntonationSwitch = mutableStateOf(true)

    /** On its side: the compact layout (focus mode, TunerContent's default) or, false, the two panes. */
    private val shownCompact = mutableStateOf(true)
    private val toolChanges = mutableListOf<Pair<String, Boolean>>()
    private val clicks = mutableListOf<String>()

    private fun show() {
        compose.setContent {
            // The area inside the bars: TunerScreen keeps TunerContent clear of them.
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            PhoneScreen(shownSize.value, SystemBars.NONE, shownFontScale.value, shownLocale.value) {
                TwangleTheme(darkTheme = false, animate = false) {
                    TunerContent(
                        shownState.value,
                        shownMode.value,
                        onModeChange = {},
                        onTuningChange = {},
                        onStringClick = { clicks += "string $it" },
                        onRetry = {},
                        modifier = Modifier.fillMaxSize().testTag(WINDOW),
                        tunerTools = shownTools.value,
                        intonationCheck = shownIntonation.value,
                        onIntonationCheckChange = if (shownIntonationSwitch.value) ({ toolChanges += "intonation" to it }) else null,
                        onCheckAgain = { clicks += "again" },
                        onNextString = { clicks += "next" },
                        focusMode = shownCompact.value,
                        pickerOpen = shownPickerOpen.value,
                        onPickerOpenChange = { shownPickerOpen.value = it },
                    )
                }
            }
        }
    }

    private val panel get() = compose.onNodeWithTag(TunerTestTags.INTONATION_PANEL)
    private val status get() = compose.onNodeWithTag(TunerTestTags.INTONATION_STATUS)
    private val close get() = compose.onNodeWithTag(TunerTestTags.INTONATION_CLOSE)
    private val row get() = compose.onNodeWithTag(TunerTestTags.INTONATION_ROW)
    private val strings = listOf("E2", "A2", "D3", "G3", "B3", "E4")

    /**
     * The parts to check; on its side the compact layout hides the controls until tapped ([controls] false). The ×,
     * in the panel's corner, is checked apart ([assertCloseInThePanelsCorner]).
     */
    private fun parts(controls: Boolean = true): List<Pair<String, SemanticsNodeInteraction>> = buildList {
        add("panel" to panel)
        add("status" to status)
        if (controls) strings.forEach { add("string $it" to compose.onNodeWithText(it)) }
    }

    /** The × inside the panel's box, at its top end, clear of the line under it. */
    private fun assertCloseInThePanelsCorner(case: String) {
        val x = close.assertIsDisplayed().getBoundsInRoot()
        val inside = panel.getBoundsInRoot()
        val line = status.getBoundsInRoot()
        assertTrue("$case the × $x inside the panel $inside", x.left >= inside.left - SLACK && x.right <= inside.right + SLACK && x.top >= inside.top - SLACK && x.bottom <= inside.bottom + SLACK)
        assertTrue("$case the × $x at the panel's top end", x.right >= inside.right - 48.dp && x.top <= inside.top + 48.dp)
        assertTrue("$case the × $x clear of the line $line", !x.overlaps(line))
    }

    /** Upright on a narrow phone and on the Xiaomi at 1.25×: every step in view, clear of each other, the line never moving. */
    @Test
    fun uprightEveryStepFitsAndNothingMoves() {
        show()
        for ((size, scale) in listOf(PHONE_UPRIGHT to 1f, XIAOMI_UPRIGHT to OWNER_FONT_SCALE)) {
            shownSize.value = size
            shownFontScale.value = scale
            val tops = mutableSetOf<Float>()
            for ((name, state) in steps()) {
                shownState.value = state
                compose.waitForIdle()
                val case = "$name ${size.width} x ${size.height} at ${scale}x:"
                val bounds = assertAllInView(case, parts())
                assertCloseInThePanelsCorner(case)
                tops += bounds[1].top.value
                tops += bounds[2].top.value
            }
            if (tops.size != 2) fail("${size.width} x ${size.height}: the line or the strings moved between steps: $tops")
        }
    }

    /**
     * On a phone on its side outside focus mode the panel and its line take the meter's place beside the controls, and
     * the chip and the pegs stay where the plain tuner has them, every step in view (2026-12-03: they moved down and
     * into one row as the panel opened).
     */
    @Test
    fun onAPhoneOnItsSideThePanelTakesTheMetersPlaceAndNothingElseMoves() {
        shownCompact.value = false
        shownSize.value = XIAOMI_ON_ITS_SIDE
        shownState.value = LensLooksTest.listening
        show()
        compose.waitForIdle()
        compose.onNodeWithTag(TunerTestTags.SIDE_BY_SIDE).assertIsDisplayed()
        val plain = strings.map { compose.onNodeWithText(it).getBoundsInRoot() }
        val chip = compose.onNodeWithTag(TunerTestTags.PICKER_CHIP).getBoundsInRoot()
        for ((name, state) in steps()) {
            shownState.value = state
            compose.waitForIdle()
            val case = "$name on its side:"
            compose.onNodeWithTag(TunerTestTags.SIDE_BY_SIDE).assertIsDisplayed()
            val bounds = assertAllInView(case, parts())
            assertEquals("$case the chip", chip, compose.onNodeWithTag(TunerTestTags.PICKER_CHIP).getBoundsInRoot())
            assertEquals("$case the pegs", plain, bounds.drop(2))
            assertTrue("$case the line ${bounds[1]} under the panel ${bounds[0]}", bounds[1].top >= bounds[0].bottom - SLACK)
            assertCloseInThePanelsCorner(case)
        }
        shownCompact.value = true
    }

    /** At 2× text in Dutch, upright and on its side: the panel, the line, the verdict's buttons and the strings wholly shown. */
    @Test
    fun atTwiceTheTextSizeInDutchEveryPartIsWhollyShown() {
        shownLocale.value = "nl"
        shownFontScale.value = 2f
        show()
        for (size in listOf(PHONE_UPRIGHT, PHONE_LANDSCAPE)) {
            shownSize.value = size
            for ((name, state) in steps()) {
                shownState.value = state
                compose.waitForIdle()
                for ((part, node) in parts(controls = size == PHONE_UPRIGHT)) assertWhollyShown(node, "nl $name $size at 2x: $part")
                assertWhollyShown(close, "nl $name $size at 2x: the ×")
                if (state.step == IntonationStep.VERDICT) {
                    picture("2x-$name-${size.width.value.toInt()}")
                    assertWhollyShown(compose.onNodeWithTag(TunerTestTags.INTONATION_AGAIN), "$size: Check again")
                    assertWhollyShown(compose.onNodeWithTag(TunerTestTags.INTONATION_NEXT), "$size: Next string")
                }
            }
        }
    }

    /** Every language at 2× text, upright and on its side, every step: every text wholly shown (the full check). */
    @EveryLanguage
    @Test
    fun everyLanguageFitsAtTwiceTheTextSize() {
        shownFontScale.value = 2f
        show()
        for (language in checkedLanguages) {
            shownLocale.value = language
            for (size in listOf(PHONE_UPRIGHT, PHONE_LANDSCAPE)) {
                shownSize.value = size
                for ((name, state) in steps()) {
                    shownState.value = state
                    compose.waitForIdle()
                    compose.assertEveryTextWhollyShown("$language $name ${size.width} x ${size.height} at 2x:")
                }
            }
        }
    }

    /** The verdict's two buttons are the same size whatever their labels, and call back. */
    @Test
    fun theVerdictsButtonsAreTheSameSizeAndWork() {
        shownState.value = check(IntonationStep.VERDICT, result = IntonationResult(8f, IntonationVerdict.MOVE_SADDLE_BACK))
        show()
        val again = compose.onNodeWithTag(TunerTestTags.INTONATION_AGAIN)
        val next = compose.onNodeWithTag(TunerTestTags.INTONATION_NEXT)
        val a = again.getBoundsInRoot()
        val b = next.getBoundsInRoot()
        assertEquals((a.right - a.left).value, (b.right - b.left).value, 0.5f)
        assertEquals((a.bottom - a.top).value, (b.bottom - b.top).value, 0.5f)
        assertTrue("at least 48 dp high: $a", (a.bottom - a.top) >= 48.dp - SLACK)
        again.performClick()
        next.performClick()
        assertEquals(listOf("again", "next"), clicks)
        // Hidden outside the verdict.
        shownState.value = check(IntonationStep.OPEN)
        compose.waitForIdle()
        again.assertDoesNotExist()
    }

    /**
     * The way in: the picker sheet's last row, under Any note, while the check is off in guitar mode. A tap closes the
     * sheet and turns the check on.
     */
    @Test
    fun theSheetsLastRowClosesItAndStartsTheCheck() {
        shownIntonation.value = false
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)
        shownPickerOpen.value = true
        show()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_ROW).fetchSemanticsNodes().isNotEmpty() }
        val config = row.assertIsDisplayed().fetchSemanticsNode().config
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        compose.onNodeWithText(context.getString(R.string.tuner_intonation_check)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tuner_intonation_check_summary)).assertIsDisplayed()
        val anyNote = compose.onNodeWithTag(TunerTestTags.ANY_NOTE).getBoundsInRoot()
        assertTrue("the row under Any note", row.getBoundsInRoot().top >= anyNote.bottom - SLACK)
        row.performClick()
        compose.waitUntil(STEP_WAIT_MS) { toolChanges.isNotEmpty() }
        assertEquals(listOf("intonation" to true), toolChanges)
        assertEquals("the sheet closed", false, shownPickerOpen.value)
    }

    /**
     * Hidden where it means nothing: in Any note (no strings), while the check is on already, for an instrument the
     * ViewModel doesn't offer it for (no frets, the banjo) and in a build without the check (no callback). The sheet
     * still opens, with Any note.
     */
    @Test
    fun theSheetHasNoRowInAnyNoteWhileOnWithoutTheToolOrInABuildWithoutIt() {
        shownIntonation.value = false
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)
        shownPickerOpen.value = true
        show()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_ROW).fetchSemanticsNodes().isNotEmpty() }
        val cases = listOf<Pair<String, () -> Unit>>(
            "Any note" to { shownMode.value = TunerMode.CHROMATIC },
            "on already" to { shownIntonation.value = true },
            "not offered" to { shownTools.value = emptyList() },
            "a build without it" to { shownIntonationSwitch.value = false },
        )
        for ((case, change) in cases) {
            change()
            compose.waitForIdle()
            compose.onNodeWithTag(TunerTestTags.ANY_NOTE).assertIsDisplayed()
            row.assertDoesNotExist()
            // Back as it was.
            shownMode.value = TunerMode.AUTO
            shownIntonation.value = false
            shownTools.value = listOf(TunerTool.INTONATION_CHECK)
            shownIntonationSwitch.value = true
            compose.waitForIdle()
            assertTrue(case, compose.onAllNodesWithTag(TunerTestTags.INTONATION_ROW).fetchSemanticsNodes().isNotEmpty())
        }
    }

    /**
     * The way out: the × in the panel's corner, named for TalkBack, and Back, both turning the check off; with the
     * check off there is no ×. The pegs keep room above them for a strum's marks (Phase 74).
     */
    @Test
    fun theCloseAndBackEndTheCheck() {
        shownCompact.value = false
        shownState.value = check(IntonationStep.CHOOSE, string = null)
        show()
        val config = close.assertIsDisplayed().fetchSemanticsNode().config
        assertEquals(listOf(context.getString(R.string.tuner_intonation_close)), config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        close.performClick()
        assertEquals(listOf("intonation" to false), toolChanges)
        compose.runOnUiThread { backDispatcher!!.onBackPressed() }
        assertEquals(listOf("intonation" to false, "intonation" to false), toolChanges)

        // Off: no ×.
        shownIntonation.value = false
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)
        compose.waitForIdle()
        close.assertDoesNotExist()
        // A strum's mark (18 dp, 4 dp over the face) fits between the word and the pegs.
        val word = compose.onNodeWithTag(TunerTestTags.WORD).getBoundsInRoot()
        val first = compose.onNodeWithText(strings.first()).getBoundsInRoot()
        assertTrue("room for a mark between the word $word and the pegs $first", first.top - word.bottom >= 22.dp - SLACK)
    }

    /** TalkBack: the line says the step with the string spoken, the verdict, each string's result. */
    @Test
    fun talkBackHearsTheStepsTheVerdictAndTheResults() {
        shownState.value = check(IntonationStep.OPEN)
        show()
        fun spokenLine(): String = status.fetchSemanticsNode().children
            .firstNotNullOf { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }
        assertTrue(spokenLine(), spokenLine().startsWith(context.getString(R.string.tuner_intonation_spoken_play_open, "fifth", "A 2")))

        shownState.value = check(IntonationStep.VERDICT, result = IntonationResult(8f, IntonationVerdict.MOVE_SADDLE_BACK))
        compose.waitForIdle()
        assertTrue(spokenLine(), spokenLine().startsWith(context.getString(R.string.tuner_intonation_back)))
        assertTrue(spokenLine(), spokenLine().endsWith(context.getString(R.string.tuner_intonation_back_mm, "3")))
        val sharp = context.resources.getQuantityString(R.plurals.tuner_cents_sharp, 8, 8)
        assertEquals(listOf(sharp), panel.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
        // The A string's peg carries its result, and a tap on it checks it.
        val peg = compose.onNodeWithText("A2", useUnmergedTree = false).fetchSemanticsNode().config
        assertEquals(context.getString(R.string.tuner_intonation_mark_back), peg.getOrNull(SemanticsProperties.StateDescription))
        assertEquals(
            context.getString(R.string.tuner_intonation_check_string, "A 2"),
            peg.getOrNull(SemanticsActions.OnClick)?.label,
        )

        // The summary, drawn as the pegs: each string's result said, none of them a button; the pegs pick.
        shownState.value = check(IntonationStep.CHOOSE, string = null)
        compose.waitForIdle()
        picture("5-summary")
        val column = compose.onNodeWithTag(TunerTestTags.intonationString(1)).fetchSemanticsNode().config
        val spoken = column.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
        assertTrue(spoken, spoken.startsWith("fifth string, A 2") && spoken.contains(context.getString(R.string.tuner_intonation_mark_back)))
        val notChecked = compose.onNodeWithTag(TunerTestTags.intonationString(4))
        assertEquals(
            listOf(context.getString(R.string.tuner_intonation_spoken_not_checked, "second string, B 3")),
            notChecked.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription),
        )
        notChecked.assertHasNoClickAction()
        compose.onNodeWithText("B3").performClick()
        assertEquals(listOf("string 4"), clicks)
    }

    /**
     * On the real screen and ViewModel: the chip opens the sheet, its row starts the check, the × ends it; for an
     * instrument without the check, and in a build without it, the sheet has no row.
     */
    @Test
    fun onTheRealScreenTheSheetsRowStartsTheCheckAndTheCloseEndsIt() {
        val settings = FakeSettingsRepository()
        val tools = mutableStateOf(ToolSwitches.ALL_ON)
        val pickerOpen = mutableStateOf(false)
        compose.mainClock.autoAdvance = true
        compose.setContent {
            PhoneScreen(XIAOMI_UPRIGHT, SystemBars.tab(onItsSide = false)) {
                TwangleTheme(darkTheme = false, animate = false) {
                    // A new screen (and ViewModel) for each build's switches, as a new version of the app would be.
                    androidx.compose.runtime.key(tools.value) {
                        val owner = androidx.compose.runtime.remember {
                            object : androidx.lifecycle.ViewModelStoreOwner {
                                override val viewModelStore = androidx.lifecycle.ViewModelStore()
                            }
                        }
                        androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner) {
                            TunerScreen(
                                audioRecorder = PluckOnCue(FloatArray(0)),
                                settingsRepository = settings,
                                tonePlayer = FakeTonePlayer(),
                                tools = tools.value,
                                pickerOpen = pickerOpen.value,
                                onPickerOpenChange = { pickerOpen.value = it },
                            )
                        }
                    }
                }
            }
        }
        fun openSheet() {
            compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.PICKER_CHIP).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(TunerTestTags.PICKER_CHIP).performClick()
            compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.ANY_NOTE).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
        }
        openSheet()
        row.performClick()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_PANEL).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("the sheet closed", false, pickerOpen.value)
        close.performClick()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_PANEL).fetchSemanticsNodes().isEmpty() }
        close.assertDoesNotExist()
        // The violin has no frets: no row.
        kotlinx.coroutines.runBlocking { settings.setInstrument(Instruments.VIOLIN) }
        openSheet()
        row.assertDoesNotExist()
        pickerOpen.value = false
        // The build's brake hides it on a guitar too.
        kotlinx.coroutines.runBlocking { settings.setInstrument(Instruments.GUITAR) }
        tools.value = ToolSwitches.ALL_ON.copy(intonationCheck = false)
        openSheet()
        row.assertDoesNotExist()
        pickerOpen.value = false
        compose.waitForIdle()
    }

    /**
     * The phone check with synthetic tones through a fake microphone: the real screen and ViewModel, the 12th-fret
     * check started from the picker sheet's row, the A peg tapped, then an open A2 pluck and an A3 pluck 8 cents sharp: the verdict says move the saddle back, about 3 mm, and the A string's
     * button carries its mark. With `-a intonationScreens=true` it saves pictures of each step.
     */
    @Test
    fun syntheticPlucksGiveTheVerdictOnTheRealScreen() {
        // Silence until the string is chosen, then the two plucks.
        val recorder = PluckOnCue(pluck(110f, 2.6f) + pluck(220f * cents(8f), 2.6f))
        val pickerOpen = mutableStateOf(false)
        compose.mainClock.autoAdvance = true
        compose.setContent {
            PhoneScreen(XIAOMI_UPRIGHT, SystemBars.tab(onItsSide = false)) {
                TwangleTheme(darkTheme = true, animate = false) {
                    StyleBackdrop(Modifier.fillMaxSize())
                    TunerScreen(
                        audioRecorder = recorder,
                        settingsRepository = FakeSettingsRepository(),
                        tonePlayer = FakeTonePlayer(),
                        tools = ToolSwitches.ALL_ON,
                        pickerOpen = pickerOpen.value,
                        onPickerOpenChange = { pickerOpen.value = it },
                    )
                }
            }
        }
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.PICKER_CHIP).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(TunerTestTags.PICKER_CHIP).performClick()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_ROW).fetchSemanticsNodes().isNotEmpty() }
        picture("1-sheet")
        row.performClick()
        compose.waitUntil(STEP_WAIT_MS) { compose.onAllNodesWithTag(TunerTestTags.INTONATION_PANEL).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("A2").performClick()
        recorder.cue = true
        compose.waitUntil(STEP_WAIT_MS) { stepShown(R.string.tuner_intonation_play_open) }
        picture("2-open")
        compose.waitUntil(STEP_WAIT_MS) { stepShown(R.string.tuner_intonation_press_fret) }
        picture("3-fret")
        compose.waitUntil(STEP_WAIT_MS) { stepShown(R.string.tuner_intonation_back) }
        compose.waitForIdle()
        picture("4-verdict")
        compose.onNodeWithText(context.getString(R.string.tuner_intonation_back_mm, "3")).assertIsDisplayed()
        assertEquals(
            context.getString(R.string.tuner_intonation_mark_back),
            compose.onNodeWithText("A2").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
    }

    /** A fake microphone: silence, then [signal] once [cue] is set, then silence again, in real time. */
    private class PluckOnCue(private val signal: FloatArray) : AudioRecorder {
        override val config = AudioConfig()

        @Volatile var cue = false

        override fun chunks(): Flow<FloatArray> = flow {
            val chunk = FloatArray(config.chunkSize)
            val chunkMillis = config.chunkSize * 1000L / config.sampleRate
            var pos = 0
            while (true) {
                chunk.fill(0f)
                if (cue && pos < signal.size) {
                    val count = minOf(chunk.size, signal.size - pos)
                    System.arraycopy(signal, pos, chunk, 0, count)
                    pos += count
                }
                delay(chunkMillis)
                emit(chunk)
            }
        }
    }

    private fun stepShown(title: Int): Boolean =
        compose.onAllNodesWithText(context.getString(title, "A2")).fetchSemanticsNodes().isNotEmpty()

    private fun picture(name: String) {
        if (arguments.getString(SCREENS_ARGUMENT) != "true") return
        val dir = arguments.getString(OUTPUT_DIR_ARGUMENT) ?: return
        compose.waitForIdle()
        val bitmap = compose.onPhoneScreen().captureToImage().asAndroidBitmap()
        File(File(dir).apply { mkdirs() }, "intonation-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The steps to look at: choosing, the open string, the fret not the octave, each verdict, the summary. */
    private fun steps(): List<Pair<String, TunerUiState.IntonationCheck>> = listOf(
        "choose" to TunerUiState.IntonationCheck(Tunings.STANDARD, results = List(6) { null }),
        "open" to check(IntonationStep.OPEN),
        "tune first" to check(IntonationStep.OPEN, snag = IntonationSnag.TUNE_FIRST, tuneFirstCents = -23),
        "fret, not the octave" to check(IntonationStep.FRET, snag = IntonationSnag.NOT_THE_OCTAVE),
        "move back" to check(IntonationStep.VERDICT, result = IntonationResult(8f, IntonationVerdict.MOVE_SADDLE_BACK)),
        "move forward" to check(IntonationStep.VERDICT, result = IntonationResult(-1.4f * 2.7f, IntonationVerdict.MOVE_SADDLE_FORWARD)),
        "fine" to check(IntonationStep.VERDICT, result = IntonationResult(1f, IntonationVerdict.FINE)),
        "summary" to check(IntonationStep.CHOOSE, string = null),
    )

    private fun assertAllInView(case: String, parts: List<Pair<String, SemanticsNodeInteraction>>): List<DpRect> {
        val window = compose.onNodeWithTag(WINDOW).getBoundsInRoot()
        val bounds = parts.map { (name, node) -> name to node.assertIsDisplayed().getBoundsInRoot() }
        for ((name, rect) in bounds) {
            if (rect.left < window.left - SLACK || rect.top < window.top - SLACK || rect.right > window.right + SLACK || rect.bottom > window.bottom + SLACK) {
                fail("$case $name $rect is outside the window $window")
            }
        }
        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                val (a, first) = bounds[i]
                val (b, second) = bounds[j]
                if (first.overlaps(second)) fail("$case $a $first overlaps $b $second")
            }
        }
        return bounds.map { it.second }
    }

    private fun DpRect.overlaps(other: DpRect) =
        left < other.right - SLACK && other.left < right - SLACK && top < other.bottom - SLACK && other.top < bottom - SLACK

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithText(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text))

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTag(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag))

    companion object {
        /** Results so far: E2 fine, A2 back 8, D3 forward 6, the rest not checked. */
        private val RESULTS = listOf(
            IntonationResult(1f, IntonationVerdict.FINE),
            IntonationResult(8f, IntonationVerdict.MOVE_SADDLE_BACK),
            IntonationResult(-6f, IntonationVerdict.MOVE_SADDLE_FORWARD),
            null, null, null,
        )

        fun check(
            step: IntonationStep,
            string: Int? = 1,
            snag: IntonationSnag = IntonationSnag.NONE,
            tuneFirstCents: Int = 0,
            result: IntonationResult? = null,
        ) = TunerUiState.IntonationCheck(
            tuning = Tunings.STANDARD,
            string = string,
            step = step,
            progress = if (step == IntonationStep.OPEN || step == IntonationStep.FRET) 0.6f else 0f,
            snag = snag,
            tuneFirstCents = tuneFirstCents,
            result = result,
            results = RESULTS,
            scaleLengthMm = 648f,
        )

        private fun cents(c: Float) = 2.0.pow(c / 1200.0).toFloat()

        /** A plucked string [seconds] long at 48 kHz, through the app's own pluck synthesis. */
        private fun pluck(hz: Float, seconds: Float): FloatArray {
            val out = FloatArray((48_000 * seconds).toInt())
            PluckSynth(48_000, durationSeconds = seconds).apply { start(hz) }.render(out)
            return out
        }

        private const val WINDOW = "window"
        private const val TEST_TIMEOUT_SECONDS = 20L
        private const val STEP_WAIT_MS = 8_000L
        private const val SCREENS_ARGUMENT = "intonationScreens"
        private const val OUTPUT_DIR_ARGUMENT = "additionalTestOutputDir"

        private val PHONE_UPRIGHT = DpSize(360.dp, 570.dp)
        private val PHONE_LANDSCAPE = DpSize(700.dp, 330.dp)
        private val XIAOMI_UPRIGHT = DpSize(393.dp, 713.dp)
        private val XIAOMI_ON_ITS_SIDE = DpSize(713.dp, 393.dp)
        private const val OWNER_FONT_SCALE = 1.25f

        /** A tablet (the Lenovo Tab M11) upright and on its side, and its own text size. */
        private val SLACK = 0.5.dp
    }
}

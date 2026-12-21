package io.github.klaboukes.twangle.feature.tuner

import android.Manifest
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.klaboukes.twangle.core.audio.AudioConfig
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.audio.MicPermissionStatus
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.core.settings.ToolSwitches
import io.github.klaboukes.twangle.core.testing.Navigation
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.SystemBars
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * The whole tuner screen (permission, ViewModel and settings) on a phone on its side, beside the app's
 * navigation rail: the wide layout with the pegs by default, without them in focus mode (which the app holds,
 * 2.0 Phase 73), where a tap brings the controls for 5 s. Plays silence from a fake recorder, so the real
 * microphone stays closed.
 */
@RunWith(AndroidJUnit4::class)
class TunerScreenTest {

    private val compose = createSharedActivityComposeRule()

    // Outermost, so a test that hangs fails in seconds; the permission is granted before the screen shows.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val silence = FakeAudioRecorder(signal = FloatArray(AudioConfig().chunkSize), loop = true)

    /** Whether [show] says focus mode is on; set it to switch while the screen is shown. */
    private val focusMode = mutableStateOf(false)
    private val focusChanges = mutableListOf<Boolean>()

    private fun show(settings: FakeSettingsRepository, focus: Boolean = false) {
        focusMode.value = focus
        compose.setContent {
            PhoneScreen(PHONE_LANDSCAPE, SystemBars.tab(onItsSide = true, Navigation.BUTTONS)) {
                MaterialTheme {
                    TunerScreen(
                        audioRecorder = silence,
                        settingsRepository = settings,
                        tonePlayer = FakeTonePlayer(),
                        tools = ToolSwitches.ALL_ON,
                        saved = settings.current,
                        focusMode = focusMode.value,
                        onFocusModeChange = {
                            focusChanges += it
                            focusMode.value = it
                        },
                    )
                }
            }
        }
    }

    /** The app's window as the tests want it: in front, or behind Android's microphone question. */
    private class TestWindow : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
    }

    private fun mic(status: MicPermissionStatus, behindQuestion: Boolean = false) =
        MicPermissionState(status, behindQuestion, onRequest = {}, onOpenSettings = {}, onRecheck = {})

    /** The tuner with a screen reader on, the microphone's permission and the window the test's own. */
    private fun showAskingForTheMicrophone(permission: () -> MicPermissionState, window: WindowInfo) {
        val settings = FakeSettingsRepository()
        compose.setContent {
            PhoneScreen(PHONE_LANDSCAPE, SystemBars.tab(onItsSide = true, Navigation.BUTTONS)) {
                MaterialTheme {
                    CompositionLocalProvider(LocalWindowInfo provides window, LocalTouchExplorationOverride provides true) {
                        TunerScreen(
                            audioRecorder = silence,
                            settingsRepository = settings,
                            tonePlayer = FakeTonePlayer(),
                            tools = ToolSwitches.ALL_ON,
                            saved = settings.current,
                            micPermission = { _, _ -> permission() },
                        )
                    }
                }
            }
        }
    }

    private val word = hasTestTag(TunerTestTags.WORD)
    private fun wordFocused() = compose.onAllNodes(word and isFocused()).fetchSemanticsNodes().isNotEmpty()

    /**
     * The very first start (Phase 100): the tuner at rest stands behind Android's microphone question, with nothing for
     * TalkBack to land on and no explanation. Once allowed, TalkBack's focus comes to what to play, after its own has gone
     * to the first stop, Settings (2026-12-21: it was given behind the question, where it is lost, and stayed there).
     */
    @Test
    fun atTheFirstStartTalkBackComesToWhatToPlayOnceTheMicrophoneIsAllowed() {
        val window = TestWindow()
        val permission = mutableStateOf(mic(MicPermissionStatus.NOT_REQUESTED, behindQuestion = true))
        compose.mainClock.autoAdvance = false
        showAskingForTheMicrophone({ permission.value }, window)
        // The app's window is in front for a moment before the question comes.
        compose.mainClock.advanceTimeBy(100)
        window.isWindowFocused = false
        compose.mainClock.advanceTimeBy(5_000)
        compose.onAllNodes(word).assertCountEquals(0)
        pickerChip.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.mic_permission_allow)).assertDoesNotExist()

        permission.value = mic(MicPermissionStatus.GRANTED)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(word).assertExists()
        assertFalse("still behind the question", wordFocused())
        window.isWindowFocused = true
        compose.mainClock.advanceTimeBy(1_000)
        assertFalse("not before TalkBack's own", wordFocused())
        compose.mainClock.advanceTimeBy(1_500)
        assertTrue("the focus on what to play", wordFocused())
    }

    /** Refused first and allowed from the explanation: the tuner is new there, with its window in front already. */
    @Test
    fun allowedFromTheExplanationTalkBackComesToWhatToPlayAfterItsOwnFirstStop() {
        val permission = mutableStateOf(mic(MicPermissionStatus.DENIED))
        compose.mainClock.autoAdvance = false
        showAskingForTheMicrophone({ permission.value }, TestWindow())
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(word).assertCountEquals(0)
        permission.value = mic(MicPermissionStatus.GRANTED)
        compose.mainClock.advanceTimeBy(1_000)
        assertFalse("not before TalkBack's own", wordFocused())
        compose.mainClock.advanceTimeBy(1_500)
        assertTrue("the focus on what to play", wordFocused())
    }

    private val pickerChip get() = compose.onNodeWithTag(TunerTestTags.PICKER_CHIP)

    @Test
    fun onItsSideTheScreenShowsTheMeterBesideThePegsByDefault() {
        show(FakeSettingsRepository())
        // A phone on its side: the meter beside the controls (2026-12-03; the wide layout until then, a tablet's still).
        compose.onNodeWithTag(TunerTestTags.SIDE_BY_SIDE).assertExists()
        compose.onNodeWithTag(TunerTestTags.GAUGE).assertExists()
        pickerChip.assertExists()
    }

    @Test
    fun onItsSideFocusModeShowsTheWideLayoutAlone() {
        show(FakeSettingsRepository(), focus = true)
        compose.onNodeWithTag(TunerTestTags.WIDE).assertExists()
        compose.onNodeWithTag(TunerTestTags.GAUGE).assertExists()
        pickerChip.assertDoesNotExist()
    }

    /**
     * TalkBack comes to focus mode's button last on the tuner (Phase 99), after the strings, not as its third stop: the
     * tuner is a traversal group of its own (so the button stays before the tab bar), the button last in it.
     */
    @Test
    fun talkBackComesToFocusModeAfterTheStrings() {
        show(FakeSettingsRepository())
        compose.onNode(hasTestTag(TunerTestTags.ENTER_FOCUS) and SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f)).assertExists()
        val button = hasAnyDescendant(hasTestTag(TunerTestTags.ENTER_FOCUS))
        val group = SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true)
        // The tuner's own group (a scrolling column round the controls is one too, inside it).
        val tuner = group and button and hasAnyDescendant(hasTestTag(TunerTestTags.PEG)) and hasAnyDescendant(hasTestTag(TunerTestTags.PICKER_CHIP))
        assertTrue(compose.onAllNodes(tuner).fetchSemanticsNodes().isNotEmpty())
    }

    /** The button turns focus mode on, its exit twin off; nothing is saved (the app holds it, 2.0 Phase 73). */
    @Test
    fun onItsSideTheButtonsTurnFocusModeOnAndOff() {
        val settings = FakeSettingsRepository()
        show(settings)
        compose.onNodeWithTag(TunerTestTags.ENTER_FOCUS).performClick()
        compose.waitForIdle()
        pickerChip.assertDoesNotExist()
        compose.onNodeWithTag(TunerTestTags.EXIT_FOCUS).performClick()
        compose.waitForIdle()
        pickerChip.assertExists()
        assertEquals(listOf(true, false), focusChanges)
        assertEquals("nothing saved", AppSettings(), settings.current)
    }

    /** In focus mode a tap brings the tuner's own controls for 5 s; the full-screen tuner has the exit button. */
    @Test
    fun inFocusModeATapShowsTheControlsFor5Seconds() {
        compose.mainClock.autoAdvance = false
        show(FakeSettingsRepository(), focus = true)
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onNodeWithTag(TunerTestTags.EXIT_FOCUS).assertExists()
        pickerChip.assertDoesNotExist()

        compose.onNodeWithTag(TunerTestTags.COMPACT).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        pickerChip.assertExists()

        compose.mainClock.advanceTimeBy(COMPACT_CONTROLS_SHOWN_MS + 1_000)
        pickerChip.assertDoesNotExist()
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 10L

        /** A Galaxy S26 on its side (360 dp tall), without the status bar and the app's 80 dp navigation rail. */
        val PHONE_LANDSCAPE = DpSize(700.dp, 330.dp)
    }
}

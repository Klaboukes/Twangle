package io.github.klaboukes.twangle.feature.metronome

import android.Manifest
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.rule.GrantPermissionRule
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeMetronomePlayer
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import io.github.klaboukes.twangle.core.dsp.metronome.SpeedTrainer
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.core.settings.ToolSwitches
import io.github.klaboukes.twangle.core.testing.ByTouch
import io.github.klaboukes.twangle.core.testing.Navigation
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.SystemBars
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout

/**
 * TalkBack's focus and the metronome's panels (Phase 99, docs/architecture/ui.md *Accessibility*): the open options
 * panel takes the focus and says "Options" (it said nothing before), the screen behind it is hidden from TalkBack, and
 * closed the focus is back on the ⋯; the speed trainer opened from the options gives it back to the ⋯ too. With no
 * screen reader on, nothing moves the focus and the screen stays in the tree.
 */
class MetronomeTalkBackFocusTest {

    private val compose = createSharedActivityComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    @get:Rule
    val microphone: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    private val screenReader = mutableStateOf(true)
    private var backDispatcher: OnBackPressedDispatcher? = null

    private fun show(trainer: SpeedTrainer? = null) {
        compose.setContent {
            PhoneScreen(PHONE, SystemBars.tab(onItsSide = false, Navigation.BUTTONS), 1f, "en") {
                TwangleTheme(darkTheme = false, animate = false) {
                    backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    CompositionLocalProvider(
                        LocalTouchExplorationOverride provides screenReader.value,
                        LocalInputModeManager provides if (screenReader.value) LocalInputModeManager.current else ByTouch,
                    ) {
                        MetronomeScreen(
                            FakeMetronomePlayer(),
                            FakeSettingsRepository(),
                            FakeAudioRecorder.silence(),
                            ToolSwitches.ALL_ON,
                            savedBpm = 96,
                            savedMeter = Meter.THREE_FOUR,
                            savedVibrate = false,
                            savedTrainer = trainer,
                            savedTrainerOn = trainer != null,
                        )
                    }
                }
            }
        }
    }

    private fun back() {
        compose.runOnUiThread { backDispatcher!!.onBackPressed() }
        compose.waitForIdle()
    }

    private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true

    private fun awaitFocus(tag: String) {
        compose.waitUntil(WAIT_MS) { focused(tag) }
    }

    @Test
    fun theOptionsPanelTakesTheFocusAndGivesItBackToItsButton() {
        show()
        compose.onNodeWithTag(MetronomeTestTags.OPTIONS).performClick()
        awaitFocus(MetronomeTestTags.OPTIONS_PANEL)
        compose.onNodeWithTag(MetronomeTestTags.OPTIONS_PANEL).assertContentDescriptionEquals("Options")
        for (tag in listOf(MetronomeTestTags.OPTIONS, MetronomeTestTags.SLOWER, MetronomeTestTags.START, MetronomeTestTags.LISTEN)) {
            assertFalse("$tag is hidden behind the panel", exists(tag))
        }
        back()
        compose.waitUntil(WAIT_MS) { !exists(MetronomeTestTags.OPTIONS_PANEL) }
        awaitFocus(MetronomeTestTags.OPTIONS)
        assertTrue("the screen is back", exists(MetronomeTestTags.START))
    }

    @Test
    fun theTrainerOpenedFromTheOptionsGivesTheFocusBackToTheOptionsButton() {
        show()
        compose.onNodeWithTag(MetronomeTestTags.OPTIONS).performClick()
        awaitFocus(MetronomeTestTags.OPTIONS_PANEL)
        compose.onNodeWithTag(MetronomeTestTags.TRAINER_OPTION).performClick()
        awaitFocus(MetronomeTestTags.TRAINER_PANEL)
        compose.onNodeWithTag(MetronomeTestTags.TRAINER_PANEL).assertContentDescriptionEquals("Speed trainer")
        assertFalse("still hidden", exists(MetronomeTestTags.START))
        back()
        compose.waitUntil(WAIT_MS) { !exists(MetronomeTestTags.TRAINER_PANEL) }
        awaitFocus(MetronomeTestTags.OPTIONS)
    }

    /** Turned off in the settings its line opened, the trainer takes that line with it: the focus goes to the ⋯, not nowhere. */
    @Test
    fun theTrainerTurnedOffFromItsLineGivesTheFocusToTheOptionsButton() {
        show(SpeedTrainer(80, 100, 5, 4))
        compose.onNodeWithTag(MetronomeTestTags.TRAINER).performClick()
        awaitFocus(MetronomeTestTags.TRAINER_PANEL)
        compose.onNodeWithTag(MetronomeTestTags.TRAINER_SETTINGS_SWITCH).performClick()
        compose.waitForIdle()
        back()
        compose.waitUntil(WAIT_MS) { !exists(MetronomeTestTags.TRAINER_PANEL) }
        awaitFocus(MetronomeTestTags.OPTIONS)
        assertFalse("its line is gone", exists(MetronomeTestTags.TRAINER))
    }

    @Test
    fun withoutAScreenReaderTheFocusStaysAndTheScreenStays() {
        // By touch ([show]): with a keyboard the panel takes the focus, and gives it back to its button.
        screenReader.value = false
        show()
        compose.onNodeWithTag(MetronomeTestTags.OPTIONS).performClick()
        compose.waitUntil(WAIT_MS) { exists(MetronomeTestTags.OPTIONS_PANEL) }
        compose.mainClock.advanceTimeBy(FOCUS_WAIT_MS)
        assertFalse("the panel", focused(MetronomeTestTags.OPTIONS_PANEL))
        assertTrue("the screen stays in the tree", exists(MetronomeTestTags.START))
        back()
        compose.waitUntil(WAIT_MS) { !exists(MetronomeTestTags.OPTIONS_PANEL) }
        compose.mainClock.advanceTimeBy(FOCUS_WAIT_MS)
        assertFalse("the ⋯", focused(MetronomeTestTags.OPTIONS))
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 30L
        const val WAIT_MS = 5_000L
        const val FOCUS_WAIT_MS = 2_000L
        val PHONE = DpSize(393.dp, 713.dp)
    }
}

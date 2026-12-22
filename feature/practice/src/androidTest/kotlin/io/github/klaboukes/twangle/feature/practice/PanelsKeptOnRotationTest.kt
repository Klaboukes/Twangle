package io.github.klaboukes.twangle.feature.practice

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.audio.FakeDronePlayer
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.capo.SongKey
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.core.testing.timeLimitSeconds
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** A Practice tool's open panel stays open when the phone turns (the activity made again), as the metronome's do. */
@RunWith(AndroidJUnit4::class)
class PanelsKeptOnRotationTest {

    private val compose = createSharedActivityComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(timeLimitSeconds(TEST_TIMEOUT_SECONDS), TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    /** Shows [content], opens [panel] with [button], and makes the screen again as a turned phone does. */
    private fun keepsOpen(button: String, panel: String, content: @Composable () -> Unit) {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            // On the phone's own window: a forced one ([io.github.klaboukes.twangle.core.testing.PhoneScreen]) loses the saved state.
            TwangleTheme(darkTheme = false, animate = false) { content() }
        }
        compose.onNodeWithTag(button).performClick()
        compose.waitUntil(WAIT_MS) { exists(panel) }
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(WAIT_MS) { exists(panel) }
    }

    private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Composable
    private fun Chords(scales: Boolean) = ChordsScreen(
        tuning = Tunings.STANDARD,
        tuningName = "Guitar · Standard",
        spokenTuningName = "Guitar, Standard",
        notation = Notation.SHARPS,
        savedRoot = PitchClass.C,
        savedQuality = ChordQuality.MAJOR,
        onRootChange = {},
        onQualityChange = {},
        onBack = {},
        modifier = Modifier.fillMaxSize(),
        scales = scales,
        drone = if (scales) FakeDronePlayer() else null,
    )

    @Test
    fun chordsNamePanel() = keepsOpen(PracticeTestTags.NAME_PICKER, PracticeTestTags.NAME_PANEL) { Chords(scales = false) }

    @Test
    fun scalesDronePanel() = keepsOpen(PracticeTestTags.DRONE_SOUND, PracticeTestTags.DRONE_PANEL) { Chords(scales = true) }

    @Test
    fun capoShapesPanel() = keepsOpen(PracticeTestTags.CAPO_SHAPES, PracticeTestTags.CAPO_SHAPES_PANEL) {
        CapoScreen(
            tuningName = "Guitar · Standard",
            spokenTuningName = "Guitar, Standard",
            notation = Notation.SHARPS,
            savedShapes = SongKey(PitchClass.C),
            savedFret = 0,
            onShapesChange = {},
            onFretChange = {},
            onOpenChord = {},
            onBack = {},
            modifier = Modifier.fillMaxSize(),
        )
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 30L
        const val WAIT_MS = 5_000L
    }
}

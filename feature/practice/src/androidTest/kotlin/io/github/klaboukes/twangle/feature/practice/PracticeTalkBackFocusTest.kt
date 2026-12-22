package io.github.klaboukes.twangle.feature.practice

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.audio.FakeDronePlayer
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.capo.SongKey
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.scale.ScaleType
import io.github.klaboukes.twangle.core.settings.PracticeTool
import io.github.klaboukes.twangle.core.testing.ByTouch
import io.github.klaboukes.twangle.core.testing.Navigation
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.SystemBars
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.core.testing.timeLimitSeconds
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith

/**
 * TalkBack's focus in the Practice tools (Phase 99, docs/architecture/ui.md *Accessibility*, *Screens and panels take
 * the focus*): a tool says its name as it opens, from its title; an open panel takes the focus with its name, hides the
 * screen behind it and can be dismissed from TalkBack's actions; closed, the focus is back on the button that opened it;
 * back on the cards, on the tool's row. With no screen reader on nothing takes the focus and nothing is hidden.
 */
@RunWith(AndroidJUnit4::class)
class PracticeTalkBackFocusTest {

    private val compose = createSharedActivityComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(timeLimitSeconds(TEST_TIMEOUT_SECONDS), TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    private val screenReader = mutableStateOf(true)

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            PhoneScreen(XIAOMI, SystemBars.tab(onItsSide = false, Navigation.BUTTONS), 1f, "en") {
                TwangleTheme(darkTheme = false, animate = false) {
                    CompositionLocalProvider(
                        LocalTouchExplorationOverride provides screenReader.value,
                        LocalInputModeManager provides if (screenReader.value) LocalInputModeManager.current else ByTouch,
                        content = content,
                    )
                }
            }
        }
    }

    private fun showChords(scales: Boolean = false) = show {
        ChordsScreen(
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
            savedScaleType = ScaleType.MAJOR,
            drone = if (scales) FakeDronePlayer() else null,
        )
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag)
    private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true

    /** Waits until the node tagged [tag] has the focus, which comes a moment after it shows. */
    private fun awaitFocus(tag: String) {
        compose.waitUntil(WAIT_MS) { focused(tag) }
    }

    @Test
    fun aToolSaysItsNameAsItOpens() {
        showChords()
        awaitFocus(PracticeTestTags.TITLE)
        node(PracticeTestTags.TITLE).assertTextEquals("Chords").assert(isHeading())
    }

    @Test
    fun theNamePanelTakesTheFocusHidesTheScreenAndGivesItBack() {
        showChords()
        awaitFocus(PracticeTestTags.TITLE)
        node(PracticeTestTags.NAME_PICKER).performClick()
        awaitFocus(PracticeTestTags.NAME_PANEL)
        node(PracticeTestTags.NAME_PANEL).assertContentDescriptionEquals("Chords")
        // Nothing behind it is in TalkBack's reach: the name, the chart, the top row.
        for (tag in listOf(PracticeTestTags.NAME_PICKER, PracticeTestTags.CHART, PracticeTestTags.BACK, PracticeTestTags.TITLE)) {
            assertFalse("$tag is hidden", exists(tag))
        }
        // A root picked closes it, and the focus is back on the name, not on Next shape.
        node(PracticeTestTags.root(PitchClass.D)).performScrollTo().performClick()
        awaitFocus(PracticeTestTags.NAME_PICKER)
        assertTrue("the screen is back", exists(PracticeTestTags.CHART))
    }

    @Test
    fun aPanelClosesFromTalkBacksActionsAndWithBack() {
        showChords()
        node(PracticeTestTags.NAME_PICKER).performClick()
        awaitFocus(PracticeTestTags.NAME_PANEL)
        node(PracticeTestTags.NAME_PANEL).performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitUntil(WAIT_MS) { !exists(PracticeTestTags.NAME_PANEL) }
        awaitFocus(PracticeTestTags.NAME_PICKER)
        node(PracticeTestTags.NAME_PICKER).performClick()
        awaitFocus(PracticeTestTags.NAME_PANEL)
        Espresso.pressBack()
        compose.waitUntil(WAIT_MS) { !exists(PracticeTestTags.NAME_PANEL) }
        awaitFocus(PracticeTestTags.NAME_PICKER)
    }

    @Test
    fun theDronePanelGivesTheFocusBackToItsButton() {
        showChords(scales = true)
        node(PracticeTestTags.DRONE_SOUND).performClick()
        awaitFocus(PracticeTestTags.DRONE_PANEL)
        node(PracticeTestTags.DRONE_PANEL).assertContentDescriptionEquals("Drone")
        assertFalse("the neck is hidden", exists(PracticeTestTags.NECK))
        Espresso.pressBack()
        compose.waitUntil(WAIT_MS) { !exists(PracticeTestTags.DRONE_PANEL) }
        awaitFocus(PracticeTestTags.DRONE_SOUND)
    }

    @Test
    fun capoShapesGiveTheFocusBackToThePill() {
        show {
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
        awaitFocus(PracticeTestTags.TITLE)
        node(PracticeTestTags.CAPO_SHAPES).performClick()
        awaitFocus(PracticeTestTags.CAPO_SHAPES_PANEL)
        node(PracticeTestTags.CAPO_SHAPES_PANEL).assertContentDescriptionEquals("Shapes I play")
        node(PracticeTestTags.capoShapes(SongKey(PitchClass.G))).performClick()
        compose.waitUntil(WAIT_MS) { !exists(PracticeTestTags.CAPO_SHAPES_PANEL) }
        awaitFocus(PracticeTestTags.CAPO_SHAPES)
    }

    @Test
    fun backOnTheCardsTheFocusIsOnTheToolLeft() {
        show {
            PracticeCards(
                title = "Practice",
                tools = PracticeTool.entries.toList(),
                lastTime = PracticeTool.CHORDS,
                notation = Notation.SHARPS,
                savedRoot = PitchClass.A,
                savedQuality = ChordQuality.MINOR,
                savedScaleType = ScaleType.MINOR_PENTATONIC,
                onOpen = {},
                modifier = Modifier.fillMaxSize(),
                returnedFrom = PracticeTool.CAPO,
            )
        }
        awaitFocus(PracticeTestTags.card(PracticeTool.CAPO))
    }

    @Test
    fun withoutAScreenReaderNothingTakesTheFocusAndNothingHides() {
        // By touch ([show]): with a keyboard the panel takes the focus, and gives it back to its button.
        screenReader.value = false
        showChords()
        compose.mainClock.advanceTimeBy(FOCUS_WAIT_MS)
        assertFalse("the title", focused(PracticeTestTags.TITLE))
        node(PracticeTestTags.NAME_PICKER).performClick()
        compose.waitUntil(WAIT_MS) { exists(PracticeTestTags.NAME_PANEL) }
        compose.mainClock.advanceTimeBy(FOCUS_WAIT_MS)
        assertFalse("the panel", focused(PracticeTestTags.NAME_PANEL))
        assertTrue("the screen stays in the tree", exists(PracticeTestTags.CHART))
        node(PracticeTestTags.root(PitchClass.D)).performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { !exists(PracticeTestTags.NAME_PANEL) }
        compose.mainClock.advanceTimeBy(FOCUS_WAIT_MS)
        assertFalse("the name button", focused(PracticeTestTags.NAME_PICKER))
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 30L
        const val WAIT_MS = 5_000L

        /** Longer than any wait before the focus is given. */
        const val FOCUS_WAIT_MS = 2_000L
        val XIAOMI = DpSize(393.dp, 760.dp)
    }
}

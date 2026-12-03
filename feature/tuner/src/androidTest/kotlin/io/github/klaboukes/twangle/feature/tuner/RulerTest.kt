package io.github.klaboukes.twangle.feature.tuner

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.core.testing.timeLimitSeconds
import io.github.klaboukes.twangle.feature.tuner.components.RulerNote
import io.github.klaboukes.twangle.feature.tuner.components.RulerQuiet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * The ruler at the top of the tuner (2.0, Phase 71): the heard note under its pointer in the notation
 * setting's names (a string in its tuning's spelling, a string tuned far off as the note it sounds), the
 * quiet state (resting on the last note, a locked string or the first string, muted), above the lens
 * upright, on its side and in focus mode (since the big note went, Phase 71's last step), not spoken, none with a
 * tool's panel, the scale sliding with the reading, and in guitar mode the string's target, a dot on the line or an
 * arrow at the end it lies beyond (2026-12-03).
 */
@RunWith(AndroidJUnit4::class)
class RulerTest {

    val compose = createSharedActivityComposeRule()

    /** No test may hang: one that does would leave its window frozen on the phone. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(timeLimitSeconds(TEST_TIMEOUT_SECONDS), TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    private val shownState = mutableStateOf<TunerUiState>(TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD))
    private val shownSize = mutableStateOf(PHONE_UPRIGHT)

    private fun show(state: TunerUiState, size: DpSize = PHONE_UPRIGHT, focus: Boolean = false) {
        shownState.value = state
        shownSize.value = size
        compose.setContent {
            PhoneScreen(shownSize.value) {
                TwangleTheme(darkTheme = false, animate = false) {
                    val shown = shownState.value
                    TunerContent(
                        shown,
                        (shown as? TunerUiState.Detected)?.mode ?: (shown as? TunerUiState.Listening)?.mode ?: TunerMode.AUTO,
                        onModeChange = {},
                        onTuningChange = {},
                        onStringClick = {},
                        onRetry = {},
                        modifier = Modifier.fillMaxSize().testTag(WINDOW),
                        // On its side the two panes, or focus mode's full-screen ruler and lens.
                        focusMode = focus,
                        onFocusModeChange = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private val ruler get() = compose.onNodeWithTag(TunerTestTags.RULER)

    private fun assertRulerShows(name: String, quiet: Boolean = false) {
        ruler.assertExists()
            .assert(SemanticsMatcher.expectValue(RulerNote, name))
            .assert(SemanticsMatcher.expectValue(RulerQuiet, quiet))
    }

    /** G♯3 in Any note, named the way each notation names it. */
    private fun chromatic(notation: Notation, pitchClass: PitchClass, octave: Int, cents: Float = 8f) = TunerUiState.Detected(
        mode = TunerMode.CHROMATIC,
        tuning = Tunings.STANDARD,
        noteName = notation.nameOf(pitchClass),
        octave = octave,
        frequencyHz = 200f,
        cents = cents,
        targetString = null,
        notation = notation,
        inTune = false,
    )

    private fun string(cents: Float, index: Int = 0, tuning: io.github.klaboukes.twangle.core.dsp.music.Tuning = Tunings.STANDARD, notation: Notation = Notation.SHARPS) =
        TunerUiState.Detected(
            mode = TunerMode.AUTO,
            tuning = tuning,
            noteName = notation.nameIn(tuning, tuning.strings[index].pitchClass),
            octave = tuning.strings[index].octave,
            frequencyHz = 82f,
            cents = cents,
            targetString = index,
            notation = notation,
            inTune = false,
        )

    @Test
    fun theHeardNoteIsNamedInTheNotationSetting() {
        show(chromatic(Notation.SHARPS, PitchClass.G_SHARP, 3))
        for ((notation, name) in listOf(Notation.SHARPS to "G♯", Notation.FLATS to "A♭", Notation.SOLFEGE to "Sol♯", Notation.GERMAN to "G♯")) {
            shownState.value = chromatic(notation, PitchClass.G_SHARP, 3)
            compose.waitForIdle()
            assertRulerShows(name)
        }
        // German letters call B "H", and B♭ "B" where a tuning is spelled with flats.
        shownState.value = chromatic(Notation.GERMAN, PitchClass.B, 3)
        compose.waitForIdle()
        assertRulerShows("H")
        shownState.value = string(0f, index = 4, tuning = Tunings.HALF_STEP_DOWN, notation = Notation.GERMAN)
        compose.waitForIdle()
        assertRulerShows("B")
    }

    @Test
    fun aStringKeepsItsTuningsSpelling() {
        show(string(-12f, tuning = Tunings.HALF_STEP_DOWN))
        assertRulerShows("E♭")
        shownState.value = string(-12f, tuning = Tunings.HALF_STEP_DOWN, notation = Notation.SOLFEGE)
        compose.waitForIdle()
        assertRulerShows("Mi♭")
    }

    /** Three semitones sharp of the low E string sounds G: the ruler says which note is heard, the meter how far from E. */
    @Test
    fun aStringFarOffShowsTheNoteItSounds() {
        show(string(300f))
        assertRulerShows("G")
        shownState.value = string(-60f)
        compose.waitForIdle()
        assertRulerShows("D♯")
    }

    @Test
    fun quietTheRulerRestsOnTheLastNoteHeard() {
        show(string(-12f, index = 1))
        assertRulerShows("A")
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)
        compose.waitForIdle()
        assertRulerShows("A", quiet = true)
    }

    @Test
    fun beforeAnyNoteTheRulerRestsQuietOnALockedOrTheFirstStringOrA() {
        show(TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD))
        assertRulerShows("E", quiet = true)
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD, lockedString = 2)
        compose.waitForIdle()
        assertRulerShows("D", quiet = true)
        shownState.value = TunerUiState.Listening(TunerMode.CHROMATIC, Tunings.STANDARD, notation = Notation.SOLFEGE)
        compose.waitForIdle()
        assertRulerShows("La", quiet = true)
    }

    /** The reading is spoken by the word's live region; the ruler is a drawing TalkBack passes over. */
    @Test
    fun theRulerIsNotSpoken() {
        show(string(-12.3f))
        val node = ruler.fetchSemanticsNode()
        assertFalse(node.config.contains(SemanticsProperties.ContentDescription))
        assertFalse(node.config.contains(SemanticsProperties.Text))
        assertTrue(node.children.isEmpty())
        compose.onNode(hasContentDescription("E 2, 12 cents flat", substring = true)).assertExists()
    }

    @Test
    fun theRulerSitsUnderTheChipAndOverTheMeterUprightAndOnItsSide() {
        show(string(-12.3f))
        for (size in listOf(PHONE_UPRIGHT, PHONE_ON_ITS_SIDE, TABLET_ON_ITS_SIDE, TABLET_UPRIGHT)) {
            shownSize.value = size
            compose.waitForIdle()
            val box = ruler.assertIsDisplayed().getBoundsInRoot()
            val meter = compose.onNodeWithTag(TunerTestTags.GAUGE).getBoundsInRoot()
            val window = compose.onNodeWithTag(WINDOW).getBoundsInRoot()
            assertTrue("$size: ruler $box not over the meter $meter", box.bottom <= meter.top)
            // Upright across the column, as wide as the meter (both 8 dp from the screen's edges since Phase 78);
            // on its side across the readout pane, over the meter that shrinks to fit.
            assertTrue("$size: ruler $box narrower than the meter $meter", box.left <= meter.left && box.right >= meter.right)
            if (size.width < size.height) {
                assertTrue("$size: ruler $box not centred over the meter $meter", abs((meter.left - box.left - (box.right - meter.right)).value) < 1f)
            }
            assertTrue("$size: ruler $box outside $window", box.left >= window.left && box.right <= window.right && box.top >= window.top)
            if (size.width < size.height) {
                val chip = compose.onNodeWithTag(TunerTestTags.PICKER_CHIP).getBoundsInRoot()
                assertTrue("$size: ruler $box not under the chip $chip", box.top >= chip.bottom)
            }
        }
    }

    /**
     * With the big note gone (Phase 71's last step) a phone on its side has room for the ruler over the lens and the
     * word (until then it had none).
     */
    @Test
    fun aPhoneOnItsSideHasTheRulerAndTheWord() {
        show(string(-12.3f), size = PHONE_ON_ITS_SIDE)
        ruler.assertIsDisplayed()
        assertRulerShows("E")
        val word = compose.onNodeWithTag(TunerTestTags.WORD).assertIsDisplayed().getBoundsInRoot()
        val window = compose.onNodeWithTag(WINDOW).getBoundsInRoot()
        assertTrue("word $word below the window $window", word.bottom <= window.bottom)
    }

    /**
     * Focus mode (2.0, Phase 73, the wide layout): the ruler across the full width names the note, more of the scale
     * shown than upright, over the lens; the exit button in the top end corner stands over its end, where it draws
     * no name ([rulerEdgeFade]'s clear zone).
     */
    @Test
    fun focusModeShowsTheRulerAcrossTheWidthOverTheLens() {
        show(string(-12.3f), size = PHONE_ON_ITS_SIDE, focus = true)
        val box = ruler.assertIsDisplayed().getBoundsInRoot()
        assertRulerShows("E")
        val window = compose.onNodeWithTag(WINDOW).getBoundsInRoot()
        assertEquals("ruler $box across $window", window.width.value, box.width.value, 1f)
        val exit = compose.onNodeWithTag(TunerTestTags.EXIT_FOCUS).assertIsDisplayed().getBoundsInRoot()
        assertTrue("the exit button $exit over the ruler's end $box", exit.right <= box.right && exit.top >= box.top)
        val meter = compose.onNodeWithTag(TunerTestTags.GAUGE).getBoundsInRoot()
        assertTrue("ruler $box not over the lens $meter", box.bottom <= meter.top)
    }

    /** Upright the ruler is big where the column has room (the Xiaomi's), the plain one on a short screen (the S26's). */
    @Test
    fun theRulerIsBigOnATallScreenAndPlainOnAShortOne() {
        show(string(-12.3f))
        assertEquals("tall", 100f, ruler.getBoundsInRoot().height.value, 0.5f)
        shownSize.value = DpSize(360.dp, 570.dp)
        compose.waitForIdle()
        assertEquals("short", 78f, ruler.getBoundsInRoot().height.value, 0.5f)
    }

    /** The 12th-fret check's panel takes the ruler's and the meter's place. */
    @Test
    fun aToolsPanelHasNoRuler() {
        show(TunerUiState.IntonationCheck(Tunings.STANDARD))
        ruler.assertDoesNotExist()
    }

    /** The scale slides with the reading: the same note 40 cents sharp is drawn elsewhere than in tune. */
    @Test
    fun theScaleSlidesWithTheReading() {
        show(string(0f))
        val centred = ruler.captureToImage().asAndroidBitmap()
        shownState.value = string(40f)
        compose.waitForIdle()
        val sharp = ruler.captureToImage().asAndroidBitmap()
        assertRulerShows("E")
        assertFalse("the scale did not move", centred.sameAs(sharp))
    }

    /**
     * In guitar mode the string's target is a dot in the pointer's tone: 30 cents flat, E2 sits right of the pointer,
     * so the string goes up. Any note has no target, so nothing toned but the pointer.
     */
    @Test
    fun guitarModeMarksTheStringsTargetWithADot() {
        show(string(-30f))
        val dp = compose.density.density
        val (left, right) = tonedBesideThePointer(ruler.captureToImage().asAndroidBitmap(), dp)
        assertTrue("the dot right of the pointer: $right", right.any { it in 15f * dp..30f * dp })
        assertTrue("nothing toned left of the pointer: $left", left.isEmpty())

        // Reached, the dot goes: only the pointer is toned.
        shownState.value = string(0f)
        compose.waitForIdle()
        val (tunedLeft, tunedRight) = tonedBesideThePointer(ruler.captureToImage().asAndroidBitmap(), dp)
        assertTrue("in tune: no dot, $tunedLeft $tunedRight", tunedLeft.isEmpty() && tunedRight.isEmpty())

        shownState.value = chromatic(Notation.SHARPS, PitchClass.E, 2, cents = -30f)
        compose.waitForIdle()
        val (chromaticLeft, chromaticRight) = tonedBesideThePointer(ruler.captureToImage().asAndroidBitmap(), dp)
        assertTrue("Any note: no target, $chromaticLeft $chromaticRight", chromaticLeft.isEmpty() && chromaticRight.isEmpty())
    }

    /** The low E sounding as G: E2 is off the ruler to the left, so an arrow at its left end points there. */
    @Test
    fun aTargetOffTheRulerIsAnArrowAtItsEnd() {
        show(string(300f))
        assertRulerShows("G")
        val dp = compose.density.density
        val image = ruler.captureToImage().asAndroidBitmap()
        val (left, right) = tonedBesideThePointer(image, dp)
        assertTrue("an arrow at the left end: $left", left.isNotEmpty() && left.all { it > image.width / 2f - 30f * dp })
        assertTrue("nothing toned right of the pointer: $right", right.isEmpty())
    }

    /**
     * The columns of [image] with a toned pixel (amber or green: the pointer's tone, never the grey names, marks and
     * line), as distances left and right of the pointer, leaving out the pointer itself (8 dp each way).
     */
    private fun tonedBesideThePointer(image: Bitmap, dp: Float): Pair<List<Float>, List<Float>> {
        val centre = image.width / 2f
        val left = mutableListOf<Float>()
        val right = mutableListOf<Float>()
        for (x in 0 until image.width) {
            val off = x - centre
            if (abs(off) <= 8f * dp) continue
            val toned = (0 until image.height).any { y ->
                val c = image.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                maxOf(r, g, b) - minOf(r, g, b) >= TONED
            }
            if (toned) (if (off < 0) left else right).add(abs(off))
        }
        return left to right
    }

    companion object {
        private const val WINDOW = "window"

        /** How far apart a pixel's channels are when it is the amber or green tone, not a grey (0..255). */
        private const val TONED = 60

        /** Each test takes a second or two; 20 s means it hangs, or the phone's screen is off. */
        private const val TEST_TIMEOUT_SECONDS = 20L

        /** The Xiaomi 12X upright and on its side (inside its bars), and the Lenovo tablet upright. */
        private val PHONE_UPRIGHT = DpSize(393.dp, 780.dp)
        private val PHONE_ON_ITS_SIDE = DpSize(780.dp, 393.dp)
        private val TABLET_UPRIGHT = DpSize(800.dp, 1240.dp)
        private val TABLET_ON_ITS_SIDE = DpSize(1280.dp, 740.dp)
    }
}

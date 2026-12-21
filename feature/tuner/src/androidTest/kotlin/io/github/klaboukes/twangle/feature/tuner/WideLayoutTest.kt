package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.designsystem.StyleBackdrop
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.LensLook
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.assertWhollyShown
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.feature.tuner.components.LensNoteShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The wide layout (2.0, Phase 73; v2-plan.md, *The lens*, Size wide), any window wider than tall, in Ink: the lens wide
 * (the window less 24 dp each side, as high as the rest leave), the word under it at the start of its line; with its
 * controls on a tablet the ruler centred over the lens, at most 406 dp wide (about 7 notes, 2026-12-03), the picker
 * chip on top and the pegs centred under the lens with the tools' buttons beside them; a phone on its side with its
 * controls the meter beside them instead ([SideBySideLayout], the owner's pick B, 2026-12-03); in focus mode no ruler,
 * pegs or chip until a tap, the note inside the meter (the owner's pick F2) or, over the strobe, in the ruler's place;
 * and each look drawn in the wide box, light and dark (the trail's line wide in `LensLooksTest`, which drives its
 * clock). [TunerContentTest] has
 * the taps, Back and the timings; [CompactLandscapeStylesTest] focus mode's corners and font sizes.
 */
@RunWith(AndroidJUnit4::class)
class WideLayoutTest {

    val compose = createSharedActivityComposeRule()

    /** No test may hang: one that does would leave its window frozen on the phone. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    // Set these to change what the window shows without composing it again.
    private val shownState = mutableStateOf<TunerUiState>(LensLooksTest.detected(-12f))
    private val shownMode = mutableStateOf(TunerMode.AUTO)
    private val shownSize = mutableStateOf(PHONE_SIDE)
    private val shownDark = mutableStateOf(false)
    private val shownFocus = mutableStateOf(false)
    private val shownLook = mutableStateOf(LensLook.CLASSIC)
    private val shownTools = mutableStateOf(emptyList<TunerTool>())
    private val fullScreenReports = mutableListOf<Boolean>()

    /** The page under the meter in the theme shown (the meter has no face of its own since Phase 78). */
    private var face = Color.Unspecified

    private fun show() {
        compose.setContent {
            PhoneScreen(shownSize.value) {
                TwangleTheme(darkTheme = shownDark.value, animate = false) {
                    face = MaterialTheme.colorScheme.background
                    StyleBackdrop(Modifier.fillMaxSize())
                    TunerContent(
                        shownState.value,
                        shownMode.value,
                        onModeChange = {},
                        onTuningChange = {},
                        onStringClick = {},
                        onRetry = {},
                        modifier = Modifier.fillMaxSize().testTag(WINDOW),
                        focusMode = shownFocus.value,
                        onFocusModeChange = {},
                        onFullScreenChange = { fullScreenReports += it },
                        lensLook = shownLook.value,
                        tunerTools = shownTools.value,
                        onStrumCheckChange = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private val window get() = compose.onNodeWithTag(WINDOW).getBoundsInRoot()
    private val ruler get() = compose.onNodeWithTag(TunerTestTags.RULER)
    private val lens get() = compose.onNodeWithTag(TunerTestTags.GAUGE)
    private val word get() = compose.onNodeWithTag(TunerTestTags.WORD)
    private val pickerChip get() = compose.onNodeWithTag(TunerTestTags.PICKER_CHIP)

    /** The peg named [label] ("E2"): a button with that text (focus mode's small string name has the text, no click). */
    private fun peg(label: String) = compose.onNode(hasText(label) and hasClickAction())

    /** The pegs, low to high. */
    private fun pegs(): List<DpRect> = listOf("E2", "A2", "D3", "G3", "B3", "E4").map { peg(it).assertIsDisplayed().getBoundsInRoot() }

    /**
     * The lens wide with the word under it; on a tablet with its controls the ruler centred over it, at most 406 dp
     * wide; in focus mode (a phone's only wide layout) no ruler, the note inside the meter.
     */
    @Test
    fun theWideLensHasTheWordUnderItAndTheRulerOrTheNote() {
        show()
        for ((size, focus) in listOf(PHONE_SIDE to true, PHONE_FULL_SCREEN to true, TABLET_SIDE to false, TABLET_SIDE to true)) {
            run {
                shownSize.value = size
                shownFocus.value = focus
                compose.waitForIdle()
                val case = "${size.width} x ${size.height}${if (focus) " focus" else ""}:"
                val window = window
                val lensAt = lens.assertIsDisplayed().getBoundsInRoot()
                val wordAt = word.assertIsDisplayed().getBoundsInRoot()
                if (focus) {
                    ruler.assertDoesNotExist()
                    lens.assert(SemanticsMatcher.expectValue(LensNoteShown, "E2"))
                } else {
                    val rulerAt = ruler.assertIsDisplayed().getBoundsInRoot()
                    assertEquals("$case the ruler at most 406 dp wide", minOf(window.width.value, 406f), rulerAt.width.value, 2f)
                    assertEquals("$case the ruler centred", ((window.left + window.right) / 2).value, ((rulerAt.left + rulerAt.right) / 2).value, 2f)
                    assertTrue("$case ruler $rulerAt over the lens $lensAt", rulerAt.bottom <= lensAt.top + 0.5.dp)
                }
                assertEquals("$case the lens 24 dp in from each side", (window.width - 48.dp).value, lensAt.width.value, 2f)
                assertEquals("$case the lens centred", (window.left + 24.dp).value, lensAt.left.value, 2f)
                assertTrue("$case lens ${lensAt.width} x ${lensAt.height}: at most half as high as wide", lensAt.height <= lensAt.width / 2 + 1.dp)
                assertTrue("$case lens ${lensAt.width} x ${lensAt.height}: wide", lensAt.width / lensAt.height >= 1.99f)
                assertTrue("$case word $wordAt under the lens $lensAt", wordAt.top >= lensAt.bottom)
                assertEquals("$case the word at the start", (window.left + 24.dp).value, wordAt.left.value, 2f)
                assertTrue("$case word $wordAt in the window $window", wordAt.bottom <= window.bottom + 0.5.dp)
            }
        }
    }

    /**
     * A phone on its side with its controls (2026-12-03, the owner's pick B of docs/design/side-layout-preview.html): the
     * ruler over the meter at the start, the meter at least half the window's height (the stacked layout gave the Xiaomi's
     * Classic dial 106 dp of 360); at the end the chip with focus mode's button in the top end corner, the word under it
     * and the pegs in a grid of 3 + 3, low strings first, under the word, all in the window. The strum check's button
     * after the grid's last row, whole and in the window; with a 7- or 8-string's 4 across (Phase 96: it hung 22 dp off
     * the controls' side) in the grid's last column, in the same place as the six-string's, never on a peg.
     */
    @Test
    fun aPhoneOnItsSideShowsTheMeterBesideTheControls() {
        shownTools.value = listOf(TunerTool.STRUM_CHECK)
        show()
        val sixStringButton = mutableMapOf<DpSize, DpRect>()
        for (tuning in listOf(Tunings.STANDARD, Instruments.GUITAR_7.tunings.first(), Instruments.GUITAR_8.tunings.first())) {
            shownState.value = LensLooksTest.detected(-12f).copy(tuning = tuning)
            val count = tuning.strings.size
            val across = pegColumnsFor(count)
            for (size in listOf(PHONE_SIDE_WIDE, PHONE_SIDE, NARROW_SIDE)) {
                shownSize.value = size
                compose.waitForIdle()
                val case = "$count strings, ${size.width} x ${size.height}:"
                val window = window
                compose.onNodeWithTag(TunerTestTags.SIDE_BY_SIDE).assertExists()
                val rulerAt = ruler.assertIsDisplayed().getBoundsInRoot()
                val lensAt = lens.assertIsDisplayed().getBoundsInRoot()
                val chip = pickerChip.assertIsDisplayed().getBoundsInRoot()
                val wordAt = word.assertIsDisplayed().getBoundsInRoot()
                val pegs = allPegs()
                assertEquals("$case every peg", count, pegs.size)
                assertTrue("$case ruler $rulerAt over the lens $lensAt", rulerAt.bottom <= lensAt.top + 0.5.dp)
                assertTrue("$case lens $lensAt at least half the window's height", lensAt.height >= window.height / 2)
                assertTrue("$case ruler $rulerAt at most 406 dp", rulerAt.width <= 406.dp + 1.dp)
                assertEquals("$case the ruler centred over the lens", ((lensAt.left + lensAt.right) / 2).value, ((rulerAt.left + rulerAt.right) / 2).value, 2f)
                for (part in listOf(chip, wordAt) + pegs) {
                    assertTrue("$case $part beside the lens $lensAt and in the window $window", part.left >= lensAt.right && part.right <= window.right && part.bottom <= window.bottom + 0.5.dp)
                }
                assertTrue("$case chip $chip over the word $wordAt", chip.bottom <= wordAt.top)
                assertTrue("$case word $wordAt over the pegs", pegs.all { it.top >= wordAt.bottom })
                // 3 + 3 (4 + 3, 4 + 4): the low strings' row over the high strings', each lined up with the one above it.
                for (i in 0 until count - across) {
                    assertEquals("$case peg ${i + across + 1} under peg ${i + 1}", pegs[i].left.value, pegs[i + across].left.value, 1f)
                    assertTrue("$case peg ${i + across + 1} ${pegs[i + across]} under peg ${i + 1} ${pegs[i]}", pegs[i + across].top >= pegs[i].bottom)
                }
                // The strum check's button: whole, in the window and its box, none of it on a peg, where the six-string's is.
                val strumButton = compose.onNodeWithTag(TunerTestTags.STRUM_BUTTON, useUnmergedTree = true)
                assertWhollyShown(strumButton, "$case the strum check's button", scroll = false)
                val button = strumButton.getBoundsInRoot()
                // Its touch area round its face (48 dp across) and the controls' side's end margin, 14 dp, inside the window.
                val touch = ((48.dp - button.width) / 2).coerceAtLeast(0.dp)
                assertTrue("$case button $button beside the lens $lensAt", button.left - touch >= lensAt.right)
                assertTrue("$case button $button and its touch area in the window $window", button.right + touch <= window.right - 14.dp + 0.5.dp && button.bottom + touch <= window.bottom + 0.5.dp)
                for (peg in pegs) {
                    val clear = button.left >= peg.right || button.right <= peg.left || button.top >= peg.bottom || button.bottom <= peg.top
                    assertTrue("$case button $button clear of peg $peg", clear)
                }
                assertTrue("$case button $button under the word", button.top >= wordAt.bottom)
                if (count == 6) {
                    sixStringButton[size] = button
                } else {
                    assertEquals("$case button's start where the six-string's is", sixStringButton.getValue(size).left.value, button.left.value, 1f)
                }
                val focusButton = compose.onNodeWithTag(TunerTestTags.ENTER_FOCUS).assertIsDisplayed().getBoundsInRoot()
                assertEquals("$case focus mode's button top right", (window.right - 16.dp).value, focusButton.right.value, 1f)
                assertTrue("$case focus mode's button $focusButton beside the chip $chip", focusButton.left >= chip.right)
            }
        }
    }

    /** Every peg, low to high: the buttons that can be picked (a peg is selected while its string is the target). */
    private fun allPegs(): List<DpRect> {
        val matcher = hasTestTag(TunerTestTags.PEG)
        val count = compose.onAllNodes(matcher).fetchSemanticsNodes().size
        return (0 until count).map { compose.onAllNodes(matcher)[it].assertIsDisplayed().getBoundsInRoot() }
    }

    /**
     * A tablet with its controls: the picker chip on top, the pegs under the lens, centred where the word keeps its room
     * beside them, the strum check's switch after them.
     */
    @Test
    fun withItsControlsThePegsAreUnderTheLensAndTheChipOnTop() {
        show()
        for ((size, centred) in listOf(TABLET_SIDE to true)) {
            shownSize.value = size
            compose.waitForIdle()
            val case = "${size.width} x ${size.height}:"
            val window = window
            val chip = pickerChip.assertIsDisplayed().getBoundsInRoot()
            val rulerAt = ruler.getBoundsInRoot()
            val lensAt = lens.getBoundsInRoot()
            assertTrue("$case chip $chip over the ruler $rulerAt", chip.bottom <= rulerAt.top + 0.5.dp)
            val pegs = pegs()
            for (peg in pegs) assertTrue("$case peg $peg under the lens $lensAt, in the window", peg.top >= lensAt.bottom && peg.bottom <= window.bottom)
            if (centred) {
                assertEquals("$case the pegs centred", ((window.left + window.right) / 2).value, ((pegs.first().left + pegs.last().right) / 2).value, 1.5f)
            } else {
                // At the line's end: the last peg ends where the empty slot after it begins (the 12th-fret button's twin,
                // 48 dp and 8 dp of gap, kept so the pegs never move), 24 dp + 56 dp from the side.
                assertEquals("$case the pegs at the end", (window.right - 80.dp).value, pegs.last().right.value, 8f)
            }
            val wordAt = word.getBoundsInRoot()
            assertTrue("$case the word $wordAt before the pegs", wordAt.right <= pegs.first().left)
            val focusButton = compose.onNodeWithTag(TunerTestTags.ENTER_FOCUS).assertIsDisplayed().getBoundsInRoot()
            assertEquals("$case focus mode's button top right", (window.right - 16.dp).value, focusButton.right.value, 1f)
        }
    }

    /** Any note has no pegs; the word stays where it was. */
    @Test
    fun inAnyNoteTheWordKeepsItsPlace() {
        show()
        val guitar = word.getBoundsInRoot()
        shownState.value = LensLooksTest.detected(-12f).copy(mode = TunerMode.CHROMATIC, targetString = null)
        shownMode.value = TunerMode.CHROMATIC
        compose.waitForIdle()
        assertEquals(guitar.left.value, word.getBoundsInRoot().left.value, 0.5f)
        assertEquals(guitar.top.value, word.getBoundsInRoot().top.value, 0.5f)
        peg("E2").assertDoesNotExist()
    }

    /**
     * Over the strobe, whose bands fill the box, focus mode's note stands big in the ruler's place, centred over the
     * bands; its room is kept while nothing was heard yet.
     */
    @Test
    fun inFocusModeOverTheStrobeTheNoteStandsOverTheBands() {
        shownFocus.value = true
        shownSize.value = PHONE_FULL_SCREEN
        shownLook.value = LensLook.STROBE
        show()
        val note = compose.onNodeWithTag(TunerTestTags.FOCUS_NOTE, useUnmergedTree = true).assertTextEquals("E2")
        val noteAt = note.getBoundsInRoot()
        val lensAt = lens.getBoundsInRoot()
        val window = window
        assertTrue("note $noteAt over the bands $lensAt", noteAt.bottom <= lensAt.top + 0.5.dp)
        assertEquals("the note centred", ((window.left + window.right) / 2).value, ((noteAt.left + noteAt.right) / 2).value, 2f)
        assertTrue("hidden from TalkBack", note.fetchSemanticsNode().config.contains(SemanticsProperties.HideFromAccessibility))
        lens.assert(SemanticsMatcher.keyNotDefined(LensNoteShown))
        // Before any note the bands stay where they are.
        shownState.value = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)
        compose.waitForIdle()
        assertEquals("the bands keep their place", lensAt.top.value, lens.getBoundsInRoot().top.value, 0.5f)
    }

    /** Focus mode: no pegs, no chip, the whole screen, until a tap brings them back for a few seconds. */
    @Test
    fun inFocusModeNoPegsAndNoChipUntilATap() {
        shownFocus.value = true
        shownSize.value = PHONE_FULL_SCREEN
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(FRAME_MS)
        pickerChip.assertDoesNotExist()
        peg("E2").assertDoesNotExist()
        assertEquals("the app hides the rail and the bars", true, fullScreenReports.last())
        compose.onNodeWithTag(TunerTestTags.COMPACT).performClick()
        compose.mainClock.advanceTimeBy(FADE_MS)
        pickerChip.assertIsDisplayed()
        peg("E2").assertIsDisplayed()
        assertEquals("the rail and the bars back", false, fullScreenReports.last())
        compose.mainClock.advanceTimeBy(COMPACT_CONTROLS_SHOWN_MS + FADE_MS)
        pickerChip.assertDoesNotExist()
        assertEquals(true, fullScreenReports.last())
    }

    /**
     * Each look drawn in the wide box (Phase 72's `wide`), light and dark, with and without focus mode: the box is
     * covered, the look draws clearly inside it, and a flat reading leans left (the Light arc's lit wedge; Classic's
     * needle and the strobe's toned bands are checked in `LensLooksTest`, which has each look's motion).
     */
    @Test
    fun eachLookIsDrawnWide() {
        show()
        for (look in LensLook.entries) {
            for (dark in listOf(false, true)) {
                for (focus in listOf(false, true)) {
                    shownLook.value = look
                    shownDark.value = dark
                    shownFocus.value = focus
                    compose.waitForIdle()
                    val case = "$look ${if (dark) "dark" else "light"}${if (focus) " focus" else ""}:"
                    val pixels = lens.captureToImage().toPixelMap()
                    var drawn = 0
                    var left = 0
                    var right = 0
                    var all = 0
                    // Inside the box, clear of the ♭ ♯ in the bottom corners.
                    val inset = pixels.height / 5
                    for (y in inset until pixels.height - inset step 2) {
                        for (x in inset until pixels.width - inset step 2) {
                            all++
                            val p = pixels[x, y]
                            if (max(abs(p.red - face.red), max(abs(p.green - face.green), abs(p.blue - face.blue))) > 0.12f) {
                                drawn++
                            }
                            // A lit light has a colour; the unlit ones and the centre ray are greys.
                            if (max(p.red, max(p.green, p.blue)) - min(p.red, min(p.green, p.blue)) > 0.2f) {
                                if (x < pixels.width / 2) left++ else right++
                            }
                        }
                    }
                    assertTrue("$case draws ${drawn * 100 / all} % of its box", drawn > all / 100)
                    if (look == LensLook.LIGHT_ARC) assertTrue("$case flat lights the left alone: $left left, $right right", left > all / 200 && right < left / 10)
                }
            }
        }
    }

    private companion object {
        const val WINDOW = "window"
        const val TEST_TIMEOUT_SECONDS = 60L

        /** A Galaxy S26 on its side beside the rail, without the status bar; and full screen, as focus mode shows it. */
        val PHONE_SIDE = DpSize(700.dp, 330.dp)

        /** A narrow phone on its side beside the rail. */
        val NARROW_SIDE = DpSize(640.dp, 330.dp)

        /** A Xiaomi 12X on its side beside the rail, without the status bar and the camera's cutout. */
        val PHONE_SIDE_WIDE = DpSize(740.dp, 360.dp)
        val PHONE_FULL_SCREEN = DpSize(780.dp, 360.dp)

        /** A tablet on its side. */
        val TABLET_SIDE = DpSize(1280.dp, 800.dp)

        /** A frame or two, for effects to run on a stopped clock; and the cross-fade of the controls. */
        const val FRAME_MS = 32L
        const val FADE_MS = 1_000L
    }
}

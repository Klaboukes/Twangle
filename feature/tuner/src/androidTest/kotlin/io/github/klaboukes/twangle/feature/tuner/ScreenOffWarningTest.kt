package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.testing.EveryLanguage
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.assertEveryTextWhollyShown
import io.github.klaboukes.twangle.core.testing.checkedLanguages
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.core.testing.timeLimitSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Keep screen on's warning ("Screen turns off soon", "Tap to keep it on") shows both lines, a tap
 * keeps the screen on, and at 2× text on a small phone every word fits: in Dutch by day, every
 * language in the full check. With a screen reader (Phase 99) it says "Play a string or double-tap to keep it on",
 * takes TalkBack's focus and takes it again halfway.
 */
@RunWith(AndroidJUnit4::class)
class ScreenOffWarningTest {

    val compose = createSharedActivityComposeRule()

    /** No test may hang: one that does would leave its window frozen on the phone. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(timeLimitSeconds(TEST_TIMEOUT_SECONDS), TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val shownLocale = mutableStateOf("en")
    private var keptOn = 0

    private val screenReader = mutableStateOf(false)
    private lateinit var focusManager: FocusManager

    private fun show(fontScale: Float = 1f) {
        compose.setContent {
            PhoneScreen(PHONE_UPRIGHT, fontScale = fontScale, locale = shownLocale.value) {
                CompositionLocalProvider(LocalTouchExplorationOverride provides screenReader.value) {
                    focusManager = LocalFocusManager.current
                    TwangleTheme(darkTheme = false, animate = false) {
                        Box(Modifier.fillMaxSize()) {
                            ScreenOffWarning(
                                left = { 0.5f },
                                onKeepOn = { keptOn++ },
                                animationsOff = true,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun warning() = compose.onNodeWithTag(TunerTestTags.SCREEN_OFF_WARNING).fetchSemanticsNode().config

    @Test
    fun showsBothLinesAndATapKeepsTheScreenOn() {
        show()
        compose.onNodeWithText(context.getString(R.string.tuner_screen_off_soon)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tuner_screen_off_keep_on)).assertIsDisplayed()
        compose.onNodeWithTag(TunerTestTags.SCREEN_OFF_WARNING).performClick()
        assertEquals(1, keptOn)
    }

    @Test
    fun saysItselfWithoutAScreenReader() {
        show()
        assertEquals(LiveRegionMode.Polite, warning().getOrNull(SemanticsProperties.LiveRegion))
        assertNotEquals(true, warning().getOrNull(SemanticsProperties.Focused))
    }

    @Test
    fun withAScreenReaderItSaysPlayAStringAndTakesTheFocus() {
        // Phase 99: TalkBack's exploring is no touch, and a played string keeps the screen on too.
        screenReader.value = true
        show()
        compose.onNodeWithText(context.getString(R.string.tuner_screen_off_keep_on_screen_reader)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tuner_screen_off_keep_on)).assertDoesNotExist()
        compose.waitUntil(5_000) { warning().getOrNull(SemanticsProperties.Focused) == true }
        // Said as it takes the focus, never by a live region on top of it.
        assertNull(warning().getOrNull(SemanticsProperties.LiveRegion))
        // A double-tap, wherever TalkBack's finger is, presses the stop that has its focus: the warning.
        compose.onNodeWithTag(TunerTestTags.SCREEN_OFF_WARNING).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, keptOn)
    }

    @Test
    fun withAScreenReaderItTakesTheFocusAgainHalfway() {
        screenReader.value = true
        compose.mainClock.autoAdvance = false
        try {
            show()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitUntil(5_000) { warning().getOrNull(SemanticsProperties.Focused) == true }
            // The player swipes on: TalkBack's focus leaves, the input focus with it (as clearing it here).
            compose.runOnUiThread { focusManager.clearFocus(force = true) }
            compose.mainClock.advanceTimeBy(1_000)
            assertNotEquals(true, warning().getOrNull(SemanticsProperties.Focused))
            compose.mainClock.advanceTimeBy(WARNING_SAID_AGAIN_MILLIS)
            compose.waitUntil(5_000) {
                compose.mainClock.advanceTimeBy(100)
                warning().getOrNull(SemanticsProperties.Focused) == true
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun dutchFitsAtTwiceTheTextSize() {
        shownLocale.value = "nl"
        show(fontScale = 2f)
        compose.assertEveryTextWhollyShown("nl at 2x:")
        screenReader.value = true
        compose.waitForIdle()
        compose.assertEveryTextWhollyShown("nl at 2x with a screen reader:")
    }

    @EveryLanguage
    @Test
    fun everyLanguageFitsAtTwiceTheTextSize() {
        show(fontScale = 2f)
        for (language in checkedLanguages) {
            shownLocale.value = language
            for (reader in listOf(false, true)) {
                screenReader.value = reader
                compose.waitForIdle()
                compose.assertEveryTextWhollyShown("$language at 2x${if (reader) " with a screen reader" else ""}:")
            }
        }
    }

    private companion object {
        val PHONE_UPRIGHT = DpSize(360.dp, 570.dp)

        /** Every language at 2x takes a few seconds; one alone well under one. */
        const val TEST_TIMEOUT_SECONDS = 30L
    }
}

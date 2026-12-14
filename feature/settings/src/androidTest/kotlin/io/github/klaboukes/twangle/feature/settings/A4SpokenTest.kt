package io.github.klaboukes.twangle.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.feature.settings.components.A4Calibration
import io.github.klaboukes.twangle.feature.settings.components.A4_SLIDER_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * A4 for TalkBack (Phase 99): the title is said once by its row and the value once by the slider; − and + have the new value said
 * once the presses stop, not each step; Reset to 440 Hz says it too and keeps TalkBack's focus.
 */
class A4SpokenTest {

    @get:Rule
    val compose = createSharedActivityComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var a4 by mutableFloatStateOf(440f)

    private fun show() {
        compose.setContent {
            TwangleTheme(darkTheme = false, animate = false) {
                CompositionLocalProvider(LocalTouchExplorationOverride provides true) {
                    A4Calibration(a4Hz = a4, onA4Change = { a4 = it })
                }
            }
        }
    }

    private fun hz(value: Int) = context.getString(R.string.settings_a4_value, value)

    private fun slider() = compose.onNodeWithTag(A4_SLIDER_TAG).fetchSemanticsNode().config

    private val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)

    @Test
    fun theTitleIsSaidByItsRowAndTheValueByTheSlider() {
        show()
        // The title is a stop of its own before the slider; the slider carries no description, which TalkBack made a
        // stop of its own after it (the listen on the Galaxy S26, 2026-12-14).
        compose.onNodeWithText(context.getString(R.string.settings_a4_title)).assert(!hidden)
        compose.onNodeWithText(hz(440)).assert(hidden)
        assertNull(slider().getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(hz(440), slider()[SemanticsProperties.StateDescription])
    }

    @Test
    fun pressesAreSaidOnceTheyStop() {
        show()
        compose.mainClock.autoAdvance = false
        try {
            val raise = compose.onNodeWithContentDescription(context.getString(R.string.settings_a4_raise))
            repeat(3) {
                raise.performClick()
                compose.mainClock.advanceTimeBy(400)
            }
            assertEquals("443 shown", 443f, a4)
            assertEquals("not each step", hz(440), slider()[SemanticsProperties.StateDescription])
            assertNull(slider().getOrNull(SemanticsProperties.LiveRegion))
            compose.mainClock.advanceTimeBy(1_100)
            assertEquals(hz(443), slider()[SemanticsProperties.StateDescription])
            assertEquals(LiveRegionMode.Polite, slider()[SemanticsProperties.LiveRegion])
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun resetSaysTheValueAndKeepsTheFocus() {
        a4 = 445f
        show()
        val reset = compose.onNodeWithText(context.getString(R.string.settings_a4_reset, 440))
        reset.performClick()
        compose.waitUntil(5_000) {
            slider()[SemanticsProperties.StateDescription] == hz(440) && slider().getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite
        }
        compose.waitUntil(5_000) {
            compose.onNodeWithText(context.getString(R.string.settings_a4_reset, 440)).fetchSemanticsNode()
                .let { node -> generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.Focused) == true } }
        }
    }
}

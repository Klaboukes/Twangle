package io.github.klaboukes.twangle.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/**
 * Settings and About say their name as they open (Phase 99): with TalkBack on, the title in the top row takes
 * TalkBack's focus, so the page starts from its name, not from wherever TalkBack landed (the Back button); with no
 * screen reader on, nothing moves the focus. Settings' title is the same [TopBarTitle] in the same scaffold. About's
 * section titles are headings too.
 */
class PageTitleFocusTest {

    @get:Rule
    val compose = createSharedActivityComposeRule()

    private val screenReader = mutableStateOf(true)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show() {
        compose.setContent {
            TwangleTheme(darkTheme = false, animate = false) {
                CompositionLocalProvider(LocalTouchExplorationOverride provides screenReader.value) {
                    AboutScreen(appVersion = "9.9.9", onOpenWebsite = {}, onRate = {}, onBack = {})
                }
            }
        }
    }

    private fun titleFocused(): Boolean =
        compose.onNode(hasText(context.getString(R.string.about_title)) and isHeading()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true

    @Test
    fun aboutStartsFromItsTitle() {
        show()
        compose.waitUntil(5_000) { titleFocused() }
    }

    @Test
    fun aboutsSectionTitlesAreHeadings() {
        // Phase 99: TalkBack's headings move from one section to the next ("Fonts and open-source software" was plain text).
        show()
        for (title in listOf(
            R.string.settings_about_name_title,
            R.string.settings_about_free_title,
            R.string.settings_about_privacy_title,
            R.string.settings_about_credits_title,
        )) {
            compose.onNode(hasText(context.getString(title)) and isHeading()).assertExists()
        }
    }

    @Test
    fun withoutAScreenReaderNothingTakesTheFocus() {
        screenReader.value = false
        show()
        compose.mainClock.advanceTimeBy(2_000)
        assertFalse(titleFocused())
    }
}

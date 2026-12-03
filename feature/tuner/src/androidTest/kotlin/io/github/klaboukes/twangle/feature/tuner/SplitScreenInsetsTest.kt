package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.klaboukes.twangle.core.designsystem.steadySafeDrawing
import io.github.klaboukes.twangle.core.designsystem.windowSharesScreen
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.SystemBars
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * The room the tuner keeps clear of the system bars ([steadySafeDrawing], `TunerScreen`'s insets): focus mode's full
 * screen takes the bars' room the moment the app asks to hide them, but not in a window that shares the screen (split
 * screen, a free-form window), where Android may keep the bars whatever the app asks (Phase 96): there the tuner keeps
 * the room of the bars that show, so its top, with focus mode's exit button, never lies under a status bar that stayed.
 */
@RunWith(AndroidJUnit4::class)
class SplitScreenInsetsTest {

    private val compose = createSharedActivityComposeRule()

    /** No test may hang: one that does would leave its window frozen on the phone. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    private val barsHidden = mutableStateOf(false)
    private val sharesScreen = mutableStateOf(false)
    private var sharedSeen = true

    @Test
    fun fullScreenTakesTheBarsRoomOnlyWhenTheWindowHasTheWholeScreen() {
        // A phone on its side: the status bar on top, the camera on the left, the gesture handle at the bottom.
        val bars = SystemBars.phone(onItsSide = true)
        compose.setContent {
            PhoneScreen(PHONE_SIDE, bars) {
                sharedSeen = windowSharesScreen()
                Box(Modifier.fillMaxSize().windowInsetsPadding(steadySafeDrawing(barsHidden.value, sharesScreen.value))) {
                    Box(Modifier.fillMaxSize().testTag(SAFE))
                }
            }
        }
        compose.waitForIdle()
        assertFalse("the test's own window has the whole screen", sharedSeen)

        // Focus mode's full screen asks for the bars to go. (With the bars shown both keep the room the bars take when
        // shown, which PhoneScreen's bars don't give: that case is the app's, unchanged here.)
        barsHidden.value = true
        for (shared in listOf(false, true)) {
            sharesScreen.value = shared
            compose.waitForIdle()
            val case = if (shared) "split screen" else "whole screen"
            val safe = compose.onNodeWithTag(SAFE).getBoundsInRoot()
            // The bars' room goes at once only where Android surely hides them; in split screen it stays while they show.
            val top = if (shared) bars.top else 0.dp
            assertEquals("$case: the top", top.value, safe.top.value, 0.5f)
            assertEquals("$case: the camera's side always clear", bars.cutoutLeft.value, safe.left.value, 0.5f)
        }
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 10L
        const val SAFE = "safe"

        /** A phone on its side, inside its bars. */
        val PHONE_SIDE = DpSize(780.dp, 330.dp)
    }
}

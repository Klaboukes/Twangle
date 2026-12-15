package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.klaboukes.twangle.core.designsystem.SCREEN_READER_FOCUS_DELAY_MILLIS
import io.github.klaboukes.twangle.core.designsystem.ScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.rememberTouchExploration

/**
 * TalkBack's focus on the word as the tuner opens (the owner's guitar check, 2026-12-15): TalkBack announces a live
 * region's changes, not the words it starts with, and puts its own focus on the first stop, so a blind player heard
 * "Twangle. Settings, button" and nothing of the string the tuner was waiting for. Each time the tuner comes to the
 * front (the app opened or come back to, its tab, Settings left) or a screen reader is turned on over it, the focus goes
 * to the word, which then says "Play the sixth string, E 2". Until then [TunerContentState.opening] keeps the word from
 * announcing it as well. Nothing without a screen reader.
 */
@Composable
internal fun rememberOpeningFocus(contentState: TunerContentState): ScreenReaderFocus {
    val focus = rememberScreenReaderFocus()
    val screenReader = rememberTouchExploration()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focusManager = LocalFocusManager.current
    LaunchedEffect(focus, screenReader, lifecycle) {
        if (!screenReader) {
            contentState.opening = false
            contentState.sawNoScreenReader = true
            return@LaunchedEffect
        }
        // Turned on over the tuner, a screen reader first says so itself and puts its focus on the first stop.
        var wait = if (contentState.sawNoScreenReader) SCREEN_READER_STARTS_MILLIS else SCREEN_READER_FOCUS_DELAY_MILLIS
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            contentState.opening = true
            try {
                // Focused still from before, it would not be focused anew, and not said.
                focusManager.clearFocus()
                focus.bring(wait)
            } finally {
                contentState.opening = false
                wait = SCREEN_READER_FOCUS_DELAY_MILLIS
            }
        }
    }
    return focus
}

/** How long TalkBack, turned on over the tuner, takes to say so and put its own focus on the first stop. */
private const val SCREEN_READER_STARTS_MILLIS = 2_500L

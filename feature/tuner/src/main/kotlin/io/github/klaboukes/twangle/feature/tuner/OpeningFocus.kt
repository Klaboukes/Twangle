package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.klaboukes.twangle.core.designsystem.SCREEN_READER_AFTER_WINDOW_MILLIS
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
 *
 * With Android's microphone question ([question]) the tuner waits for the answer: nothing takes the focus while it stands
 * behind the question ([MicQuestion.ASKED]), and once it is answered ([MicQuestion.ANSWERED]) the focus comes after
 * TalkBack's own, which it puts on the first stop a moment after the question has gone. (Until 2026-12-21 the focus was
 * given behind the question, or too soon after it, and a blind player's first start was left on Settings.)
 */
@Composable
internal fun rememberOpeningFocus(contentState: TunerContentState, question: MicQuestion = MicQuestion.NONE): ScreenReaderFocus {
    val focus = rememberScreenReaderFocus()
    val screenReader = rememberTouchExploration()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focusManager = LocalFocusManager.current
    LaunchedEffect(focus, screenReader, lifecycle, question) {
        if (!screenReader) {
            contentState.opening = false
            contentState.sawNoScreenReader = true
            return@LaunchedEffect
        }
        if (question == MicQuestion.ASKED) {
            contentState.opening = true
            return@LaunchedEffect
        }
        var wait = when {
            // Turned on over the tuner, a screen reader first says so itself and puts its focus on the first stop.
            contentState.sawNoScreenReader -> SCREEN_READER_STARTS_MILLIS
            question == MicQuestion.ANSWERED -> SCREEN_READER_AFTER_WINDOW_MILLIS
            else -> SCREEN_READER_FOCUS_DELAY_MILLIS
        }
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

/** Where Android's question for the microphone stands, for what TalkBack hears as the tuner opens ([rememberOpeningFocus]). */
enum class MicQuestion {
    /** Not asked since the screen showed. */
    NONE,

    /** The tuner stands at rest behind the question. */
    ASKED,

    /** Answered with yes since the screen showed, there or in Android's settings. */
    ANSWERED,
}

/** How long TalkBack, turned on over the tuner, takes to say so and put its own focus on the first stop. */
private const val SCREEN_READER_STARTS_MILLIS = 2_500L

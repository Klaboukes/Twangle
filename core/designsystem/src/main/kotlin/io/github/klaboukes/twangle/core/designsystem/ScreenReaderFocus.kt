package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * Where TalkBack's focus goes when a screen or a panel changes (Phase 99, docs/architecture/ui.md *Accessibility*,
 * *Screens and panels take the focus*). Compose has no call that moves a screen reader's focus; it follows the input
 * focus instead: a node that gains it is announced to TalkBack (`TYPE_VIEW_FOCUSED`), which moves its own focus there
 * and says it. So the place is made focusable, only while a screen reader is on (a sighted player's taps never focus
 * anything, and nothing is drawn round a focused button), and given the input focus.
 */

/**
 * A place in the screen that TalkBack's focus can be put on ([bring]): a screen's title as it opens, a panel as it
 * opens, the button that opened a panel as it closes, the card of a Practice tool left. [Modifier.screenReaderFocus]
 * marks it; while no screen reader is on, it is no focus stop and [bring] does nothing.
 */
@Stable
class ScreenReaderFocus internal constructor(private val screenReader: State<Boolean>, private val window: WindowInfo) {
    internal val requester = FocusRequester()

    /** Whether a screen reader is on, so the place takes the focus. */
    internal val on: Boolean get() = screenReader.value

    /**
     * Puts TalkBack's focus here, once the node has been in TalkBack's view of the screen for a moment: a node that has
     * the focus when it first appears is never announced as focused (Compose tells only a change of a node it told
     * before, at most every 100 ms), so a fresh screen or panel waits [SCREEN_READER_FOCUS_DELAY_MILLIS]. While a
     * window is in front of the app's (the tuning sheet, closing as the tuning editor opens), TalkBack ignores the app's
     * focus, and once that window has gone puts its own on the first thing in the app's, a moment later: then the wait
     * is [SCREEN_READER_AFTER_WINDOW_MILLIS] from when the app's window is in front again, so the app's comes after
     * TalkBack's. A window that comes in front during the wait (Android's microphone question, a moment after the first
     * start) starts it again: a focus given behind it is lost.
     */
    suspend fun bring(waitMillis: Long = SCREEN_READER_FOCUS_DELAY_MILLIS) {
        var wait = waitMillis
        do {
            if (!on) return
            if (!window.isWindowFocused) {
                snapshotFlow { window.isWindowFocused }.first { it }
                wait = maxOf(waitMillis, SCREEN_READER_AFTER_WINDOW_MILLIS)
            }
            delay(wait)
        } while (!window.isWindowFocused)
        if (!on) return
        // Not yet placed (a panel that closed meanwhile), or nothing to focus: nothing happens.
        runCatching { requester.requestFocus() }
    }
}

/** A [ScreenReaderFocus] that follows whether touch exploration (TalkBack) is on. */
@Composable
fun rememberScreenReaderFocus(): ScreenReaderFocus {
    val screenReader = rememberUpdatedState(rememberTouchExploration())
    val window = LocalWindowInfo.current
    return remember(window) { ScreenReaderFocus(screenReader, window) }
}

/**
 * Marks this as [target]'s place: focusable while a screen reader is on (put before a button's own click, so the
 * button is the place), and given the focus by [ScreenReaderFocus.bring].
 */
fun Modifier.screenReaderFocus(target: ScreenReaderFocus): Modifier =
    focusRequester(target.requester).focusable(enabled = target.on)

/**
 * A [ScreenReaderFocus] given TalkBack's focus as it first shows (a screen's title, Phase 99), while a screen reader is
 * on: a screen that replaces another says its name and starts from it, never from wherever TalkBack happened to land.
 * Mark its place with [Modifier.screenReaderFocus].
 */
@Composable
fun rememberFocusOnShow(): ScreenReaderFocus {
    val focus = rememberScreenReaderFocus()
    LaunchedEffect(focus) { focus.bring() }
    return focus
}

/**
 * How long a node is in TalkBack's view before it is given the focus: Compose passes changes on at most every 100 ms,
 * and a node focused before TalkBack first heard of it is not announced as focused. Measured on the Xiaomi with
 * TalkBack 17 (2026-12-13).
 */
const val SCREEN_READER_FOCUS_DELAY_MILLIS = 300L

/**
 * How long after another window (a sheet, a dialog) has left the app's in front TalkBack takes to put its own focus on
 * the app's first stop (about 1.2 s on the Xiaomi with TalkBack 17, 2026-12-13), and a little more.
 */
const val SCREEN_READER_AFTER_WINDOW_MILLIS = 1_600L

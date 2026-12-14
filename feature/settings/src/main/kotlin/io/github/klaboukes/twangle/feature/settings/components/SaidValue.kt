package io.github.klaboukes.twangle.feature.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * What a value's polite live region states for TalkBack (Phase 99, A4's − and +, as the metronome's `SaidTempo`): the
 * value [said], and whether that is announced ([live]). The player's own presses ([pressed]) are said once they stop,
 * [SAID_AFTER_MILLIS] after the last ([settled]): one "445 Hz" for five presses, never a count running past. Any
 * other change (the slider, which TalkBack says itself) is followed silently ([followed]).
 */
@Stable
internal class SaidValue(initial: Int) {

    /** The value the region states now. */
    var said by mutableIntStateOf(initial)
        private set

    /** Whether [said] last changed through the player's presses, and so is announced. */
    var live by mutableStateOf(false)
        private set

    /** Counts the presses; the wait for quiet starts again at each. */
    var presses by mutableIntStateOf(0)
        private set

    /** A press is waiting to be said: until then the region keeps the value it said. */
    private var waiting = false

    /**
     * The player pressed: the value is said once they stop. The region is quiet until then: it is the slider itself,
     * whose position changes with each press, and while still live from the last presses TalkBack said the value it
     * still stated at each change ("442 Hz" as Reset to 440 Hz was pressed, then "440 Hz"; the listen on the Galaxy
     * S26, 2026-12-14).
     */
    fun pressed() {
        waiting = true
        live = false
        presses++
    }

    /** The presses stopped at [value]: said, if it differs from what was said last. */
    fun settled(value: Int) {
        waiting = false
        if (value != said) {
            said = value
            live = true
        }
    }

    /** The value is [value] by another way than the player's presses: stated, not announced. Kept while presses wait. */
    fun followed(value: Int) {
        if (waiting || value == said) return
        said = value
        live = false
    }
}

/** A [SaidValue] for [value], following it and saying it once the presses stop. */
@Composable
internal fun rememberSaidValue(value: Int): SaidValue {
    val said = remember { SaidValue(value) }
    val current by rememberUpdatedState(value)
    LaunchedEffect(value) { said.followed(value) }
    LaunchedEffect(said.presses) {
        if (said.presses == 0) return@LaunchedEffect
        delay(SAID_AFTER_MILLIS)
        said.settled(current)
    }
    return said
}

/** After the last press (TalkBack's double taps come about half a second apart). */
internal const val SAID_AFTER_MILLIS = 1_000L

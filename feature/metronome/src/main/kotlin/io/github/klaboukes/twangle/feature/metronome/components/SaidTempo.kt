package io.github.klaboukes.twangle.feature.metronome.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.klaboukes.twangle.core.dsp.metronome.TapTempo
import kotlinx.coroutines.delay

/**
 * What a tempo's polite live region states for TalkBack (Phase 99): the tempo [said], and whether that is announced
 * ([live]). The player's own presses and taps ([pressed]: Slower and Faster, Tap the beat, the speed trainer's − and +)
 * are said once they stop, after [quietMillis] without another ([settled]): one "92 beats per minute" for ten presses,
 * never a count running past. Any other change (the ruler, which TalkBack's slider says itself; a used Listen tempo;
 * the speed trainer climbing while it plays) is followed silently ([followed]), so nothing talks over the clicks
 * unasked. Each change of [said] sets [live] with it, so the region is announced exactly when the player's presses
 * changed it.
 */
@Stable
internal class SaidTempo(initial: Int) {

    /** The tempo the region states now. */
    var said by mutableIntStateOf(initial)
        private set

    /** Whether [said] last changed through the player's presses or taps, and so is announced. */
    var live by mutableStateOf(false)
        private set

    /** Counts the presses and taps; the wait for quiet starts again at each. */
    var presses by mutableIntStateOf(0)
        private set

    /** What the last press was: Slower and Faster, or a tap of Tap the beat. */
    var lastPress = TempoPress.STEP
        private set

    /** A press or tap is waiting to be said: until then the region keeps the tempo it said. */
    private var waiting = false

    /** The player pressed a stepper or tapped the beat: its tempo is said once they stop. */
    fun pressed(press: TempoPress) {
        waiting = true
        lastPress = press
        presses++
    }

    /** The presses stopped at [bpm]: said, if it differs from what was said last. */
    fun settled(bpm: Int) {
        waiting = false
        if (bpm != said) {
            said = bpm
            live = true
        }
    }

    /** The tempo is [bpm] by another way than the player's presses: stated, not announced. Kept while presses wait. */
    fun followed(bpm: Int) {
        if (waiting || bpm == said) return
        said = bpm
        live = false
    }
}

/** What changed the tempo by a press: Slower, Faster or the trainer's − and + ([STEP]), or Tap the beat ([TAP]). */
internal enum class TempoPress { STEP, TAP }

/**
 * How long the presses must stop before the tempo is said: [STEP_QUIET_MILLIS] after a stepper; after a tap, one and a
 * half beats at the tapped tempo [bpm] (the next tap is due within one), at least the stepper's wait and at most a
 * little past [TapTempo.RESET_AFTER_MILLIS], after which the taps start afresh anyway.
 */
internal fun quietMillis(press: TempoPress, bpm: Int): Long = when (press) {
    TempoPress.STEP -> STEP_QUIET_MILLIS
    TempoPress.TAP -> (TAP_BEATS * MILLIS_PER_MINUTE / bpm.coerceAtLeast(1)).toLong()
        .coerceIn(STEP_QUIET_MILLIS, TapTempo.RESET_AFTER_MILLIS + TAP_SPARE_MILLIS)
}

/** A [SaidTempo] for [bpm], following it and saying it once the presses stop. */
@Composable
internal fun rememberSaidTempo(bpm: Int): SaidTempo {
    val said = remember { SaidTempo(bpm) }
    val current by rememberUpdatedState(bpm)
    LaunchedEffect(bpm) { said.followed(bpm) }
    LaunchedEffect(said.presses) {
        if (said.presses == 0) return@LaunchedEffect
        delay(quietMillis(said.lastPress, current))
        said.settled(current)
    }
    return said
}

/** After the last press of Slower or Faster (TalkBack's double taps come about half a second apart). */
internal const val STEP_QUIET_MILLIS = 1_000L

private const val TAP_BEATS = 1.5
private const val MILLIS_PER_MINUTE = 60_000.0
private const val TAP_SPARE_MILLIS = 100L

package io.github.klaboukes.twangle.wear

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
 * What the watch's tempo states for TalkBack (Phase 99; the phone's `SaidTempo`, which the watch can't reach from its
 * modules): the tempo [shown] in words, and whether a change is announced ([live]). The bezel's or crown's turns
 * ([turned]) are said once they stop, [QUIET_MILLIS] after the last ([settled]): one "126 beats per minute" for six
 * clicks, never a count running past; until then the tempo said before stays. TalkBack's own slider swipes and any
 * other change are followed at once and silently ([followed]): TalkBack says its slider's new value itself, and a
 * live region on top would say it twice. The pitch of A's picker says its hertz the same way, + and − as turns.
 */
@Stable
internal class WatchSaidTempo(initial: Int) {

    /** The tempo said last, which the words hold while turns wait. */
    var said by mutableIntStateOf(initial)
        private set

    /** Whether [said] last changed through the bezel or crown, and so is announced. */
    var live by mutableStateOf(false)
        private set

    /** Counts the turns; the wait for quiet starts again at each. */
    var turns by mutableIntStateOf(0)
        private set

    /** Turns are waiting to be said: until then the words keep the tempo said before. */
    var waiting by mutableStateOf(false)
        private set

    /** The tempo the words state while the watch shows [bpm]. */
    fun shown(bpm: Int): Int = if (waiting) said else bpm

    /** The bezel or crown turned the tempo: it is said once the turns stop. */
    fun turned() {
        waiting = true
        turns++
    }

    /** The turns stopped at [bpm]: said, if it differs from what was said last. */
    fun settled(bpm: Int) {
        waiting = false
        if (bpm != said) {
            said = bpm
            live = true
        }
    }

    /** The tempo is [bpm] by another way than a turn (TalkBack's slider, the page opening): stated, not announced. */
    fun followed(bpm: Int) {
        if (waiting) return
        said = bpm
        live = false
    }

    companion object {
        /** After the last click of the bezel or notch of the crown, as the phone waits after its − and +. */
        const val QUIET_MILLIS = 1_000L
    }
}

/** A [WatchSaidTempo] for [bpm] (or the pitch of A in Hz), following it and saying it once the turns stop. */
@Composable
internal fun rememberWatchSaidTempo(bpm: Int): WatchSaidTempo {
    val said = remember { WatchSaidTempo(bpm) }
    val current by rememberUpdatedState(bpm)
    LaunchedEffect(bpm) { said.followed(bpm) }
    LaunchedEffect(said.turns) {
        if (said.turns == 0) return@LaunchedEffect
        delay(WatchSaidTempo.QUIET_MILLIS)
        said.settled(current)
    }
    return said
}

package io.github.klaboukes.twangle.feature.practice

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A short balloon under a button that couldn't do what it was tapped for, saying why ("Microphone is busy", "Can't play
 * during a call"): [show] shows it for [NOTICE_MILLIS] or until a tap elsewhere ([NoticeBalloon]). [showing] meanwhile,
 * for the button's own TalkBack state, which says the words.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
internal class NoticeState(internal val tooltip: TooltipState) {
    // Counted, so asking again while it shows starts its time afresh.
    internal var times by mutableIntStateOf(0)
        private set

    var showing by mutableStateOf(false)
        internal set

    fun show() {
        times++
    }

    fun dismiss() = tooltip.dismiss()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberNotice(): NoticeState {
    val tooltip = rememberTooltipState(isPersistent = true)
    val notice = remember(tooltip) { NoticeState(tooltip) }
    LaunchedEffect(notice, notice.times) {
        if (notice.times == 0) return@LaunchedEffect
        val shown = notice.times
        notice.showing = true
        try {
            withTimeoutOrNull(NOTICE_MILLIS) { tooltip.show() }
        } finally {
            // Unless a newer one already shows.
            if (notice.times == shown) {
                tooltip.dismiss()
                notice.showing = false
            }
        }
    }
    return notice
}

/** [content] (the button) with [notice]'s balloon under it, saying [text]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticeBalloon(notice: NoticeState, text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(text) } },
        state = notice.tooltip,
        modifier = modifier,
        // Only this balloon: no long-press tooltip, and taps go on to the screen under it.
        focusable = false,
        enableUserInput = false,
        content = content,
    )
}

/** How long a notice shows, as long as the metronome's line shows its own. */
private const val NOTICE_MILLIS = 8_000L

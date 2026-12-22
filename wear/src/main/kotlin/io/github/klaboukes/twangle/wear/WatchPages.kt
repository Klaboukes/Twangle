package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.min
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The watch app's pages, in their order: the tuner, then a swipe left, the metronome (Phase 80). */
enum class WatchPage { TUNER, METRONOME }

/**
 * The two pages side by side (Phase 80): the tuner, and a swipe left the metronome, with two page dots at
 * the bottom edge. Only the page shown is composed once a swipe has settled, so the tuner's microphone is
 * let go while the metronome shows (after the tuner's 5 s grace, Hard rule 4) and taken again when it comes
 * back. [opening] is the page to show first; a later [request] (the activity opened again for a page) moves
 * there and is handed back through [onRequestDone].
 *
 * TalkBack (Phase 99; until then nothing told it a second page was there): the dots are the last stop of each page, a
 * button "Go to the metronome" or "Go to the tuner" that shows the other page, and the metronome's page says
 * "Metronome" as it comes into view (a pane title), by the dots, a swipe or the tile.
 */
@Composable
fun WatchPages(
    opening: WatchPage,
    request: WatchPage?,
    onRequestDone: () -> Unit,
    tuner: @Composable () -> Unit,
    metronome: @Composable () -> Unit,
) {
    val pager = rememberPagerState(initialPage = opening.ordinal) { WatchPage.entries.size }
    LaunchedEffect(request) {
        if (request != null) {
            pager.scrollToPage(request.ordinal)
            onRequestDone()
        }
    }
    val metronomeTitle = stringResource(R.string.wear_page_metronome)
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize().testTag(WatchPageDots.PAGER_TAG)) { page ->
            when (WatchPage.entries[page]) {
                WatchPage.TUNER -> tuner()
                WatchPage.METRONOME -> Box(Modifier.fillMaxSize().semantics { paneTitle = metronomeTitle }) { metronome() }
            }
        }
        PageDots(pager)
        PageButton(pager)
    }
}

/**
 * The dots for TalkBack: a button at their place, "Go to the metronome" on the tuner and "Go to the tuner" on the
 * metronome, that shows the other page. Semantics only, so a finger's taps go on to the tuner's bar beneath as before.
 */
@Composable
private fun PageButton(pager: PagerState) {
    val scope = rememberCoroutineScope()
    val other = if (WatchPage.entries[pager.currentPage] == WatchPage.TUNER) WatchPage.METRONOME else WatchPage.TUNER
    val name = stringResource(if (other == WatchPage.METRONOME) R.string.wear_page_go_metronome else R.string.wear_page_go_tuner)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val d = min(maxWidth, maxHeight)
        Box(
            Modifier
                .absoluteOffset(y = d * WatchPageDots.Y)
                .size(width = d * WatchPageDots.BUTTON_WIDTH, height = d * WatchPageDots.BUTTON_HEIGHT)
                .testTag(WatchPageDots.BUTTON_TAG)
                .semantics {
                    contentDescription = name
                    role = Role.Button
                    onClick {
                        scope.launch { pager.animateScrollToPage(other.ordinal) }
                        true
                    }
                },
        )
    }
}

/** The two dots at the bottom edge, the shown page's in ink, easing across while a swipe runs. Drawn only, not for TalkBack. */
@Composable
private fun PageDots(pager: PagerState) {
    Canvas(Modifier.fillMaxSize().testTag(WatchPageDots.TAG).clearAndSetSemantics {}) {
        // Read while drawing, so a swipe redraws the dots without recomposing.
        val at = pager.currentPage + pager.currentPageOffsetFraction
        val d = size.minDimension
        val y = center.y + d * WatchPageDots.Y
        val rtl = layoutDirection == LayoutDirection.Rtl
        for (i in WatchPage.entries.indices) {
            val on = (1f - abs(at - i)).coerceIn(0f, 1f)
            drawCircle(lerp(WatchColors.dotOff, WatchColors.ink, on), d * WatchPageDots.RADIUS, Offset(center.x + d * WatchPageDots.offset(i, rtl), y))
        }
    }
}

/** The page dots' place and size (fractions of the screen's smaller side, from its middle), the mock-up's. */
object WatchPageDots {
    const val TAG = "watchPageDots"
    const val PAGER_TAG = "watchPager"
    const val BUTTON_TAG = "watchPageButton"
    const val Y = 0.462f
    const val GAP = 0.022f
    const val RADIUS = 0.011f

    /** Where [page]'s dot is, from the middle to the right: the pages' order, from the right in a right-to-left language, as the pager swipes. */
    fun offset(page: Int, rtl: Boolean): Float = (page - 0.5f) * 2f * GAP * if (rtl) -1f else 1f

    /** TalkBack's button round the dots (its outline when focused): a little wider and taller than the two. */
    const val BUTTON_WIDTH = 0.16f
    const val BUTTON_HEIGHT = 0.07f
}

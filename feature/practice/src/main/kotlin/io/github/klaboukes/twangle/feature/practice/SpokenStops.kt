package io.github.klaboukes.twangle.feature.practice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp

/**
 * One place TalkBack stops at on a drawing (Phase 99: the chord chart and the scale neck, a stop per string): [text]
 * over [rect], in the drawing's units from its top left, whichever the language's direction (the drawings never mirror
 * with it). [live], a polite live region: said when its text changes.
 */
internal class SpokenStop(val text: String, val rect: Rect, val tag: String, val live: Boolean = false)

/** The rectangle with corners [a] and [b], whichever way round they are. */
internal fun rectOf(a: Offset, b: Offset): Rect = Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

/**
 * [stops] as invisible boxes over a drawing drawn [unit] dp a unit, in the box the drawing fills (its top left at the
 * box's top left): TalkBack goes through them in the order given (the drawing's box is a traversal group, so its stops
 * stay together, whatever lies where), and a touch finds the one under the finger, a later one before an earlier one
 * it lies on (a string's strip over the name's whole drawing).
 */
@Composable
internal fun SpokenStopBoxes(stops: List<SpokenStop>, unit: Float) {
    stops.forEachIndexed { order, stop ->
        Box(
            Modifier
                .absoluteOffset((stop.rect.left * unit).dp, (stop.rect.top * unit).dp)
                .size((stop.rect.width * unit).dp, (stop.rect.height * unit).dp)
                .testTag(stop.tag)
                .semantics {
                    contentDescription = stop.text
                    traversalIndex = order.toFloat()
                    if (stop.live) liveRegion = LiveRegionMode.Polite
                },
        )
    }
}

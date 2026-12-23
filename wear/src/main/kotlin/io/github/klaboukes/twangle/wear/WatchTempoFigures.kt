package io.github.klaboukes.twangle.wear

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * How the metronome's tempo is drawn: its font [size], its place [y] from the screen's middle, and, for digits the
 * watch's fallback font draws, the [ink] of the language's ten digits, which is then centred in its room.
 */
internal class TempoFigures(val size: Dp, val y: Dp, val ink: TempoInk?)

/** The ink of the ten digits [above] and [below] the baseline, in the middle of a room [room] high. */
internal class TempoInk(val above: Dp, val below: Dp, val room: Dp)

/**
 * The tempo's figures on a screen [dial] across, in the digits of [locale]. The face's own Latin digits stand as the
 * mock-up has them. Others are set so the ink of all ten fits between the speaker and "BPM", smaller only where it must
 * be: Burmese's ၂ hangs far below the line and ran through "BPM" into ▶ / ■ (2026-12-23), as on the phone's
 * metronome before it measured them too.
 */
@Composable
internal fun tempoFigures(dial: Dp, locale: Locale): TempoFigures {
    val allDigits = remember(locale) { (0..9).joinToString("") { digits(it, locale) } }
    val largest = dial * WatchMetronomeDial.TEMPO_SIZE
    if (allDigits.all { it in '0'..'9' }) return TempoFigures(largest, dial * WatchMetronomeDial.TEMPO_Y, ink = null)
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    return remember(allDigits, dial, density, fonts) {
        val ink = Rect()
        Paint().apply {
            typeface = fonts.resolve(WatchFont, FontWeight.ExtraBold).value as? Typeface
            textSize = with(density) { largest.toPx() }
        }.getTextBounds(allDigits, 0, allDigits.length, ink)
        val above = with(density) { (-ink.top).toDp() }
        val below = with(density) { ink.bottom.toDp() }
        val room = dial * (WatchMetronomeDial.TEMPO_BOTTOM - WatchMetronomeDial.TEMPO_TOP)
        val scale = if (above + below > 0.dp) (room / (above + below)).coerceAtMost(1f) else 1f
        TempoFigures(
            size = largest * scale,
            y = dial * ((WatchMetronomeDial.TEMPO_BOTTOM + WatchMetronomeDial.TEMPO_TOP) / 2f),
            ink = TempoInk(above * scale, below * scale, room),
        )
    }
}

/** The tempo's text with its [TempoFigures.ink] in the middle of its room; as it lays itself out without one. */
internal fun Modifier.tempoInk(figures: TempoFigures): Modifier {
    val ink = figures.ink ?: return this
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val height = ink.room.roundToPx()
        val baseline = (height + ink.above.toPx() - ink.below.toPx()) / 2f
        layout(placeable.width, height) { placeable.place(0, baseline.roundToInt() - placeable[FirstBaseline]) }
    }
}

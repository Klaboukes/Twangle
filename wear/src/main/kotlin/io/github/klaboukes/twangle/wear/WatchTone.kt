package io.github.klaboukes.twangle.wear

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import kotlin.math.abs

/**
 * The reading's tone, the phone's (`readingToneShare` in `:core:designsystem`'s `lens/LensTone.kt`, with the
 * in-tune window everyone has, 2 cents), copied as [WatchColors] are: the needle and the word go from the amber of a note
 * far off ([WatchColors.farOff]) toward green as the note nears the in-tune window, up to [NEAR_SHARE] of the way,
 * and the rest of the way while the watch says in tune ([tuned], eased 0..1), the more the nearer 0 ([depth]),
 * letting go as the reading leaves.
 * `WatchToneTest` keeps it equal to the phone's.
 */
object WatchTone {
    /** How far from amber toward green (0..1) a reading [cents] off is, with "in tune" eased in to [tuned]. */
    fun share(cents: Float, tuned: Float): Float {
        val near = if (cents.isNaN()) 0f else NEAR_SHARE * (1f - (abs(cents) - WINDOW) / EASE_CENTS).coerceIn(0f, 1f)
        val letGo = if (cents.isNaN()) 1f else (1f - (abs(cents) - EXIT) / LET_GO_CENTS).coerceIn(0f, 1f)
        return near + (depth(cents, TONE_EDGE_DEPTH) - near) * tuned.coerceIn(0f, 1f) * letGo
    }

    /**
     * How much of the in-tune look shows for a reading [cents] off: [edge] at the window's edge and beyond, 1 within
     * [DEAD_ON_CENTS], smoothstep between (the phone's `inTuneDepth`), so the green deepens as the needle closes in.
     * NaN counts as dead on.
     */
    fun depth(cents: Float, edge: Float): Float {
        if (cents.isNaN()) return 1f
        val t = ((WINDOW - abs(cents)) / (WINDOW - DEAD_ON_CENTS)).coerceIn(0f, 1f)
        return edge + (1f - edge) * t * t * (3f - 2f * t)
    }

    /** The tone's colour for [share]. */
    fun colour(share: Float): Color = lerp(WatchColors.farOff, WatchColors.inTune, share)

    /** The window everyone has (Phase 97), which the watch's `InTuneDetector` uses: in at 2 cents, out past 4. The watch has no *Relaxed tuning*. */
    const val WINDOW = InTuneDetector.DEFAULT_ENTER_CENTS
    const val EXIT = InTuneDetector.DEFAULT_EXIT_CENTS

    /** The most of the way to green a note gets before it is in tune. */
    const val NEAR_SHARE = 0.35f

    /** Over how many cents outside the window the tone eases from amber. */
    const val EASE_CENTS = 5f

    /** Within this many cents the in-tune look shows in full. */
    const val DEAD_ON_CENTS = 1f

    /** How far to green the tone, the in-tune bar and the wash go in tune at the window's edge (1 dead on). */
    const val TONE_EDGE_DEPTH = 0.65f
    const val BAR_EDGE_DEPTH = 0.7f
    const val GLOW_EDGE_DEPTH = 0.35f

    /** How far past the release the in-tune green has gone. */
    const val LET_GO_CENTS = 4f
}

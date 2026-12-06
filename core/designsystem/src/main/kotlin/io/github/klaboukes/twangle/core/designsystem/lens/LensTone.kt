package io.github.klaboukes.twangle.core.designsystem.lens

import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import kotlin.math.abs

/**
 * How far the reading's tone has eased from amber (far off, 0) toward green (in tune, 1) for a note [cents]
 * off with the in-tune [window] (docs/architecture/v2-plan.md, *The lens*, the reading's tone):
 * `0.35 · clamp(1 − (|cents| − window) / 5)`, so amber from 7 cents out (10 with *Relaxed tuning*), at most a third of the way just
 * outside the zone, and green only once the tuner says in tune, which takes it the rest of the way
 * ([readingToneShare]). Until the owner's review of 2026-11-03 it was `0.7 · … / 14`: 10 cents flat already read lime,
 * nearly the in-tune green. NaN (no note) gives 0.
 */
fun readingToneAmount(cents: Float, window: Float): Float {
    if (cents.isNaN()) return 0f
    return TONE_NEAR_SHARE * (1f - (abs(cents) - window) / TONE_EASE_CENTS).coerceIn(0f, 1f)
}

/**
 * The whole way the reading's tone has gone from amber toward green (0..1), shared by the ruler's pointer, the
 * lens, the word and the screen's tint (Phase 71) and the Settings cards (72): [readingToneAmount] for a note
 * [cents] off, and [tuned] (the tuner's "in tune", eased in and out, 0..1) taking it on toward green: the whole way
 * only dead on, [TONE_EDGE_DEPTH] of it at the window's edge ([inTuneDepth]), so a note in tune but at the window's
 * edge reads a yellower green than one at 0 (owner, 2026-12-03, when the window was 5 cents).
 *
 * "In tune" fades out over 0.6 s once the tuner lets go of it, and a string bent or turned away moves faster
 * than that: on the phone the word read "Too low, 13 cents flat" still mostly green (Phase 72). So the in-tune
 * share also lets go with the reading: whole up to the tuner's own release, [exit] cents out (4, or 7 with
 * *Relaxed tuning*, [meterInTuneExit], so it never pales while the tuner still says in tune), gone [TUNED_LET_GO_CENTS]
 * further out, whatever the fade's clock says. A reading that far out is shown as the cents call for: amber at 8
 * cents (11 with *Relaxed tuning*). A string plucked again may stay in tune up to 3 cents past the release for half a
 * second (`InTuneDetector`): there the green is paler, as the reading is. NaN (the note died away) keeps [tuned] as it fades.
 */
fun readingToneShare(cents: Float, window: Float, exit: Float, tuned: Float): Float {
    val near = readingToneAmount(cents, window)
    val letGo = if (cents.isNaN()) 1f else (1f - (abs(cents) - exit) / TUNED_LET_GO_CENTS).coerceIn(0f, 1f)
    return near + (inTuneDepth(cents, window, TONE_EDGE_DEPTH) - near) * tuned.coerceIn(0f, 1f) * letGo
}

/**
 * How close to dead on a reading [cents] off is, inside the in-tune [window] (owner, 2026-12-03: "in tune" at
 * 5 cents looked the same as at 0, so a string left 5 cents off): 0 at the window's edge and beyond, 1 within
 * [DEAD_ON_CENTS], smoothstep between, so the green deepens gently as the needle closes in. NaN (the note died
 * away) counts as dead on: the in-tune fade then decides alone.
 */
fun inTuneCloseness(cents: Float, window: Float): Float {
    if (cents.isNaN()) return 1f
    if (window <= DEAD_ON_CENTS) return if (abs(cents) <= window) 1f else 0f
    val t = ((window - abs(cents)) / (window - DEAD_ON_CENTS)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** [edge] at the in-tune window's edge, rising to 1 dead on ([inTuneCloseness]): how much of the in-tune look shows. */
fun inTuneDepth(cents: Float, window: Float, edge: Float): Float = edge + (1f - edge) * inTuneCloseness(cents, window)

/** Within this many cents a note is dead on: the in-tune look shows in full. */
const val DEAD_ON_CENTS = 1f

/** How far to green the tone goes in tune at the window's edge (1 dead on). */
const val TONE_EDGE_DEPTH = 0.65f

/** How much of the in-tune zone, mark and needle green shows at the window's edge (1 dead on). */
const val ZONE_EDGE_DEPTH = 0.7f

/** How strong the in-tune glow is at the window's edge (1 dead on). */
const val GLOW_EDGE_DEPTH = 0.35f

/** How far past the tuner's release ([meterInTuneExit]) the in-tune green has gone from the tone. */
const val TUNED_LET_GO_CENTS = 4f

/** Where the tuner lets go of "in tune" with [precision], in cents each way: 4, or 7 with Relaxed (its [InTuneDetector]). */
fun meterInTuneExit(precision: InTunePrecision): Float = when (precision) {
    InTunePrecision.PRECISE -> InTuneDetector.DEFAULT_EXIT_CENTS
    InTunePrecision.RELAXED -> InTuneDetector.RELAXED_EXIT_CENTS
}

/** The most of the way to green a note gets before it is in tune. */
private const val TONE_NEAR_SHARE = 0.35f

/** Over how many cents outside the window the tone eases from amber. */
private const val TONE_EASE_CENTS = 5f

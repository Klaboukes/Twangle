package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.settings.InTunePrecision

/** An [InTuneDetector] with the window of [precision]: Precise is what everyone has (2 / 4 cents), Relaxed the choice (5 / 7). */
fun InTuneDetector.Companion.forPrecision(precision: InTunePrecision): InTuneDetector =
    InTuneDetector(InTuneDetector.enterCentsFor(precision), InTuneDetector.exitCentsFor(precision))

/** The enter margin of [precision]'s in-tune window, its edge: this near, a held note becomes in tune (2 or 5 cents). */
fun InTuneDetector.Companion.enterCentsFor(precision: InTunePrecision): Float = when (precision) {
    InTunePrecision.PRECISE -> InTuneDetector.DEFAULT_ENTER_CENTS
    InTunePrecision.RELAXED -> InTuneDetector.RELAXED_ENTER_CENTS
}

/** The exit margin of [precision]'s in-tune window: further off than this, a note is out of tune (4 or 7 cents). */
fun InTuneDetector.Companion.exitCentsFor(precision: InTunePrecision): Float = when (precision) {
    InTunePrecision.PRECISE -> InTuneDetector.DEFAULT_EXIT_CENTS
    InTunePrecision.RELAXED -> InTuneDetector.RELAXED_EXIT_CENTS
}

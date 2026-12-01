package io.github.klaboukes.twangle.wear

import androidx.annotation.StringRes
import io.github.klaboukes.twangle.core.dsp.music.Instrument
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings

/*
 * What the watch tunes (Phase 95): Any note, or one of the phone's instruments and preset tunings from `:core:dsp`
 * (`Instruments`; the player's own tunings stay on the phone, which the watch never talks to). Named in the watch's own
 * texts, the phone's words copied into `:wear` (`wear_instrument_*`, `wear_tuning_*`), as the phone's
 * `PickerNames.kt` names them.
 */

/** One row of the watch's list: Any note ([tuning] null), or a preset [tuning] of [instrument]. */
data class WatchTuningChoice(val instrument: Instrument?, val tuning: Tuning?)

object WatchTunings {
    /** The list, in the phone's order: Any note, then every instrument's presets, the guitar's first. */
    val choices: List<WatchTuningChoice> =
        listOf(WatchTuningChoice(null, null)) + Instruments.all.flatMap { instrument -> instrument.tunings.map { WatchTuningChoice(instrument, it) } }

    /** The instrument whose preset [tuning] is; null for Any note. */
    fun instrumentOf(tuning: Tuning?): Instrument? = tuning?.let { Instruments.ofTuning(it.id) }

    /**
     * What the chip says for [tuning], short enough for the bottom of a watch: the instrument's name for its standard
     * tuning ("Guitar", "Bass"), else the tuning's own name ("Drop D", "Low G"); the beads under it show the strings.
     * Null for Any note.
     */
    @StringRes
    fun chipNameRes(tuning: Tuning?): Int? {
        val instrument = instrumentOf(tuning) ?: return null
        return if (tuning == instrument.defaultTuning) instrumentNameRes(instrument.id) else tuningNameRes(tuning!!.id)
    }

    /** The string of the instrument [id]'s name, as the phone's `instrumentNameRes`. */
    @StringRes
    fun instrumentNameRes(id: String): Int = when (id) {
        Instruments.GUITAR.id -> R.string.wear_instrument_guitar
        Instruments.GUITAR_12.id -> R.string.wear_instrument_guitar_12
        Instruments.GUITAR_7.id -> R.string.wear_instrument_guitar_7
        Instruments.GUITAR_8.id -> R.string.wear_instrument_guitar_8
        Instruments.BASS_4.id -> R.string.wear_instrument_bass_4
        Instruments.BASS_5.id -> R.string.wear_instrument_bass_5
        Instruments.UKULELE.id -> R.string.wear_instrument_ukulele
        Instruments.VIOLIN.id -> R.string.wear_instrument_violin
        Instruments.VIOLA.id -> R.string.wear_instrument_viola
        Instruments.CELLO.id -> R.string.wear_instrument_cello
        Instruments.MANDOLIN.id -> R.string.wear_instrument_mandolin
        Instruments.BANJO_5.id -> R.string.wear_instrument_banjo_5
        else -> error("No name for the instrument $id")
    }

    /** The string of the preset tuning [id]'s name, as the phone's `tuningNameRes`: every standard is "Standard", the banjo's first "Open G". */
    @StringRes
    fun tuningNameRes(id: String): Int = when (id) {
        in standardTuningIds -> R.string.wear_tuning_standard
        Tunings.DROP_D.id -> R.string.wear_tuning_drop_d
        Tunings.HALF_STEP_DOWN.id -> R.string.wear_tuning_half_step_down
        Tunings.FULL_STEP_DOWN.id -> R.string.wear_tuning_full_step_down
        Tunings.DADGAD.id -> R.string.wear_tuning_dadgad
        Tunings.OPEN_G.id, "banjo_open_g" -> R.string.wear_tuning_open_g
        Tunings.OPEN_D.id -> R.string.wear_tuning_open_d
        Tunings.OPEN_E.id -> R.string.wear_tuning_open_e
        Tunings.OPEN_C.id -> R.string.wear_tuning_open_c
        "ukulele_low_g" -> R.string.wear_tuning_low_g
        "ukulele_baritone" -> R.string.wear_tuning_baritone
        "banjo_double_c" -> R.string.wear_tuning_double_c
        "banjo_double_d" -> R.string.wear_tuning_double_d
        else -> error("No name for the tuning $id")
    }

    /** Every instrument's first preset is its "Standard" tuning, but the banjo's, which players call open G (as on the phone). */
    private val standardTuningIds: Set<String> = (Instruments.all - Instruments.BANJO_5).mapTo(HashSet()) { it.defaultTuning.id }

    /** The letters of [tuning]'s strings in [notation], in its own spelling (E♭ in Half step down), as the phone writes them. */
    fun stringNames(tuning: Tuning, notation: Notation): List<String> = tuning.strings.map { notation.nameIn(tuning, it.pitchClass) }
}

/**
 * The strings of [tuning] (by index) that have been in tune since the tuner opened: their beads stay green. Kept with
 * the tuning they belong to, so a reading of another tuning's string never counts, and a new pick starts afresh.
 */
data class WatchTunedStrings(val tuning: Tuning? = null, val strings: Set<Int> = emptySet()) {

    /** These after [reading] while [now] is picked: its string added once it is in tune; afresh for another tuning. */
    fun after(reading: WatchTunerState, now: Tuning?): WatchTunedStrings {
        val kept = if (now == tuning) this else WatchTunedStrings(now)
        val string = (reading as? WatchTunerState.Detected)?.takeIf { it.inTune }?.string ?: return kept
        if (now == null || string !in 0 until now.stringCount || string in kept.strings) return kept
        return kept.copy(strings = kept.strings + string)
    }

    /** The tuned strings if [now] is still their tuning, else none. */
    fun of(now: Tuning?): Set<Int> = if (now == tuning) strings else emptySet()
}

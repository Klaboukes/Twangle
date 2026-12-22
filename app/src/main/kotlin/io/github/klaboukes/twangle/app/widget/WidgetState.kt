package io.github.klaboukes.twangle.app.widget

import io.github.klaboukes.twangle.core.designsystem.noteNameSpeech
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.ThemeMode
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.feature.tuner.components.instrumentNameRes
import io.github.klaboukes.twangle.feature.tuner.components.tuningName
import io.github.klaboukes.twangle.app.R as AppR
import io.github.klaboukes.twangle.feature.tuner.R as TunerR

/**
 * The part of the saved settings the home-screen widget shows: the tuner's mode, instrument and
 * tuning (a custom tuning by its own name, a lowered one by what it turns into, as the tuner names
 * it), and the theme and wallpaper colours it is drawn in, in Ink (2.0's one look) or the high-contrast look
 * ([highContrast], Phase 86: the player's choice, else the phone's contrast, as in the app). Settings changes that
 * leave this the same (A4, the meter's look, the metronome…) don't redraw the widget; a change of the phone's
 * contrast does, while the player hasn't set the switch (Phase 91).
 */
internal data class WidgetState(
    val chromatic: Boolean,
    val instrumentId: String,
    val tuning: Tuning,
    val customTuningName: String?,
    val theme: ThemeMode,
    val dynamicColor: Boolean,
    val highContrast: Boolean = false,
) {
    /** The widget's first line: the instrument ("Guitar", "Bass (4)") or, in chromatic mode, "Any note". */
    fun name(string: (Int, Array<out Any>) -> String): String =
        names(string)?.first ?: string(TunerR.string.tuner_any_note, emptyArray())

    /** The line under it: the tuning ("Standard", "Drop C", a custom one by its own name), none in chromatic mode. */
    fun tuningName(string: (Int, Array<out Any>) -> String): String? = names(string)?.second

    /**
     * Both in one line, for a tile too low for two: "Guitar · Standard", "Bass (4) · Drop D loose" or "Any note".
     * [string] looks up a string resource with its format arguments.
     */
    fun title(string: (Int, Array<out Any>) -> String): String =
        names(string)?.let { (instrument, tuning) -> string(AppR.string.widget_title, arrayOf(instrument, tuning)) }
            ?: string(TunerR.string.tuner_any_note, emptyArray())

    /** What TalkBack says for [title]: "Guitar, Standard" (as the tuner's picker chip), or "Any note". */
    fun spoken(string: (Int, Array<out Any>) -> String): String =
        names(string)?.let { (instrument, tuning) -> string(TunerR.string.tuner_spoken_picker, arrayOf(instrument, spokenSigns(tuning, string))) }
            ?: string(TunerR.string.tuner_any_note, emptyArray())

    /** The instrument's and the tuning's names, or null in chromatic mode. Unknown ids show as they are. */
    private fun names(string: (Int, Array<out Any>) -> String): Pair<String, String>? {
        if (chromatic) return null
        val instrument = instrumentNameRes(instrumentId)?.let { string(it, emptyArray()) } ?: instrumentId
        return instrument to tuningName(tuning, customTuningName, string)
    }

    /** [name] with its ♯ and ♭ in words for TalkBack ("Drop C sharp"), as the tuner says them. */
    private fun spokenSigns(name: String, string: (Int, Array<out Any>) -> String): String =
        if (name.none { it == '♯' || it == '♭' }) name else noteNameSpeech { string(it, emptyArray()) }.text(name)

    companion object {
        /** What the widget shows for [settings] on a phone that does or doesn't ask for high contrast, [phoneHighContrast]. */
        fun from(settings: AppSettings, phoneHighContrast: Boolean) = WidgetState(
            chromatic = settings.mode == TunerMode.CHROMATIC,
            instrumentId = settings.instrument.id,
            tuning = settings.tuning,
            customTuningName = settings.pickedCustomTuning?.name,
            theme = settings.theme,
            dynamicColor = settings.dynamicColor,
            highContrast = settings.highContrastOn(phoneHighContrast),
        )
    }
}

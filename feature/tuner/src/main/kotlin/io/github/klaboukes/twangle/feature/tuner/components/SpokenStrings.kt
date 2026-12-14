package io.github.klaboukes.twangle.feature.tuner.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.designsystem.StringOrdinals
import io.github.klaboukes.twangle.core.designsystem.rememberNoteNameSpeech
import io.github.klaboukes.twangle.core.designsystem.rememberStringOrdinals
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.speech.NoteNameSpeech
import io.github.klaboukes.twangle.feature.tuner.R

/**
 * How TalkBack names a tuning's strings: by note, "E 2" ([note]), and with the string's number as players count, the
 * thinnest the first ([numbered], "sixth string, E 2"; Phase 99), since a guitar has two E's and a player who can't see
 * the pegs has only the words. [ordinal] is the number alone ("sixth"), for the patterns that place it themselves.
 */
internal class SpokenStrings(
    private val speech: NoteNameSpeech,
    private val ordinals: StringOrdinals,
    private val notePattern: String,
    private val numberedPattern: String,
) {
    /** String [index] of [tuning] by its note as TalkBack says it, in [notation]: "E 2", "B flat 1". */
    fun note(tuning: Tuning, notation: Notation, index: Int): String {
        val note = tuning.strings[index]
        return notePattern.format(speech.name(notation.nameIn(tuning, note.pitchClass)), note.octave)
    }

    /** String [index] of [tuning]'s number as an ordinal word: "sixth" for a guitar's low E. */
    fun ordinal(tuning: Tuning, index: Int): String = ordinals.of(tuning, index)

    /** String [index] of [tuning] with its number, then its note: "sixth string, E 2". */
    fun numbered(tuning: Tuning, notation: Notation, index: Int): String =
        numberedPattern.format(ordinal(tuning, index), note(tuning, notation, index))
}

/** The [SpokenStrings] in the app's language. */
@Composable
internal fun rememberSpokenStrings(): SpokenStrings {
    val speech = rememberNoteNameSpeech()
    val ordinals = rememberStringOrdinals()
    val notePattern = stringResource(R.string.tuner_spoken_string)
    val numberedPattern = stringResource(R.string.tuner_spoken_numbered_string)
    return remember(speech, ordinals, notePattern, numberedPattern) { SpokenStrings(speech, ordinals, notePattern, numberedPattern) }
}

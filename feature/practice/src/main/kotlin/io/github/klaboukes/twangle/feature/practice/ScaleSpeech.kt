package io.github.klaboukes.twangle.feature.practice

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.designsystem.StringOrdinals
import io.github.klaboukes.twangle.core.designsystem.appLocale
import io.github.klaboukes.twangle.core.designsystem.rememberStringOrdinals
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.scale.FretNote
import io.github.klaboukes.twangle.core.dsp.scale.Scale
import io.github.klaboukes.twangle.core.dsp.scale.ScaleType
import io.github.klaboukes.twangle.core.dsp.speech.NoteNameSpeech
import java.util.Locale

/** The scale type's button label: "Major", "Minor", "Dorian", "Minor pentatonic" … */
@StringRes
internal fun scaleTypeLabel(type: ScaleType): Int = when (type) {
    ScaleType.MAJOR -> R.string.practice_scale_type_major
    ScaleType.NATURAL_MINOR -> R.string.practice_scale_type_minor
    ScaleType.MAJOR_PENTATONIC -> R.string.practice_scale_type_major_pentatonic
    ScaleType.MINOR_PENTATONIC -> R.string.practice_scale_type_minor_pentatonic
    ScaleType.BLUES -> R.string.practice_scale_type_blues
    ScaleType.MAJOR_BLUES -> R.string.practice_scale_type_major_blues
    ScaleType.DORIAN -> R.string.practice_scale_type_dorian
    ScaleType.PHRYGIAN -> R.string.practice_scale_type_phrygian
    ScaleType.PHRYGIAN_DOMINANT -> R.string.practice_scale_type_phrygian_dominant
    ScaleType.LYDIAN -> R.string.practice_scale_type_lydian
    ScaleType.MIXOLYDIAN -> R.string.practice_scale_type_mixolydian
    ScaleType.LOCRIAN -> R.string.practice_scale_type_locrian
    ScaleType.HARMONIC_MINOR -> R.string.practice_scale_type_harmonic_minor
    ScaleType.MELODIC_MINOR -> R.string.practice_scale_type_melodic_minor
}

/** The words for a scale on a root: "%1$s major", "%1$s minor pentatonic" … */
@StringRes
internal fun scaleWordsPattern(type: ScaleType): Int = when (type) {
    ScaleType.MAJOR -> R.string.practice_scale_major
    ScaleType.NATURAL_MINOR -> R.string.practice_scale_minor
    ScaleType.MAJOR_PENTATONIC -> R.string.practice_scale_major_pentatonic
    ScaleType.MINOR_PENTATONIC -> R.string.practice_scale_minor_pentatonic
    ScaleType.BLUES -> R.string.practice_scale_blues
    ScaleType.MAJOR_BLUES -> R.string.practice_scale_major_blues
    ScaleType.DORIAN -> R.string.practice_scale_dorian
    ScaleType.PHRYGIAN -> R.string.practice_scale_phrygian
    ScaleType.PHRYGIAN_DOMINANT -> R.string.practice_scale_phrygian_dominant
    ScaleType.LYDIAN -> R.string.practice_scale_lydian
    ScaleType.MIXOLYDIAN -> R.string.practice_scale_mixolydian
    ScaleType.LOCRIAN -> R.string.practice_scale_locrian
    ScaleType.HARMONIC_MINOR -> R.string.practice_scale_harmonic_minor
    ScaleType.MELODIC_MINOR -> R.string.practice_scale_melodic_minor
}

/**
 * [scale] in words, "A minor pentatonic", "D Dorian", "A minor" (the natural minor scale, as players
 * call it), the root as the scale writes it in the player's [notation]; the name button shows it; with [speech] as TalkBack says it ("B flat major", Dutch "bes majeur").
 */
@Composable
internal fun scaleWords(scale: Scale, notation: Notation, speech: NoteNameSpeech? = null): String {
    val root = scale.nameOf(scale.root, notation)
    return stringResource(scaleWordsPattern(scale.type), speech?.name(root) ?: root)
}

/** The patterns a scale on the neck is said with ([spokenScale]), from the app language's strings, and the [locale] their numbers are written in. */
internal class ScaleWords(
    val separator: String,
    val notes: String,
    val string: String,
    val open: String,
    val fret: String,
    val root: String,
    val locale: Locale,
    val colour: String,
    /** A short string ([Tuning.shortStrings]): "short %1$s string, %2$s", as the chord charts say it. */
    val shortString: String = string,
    /** The strings' numbers as words, "sixth" ([spokenStringWords]). */
    val ordinals: StringOrdinals = StringOrdinals(emptyList()),
)

@Composable
internal fun rememberScaleWords(): ScaleWords {
    val separator = stringResource(R.string.practice_spoken_separator)
    val notes = stringResource(R.string.practice_spoken_scale_notes)
    val string = stringResource(R.string.practice_spoken_numbered_string)
    val shortString = stringResource(R.string.practice_spoken_short_numbered_string)
    val ordinals = rememberStringOrdinals()
    val open = stringResource(R.string.practice_spoken_scale_open)
    val fret = stringResource(R.string.practice_spoken_scale_fret)
    val root = stringResource(R.string.practice_spoken_scale_root)
    val colour = stringResource(R.string.practice_spoken_scale_colour)
    val locale = appLocale()
    return remember(separator, notes, string, shortString, open, fret, root, colour, locale, ordinals) {
        ScaleWords(separator, notes, string, open, fret, root, locale, colour, shortString, ordinals)
    }
}

/**
 * A scale on the neck in words for TalkBack, in the pieces TalkBack stops at (Phase 99: until then one stop of about 60
 * items, which couldn't be read again from the middle): [name], the scale and its notes from the root ("A minor
 * pentatonic, notes A, C, D, E, G"), then [strings], one per string from the thickest, each string's notes from the nut
 * up ("sixth string, E 2, open E, fret 3 G, fret 5 A, root, …").
 */
internal class SpokenScale(val name: String, val strings: List<String>) {
    /** Every piece in order, as TalkBack reads them one after the other. */
    val pieces: List<String> get() = listOf(name) + strings

    fun joined(separator: String): String = pieces.joinToString(separator)
}

/**
 * A scale on the neck in words for TalkBack ([SpokenScale]): its notes from the root, then string by string from
 * the thickest, each string's notes from the nut up as the neck shows them, the root's places
 * marked, and the colour note's as the neck rings them ([Scale.colourNote]): "A minor pentatonic,
 * notes A, C, D, E, G" · "sixth string, E 2, open E, fret 3 G, fret 5 A, root, fret 8 C, …"; "… fret 7 B,
 * colour note" in D Dorian. Strings are named by their open note in [tuning] (its own spelling, as the chord
 * charts and the tuner's string buttons), notes as the scale writes them in [notation], both
 * through [sayNote] ("B♭" → "B flat"). [notes] are [scale]'s on [tuning], as the neck draws them.
 * A short string (the banjo's fifth) is the "short fifth string, G 4" ([spokenStringWords], the owner's pick A of
 * Phase 59), its open note first and then its frets counted on the neck, as the neck draws them: "short G 4
 * string, open G, root, fret 7 A, fret 9 B, …".
 */
internal fun scalePieces(
    scale: Scale,
    notes: List<FretNote>,
    tuning: Tuning,
    notation: Notation,
    scaleWords: String,
    words: ScaleWords,
    sayNote: (String) -> String,
): SpokenScale {
    fun format(pattern: String, vararg args: Any) = String.format(words.locale, pattern, *args)
    val name = format(words.notes, scaleWords, scale.notes.joinToString(words.separator) { sayNote(scale.nameOf(it, notation)) })
    val strings = (0 until tuning.stringCount).map { string ->
        val parts = ArrayList<String>()
        parts += spokenStringWords(tuning, string, notation, words.string, words.shortString, words.ordinals, words.locale, sayNote)
        for (note in notes) {
            if (note.string != string) continue
            val noteName = sayNote(scale.nameOf(note.note.pitchClass, notation))
            val place = if (note.fret == 0) format(words.open, noteName) else format(words.fret, note.fret, noteName)
            parts += when {
                note.isRoot -> format(words.root, place)
                note.note.pitchClass == scale.colourNote -> format(words.colour, place)
                else -> place
            }
        }
        parts.joinToString(words.separator)
    }
    return SpokenScale(name, strings)
}

/** The whole neck in words, every piece of [scalePieces] in order: "A minor pentatonic, notes A, C, D, E, G, sixth string, E 2, open E, …". */
internal fun spokenScale(
    scale: Scale,
    notes: List<FretNote>,
    tuning: Tuning,
    notation: Notation,
    scaleWords: String,
    words: ScaleWords,
    sayNote: (String) -> String,
): String = scalePieces(scale, notes, tuning, notation, scaleWords, words, sayNote).joined(words.separator)

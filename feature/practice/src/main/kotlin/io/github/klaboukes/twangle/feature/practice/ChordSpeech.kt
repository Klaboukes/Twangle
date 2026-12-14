package io.github.klaboukes.twangle.feature.practice

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.designsystem.StringOrdinals
import io.github.klaboukes.twangle.core.designsystem.appLocale
import io.github.klaboukes.twangle.core.designsystem.rememberStringOrdinals
import io.github.klaboukes.twangle.core.dsp.chord.Chord
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.chord.ChordShape
import io.github.klaboukes.twangle.core.dsp.chord.ChordSpelling
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.speech.NoteNameSpeech
import java.util.Locale

/** The words for [quality] with a root: "%1$s major", "%1$s minor" … (as the tuner's chord name). */
@StringRes
internal fun qualityWords(quality: ChordQuality): Int = when (quality) {
    ChordQuality.MAJOR -> R.string.practice_chord_major
    ChordQuality.MINOR -> R.string.practice_chord_minor
    ChordQuality.DOMINANT_SEVENTH -> R.string.practice_chord_seventh
    ChordQuality.MAJOR_SEVENTH -> R.string.practice_chord_major_seventh
    ChordQuality.MINOR_SEVENTH -> R.string.practice_chord_minor_seventh
    ChordQuality.SUS2 -> R.string.practice_chord_sus2
    ChordQuality.SUS4 -> R.string.practice_chord_sus4
    ChordQuality.SEVENTH_SUS4 -> R.string.practice_chord_seventh_sus4
    ChordQuality.SIXTH -> R.string.practice_chord_sixth
    ChordQuality.MINOR_SIXTH -> R.string.practice_chord_minor_sixth
    ChordQuality.ADD9 -> R.string.practice_chord_add9
    ChordQuality.NINTH -> R.string.practice_chord_ninth
    ChordQuality.DIMINISHED -> R.string.practice_chord_diminished
    ChordQuality.DIMINISHED_SEVENTH -> R.string.practice_chord_diminished_seventh
    ChordQuality.HALF_DIMINISHED -> R.string.practice_chord_half_diminished
    ChordQuality.AUGMENTED -> R.string.practice_chord_augmented
    ChordQuality.POWER_CHORD -> R.string.practice_chord_power_chord
    ChordQuality.SEVENTH_SHARP_NINE -> R.string.practice_chord_seventh_sharp_nine
    ChordQuality.MINOR_NINTH -> R.string.practice_chord_minor_ninth
    ChordQuality.MAJOR_NINTH -> R.string.practice_chord_major_ninth
}

/**
 * [chord] in words, "B♭ minor", the root in the player's [notation]; with [speech] as TalkBack says
 * it ("B flat minor", Dutch "bes mineur").
 */
@Composable
internal fun chordWords(chord: Chord, notation: Notation, speech: NoteNameSpeech? = null): String {
    val root = ChordSpelling.rootOf(chord, notation)
    return stringResource(qualityWords(chord.quality), speech?.name(root) ?: root)
}

/** [chord]'s symbol in the player's [notation]: "B♭m", "Sol7", "Hmaj7". */
internal fun chordSymbol(chord: Chord, notation: Notation): String =
    ChordSpelling.rootOf(chord, notation) + ChordSpelling.suffixOf(chord.quality)

/**
 * The patterns a chart is said with ([spokenChart]), from the app language's strings, and the
 * [locale] their numbers are written in.
 */
internal class ChartWords(
    val separator: String,
    val shape: String,
    val string: String,
    val muted: String,
    val open: String,
    val fret: String,
    val barre: String,
    val locale: Locale,
    /** A short string ([Tuning.shortStrings]): "short %1$s string, %2$s". */
    val shortString: String = string,
    /** The strings' numbers as words, "sixth" ([spokenStringWords]). */
    val ordinals: StringOrdinals = StringOrdinals(emptyList()),
)

@Composable
internal fun rememberChartWords(): ChartWords {
    val separator = stringResource(R.string.practice_spoken_separator)
    val shape = stringResource(R.string.practice_spoken_shape)
    val string = stringResource(R.string.practice_spoken_numbered_string)
    val shortString = stringResource(R.string.practice_spoken_short_numbered_string)
    val ordinals = rememberStringOrdinals()
    val muted = stringResource(R.string.practice_spoken_muted)
    val open = stringResource(R.string.practice_spoken_open)
    val fret = stringResource(R.string.practice_spoken_fret)
    val barre = stringResource(R.string.practice_spoken_barre)
    val locale = appLocale()
    return remember(separator, shape, string, shortString, muted, open, fret, barre, locale, ordinals) {
        ChartWords(separator, shape, string, muted, open, fret, barre, locale, shortString, ordinals)
    }
}

/**
 * A chord chart in words for TalkBack, in the pieces TalkBack stops at (Phase 99: until then one stop of about 45
 * words, read whole again at every chord Listen heard): [name], the chord and the shape's number ("C major, shape 1 of
 * 3"); [barre], said once before the strings when the shape has one ("barre, fret 3, finger 1, strings A 2 to E 4");
 * then [strings], one per string from the thickest, as the chart draws them from the left ("sixth string, E 2, not
 * played", "fifth string, A 2, fret 3, finger 3, C", "third string, G 3, open").
 */
internal class SpokenChart(val name: String, val barre: String?, val strings: List<String>) {
    /** Every piece in order, as TalkBack reads them one after the other. */
    val pieces: List<String> get() = listOfNotNull(name, barre) + strings

    fun joined(separator: String): String = pieces.joinToString(separator)
}

/**
 * A chord chart in words for TalkBack ([SpokenChart]), string by string from the thickest, as the chart draws them
 * from the left: "C major, shape 1 of 3" · "sixth string, E 2, not played" · "fifth string, A 2, fret 3, finger 3, C" ·
 * "fourth string, D 3, fret 2, finger 2, E" · "third string, G 3, open" · …. A barre is said once before the strings ("barre, fret 3, finger 1,
 * strings A 2 to E 4"). Strings are named by their open note in [tuning] (its own spelling, as the tuner's string
 * buttons), the notes sounded as the chart writes them under the strings, both through [sayNote] ("B♭" → "B flat").
 * [index] counts from 0. A short string (the banjo's fifth) is the "short fifth string, G 4" ([spokenStringWords], the owner's
 * pick A of Phase 59), its frets counted on the neck as the chart draws them ("fret 7").
 */
internal fun chartPieces(
    shape: ChordShape,
    index: Int,
    count: Int,
    tuning: Tuning,
    notation: Notation,
    chordWords: String,
    words: ChartWords,
    sayNote: (String) -> String,
): SpokenChart {
    fun format(pattern: String, vararg args: Any) = String.format(words.locale, pattern, *args)
    fun stringNote(string: Int): String = spokenStringName(tuning, string, notation, sayNote)
    val name = format(words.shape, chordWords, index + 1, count)
    val barre = shape.barre?.let { format(words.barre, it.finger, it.fret, stringNote(it.firstString), stringNote(it.lastString)) }
    val notes = shape.notesIn(tuning)
    val strings = (0 until shape.stringCount).map { string ->
        val stringName = spokenStringWords(tuning, string, notation, words.string, words.shortString, words.ordinals, words.locale, sayNote)
        val note = notes[string]
        when {
            note == null -> format(words.muted, stringName)
            shape.isOpen(string) -> format(words.open, stringName)
            else -> format(
                words.fret,
                stringName,
                shape.frets[string],
                shape.fingers[string],
                sayNote(ChordSpelling.nameOf(note.pitchClass, shape.chord, notation)),
            )
        }
    }
    return SpokenChart(name, barre, strings)
}

/** The whole chart in words, every piece of [chartPieces] in order: "C major, shape 1 of 3, sixth string, E 2, not played, …". */
internal fun spokenChart(
    shape: ChordShape,
    index: Int,
    count: Int,
    tuning: Tuning,
    notation: Notation,
    chordWords: String,
    words: ChartWords,
    sayNote: (String) -> String,
): String = chartPieces(shape, index, count, tuning, notation, chordWords, words, sayNote).joined(words.separator)

/**
 * String [string] of [tuning] by its open note as TalkBack says it, "E 2" ("B flat 1"): its name in
 * the tuning's own spelling (as the tuner's string buttons) through [sayNote], then its octave.
 */
internal fun spokenStringName(tuning: Tuning, string: Int, notation: Notation, sayNote: (String) -> String): String {
    val open = tuning.strings[string]
    return sayNote(notation.nameIn(tuning, open.pitchClass)) + " " + open.octave
}

/**
 * String [string] of [tuning] as TalkBack names it in a chart or on the neck: [stringPattern] ("%1$s string, %2$s",
 * "sixth string, E 2") with its number as players count, the thinnest the first ([ordinals], Phase 99: a guitar has two
 * E's), and its open note ([spokenStringName]); for a short string ([Tuning.shortStrings], the banjo's fifth, which
 * starts at the 5th fret) [shortPattern] ("short %1$s string, %2$s", "short fifth string, G 4"; "short" the owner's pick
 * A of Phase 59), so a TalkBack user hears what the picture shows. Numbers in [locale].
 */
internal fun spokenStringWords(
    tuning: Tuning,
    string: Int,
    notation: Notation,
    stringPattern: String,
    shortPattern: String,
    ordinals: StringOrdinals,
    locale: Locale,
    sayNote: (String) -> String,
): String = String.format(
    locale,
    if (string in tuning.shortStrings) shortPattern else stringPattern,
    ordinals.of(tuning, string),
    spokenStringName(tuning, string, notation, sayNote),
)

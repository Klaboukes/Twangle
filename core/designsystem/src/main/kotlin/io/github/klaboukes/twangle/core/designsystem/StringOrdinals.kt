package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.dsp.music.Tuning

/**
 * A string's number as an ordinal word for TalkBack (Phase 99), "sixth" as in "sixth string, E 2": a guitar has two E's,
 * and a player who can't see the pegs' places can't tell them apart by the note alone. Counted as players do, the
 * thinnest string the first ([Tuning.stringNumber]). [words] are the numbers 1 up as the app language says them; a
 * number past them (no instrument has more than 8 strings) is said as a figure.
 */
class StringOrdinals(private val words: List<String>) {
    /** The ordinal word for string number [number] (1 the thinnest). */
    fun of(number: Int): String = words.getOrNull(number - 1) ?: number.toString()

    /** The ordinal word for string [stringIndex] of [tuning] (in the tuning's order, 0 the thickest). */
    fun of(tuning: Tuning, stringIndex: Int): String = of(tuning.stringNumber(stringIndex))
}

/** The [StringOrdinals] in the app's language. */
@Composable
fun rememberStringOrdinals(): StringOrdinals {
    val words = ORDINALS.map { stringResource(it) }
    return remember(words) { StringOrdinals(words) }
}

private val ORDINALS = listOf(
    R.string.spoken_string_ordinal_1,
    R.string.spoken_string_ordinal_2,
    R.string.spoken_string_ordinal_3,
    R.string.spoken_string_ordinal_4,
    R.string.spoken_string_ordinal_5,
    R.string.spoken_string_ordinal_6,
    R.string.spoken_string_ordinal_7,
    R.string.spoken_string_ordinal_8,
)

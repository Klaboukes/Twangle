package io.github.klaboukes.twangle.core.dsp.speech

/**
 * How letter names are said: the sign as a word ("C sharp", "Do dièse"), or as one word the Dutch,
 * German, Swedish or Hungarian way ("cis", "Cis", "ciss", "Cisz"). Set per language with the
 * `spoken_letter_names` resource ("words", "dutch", "german", "swedish" or "hungarian"; the watch's
 * `wear_spoken_letter_names`).
 */
enum class LetterNames { WORDS, DUTCH, GERMAN, SWEDISH, HUNGARIAN }

/**
 * How a screen reader says note names. Every TalkBack text that names a note goes through here, so
 * the signs are never read as "sharp sign" or skipped.
 *
 * - A ♯ or ♭ becomes a word: [sharpWord] / [flatWord] are patterns such as "%1$s sharp", giving
 *   "C sharp", "Sol flat".
 * - With [LetterNames.DUTCH], letter names are said the way Dutch musicians say them: sharps take
 *   -is (cis, dis, eis, fis, gis, ais, bis), flats take -es (ces, des, fes, ges, bes) except es (E♭)
 *   and as (A♭), and naturals are plain c, d, e … with b, not h.
 * - With [LetterNames.GERMAN], the German way: Cis, Dis … Ais, His; Des, Es, Ges, As, and B for B♭;
 *   naturals as written, so the German notation's H is said "H" (B in letters picked from Settings
 *   stays "B", as on screen: speech never changes what a name says, only how).
 * - With [LetterNames.SWEDISH], the Dutch way with the s doubled, as Swedish spells it: ciss, fiss,
 *   aiss; dess, ess, ass, bess. A Swedish voice reads the one-s Dutch forms with a long vowel, and
 *   "fis", "as" and "dis" are Swedish words.
 * - With [LetterNames.HUNGARIAN], the German way spelt as Hungarian writes it, -s becoming -sz:
 *   Cisz, Disz … Aisz, Hisz; Desz, Esz, Gesz, Asz, and B for B♭. A Hungarian voice reads the German
 *   "Cis" as "tsish", since a Hungarian s is said sh.
 * - Solfège has no such forms, so "Sol♯" still uses the pattern ("Sol kruis"). [solfege] holds
 *   the seven syllables Do … Si as this language says them (French "Ré", Portuguese "Dó", "Fá",
 *   "Lá"), so the screen reader pronounces them as players do.
 *
 * The octave is said as the number on screen ("cis 4"), in every language.
 */
class NoteNameSpeech(
    private val sharpWord: String,
    private val flatWord: String,
    private val letters: LetterNames = LetterNames.WORDS,
    solfege: List<String> = SOLFEGE,
) {
    private val solfege: List<String> = solfege.takeIf { it.size == SOLFEGE.size } ?: SOLFEGE

    /** One note name, without octave, as spoken: "C♯" → "C sharp", "cis" or "Cis"; "E" → "E" or "e". */
    fun name(name: String): String {
        val sign = name.lastOrNull()?.takeIf { it == SHARP || it == FLAT }
        val base = if (sign != null) name.dropLast(1) else name
        if (base.length == 1 && base[0] in LETTERS) {
            when (letters) {
                LetterNames.DUTCH -> return dutchLetterName(base[0], sign)
                LetterNames.GERMAN -> return germanLetterName(base[0], sign)
                LetterNames.SWEDISH -> return swedishLetterName(base[0], sign)
                LetterNames.HUNGARIAN -> return hungarianLetterName(base[0], sign)
                LetterNames.WORDS -> Unit
            }
        }
        val said = SOLFEGE.indexOf(base).let { if (it >= 0) solfege[it] else base }
        return when (sign) {
            SHARP -> sharpWord.format(said)
            FLAT -> flatWord.format(said)
            else -> said
        }
    }

    /**
     * One note name as the whole of a control's spoken name (Chords' and Scales' roots, "C", "B flat"): as [name], but a
     * name that comes out as one capital letter is given in lower case. TalkBack says a text of one capital letter as
     * "capital C" (TalkBack 17.2, heard on the Galaxy S26, 2026-12-14: "Selected. capital C. Radio button"); a voice
     * says the lower-case letter the same way. Only a name alone: inside a longer text ("C major") no screen reader
     * spells it.
     */
    fun alone(name: String): String = name(name).let { said ->
        if (said.length == 1 && said[0].isUpperCase()) said.lowercase() else said
    }

    /**
     * [text] with every note name in it spoken, e.g. "Sharps: C, C♯, D …" → "Sharps: C, C sharp,
     * D …" or, in Dutch, "Kruisen: C, C♯, D …" → "Kruisen: c, cis, d …". A note name is a single
     * capital A to H or a solfège syllable with a sign, on its own; other words stay (a bare "La"
     * may be a word of the text).
     */
    fun text(text: String): String = NOTE_IN_TEXT.replace(text) { match ->
        val (base, sign) = match.destructured
        val isLetter = base.length == 1 && base[0] in LETTERS
        if (isLetter || (base in SOLFEGE && sign.isNotEmpty())) name(match.value) else match.value
    }

    private companion object {
        const val SHARP = '♯'
        const val FLAT = '♭'

        /** The letter names, H included for the German notation. */
        const val LETTERS = "ABCDEFGH"

        /** The syllables as the app writes them, Do (C) to Si (B). */
        val SOLFEGE = listOf("Do", "Re", "Mi", "Fa", "Sol", "La", "Si")

        /** A whole word, optionally followed by one sign. */
        val NOTE_IN_TEXT = Regex("""(?<![\p{L}♯♭])(\p{L}+)([♯♭]?)""")
    }
}

/**
 * A letter name the Dutch way (see [NoteNameSpeech]): "cis", "des", "es", "as", "bes", or the plain
 * lower-case letter for a natural.
 */
internal fun dutchLetterName(letter: Char, sign: Char?): String {
    val base = letter.lowercaseChar()
    return when (sign) {
        '♯' -> "${base}is"
        // E♭ and A♭ drop the e: "es", "as" (not "ees", "aes").
        '♭' -> if (base == 'e' || base == 'a') "${base}s" else "${base}es"
        else -> base.toString()
    }
}

/**
 * A letter name the Swedish way (see [NoteNameSpeech]): "ciss", "dess", "ess", "ass", "bess", or the
 * plain lower-case letter for a natural.
 */
internal fun swedishLetterName(letter: Char, sign: Char?): String {
    val base = letter.lowercaseChar()
    return when (sign) {
        '♯' -> "${base}iss"
        // E♭ and A♭ drop the e: "ess", "ass".
        '♭' -> if (base == 'e' || base == 'a') "${base}ss" else "${base}ess"
        else -> base.toString()
    }
}

/**
 * A letter name the German way (see [NoteNameSpeech]): "Cis", "Des", "Es", "As", "B" for B♭ and
 * "His" for B♯, or the letter as written for a natural.
 */
internal fun germanLetterName(letter: Char, sign: Char?): String = when (sign) {
    // B♯ in English letters is the German H♯.
    '♯' -> if (letter == 'B') "His" else "${letter}is"
    '♭' -> when (letter) {
        // E♭ and A♭ drop the e; B♭ is the German B.
        'E', 'A' -> "${letter}s"
        'B', 'H' -> "B"
        else -> "${letter}es"
    }
    else -> letter.toString()
}

/**
 * A letter name the Hungarian way (see [NoteNameSpeech]): the German name with its -s written -sz,
 * "Cisz", "Desz", "Esz", "Asz", "Hisz", "B" for B♭, or the letter as written for a natural.
 */
internal fun hungarianLetterName(letter: Char, sign: Char?): String {
    val german = germanLetterName(letter, sign)
    return if (sign != null && german.endsWith('s')) german + "z" else german
}

/**
 * The [NoteNameSpeech] for a language from its resource values (the phone's `spoken_*` in
 * `:core:designsystem`, the watch's `wear_spoken_*`): [sharp] and [flat] the patterns, [letters] one
 * of "words", "dutch", "german", "swedish" or "hungarian", [solfege] the seven syllables separated by spaces.
 */
fun noteNameSpeech(sharp: String, flat: String, letters: String, solfege: String): NoteNameSpeech {
    val style = when (letters) {
        "dutch" -> LetterNames.DUTCH
        "german" -> LetterNames.GERMAN
        "swedish" -> LetterNames.SWEDISH
        "hungarian" -> LetterNames.HUNGARIAN
        else -> LetterNames.WORDS
    }
    return NoteNameSpeech(sharp, flat, style, solfege.split(' '))
}

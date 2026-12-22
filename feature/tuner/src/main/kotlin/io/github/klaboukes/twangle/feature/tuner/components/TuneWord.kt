package io.github.klaboukes.twangle.feature.tuner.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.klaboukes.twangle.core.designsystem.InTuneMark
import io.github.klaboukes.twangle.core.designsystem.NumberFont
import io.github.klaboukes.twangle.core.designsystem.PacedSpeech
import io.github.klaboukes.twangle.core.designsystem.SCREEN_TINT_SHARE
import io.github.klaboukes.twangle.core.designsystem.musicText
import io.github.klaboukes.twangle.core.designsystem.pacedSpeech
import io.github.klaboukes.twangle.core.designsystem.rememberNoteNameSpeech
import io.github.klaboukes.twangle.core.designsystem.rememberPacedSpeech
import io.github.klaboukes.twangle.core.designsystem.styleTokens
import io.github.klaboukes.twangle.core.designsystem.tintedBackground
import io.github.klaboukes.twangle.core.dsp.speech.FarOffSteps
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingKey
import io.github.klaboukes.twangle.core.dsp.speech.SpokenSide
import io.github.klaboukes.twangle.feature.tuner.R
import io.github.klaboukes.twangle.feature.tuner.ReceptionTip
import io.github.klaboukes.twangle.feature.tuner.TuneWord
import io.github.klaboukes.twangle.feature.tuner.TunerHint
import io.github.klaboukes.twangle.feature.tuner.TunerTestTags
import io.github.klaboukes.twangle.feature.tuner.tuneWordFor
import io.github.klaboukes.twangle.feature.tuner.tunerHintFor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A heard note as the word says it ([TuneWordLine]): its name and octave (spoken, "E 2"; the ruler shows it), its
 * cents and whether the tuner holds it in tune. (Until Phase 71's last step the big note and the hertz showed it too.)
 */
data class NoteReadout(
    val noteName: String,
    val octave: Int,
    val cents: Float,
    val inTune: Boolean = false,
    /** The tuner's cue, held steady by the tuner; by default the plain one for [cents]. */
    val hint: TunerHint? = tunerHintFor(cents, inTune),
    /** In tune for a second ([TunerUiState.Detected.stayedInTune]): only then is "In tune" said. */
    val stayedInTune: Boolean = inTune,
)

/**
 * Whether a screen reader may say [readout] with its [word] now (the owner's guitar check, 2026-12-15). Not yet: "In
 * tune" before the string has stayed there, as a peg turned past the note shows it for a moment; nor a direction the
 * cents no longer agree with ("Tighten, 2 cents sharp"), since the word is held steady while the number runs on.
 *
 * With the [soundGuide] on no direction at all (the owner, the same day: "you now get 2 feedbacks in different ways",
 * and the voice and the sounds together left the microphone no room): the sounds say which way and how close. The voice
 * keeps what they can't say: which string, in tune and how many are, and a string [farOff] its half steps, where the
 * sounds are all alike.
 */
internal fun mayBeSaid(readout: NoteReadout, word: TuneWord, soundGuide: Boolean = false, farOff: Int = 0): Boolean = when (word) {
    TuneWord.TIGHTEN, TuneWord.TOO_LOW, TuneWord.LOOSEN, TuneWord.TOO_HIGH -> (!soundGuide || farOff != 0) && agrees(readout, word)
    TuneWord.IN_TUNE -> readout.stayedInTune
    TuneWord.PLAY -> true
}

private fun agrees(readout: NoteReadout, word: TuneWord): Boolean = when (word) {
    TuneWord.TIGHTEN, TuneWord.TOO_LOW -> readout.cents.roundToInt() < 0
    else -> readout.cents.roundToInt() > 0
}

/**
 * The word under the lens (2.0, Phase 71; docs/architecture/v2-plan.md, *The lens*): one word that says what to do
 * ([TuneWord], [tuneWordFor]: Tighten · Loosen · In tune, Too low · Too high in Any note, [chromatic]) for the
 * [readout] heard (null: none), and under it, small, the cents ("12 cents flat"; in tune only how many, "2 cents",
 * since the word already says in tune). While nothing is heard it says [quiet] ("Play a string", "Play the A2
 * string", "Playing D3") in a quieter face, the line under it empty. The tuner's [hint] is already held steady
 * ([SteadyHint], so the word never flickers); while a heard note's hint hasn't settled the word stays what it was.
 *
 * Its colour is the reading's [tone] (the [LiveTone] the lens and the screen's tint share: amber far off easing toward
 * green, green in tune; at rest nearly the ink, [REST_WORD_INK], not the muted colour, which read too faint on a
 * dimmed screen, the owner's review of 2026-11-03), read while drawing, so a reading recolours it without recomposing; on a
 * light background it is taken a little toward the ink, as much as the amber needs to read ([wordInkShare]). A
 * [tip] about the sound ("Play a bit louder") takes the small line's place, in the accent colour, taken toward the ink
 * as far as it needs to read on the tinted screen; without a note,
 * [quietSmall] goes there too, in the cents' colour (the strum check's "Pluck the pale ones on their own"). With [quietInTune]
 * (every string ticked off, the string tick-off's "All strings in tune. Play.") the [quiet] text is in the in-tune colour,
 * taken toward the ink as the word is.
 *
 * For TalkBack it is the tuner's one speaking item (the lens and the ruler are silent): a polite live region that
 * says "Tighten, E 2, 12 cents flat", "In tune, E 2", "Too high, A 3, 8 cents sharp" (what to do first, Phase 94;
 * the [tip] in the word's place, the trail's [motion] last: "Tighten, …, wavering"; in tune, [progress], how many strings
 * are done: "In tune, A 2. 4 of 6 tuned", Phase 98), shorter for the note said last
 * ("Tighten, 12 cents", "In tune": [shortSpokenReading]), or [spokenQuiet] without a note, paced by [speech] so it
 * doesn't talk over itself (pass the screen's one [PacedSpeech]): a reading once its note has settled, then again
 * only for in tune, Tighten ↔ Loosen or another note, never while only its cents move ([spokenReadingKey]); far off its
 * string in half steps, "Tighten, D 3, about 7 half steps flat", said again each half step at most every 2 s ([farOffText],
 * Phase 99). Each line keeps its height whatever it says, and
 * keeps to one line, set smaller where it doesn't fit, so nothing under it moves. [compact] sets both smaller.
 * [start] sets both lines at the start, not centred (the wide layout's word in its bottom start corner, Phase 73).
 *
 * With [centsBig] (Settings' *Under the meter: Cents*, Phase 78) a direction's word gives its place to the signed cents
 * ([signedCentsText], "−12", "+8"), in the same tone and size, and the small line under it stays empty (a tip still
 * takes it); "In tune" and the quiet text read as with the words, and TalkBack still says the direction.
 *
 * While [hushed] the line still says what it shows to TalkBack's finger, but announces no change: a reference tone
 * sounds, and "Playing D 3" spoken over its pluck covered the part to hear (2026-12-12).
 *
 * [voice] (the spoken guide, Phase 98: Twangle's own voice for players without TalkBack) gets each text as the live
 * region announces it, and nothing while [hushed]: it says what TalkBack would, paced the same.
 *
 * [spokenQuietStandsFor], when given, is the shorter text [spokenQuiet] counts as having said too (Phase 99: the tuner's
 * first words under a screen reader, how its helpers work and then the hint, stand for the hint alone).
 * [soundGuide]: the sound guide is on and says which way and how close, so the voice leaves the direction to it.
 * [stated]: what it says with nothing heard is there for TalkBack's focus and not announced (the tuner opening);
 * [spokenModifier] is put on the layer that speaks. [spokenQuietPrompt]: [spokenQuiet] is said as soon as it comes ("Next: fifth string, A 2", after the tuner's pause).
 */
@Composable
fun TuneWordLine(
    readout: NoteReadout?,
    hint: TunerHint?,
    chromatic: Boolean,
    quiet: String,
    modifier: Modifier = Modifier,
    spokenQuiet: String = quiet,
    spokenQuietStandsFor: String? = null,
    spokenQuietPrompt: Boolean = false,
    quietSmall: String? = null,
    tip: ReceptionTip? = null,
    motion: String? = null,
    progress: String? = null,
    tone: LiveTone? = null,
    quietInTune: Boolean = false,
    compact: Boolean = false,
    start: Boolean = false,
    centsBig: Boolean = false,
    hushed: Boolean = false,
    speech: PacedSpeech = rememberPacedSpeech(),
    voice: ((String) -> Unit)? = null,
    stated: Boolean = false,
    soundGuide: Boolean = false,
    spokenModifier: Modifier = Modifier,
) {
    val held = remember { HeldWord() }
    val textAlign = if (start) TextAlign.Start else TextAlign.Center
    val word = tuneWordFor(heard = readout != null, hint = hint, chromatic = chromatic, previous = held.word)
    // While a heard note's word hasn't settled, "Play a string" stays as it was said, not an empty line.
    val quietShown = if (readout == null) quiet else held.quiet
    val quietInTuneShown = if (readout == null) quietInTune else held.quietInTune
    // A reading far off its string is said in half steps, the count held steady per string (Phase 99).
    val noteKey = readout?.let { "${it.noteName}${it.octave}" }
    val farOff = if (readout == null || readout.inTune) 0 else FarOffSteps.of(readout.cents, if (noteKey == held.farOffNote) held.farOff else 0)
    SideEffect {
        held.word = word
        held.farOff = farOff
        held.farOffNote = noteKey
        if (readout == null) {
            held.quiet = quiet
            held.quietInTune = quietInTune
        }
    }
    val directionText = if (word.isDirection) stringResource(word.label) else null
    // With the cents big a direction shows them in the word's place; only while a note is heard (a held word has one).
    val centsInPlace = centsBig && directionText != null && readout != null
    val wordText = when {
        word == TuneWord.PLAY -> quietShown
        word == TuneWord.IN_TUNE -> inTuneLabel()
        centsInPlace -> signedCentsText(readout!!.cents)
        else -> directionText!!
    }
    val tipText = tip?.let { stringResource(it.label) }
    val small = when {
        tipText != null -> tipText
        readout == null -> quietSmall.orEmpty()
        readout.inTune -> centsAmountText(readout.cents)
        centsInPlace -> ""
        else -> centsText(readout.cents)
    }
    // How many strings are done (Phase 98) comes last, a sentence of its own: the voice takes a breath between "In tune"
    // and the count (the owner, 2026-12-15).
    @Composable
    fun withProgress(reading: String): String = if (progress == null) reading else stringResource(R.string.tuner_spoken_then, reading, progress)
    val after = listOfNotNull(motion, progress).takeIf { it.isNotEmpty() }?.joinToString("/")
    // A reading that says what to do leaves the tip about the sound to the screen: said in the word's place it took the
    // one thing a blind player tunes by, and set TalkBack talking over the string again (2026-12-15).
    val spokenTip = tipText.takeIf { directionText == null && word != TuneWord.IN_TUNE }
    val spoken = pacedSpeech(
        text = if (readout != null) withProgress(spokenReading(readout, directionText, spokenTip, motion, farOff)) else tipText ?: spokenQuiet,
        key = readout?.let { spokenReadingKey(it, word, spokenTip, after, farOff) },
        speech = speech,
        hold = readout != null && !mayBeSaid(readout, word, soundGuide, farOff),
        short = if (readout != null && spokenTip == null) shortSpokenReading(readout, directionText, motion, farOff)?.let { withProgress(it) } else null,
        voice = voice.takeIf { !hushed },
        standsFor = spokenQuietStandsFor.takeIf { readout == null && tipText == null },
        stated = stated,
        prompt = spokenQuietPrompt && readout == null && tipText == null,
    )
    val colors = MaterialTheme.colorScheme
    val tokens = MaterialTheme.styleTokens
    val ink = colors.onBackground
    val background = colors.background
    val inkShare = remember(tokens.farOff, tokens.inTune, ink, background) { wordInkShare(tokens.farOff, tokens.inTune, ink, background) }
    val muted = colors.onSurfaceVariant
    // The cents under the word, readable on the tinted screen too.
    val quietInk = remember(muted, ink, background, tokens.farOff, tokens.inTune) {
        mixColour(muted, ink, mutedInkShare(muted, ink, background, tokens.farOff, tokens.inTune))
    }
    val accent = colors.primary
    val tipInk = remember(accent, ink, background, tokens.farOff, tokens.inTune) {
        mixColour(accent, ink, mutedInkShare(accent, ink, background, tokens.farOff, tokens.inTune))
    }
    val green = tokens.inTune
    val allInTune = word == TuneWord.PLAY && quietInTuneShown
    // The high-contrast look (Phase 86): the word in the ink, never a tone, and in tune also marked (InTuneMark).
    val highContrast = tokens.highContrast
    val marked = highContrast && (word == TuneWord.IN_TUNE || allInTune)
    // "Play a string" in nearly the ink: the reading's tone comes in over it as a note does.
    val restWord = mixColour(muted, ink, REST_WORD_INK)
    val wordColour = remember(tone, ink, inkShare, restWord, green, allInTune, highContrast) {
        when {
            highContrast -> ColorProducer { ink }
            allInTune -> ColorProducer { mixColour(green, ink, inkShare) }
            tone == null -> ColorProducer { restWord }
            else -> ColorProducer { mixColour(mixColour(restWord, tone.heard, tone.presence), ink, inkShare) }
        }
    }
    val big = if (compact) COMPACT_WORD_SIZE else WORD_SIZE
    val wordStyle = MaterialTheme.typography.headlineSmall.copy(
        fontSize = big,
        lineHeight = WORD_LINE_HEIGHT,
        fontWeight = if (highContrast) FontWeight.ExtraBold else FontWeight.Bold,
        textAlign = textAlign,
    )
    val quietStyle = wordStyle.copy(fontSize = if (compact) COMPACT_QUIET_SIZE else QUIET_SIZE, fontWeight = FontWeight.SemiBold)
    // The big cents in the numbers' face, so their width doesn't jump as they change.
    val shownStyle = when {
        word == TuneWord.PLAY -> quietStyle
        centsInPlace -> wordStyle.copy(fontFamily = NumberFont)
        else -> wordStyle
    }
    val smallStyle = MaterialTheme.typography.bodyMedium.let { if (tipText == null && readout != null) it.copy(fontFamily = NumberFont) else it }
    // The slots' height in the screen's script: "In tune" is always in it, and the same whatever is shown.
    val lineSample = inTuneLabel()
    val wordLine = rememberLineHeight(wordStyle, lineSample)
    val smallLine = rememberLineHeight(MaterialTheme.typography.bodyMedium, lineSample)
    val density = LocalDensity.current
    // The texts are hidden from TalkBack; this layer under them speaks for both, so nothing changing inside can
    // make TalkBack read it again early. It carries the line's test tag itself, and the box round it has no
    // semantics of its own: a tagged box round the layer was a second node of the same size with nothing to say,
    // and TalkBack landed on it, swiping back from the Settings gear, as "Unlabeled" (Phase 94). Before the first
    // words are passed on it is hidden, so it is never a stop with nothing to say either.
    // The line fills the width it is given, so the layer's bounds never change with what the line shows: Android
    // reports a live region's new bounds as a change, and TalkBack read it again. On the Galaxy S26 (Android 17,
    // 2026-12-12) "Play a string" was said again the moment a pluck turned the word into "Tighten", before the
    // reading's own words were due, and the tuner, deaf while TalkBack spoke, never got to the reading. Every layout
    // centres the line or sets it at its start, so it shows where it did.
    Box(
        modifier.fillMaxWidth(),
        contentAlignment = if (start) Alignment.CenterStart else Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .testTag(TunerTestTags.WORD)
                .then(spokenModifier)
                .semantics {
                    if (spoken.isEmpty()) {
                        hideFromAccessibility()
                    } else {
                        contentDescription = spoken
                        // Not for "Play a string" said again after a pluck dies away (PacedSpeech.announced), nor
                        // while [hushed] (a reference tone sounds: its start is the part to hear).
                        if (speech.announced && !hushed) liveRegion = LiveRegionMode.Polite
                    }
                },
        )
        Column(
            horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(WORD_SPACING),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (marked) {
                    val markSize = with(density) { (shownStyle.fontSize * IN_TUNE_MARK_SIZE).toDp() }
                    InTuneMark(Modifier.padding(end = IN_TUNE_MARK_GAP).size(markSize).testTag(TunerTestTags.IN_TUNE_MARK))
                }
                BasicText(
                    text = musicText(wordText),
                    style = shownStyle,
                    color = wordColour,
                    maxLines = 1,
                    // Never wrapped, so the auto-size sees a word too wide (Ear training's AnswerButton in IntervalsPart.kt says why).
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = with(density) { WORD_MIN_SIZE.toSp() },
                        maxFontSize = shownStyle.fontSize,
                        stepSize = 1.sp,
                    ),
                    modifier = Modifier
                        .keepLineHeight(wordLine)
                        .testTag(TunerTestTags.WORD_TEXT)
                        .semantics { hideFromAccessibility() },
                )
            }
            Text(
                text = small,
                style = smallStyle,
                color = if (tipText != null) tipInk else if (highContrast) ink else quietInk,
                textAlign = textAlign,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = with(density) { SMALL_MIN_SIZE.toSp() },
                    maxFontSize = smallStyle.fontSize,
                    stepSize = 1.sp,
                ),
                modifier = Modifier
                    .keepLineHeight(smallLine)
                    .testTag(TunerTestTags.WORD_CENTS)
                    .semantics { hideFromAccessibility() },
            )
        }
    }
}

/** The word and the quiet text last shown, so a heard note's word that hasn't settled keeps them (not state: nothing redraws for it). */
private class HeldWord {
    var word: TuneWord? = null

    /** The half steps the last reading was said as ([FarOffSteps]), for the note [farOffNote]. */
    var farOff: Int = 0
    var farOffNote: String? = null
    var quiet: String = ""
    var quietInTune: Boolean = false
}

/**
 * How far the word's colour is taken toward the [ink] so every tone it can have (the amber [farOff] eased toward the
 * [green]) reads at the app's text contrast (WCAG AA, [WORD_CONTRAST]) on [background] tinted toward that same tone
 * as far as the screen's tint goes ([SCREEN_TINT_SHARE]): 0 on a dark background, where the tones are bright
 * already; on a light one the least share, in steps of [INK_STEP], that is enough for the lightest (the amber).
 * The same share is taken of every tone, so the word keeps its hue as it changes.
 */
internal fun wordInkShare(farOff: Color, green: Color, ink: Color, background: Color): Float {
    var most = 0f
    for (step in 0..TONE_STEPS) {
        val tone = mixColour(farOff, green, step.toFloat() / TONE_STEPS)
        most = maxOf(most, inkShareToRead(tone, ink, tintedBackground(background, tone, 1f)))
    }
    return most
}

/**
 * How far a quiet line's [muted] colour (the cents under the word, or a tip's accent) is taken toward the [ink] so it
 * still reads on [background] at the screen's strongest tint toward any tone from [farOff] to [green] (on a light background
 * 14 % of the green brings the muted colour to 3.9 : 1); 0 where it reads already.
 */
internal fun mutedInkShare(muted: Color, ink: Color, background: Color, farOff: Color, green: Color): Float {
    var most = 0f
    for (step in 0..TONE_STEPS) {
        val tone = mixColour(farOff, green, step.toFloat() / TONE_STEPS)
        most = maxOf(most, inkShareToRead(muted, ink, tintedBackground(background, tone, 1f)))
    }
    return most
}

/** The least share of the way from [text] to [ink], in steps of [INK_STEP], that reads at [WORD_CONTRAST] on [behind]. */
private fun inkShareToRead(text: Color, ink: Color, behind: Color): Float {
    var share = 0f
    while (share < 1f && contrast(mixColour(text, ink, share), behind) < WORD_CONTRAST) share += INK_STEP
    return share.coerceAtMost(1f)
}

/** The tones checked between the amber and the green. */
private const val TONE_STEPS = 10

/** WCAG contrast ratio of two colours, from 1 to 21. */
internal fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** The word's least contrast on the screen: the app's text rule (StylePaletteTest). */
private const val WORD_CONTRAST = 4.5f
private const val INK_STEP = 0.05f

/**
 * The waiting line of the tuner's tool views (Phase 63's review: until then the strum check and chord name said it
 * smaller in full ink, the 12th-fret check big inside its panel): what to play, in the note's place, in the same
 * form as the tuner's waiting: the display face at the idle hint's size ([compact] smaller), muted, on at most
 * two lines, set smaller where they don't fit (a long language at 2× text). (Moved here from the big note's file in
 * Phase 71: the tool views keep it after the big note goes.)
 */
@Composable
internal fun WaitingLine(text: String, compact: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val style = MaterialTheme.typography.displayLarge.copy(
        fontSize = if (compact) COMPACT_HINT_SIZE else HINT_SIZE,
        lineHeight = HINT_LINE_HEIGHT,
    )
    Text(
        text = musicText(text),
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = HINT_MAX_LINES,
        autoSize = TextAutoSize.StepBased(
            minFontSize = with(density) { HINT_MIN_SIZE.toSp() },
            maxFontSize = style.fontSize,
            stepSize = 1.sp,
        ),
        modifier = modifier.widthIn(max = HINT_MAX_WIDTH),
    )
}

/** The tool views' waiting line: in the display face, at a reading size that grows with the system's text size. */

/** How far toward the ink the resting word ("Play a string") is from the muted colour. */
internal const val REST_WORD_INK = 0.75f

private val HINT_SIZE = 32.sp
private val COMPACT_HINT_SIZE = 24.sp
private val HINT_LINE_HEIGHT = 1.2.em
private val HINT_MIN_SIZE = 10.dp
private const val HINT_MAX_LINES = 2

/** Wider than a note may grow, so a long waiting line takes two lines rather than three. */
private val HINT_MAX_WIDTH = 300.dp

/** The word (the mock-up's 26 px bold), the quiet "Play a string" (20 px), each smaller [compact]. */
private val WORD_SIZE = 26.sp
private val COMPACT_WORD_SIZE = 22.sp
private val QUIET_SIZE = 20.sp
private val COMPACT_QUIET_SIZE = 18.sp
private val WORD_LINE_HEIGHT = 1.25.em

/**
 * A word or tip that doesn't fit one line is set smaller, down to these, in dp so they hold at large text too
 * (Indonesian "12 sen terlalu rendah" at 2× text beside the pegs of the wide layout, the overnight run of 2026-11-05).
 */
private val WORD_MIN_SIZE = 12.dp
private val SMALL_MIN_SIZE = 10.dp

/** Between the word and the cents under it. */
private val WORD_SPACING = 2.dp

/** The high-contrast look's in-tune mark before the word: this much of the word's size, this far from it. */
private const val IN_TUNE_MARK_SIZE = 0.95f
private val IN_TUNE_MARK_GAP = 8.dp

/** "12 cents flat", "1 cent sharp" or "0 cents", rounded to whole cents. */
@Composable
internal fun centsText(cents: Float): String {
    val rounded = cents.roundToInt()
    val amount = abs(rounded)
    return when {
        rounded < 0 -> pluralStringResource(R.plurals.tuner_cents_flat, amount, amount)
        rounded > 0 -> pluralStringResource(R.plurals.tuner_cents_sharp, amount, amount)
        else -> stringResource(R.string.tuner_cents_zero)
    }
}

/**
 * How far off a reading far from its string is said (Phase 99, *A string far off*), [farOff] half steps from
 * [FarOffSteps], flat for negative [cents]: "about a half step flat", "about 7 half steps flat", "about an octave flat".
 */
@Composable
internal fun farOffText(cents: Float, farOff: Int): String {
    val flat = cents < 0
    return when (farOff) {
        1 -> stringResource(if (flat) R.string.tuner_half_step_flat else R.string.tuner_half_step_sharp)
        FarOffSteps.OCTAVE -> stringResource(if (flat) R.string.tuner_octave_flat else R.string.tuner_octave_sharp)
        else -> pluralStringResource(if (flat) R.plurals.tuner_half_steps_flat else R.plurals.tuner_half_steps_sharp, farOff, farOff)
    }
}

/** How far off a reading is said: in half steps when [farOff] has a count ([farOffText]), otherwise in cents ([centsText]). */
@Composable
private fun spokenOffText(cents: Float, farOff: Int): String = if (farOff > 0) farOffText(cents, farOff) else centsText(cents)

/**
 * The cents big in the word's place (Settings' *Under the meter: Cents*): rounded to whole cents, flat with a minus
 * sign (U+2212, as wide as the plus), "−12", sharp with a plus, "+8", none at 0; the digits in [locale]'s own.
 */
internal fun signedCentsText(cents: Float, locale: Locale): String {
    val rounded = cents.roundToInt()
    val digits = String.format(locale, "%d", abs(rounded))
    return when {
        rounded < 0 -> "\u2212$digits"
        rounded > 0 -> "+$digits"
        else -> digits
    }
}

@Composable
private fun signedCentsText(cents: Float): String = signedCentsText(cents, LocalConfiguration.current.locales[0])

/** "2 cents", "1 cent", "0 cents": how far off without which way, for under "In tune". */
@Composable
internal fun centsAmountText(cents: Float): String {
    val amount = abs(cents.roundToInt())
    return if (amount == 0) stringResource(R.string.tuner_cents_zero) else pluralStringResource(R.plurals.tuner_cents_off, amount, amount)
}

/** "In tune" as the word: TalkBack's words for it (`tuner_in_tune`, "in tune", "zuiver", "gestimmt"), with a capital since it stands alone. */
@Composable
internal fun inTuneLabel(): String {
    val word = stringResource(R.string.tuner_in_tune)
    val locale = LocalConfiguration.current.locales[0]
    return remember(word, locale) { capitalised(word, locale) }
}

/** [text] with its first letter as a capital in [locale] ("akortlu" → "Akortlu"); scripts without capitals stay as they are. */
internal fun capitalised(text: String, locale: Locale): String = text.replaceFirstChar { it.titlecase(locale) }

/** The word's text. */
private val TuneWord.label: Int
    get() = when (this) {
        TuneWord.TIGHTEN -> R.string.tuner_word_tighten
        TuneWord.LOOSEN -> R.string.tuner_word_loosen
        TuneWord.TOO_LOW -> R.string.tuner_word_too_low
        TuneWord.TOO_HIGH -> R.string.tuner_word_too_high
        TuneWord.PLAY, TuneWord.IN_TUNE -> error("$this has no word of its own")
    }

/** A tip as it is shown and said. */
internal val ReceptionTip.label: Int
    get() = when (this) {
        ReceptionTip.TOO_SOFT -> R.string.tuner_tip_too_soft
        ReceptionTip.TOO_NOISY -> R.string.tuner_tip_too_noisy
        ReceptionTip.TOO_LOUD -> R.string.tuner_tip_too_loud
    }

/**
 * The situation a spoken reading belongs to, for its pacing ([PacedSpeech], [SpokenReadingKey]): the note and which
 * way the [word] on screen says to turn the peg (Tighten or Too low, Loosen or Too high, In tune; none while it hasn't
 * settled), and the [tip] or the trail's [motion] said with it. The reading is said once it has lasted 300 ms (a second
 * while its word hasn't settled; Phase 94, 400 ms before), then not
 * again while only its cents move (Phase 81): a new note, in tune, Tighten ↔ Loosen, or a tip or motion coming or
 * going is a new situation. Each is held steady where it comes from (the word near the note by [SteadyHint] with
 * [TuningCue]'s margins), so a reading wobbling across the note doesn't make TalkBack speak. The watch keys its
 * reading the same way. A reading far off its string is said in half steps, [farOff] of them ([FarOffSteps], held
 * steady there): each new count is said again, no oftener than every 2 s, so a string being wound up hears its
 * progress (Phase 99).
 */
internal fun spokenReadingKey(readout: NoteReadout, word: TuneWord, tip: String? = null, motion: String? = null, farOff: Int = 0): SpokenReadingKey =
    SpokenReadingKey(
        "${readout.noteName}${readout.octave}",
        word.spokenSide,
        words = if (tip == null && motion == null) null else "$tip/$motion",
        farOff = farOff,
    )

/** Which side of the note the word says the string is, as TalkBack's pacing takes it; null for no direction yet. */
private val TuneWord.spokenSide: SpokenSide?
    get() = when (this) {
        TuneWord.TIGHTEN, TuneWord.TOO_LOW -> SpokenSide.FLAT
        TuneWord.LOOSEN, TuneWord.TOO_HIGH -> SpokenSide.SHARP
        TuneWord.IN_TUNE -> SpokenSide.IN_TUNE
        TuneWord.PLAY -> null
    }

/**
 * "Tighten, E 2, 12 cents flat", "In tune, C sharp 4": the readout as a screen reader says it, since TalkBack
 * can't see the lens. What to do comes first (Phase 94: a blind player hears it at once, not after the note and the
 * cents): the [word] (a direction), or a [tip] in its place, "Play a bit louder, E 2, 12 cents flat", or "In tune";
 * then the trail's [motion] last: "Tighten, E 2, 12 cents flat, wavering". A note whose word hasn't settled yet is
 * "E 2, 12 cents flat" (`SpokenReadingThrottle` holds that back a second, so it is hardly ever said). Far off its
 * string, [farOff] half steps ([FarOffSteps]), the cents are said in half steps: "Tighten, D 3, about 7 half steps flat".
 */
@Composable
private fun spokenReading(readout: NoteReadout, word: String?, tip: String?, motion: String?, farOff: Int = 0): String {
    val note = rememberNoteNameSpeech().name(readout.noteName)
    val first = tip ?: word
    val reading = when {
        first != null -> {
            val state = if (readout.inTune) stringResource(R.string.tuner_in_tune) else spokenOffText(readout.cents, farOff)
            stringResource(R.string.tuner_spoken_reading_hint, note, readout.octave, state, first)
        }
        readout.inTune -> stringResource(R.string.tuner_spoken_reading_in_tune, note, readout.octave, inTuneLabel())
        else -> stringResource(R.string.tuner_spoken_reading, note, readout.octave, spokenOffText(readout.cents, farOff))
    }
    return if (motion == null) reading else reading + stringResource(R.string.tuner_spoken_separator) + motion
}

/**
 * The reading said shorter, for a note TalkBack said last (2026-12-12; `PacedSpeech.offer`): the [word] and only how
 * many cents, "Tighten, 12 cents", or "In tune", the trail's [motion] last as in [spokenReading]; null for a note whose
 * word hasn't settled, which is said whole. A blind player's review on Accessible Android: each whole reading took
 * TalkBack 1.5 to 2.4 s on the Xiaomi, and the tuner doesn't listen while it talks; the note was said with the first
 * reading of the string, and the way to turn says flat or sharp already. Far off its string the half steps are said
 * whole, "Tighten, about 6 half steps flat" ([farOffText]; Phase 99).
 */
@Composable
private fun shortSpokenReading(readout: NoteReadout, word: String?, motion: String?, farOff: Int = 0): String? {
    val separator = stringResource(R.string.tuner_spoken_separator)
    val reading = when {
        word != null -> word + separator + when {
            readout.inTune -> stringResource(R.string.tuner_in_tune)
            farOff > 0 -> farOffText(readout.cents, farOff)
            else -> centsAmountText(readout.cents)
        }
        readout.inTune -> inTuneLabel()
        else -> return null
    }
    return if (motion == null) reading else reading + separator + motion
}

/**
 * The height in px of one line of [style] at its own size, as a [Text] in it would have, measured on [sample]: a
 * text in the screen's language, so a script the app's face lacks counts with its fallback font's taller line.
 * Measured on a space until 2026-11-09, which gave Nunito's line: Burmese lines are about 1.4 times as tall, so
 * the word and the cents under it reached past their slots, on a phone on its side at 2× text 3 px past the
 * window's bottom (the full check, on the tablet's density).
 */
@Composable
internal fun rememberLineHeight(style: TextStyle, sample: String): Int {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val merged = LocalTextStyle.current.merge(style)
    return remember(measurer, merged, sample) { measurer.measure(sample, merged, maxLines = 1).size.height }
}

/**
 * Keeps a text exactly [height] px tall (the line it stands in, from [rememberLineHeight]), with the
 * text centred in it. A text set smaller to fit needs this: with Android 14's non-linear font scaling,
 * Compose keeps an sp line height in proportion to the font size, and a smaller font is enlarged by a
 * larger factor, so the shrunk line would come out a pixel or two taller and push what is under it.
 * Nothing is clipped: a slightly taller text just reaches past the slot.
 */
internal fun Modifier.keepLineHeight(height: Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val slot = constraints.constrainHeight(height)
    layout(placeable.width, slot) { placeable.place(0, (slot - placeable.height) / 2) }
}

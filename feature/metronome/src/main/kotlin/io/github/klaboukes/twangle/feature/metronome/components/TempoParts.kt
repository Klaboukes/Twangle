package io.github.klaboukes.twangle.feature.metronome.components

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.klaboukes.twangle.core.designsystem.LINING_FIGURES
import io.github.klaboukes.twangle.core.designsystem.NumberFont
import io.github.klaboukes.twangle.core.designsystem.StepperButton
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_FACE
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_ICON
import io.github.klaboukes.twangle.core.designsystem.appLocale
import io.github.klaboukes.twangle.core.designsystem.localDigits
import io.github.klaboukes.twangle.core.dsp.metronome.ClickTrack
import io.github.klaboukes.twangle.core.dsp.metronome.TempoMarking
import io.github.klaboukes.twangle.feature.metronome.MetronomeTestTags
import io.github.klaboukes.twangle.feature.metronome.R
import kotlin.math.roundToInt

/*
 * The tempo as the screen (2.0, Phase 75; the first 2.0 mock-up, docs/design/fresh-start-preview.html,
 * `.bpm`): the tempo big in the middle with − and + either side, and under it "beats per minute ·
 * Allegro". The ruler under them ([TempoRuler]) sets it by dragging.
 */

/** The Italian name of [marking] ("Andante"), the same in every language. */
@Composable
internal fun markingName(marking: TempoMarking): String = stringResource(
    when (marking) {
        TempoMarking.GRAVE -> R.string.metronome_marking_grave
        TempoMarking.LARGO -> R.string.metronome_marking_largo
        TempoMarking.LARGHETTO -> R.string.metronome_marking_larghetto
        TempoMarking.ADAGIO -> R.string.metronome_marking_adagio
        TempoMarking.ANDANTE -> R.string.metronome_marking_andante
        TempoMarking.MODERATO -> R.string.metronome_marking_moderato
        TempoMarking.ALLEGRO -> R.string.metronome_marking_allegro
        TempoMarking.PRESTO -> R.string.metronome_marking_presto
        TempoMarking.PRESTISSIMO -> R.string.metronome_marking_prestissimo
    },
)

/**
 * The tempo [bpm] in figures, as large as [room] lets them be (from [FIGURES_SMALLEST] to
 * [FIGURES_LARGEST] high, the same size at every tempo: sized by the widest, 250), − on the left and + on
 * the right ([onStep], one BPM; on the left and right in every language, like the ruler), and under them
 * "beats per minute · Andante". The figures do not grow with the font size, like the tuner's note; the
 * words under them do, and shrink to one line where they must. [glow] (0..1, read while drawing) is the
 * soft accent glow behind the figures when a tempo Listen found is used. TalkBack hears − and + by
 * name and, between them, the figures as [said] ("92 beats per minute", Phase 99), a polite live region that speaks
 * once the presses of − and + or the taps of Tap the beat stop ([SaidTempo]); the words under them are the ruler's to
 * say ([TempoRuler]), so they are hidden from it here.
 */
@Composable
internal fun TempoHeading(
    bpm: Int,
    onStep: (Int) -> Unit,
    room: Dp,
    modifier: Modifier = Modifier,
    glow: () -> Float = { 0f },
    said: SaidTempo? = null,
) {
    val spoken = said?.let { pluralStringResource(R.plurals.metronome_tempo_said, it.said, it.said) }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val locale = appLocale()
    val widest = localDigits(ClickTrack.MAX_BPM, locale)
    val allDigits = (0..9).joinToString("") { localDigits(it, locale) }
    val spacing = figuresSpacing(allDigits)
    val fonts = LocalFontFamilyResolver.current
    val accent = scheme.primary
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // The figures' room across: the row less − and + and the gaps beside them.
            val across = maxWidth - (STEP_TOUCH + STEP_GAP) * 2
            val wordsHeight = WORDS_SIZE * WORDS_LINE * density.fontScale.coerceAtMost(MAX_WORDS_SCALE)
            val down = (room - wordsHeight - WORDS_GAP).coerceIn(FIGURES_SMALLEST, FIGURES_LARGEST)
            val figures = remember(widest, allDigits, spacing, across, down, density, fonts) {
                // The figures' size in dp: as tall as [down] allows, as wide as [across] allows, and their ink no
                // taller than [down] either (Myanmar's ၂ hangs far below the line).
                val probe = TextStyle(fontFamily = NumberFont, fontSize = with(density) { 100.dp.toSp() }, fontWeight = FIGURES_WEIGHT, letterSpacing = spacing, fontFeatureSettings = "$LINING_FIGURES, tnum")
                val width = with(density) { measurer.measure(widest, probe).size.width.toDp() }
                // The digits' ink, from the face and the phone's fallback for the script, at the probe's 100 dp.
                val ink = Rect()
                Paint().apply {
                    typeface = fonts.resolve(NumberFont, FIGURES_WEIGHT).value as? Typeface
                    textSize = with(density) { 100.dp.toPx() }
                    fontFeatureSettings = "$LINING_FIGURES, tnum"
                }.getTextBounds(allDigits, 0, allDigits.length, ink)
                val (above, below) = with(density) { (-ink.top).toDp() to ink.bottom.toDp() }
                val size = minOf(down, 100.dp * (across / width).coerceAtLeast(0f), 100.dp * (down / (above + below)).coerceAtLeast(0f))
                Figures(size, above * (size / 100.dp), below * (size / 100.dp))
            }
            val style = TextStyle(
                fontFamily = NumberFont,
                fontSize = with(density) { figures.size.toSp() },
                lineHeight = with(density) { figures.size.toSp() },
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                fontWeight = FIGURES_WEIGHT,
                letterSpacing = spacing,
                fontFeatureSettings = "$LINING_FIGURES, tnum",
                textAlign = TextAlign.Center,
                color = scheme.onBackground,
            )
            // − slower on the left, + faster on the right, in every language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(STEP_GAP)) {
                    StepButton(faster = false, onClick = { onStep(-1) })
                    Box(
                        Modifier
                            .widthIn(min = across.coerceAtLeast(0.dp))
                            .drawBehind {
                                val level = glow()
                                if (level > 0.004f) {
                                    val radius = size.height * 0.9f
                                    drawCircle(
                                        Brush.radialGradient(listOf(accent.copy(alpha = 0.28f * level), accent.copy(alpha = 0f)), center = center, radius = radius),
                                        radius,
                                        center,
                                    )
                                }
                            }
                            .testTag(MetronomeTestTags.TEMPO_SAID)
                            // TalkBack hears the tempo the presses settled on, not the figures as they count.
                            .clearAndSetSemantics {
                                if (spoken != null) {
                                    contentDescription = spoken
                                    if (said?.live == true) liveRegion = LiveRegionMode.Polite
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            localDigits(bpm, locale),
                            style = style,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag(MetronomeTestTags.BPM).figuresHigh(figures),
                        )
                    }
                    StepButton(faster = true, onClick = { onStep(+1) })
                }
            }
        }
        Box(Modifier.height(WORDS_GAP))
        TempoWords(markingName(TempoMarking.of(bpm)))
    }
}

/** The figures' font [size] and the ink of the language's ten digits [above] and [below] the baseline at that size. */
private data class Figures(val size: Dp, val above: Dp, val below: Dp)

/**
 * The figures' box [Figures.size] high, the room they were sized for, the text's own line centred over it.
 * That line is the face's ascent and descent whatever the line height asks (1.36 times the size in
 * Nunito, 1.17 in the phone's font before it), so on its side the tempo took more than its room and
 * pushed the row under the bars out of the window; the figures themselves stand in the middle of it.
 * Where the digits' ink would leave the box so (Myanmar digits, from the phone's Burmese font, reach
 * above the size and ၂ hangs far below the line, into the words under it; 2026-11-08), the box is as
 * tall as the ink and the ink is centred in it instead. Latin digits keep the box and place they had.
 */
private fun Modifier.figuresHigh(figures: Figures): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val tall = maxOf(figures.size, figures.above + figures.below).roundToPx()
    val centred = (tall - placeable.height) / 2
    val baseline = placeable[FirstBaseline]
    val above = figures.above.toPx()
    val below = figures.below.toPx()
    val y = when {
        baseline == AlignmentLine.Unspecified -> centred
        centred + baseline - above >= 0f && centred + baseline + below <= tall -> centred
        else -> ((tall - above - below) / 2f + above).roundToInt() - baseline
    }
    layout(placeable.width, tall) { placeable.place(0, y) }
}

/** "beats per minute · Andante" under the figures, muted, one line, set smaller where a language or large text needs it. */
@Composable
private fun TempoWords(marking: String) {
    val density = LocalDensity.current
    val scale = density.fontScale.coerceAtMost(MAX_WORDS_SCALE)
    val size = with(density) { (WORDS_SIZE * scale).toSp() }
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = WORDS_LINE.em, textAlign = TextAlign.Center)
    // The ruler says the tempo to TalkBack; the words are only for the eye.
    Box(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Text(
            stringResource(R.string.metronome_tempo_line, marking),
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = with(density) { MIN_NAME_SIZE.toSp() }, maxFontSize = size, stepSize = 0.5.sp),
            modifier = Modifier.fillMaxWidth().testTag(MetronomeTestTags.TEMPO_WORDS),
        )
    }
}

/**
 * − or + beside the figures: the shared stepper ([StepperButton]) on the gear's face, as every round
 * button on the metronome ([TOP_BAR_FACE]; the mock-up's 56 dp until 2026-11-04, larger than the rest),
 * in a [STEP_TOUCH] touch area, since it is tapped many times in a row. Its face's outer side stands
 * at the column's margin, under the gear's and the ⋯'s (the touch area reaches past it; the row is laid
 * out left to right, so − moves left and + right).
 */
@Composable
private fun StepButton(faster: Boolean, onClick: () -> Unit) {
    val outward = (STEP_TOUCH - TOP_BAR_FACE) / 2
    StepperButton(
        more = faster,
        label = stringResource(if (faster) R.string.metronome_faster else R.string.metronome_slower),
        onClick = onClick,
        modifier = Modifier.offset(x = if (faster) outward else -outward),
        faceModifier = Modifier.testTag(if (faster) MetronomeTestTags.FASTER else MetronomeTestTags.SLOWER),
        face = TOP_BAR_FACE,
        icon = TOP_BAR_ICON,
        touch = STEP_TOUCH,
    )
}

/** − and +'s touch areas: the mock-up's 56 dp faces' size. */
private val STEP_TOUCH = 56.dp

/** Between − or + and the figures' room. */
private val STEP_GAP = 8.dp

/** The figures are at most this high (the mock-up's 132 px on a 390 px phone, a little less) and at least this. */
private val FIGURES_LARGEST = 120.dp
private val FIGURES_SMALLEST = 56.dp

/** The figures stand a little closer together, as the mock-up's (−0.05 em). */
private val FIGURES_SPACING = (-0.04).em

/**
 * [FIGURES_SPACING] for the bundled face's Latin digits; none for [digits] the phone's fallback font
 * draws (Arabic, Bengali, Burmese...). With letter spacing Android measures such a run a little wider
 * when it breaks the line than when it sizes the text, so the tempo's text, as wide as it said it
 * needs, broke before its last digit and the one line it may have hid it: 120 showed as "١٢" on the
 * Lenovo tablet's stock Arabic font (2026-11-09). The spacing did not even show on those digits.
 */
private fun figuresSpacing(digits: String): TextUnit =
    if (digits.all { it in '0'..'9' }) FIGURES_SPACING else TextUnit.Unspecified

/** Bold, a step under the mock-up's extra bold: in Nunito that read too heavy (owner, 2026-11-05). */
private val FIGURES_WEIGHT = FontWeight.Bold

/** The words under the figures: 16 at 1× (in dp), growing with the font up to [MAX_WORDS_SCALE]. */
private val WORDS_SIZE = 16.dp
private const val WORDS_LINE = 1.3f
private const val MAX_WORDS_SCALE = 1.5f
private val WORDS_GAP = 2.dp

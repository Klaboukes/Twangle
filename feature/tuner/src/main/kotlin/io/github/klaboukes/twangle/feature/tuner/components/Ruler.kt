package io.github.klaboukes.twangle.feature.tuner.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.designsystem.TwangleFont
import io.github.klaboukes.twangle.core.designsystem.lens.meterInTuneExit
import io.github.klaboukes.twangle.core.designsystem.lens.readingToneAmount
import io.github.klaboukes.twangle.core.designsystem.lens.readingToneShare
import io.github.klaboukes.twangle.core.designsystem.meter.MeterFeel
import io.github.klaboukes.twangle.core.designsystem.meter.meterInTuneWindow
import io.github.klaboukes.twangle.core.designsystem.meter.meterTunedSpec
import io.github.klaboukes.twangle.core.designsystem.musicText
import io.github.klaboukes.twangle.core.designsystem.styleTokens
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.feature.tuner.TunerTestTags
import kotlinx.coroutines.launch

/**
 * The ruler at the top of the tuner (2.0, Phase 71; the mock-up docs/design/v2-tuner-screens-preview.html):
 * which note. The chromatic scale slides under a fixed pointer in the middle as the pitch changes, one mark
 * and name per semitone [RULER_STEP] apart; the heard note's name is big and ink, its neighbours small and
 * muted, each growing and shrinking with its distance to the pointer ([rulerEmphasis]), so nothing jumps as
 * the note passes between two. The names are [names] (12, by pitch class: the notation setting's, [rulerNames]).
 * The pointer takes the reading's tone, amber far off easing toward green, green while [inTune]
 * ([readingToneAmount], with the in-tune window of [precision]; the green letting go as the reading leaves,
 * [readingToneShare]).
 *
 * [pitch] is where the reading sits on the scale ([rulerPosition]: the target note plus its cents), NaN
 * without a note. It is read only while drawing, through a spring, so readings slide the scale without
 * recomposing anything; with [animationsOff] it follows each reading at once. While nothing is heard (the
 * quiet state) the scale rests at [rest] ([rulerRestMidi]: the last note heard, a locked string), every name
 * and the pointer muted.
 *
 * [heard] is the heard note as the screen's text has it (null while quiet), only for the ruler's semantics:
 * TalkBack skips the ruler (the reading is spoken elsewhere), and UI tests read the note it shows
 * ([RulerNote], [RulerQuiet]). No name or mark is drawn within [edgeClear] of either end (focus mode's ruler across
 * the full width keeps its exit button's corner clear, Phase 73), as far from both so the pointer stays in the middle.
 *
 * The scale slides at the same rate everywhere, with no cent marks of its own: the meter under it shows how far off
 * (the needle's zoom, cent marks and green band went on 2026-12-03, the owner finding two meters one too many).
 * Sharps and flats are drawn smaller and lighter with shorter marks, so the natural notes stand out as on a piano
 * ([rulerIsAccidental]); with a [target] (guitar mode: the string's note, null in Any note) a dot in the pointer's
 * tone sits on the line under it, or an arrow at the end it lies beyond while it is off the ruler (the owner's picks 1
 * and 2 of docs/design/ruler-ideas-preview.html, 2026-12-03). The dot goes as the pointer reaches it, and fades out with the names when the note goes.
 * Upright it is [large] (taller, its names bigger and further apart, in the room the word and the pegs left); on its
 * side and in focus mode it keeps 2.0's first size, so the lens keeps its height there.
 *
 * Its height is fixed ([rulerHeight]) and its names do not grow with the font size: the ruler is a
 * drawing, like the meter's scale. Nothing here allocates while drawing: the names are measured once.
 */
@Composable
fun Ruler(
    pitch: LiveFloat,
    names: List<String>,
    rest: Int,
    heard: Int?,
    modifier: Modifier = Modifier,
    cents: LiveFloat = NO_LIVE_FLOAT,
    inTune: Boolean = false,
    precision: InTunePrecision = InTunePrecision.DEFAULT,
    animationsOff: Boolean = false,
    edgeClear: Dp = 0.dp,
    large: Boolean = false,
    target: Int? = null,
) {
    val sizes = if (large) LARGE else PLAIN
    val currentPitch by rememberUpdatedState(pitch)
    val currentTarget by rememberUpdatedState(target)
    // The last target, so its dot fades out with the names when the string dies away instead of vanishing.
    val heldTarget = remember { HeldTarget() }
    if (target != null) SideEffect { heldTarget.midi = target }
    val targetShown = animateFloatAsState(
        targetValue = if (target != null) 1f else 0f,
        animationSpec = if (animationsOff) snap() else tween(PRESENCE_MS),
        label = "rulerTarget",
    )
    val currentCents by rememberUpdatedState(cents)
    val currentRest by rememberUpdatedState(rest)
    val instant by rememberUpdatedState(animationsOff)
    val place = remember {
        Animatable(Snapshot.withoutReadObservation { pitch().let { if (it.isNaN()) rest.toFloat() else it } })
    }
    LaunchedEffect(place) {
        snapshotFlow { currentPitch().let { if (it.isNaN()) currentRest.toFloat() else it } }.collect { target ->
            if (instant) {
                place.snapTo(target)
            } else {
                // As the meter's needle: each new target starts the spring from where the scale is, keeping its speed.
                launch { if (target != place.targetValue) place.animateTo(target, RULER_FEEL.spring()) }
            }
        }
    }
    // Recomposes only when a note appears or goes away, not on every reading.
    val hasReading by remember { derivedStateOf { !currentPitch().isNaN() } }
    val presence = animateFloatAsState(
        targetValue = if (hasReading) 1f else 0f,
        animationSpec = if (animationsOff) snap() else tween(PRESENCE_MS),
        label = "rulerPresence",
    )
    val tuned = animateFloatAsState(
        targetValue = if (inTune) 1f else 0f,
        animationSpec = if (animationsOff) snap() else meterTunedSpec(inTune),
        label = "rulerTuned",
    )
    val window = meterInTuneWindow(precision)
    val exit = meterInTuneExit(precision)

    val colors = MaterialTheme.colorScheme
    val tokens = MaterialTheme.styleTokens
    val ink = colors.onSurface
    val muted = colors.onSurfaceVariant
    val track = colors.outlineVariant
    val farOff = tokens.farOff
    val green = tokens.inTune
    // The high-contrast look (Phase 86): thicker lines and pointer, every name and mark in full, the names heavier.
    val lines = tokens.lineScale
    val tickAlpha = tokens.fade(TICK_ALPHA)
    val smallAlpha = tokens.fade(SMALL_ALPHA)
    val accidentalAlpha = tokens.fade(ACCIDENTAL_ALPHA)
    // Nor at the ends: each name and mark there shows whole or not at all (rulerEdgeFade).
    val hardEdges = tokens.highContrast

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    // Sizes in dp, not sp: the ruler is a drawing, and a 2× font would not fit its height.
    // In the app's face, as every text (a measurer's own default would be the phone's).
    val bigStyle = TextStyle(fontFamily = TwangleFont, fontSize = with(density) { sizes.bigName.toSp() }, fontWeight = FontWeight.ExtraBold)
    val smallStyle = TextStyle(
        fontFamily = TwangleFont,
        fontSize = with(density) { sizes.smallName.toSp() },
        fontWeight = if (tokens.highContrast) FontWeight.ExtraBold else FontWeight.Medium,
    )
    val big = remember(names, density, sizes) { Array(names.size) { measurer.measure(musicText(names[it]), bigStyle) } }
    val small = remember(names, density, sizes, tokens.highContrast) { Array(names.size) { measurer.measure(musicText(names[it]), smallStyle) } }

    val shownMidi = heard ?: rest
    val shownName = names[shownMidi.mod(names.size)]
    Box(modifier.fillMaxWidth().height(sizes.height)) {
        Spacer(
            Modifier
                .fillMaxSize()
                // The drawing alone.
                .clearAndSetSemantics {
                    testTag = TunerTestTags.RULER
                    rulerNote = shownName
                    rulerQuiet = heard == null
                }
                // The sliding scale asks for the screen's full rate while it draws, as the meter does.
                .preferredFrameRate(RULER_FRAME_RATE)
                .drawWithCache {
                    val step = sizes.step.toPx()
                    val pointerX = size.width / 2f
                    val baseY = sizes.base.toPx()
                    val naturalTickTop = baseY - NATURAL_TICK.toPx()
                    val accidentalTickTop = baseY - ACCIDENTAL_TICK.toPx()
                    val line = LINE_WIDTH.toPx() * lines
                    val inset = LINE_INSET.toPx()
                    val fade = EDGE_FADE.toPx()
                    val clear = edgeClear.toPx()
                    val bigBaseline = sizes.bigBaseline.toPx()
                    val smallBaseline = sizes.smallBaseline.toPx()
                    val bigPx = sizes.bigName.toPx()
                    val smallPx = sizes.smallName.toPx()
                    val half = POINTER_HALF_WIDTH.toPx() * lines.coerceAtMost(HIGH_CONTRAST_POINTER)
                    val pointerBottom = POINTER_BOTTOM.toPx() * lines.coerceAtMost(HIGH_CONTRAST_POINTER)
                    val pointer = Path().apply {
                        moveTo(pointerX - half, baseY + pointerBottom)
                        lineTo(pointerX + half, baseY + pointerBottom)
                        lineTo(pointerX, baseY + POINTER_TIP.toPx())
                        close()
                    }
                    // The string's target: a dot on the line, or an arrow at the end it lies beyond.
                    val dotRadius = TARGET_DOT_RADIUS.toPx() * lines.coerceAtMost(HIGH_CONTRAST_POINTER)
                    val dotHidden = TARGET_DOT_HIDDEN.toPx()
                    val dotWhole = TARGET_DOT_WHOLE.toPx()
                    val arrowRoom = clear + TARGET_ARROW_ROOM.toPx()
                    val arrowTip = clear + TARGET_ARROW_TIP.toPx()
                    val arrowBack = arrowTip + TARGET_ARROW_LENGTH.toPx() * lines.coerceAtMost(HIGH_CONTRAST_POINTER)
                    val arrowHalf = TARGET_ARROW_HALF.toPx() * lines.coerceAtMost(HIGH_CONTRAST_POINTER)
                    val arrowLeft = Path().apply {
                        moveTo(arrowTip, baseY)
                        lineTo(arrowBack, baseY - arrowHalf)
                        lineTo(arrowBack, baseY + arrowHalf)
                        close()
                    }
                    val arrowRight = Path().apply {
                        moveTo(size.width - arrowTip, baseY)
                        lineTo(size.width - arrowBack, baseY - arrowHalf)
                        lineTo(size.width - arrowBack, baseY + arrowHalf)
                        close()
                    }
                    onDrawBehind {
                        val position = place.value
                        val shown = presence.value
                        drawLine(track, Offset(inset, baseY), Offset(size.width - inset, baseY), line, StrokeCap.Round)
                        val first = rulerFirstMidi(position, size.width, step)
                        val last = rulerLastMidi(position, size.width, step)
                        for (midi in first..last) {
                            val x = rulerNoteX(midi, position, pointerX, step)
                            val edge = rulerEdgeFade(x, size.width, fade, clear, hardEdges)
                            if (edge <= 0f) continue
                            val emphasis = rulerEmphasis(midi, position)
                            // Sharps and flats a little smaller and lighter, their marks shorter, as a piano's black
                            // keys; the heard note, sharp or not, is drawn whole.
                            val accidental = rulerIsAccidental(midi)
                            val lesser = if (accidental) 1f - emphasis else 0f
                            val lighter = 1f - (1f - accidentalAlpha) * lesser
                            val tickTop = if (accidental) accidentalTickTop else naturalTickTop
                            drawLine(muted.copy(alpha = tickAlpha * edge * lighter), Offset(x, tickTop), Offset(x, baseY), line)
                            val index = midi.mod(names.size)
                            val textPx = (smallPx + (bigPx - smallPx) * emphasis) * (1f - (1f - ACCIDENTAL_SIZE) * lesser)
                            val baseline = smallBaseline + (bigBaseline - smallBaseline) * emphasis
                            val color = mix(muted, ink, emphasis * shown)
                            val alpha = edge * (smallAlpha + (1f - smallAlpha) * emphasis) * lighter
                            // The bold big name fades in over the plain small one as the note nears the pointer.
                            if (emphasis > 0f) drawName(big[index], x, baseline, textPx / bigPx, color, alpha * emphasis)
                            if (emphasis < 1f) drawName(small[index], x, baseline, textPx / smallPx, color, alpha * (1f - emphasis))
                        }
                        val cents = currentCents()
                        val tone = mix(farOff, green, readingToneShare(cents, window, exit, tuned.value))
                        val pointerColor = mix(muted, tone, shown)
                        val goal = currentTarget ?: heldTarget.midi
                        val goalShown = targetShown.value
                        if (goal != null && goalShown > 0f) {
                            val goalColor = pointerColor.copy(alpha = pointerColor.alpha * goalShown)
                            val x = rulerNoteX(goal, position, pointerX, step)
                            when (rulerTargetSide(x, size.width, arrowRoom)) {
                                TARGET_LEFT -> drawPath(arrowLeft, goalColor)
                                TARGET_RIGHT -> drawPath(arrowRight, goalColor)
                                else -> {
                                    val reached = rulerTargetDotShown(x - pointerX, dotHidden, dotWhole)
                                    if (reached > 0f) drawCircle(goalColor.copy(alpha = goalColor.alpha * reached), dotRadius, Offset(x, baseY))
                                }
                            }
                        }
                        drawPath(pointer, pointerColor)
                    }
                },
        )
    }
}

/** [layout] scaled by [scale] about its baseline's middle, which is put at ([x], [baseline]). */
private fun DrawScope.drawName(
    layout: TextLayoutResult,
    x: Float,
    baseline: Float,
    scale: Float,
    color: Color,
    alpha: Float,
) {
    scale(scale, scale, pivot = Offset(x, baseline)) {
        drawText(layout, color = color, topLeft = Offset(x - layout.size.width / 2f, baseline - layout.firstBaseline), alpha = alpha)
    }
}

/** [a] blended [t] (0..1) of the way to [b], channel by channel, without allocating (as the meter's `mix`). */
private fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/** The last target the ruler was given, read only while drawing (not state: [Ruler]'s `target` redraws it). */
private class HeldTarget {
    var midi: Int? = null
}

/** The note the ruler shows by its pointer, in its own names (the heard note, or where it rests while quiet). */
val RulerNote = SemanticsPropertyKey<String>("RulerNote")
var SemanticsPropertyReceiver.rulerNote by RulerNote

/** Whether the ruler is quiet: nothing heard, the scale resting, every name muted. */
val RulerQuiet = SemanticsPropertyKey<Boolean>("RulerQuiet")
var SemanticsPropertyReceiver.rulerQuiet by RulerQuiet

/**
 * One size of the ruler: its [height], how far apart the semitones' marks are ([step]), the heard
 * note's name and its neighbours' and where their baselines sit, and the scale's line ([base]), with a mark per
 * semitone standing on it and the pointer under it, pointing up at it.
 */
@Immutable
private data class RulerSizes(
    val height: Dp,
    val step: Dp,
    val bigName: Dp,
    val smallName: Dp,
    val bigBaseline: Dp,
    val smallBaseline: Dp,
    val base: Dp,
)

/** 2.0's first ruler, the tuner mock-up's 78 under the gear, chip and focus row (58 between marks on a 284-wide screen). */
private val PLAIN = RulerSizes(78.dp, 58.dp, 36.dp, 17.dp, 47.dp, 45.dp, 65.dp)

/** Upright, in the room the word and the pegs left (the needle mock-up's B, 2026-11-03). */
private val LARGE = RulerSizes(100.dp, 72.dp, 56.dp, 22.dp, 66.dp, 63.dp, 87.dp)

/** The ruler's height, [large] (upright) or not (on its side and in focus mode). */
fun rulerHeight(large: Boolean): Dp = if (large) LARGE.height else PLAIN.height

/** The plain ruler's height, on its side and in focus mode. */
val RULER_HEIGHT = PLAIN.height

/** A natural note's mark and a sharp or flat's, shorter, as on a piano ([rulerIsAccidental]). */
private val NATURAL_TICK = 10.dp
private val ACCIDENTAL_TICK = 5.dp

/** A sharp or flat's name, away from the pointer, drawn this much of a natural's size and at this much of its colour. */
private const val ACCIDENTAL_SIZE = 0.82f
private const val ACCIDENTAL_ALPHA = 0.55f

/**
 * The string's target ([Ruler]'s `target`): a dot this big on the line; within [TARGET_ARROW_ROOM] of an end (past
 * the edge clearance) an arrow instead, its tip [TARGET_ARROW_TIP] in, pointing out.
 */
private val TARGET_DOT_RADIUS = 4.dp

/**
 * The dot goes as the pointer reaches it ([rulerTargetDotShown]): gone within [TARGET_DOT_HIDDEN] of the pointer
 * (about 4 cents on the large ruler, 5 on the plain), whole from [TARGET_DOT_WHOLE] (about 12 and 16 cents).
 */
private val TARGET_DOT_HIDDEN = 3.dp
private val TARGET_DOT_WHOLE = 9.dp
private val TARGET_ARROW_ROOM = 16.dp
private val TARGET_ARROW_TIP = 6.dp
private val TARGET_ARROW_LENGTH = 9.dp
private val TARGET_ARROW_HALF = 6.dp
private val LINE_WIDTH = 1.5.dp
private val LINE_INSET = 8.dp
private val POINTER_HALF_WIDTH = 6.dp
private val POINTER_TIP = 2.dp
private val POINTER_BOTTOM = 11.dp

/** The high-contrast look's pointer is this much larger (the mock-up's, 18 wide instead of 12). */
private const val HIGH_CONTRAST_POINTER = 1.5f

/** Names fade out over this much at each end of the ruler (in Ink; the high-contrast look cuts them halfway). */
private val EDGE_FADE = 32.dp

/** A small neighbour's name and the marks, at this much of their colour. */
private const val SMALL_ALPHA = 0.9f
private const val TICK_ALPHA = 0.6f

/** How long the names and the pointer take to fade to muted when the note goes, and back. */
private const val PRESENCE_MS = 300

/** The scale follows the reading without swinging past it. */
private val RULER_FEEL = MeterFeel(frequencyHz = 2.4f, dampingRatio = 1f)

/** The frame rate the sliding ruler asks for, as the meter's. */
private const val RULER_FRAME_RATE = 120f

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun RulerPreview() {
    MaterialTheme {
        Ruler(
            pitch = { 40.2f },
            names = rulerNames(Notation.SHARPS, Tunings.STANDARD, guitar = true),
            rest = 40,
            heard = 40,
        )
    }
}

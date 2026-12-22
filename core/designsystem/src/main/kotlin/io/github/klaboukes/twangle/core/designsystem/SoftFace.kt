package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/*
 * Soft faces (Phase 100, the owner's pick of 2026-12-04 from docs/design/quieter-finish-preview.html): a control that
 * lies on the stage (the round buttons, the picker chip, the string buttons, the Practice cards, the segmented
 * switch) is a filled shape with a soft edge, where it was a see-through one inside a hairline outline in the muted
 * colour. The fill is opaque, so the tuner's amber and green never show through it: the controls stay the same
 * grey while the stage changes colour (the owner: "they should stay steady").
 *
 * The edge no longer stands 3:1 against the background as Phase 65's outline did. What tells a control is the icon
 * or name on it, in the ink at 7:1 or more on the fill (SoftFaceTest), which is what WCAG 2.2's 1.4.11 asks
 * of a control without a boundary; a picked control keeps its accent outline, and the high-contrast look (Phase 86)
 * keeps every edge in the ink.
 */

/**
 * A soft face's fill in [scheme], opaque: on a dark stage the ink at [SOFT_FILL_INK] over the background, on a light
 * one the surface (white in Ink); in the high-contrast look the background itself, the edge telling it. [ground]
 * is what the face stands on where that is not the stage ([LocalFaceGround]: a floating panel's raised surface): a
 * dark face takes the ink over that instead, so it lifts off the panel as it lifts off the stage. (Over the
 * background alone it came out as dark as the panel itself, 1.06:1, and the buttons in the metronome's options
 * showed by their icons only; seen on the Xiaomi, 2026-12-21.)
 */
fun softFill(scheme: ColorScheme, ground: Color = Color.Unspecified): Color = when {
    scheme.isHighContrast -> scheme.background
    scheme.isLightGround -> scheme.surface
    else -> scheme.onSurface.copy(alpha = SOFT_FILL_INK).compositeOver(if (ground.isSpecified) ground else scheme.background)
}

/**
 * What the soft faces inside stand on, where that is not the stage: [FloatingPanel] provides its raised surface, and
 * the buttons in it take their fill over it ([softFill], [buttonLook]). Unspecified: the stage.
 */
val LocalFaceGround = staticCompositionLocalOf { Color.Unspecified }

/**
 * A soft face's edge in [scheme], one line wide: on a dark stage a faint light from above (the ink, fading from the
 * top of the face to its bottom), on a light one the track colour (a wallpaper's is far darker than Ink's, so it is
 * taken toward the face until it is as soft, [quietEdge]); in the high-contrast look the ink in full,
 * [lineScale] lines wide ([StyleTokens.lineScale]).
 */
fun softEdge(scheme: ColorScheme, lineScale: Float = 1f): BorderStroke = when {
    scheme.isHighContrast -> BorderStroke(1.dp * lineScale, scheme.onSurface)
    scheme.isLightGround -> BorderStroke(1.dp, quietEdge(scheme.outlineVariant, softFill(scheme)))
    else -> BorderStroke(
        1.dp,
        Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = SOFT_EDGE_TOP), scheme.onSurface.copy(alpha = SOFT_EDGE_BOTTOM))),
    )
}

/**
 * [softEdge] as one opaque colour, for the home-screen widget's button, which can't take a brush: on a dark stage the
 * edge halfway down the face.
 */
fun softEdgeColour(scheme: ColorScheme): Color = when {
    scheme.isHighContrast -> scheme.onSurface
    scheme.isLightGround -> quietEdge(scheme.outlineVariant, softFill(scheme))
    else -> scheme.onSurface.copy(alpha = (SOFT_EDGE_TOP + SOFT_EDGE_BOTTOM) / 2).compositeOver(softFill(scheme))
}

/** [line] taken toward [face] just far enough to stand no more than [SOFT_EDGE_ON_LIGHT] to 1 on it; there already, [line] itself. */
private fun quietEdge(line: Color, face: Color): Color {
    var share = 0f
    var colour = line
    while (share < 1f && contrast(colour, face) > SOFT_EDGE_ON_LIGHT) {
        share = (share + SOFT_EDGE_STEP).coerceAtMost(1f)
        colour = lerp(line, face, share)
    }
    return colour
}

/**
 * The muted text's colour on a soft face in [scheme] (a Practice card's description, the Capo table's shapes): the
 * muted colour taken toward the ink just far enough to read at [MUTED_TEXT] on [softFill], the owner's floor for
 * small grey text on a dimmed screen ([readableMuted], as a wallpaper's muted is on its own grounds). Dark Ink's
 * fill is lighter than the surface its muted was chosen on (6.5:1 there, against 7.9:1 on 2.5's cards), so it
 * goes 15 % of the way to the ink (7.2:1); on light Ink's white face and in the high-contrast look it is the muted
 * colour itself.
 */
fun softFaceMuted(scheme: ColorScheme): Color = readableMuted(scheme.onSurfaceVariant, scheme.onSurface, softFill(scheme))

/**
 * A line between the rows on a soft face in [scheme] (the Capo table's): the ink at [SOFT_LINE_INK], since the
 * track colour, the line on the old surface, is as dark as a dark soft face and would not show; in the
 * high-contrast look the ink in full.
 */
fun softFaceLine(scheme: ColorScheme): Color =
    if (scheme.isHighContrast) scheme.onSurface else scheme.onSurface.copy(alpha = SOFT_LINE_INK)

/**
 * A fine mark on the stage in [scheme] that only sets the scale (the tempo ruler's single beats): on a dark stage the
 * ink at [FINE_MARK_INK], since the track colour nearly sinks into the stage's light; on a light one, and in the
 * high-contrast look, the track colour itself.
 */
fun fineMark(scheme: ColorScheme): Color =
    if (scheme.isHighContrast || scheme.isLightGround) scheme.outlineVariant else scheme.onSurface.copy(alpha = FINE_MARK_INK)

/**
 * [fineMark] as it shows on the stage's light, opaque: for lines that cross (a scale and its ticks), where a see-through
 * one would show a brighter spot at each crossing. The strum check's scales and the 12th-fret check's ring and neck.
 */
fun crossingMark(scheme: ColorScheme): Color = fineMark(scheme).compositeOver(stageCentre(scheme))

/** Whether [ColorScheme.background] is a light one (relative luminance of [LIGHT_GROUND] or more). */
internal val ColorScheme.isLightGround: Boolean
    get() = background.luminance() >= LIGHT_GROUND

/** A background at least this bright (relative luminance) is a light one. */
private const val LIGHT_GROUND = 0.2f

/** How much of the ink a dark soft face's fill is: Ink's #0E1116 becomes about #282C32. */
internal const val SOFT_FILL_INK = 0.115f
private const val SOFT_LINE_INK = 0.1f
private const val FINE_MARK_INK = 0.13f

/** The most a light face's edge stands out from it: Ink's own is 1.27 to 1. */
private const val SOFT_EDGE_ON_LIGHT = 1.3f
private const val SOFT_EDGE_STEP = 0.05f
private const val SOFT_EDGE_TOP = 0.13f
private const val SOFT_EDGE_BOTTOM = 0.02f

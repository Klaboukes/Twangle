package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
 * one the surface (white in Ink); in the high-contrast look the background itself, the edge telling it.
 */
fun softFill(scheme: ColorScheme): Color = when {
    scheme.isHighContrast -> scheme.background
    scheme.isLightGround -> scheme.surface
    else -> scheme.onSurface.copy(alpha = SOFT_FILL_INK).compositeOver(scheme.background)
}

/**
 * A soft face's edge in [scheme], one line wide: on a dark stage a faint light from above (the ink, fading from the
 * top of the face to its bottom), on a light one the track colour; in the high-contrast look the ink in full,
 * [lineScale] lines wide ([StyleTokens.lineScale]).
 */
fun softEdge(scheme: ColorScheme, lineScale: Float = 1f): BorderStroke = when {
    scheme.isHighContrast -> BorderStroke(1.dp * lineScale, scheme.onSurface)
    scheme.isLightGround -> BorderStroke(1.dp, scheme.outlineVariant)
    else -> BorderStroke(
        1.dp,
        Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = SOFT_EDGE_TOP), scheme.onSurface.copy(alpha = SOFT_EDGE_BOTTOM))),
    )
}

/** Whether [ColorScheme.background] is a light one (relative luminance of [LIGHT_GROUND] or more). */
internal val ColorScheme.isLightGround: Boolean
    get() = background.luminance() >= LIGHT_GROUND

/** A background at least this bright (relative luminance) is a light one. */
private const val LIGHT_GROUND = 0.2f

/** How much of the ink a dark soft face's fill is: Ink's #0E1116 becomes about #282C32. */
internal const val SOFT_FILL_INK = 0.115f
private const val SOFT_EDGE_TOP = 0.13f
private const val SOFT_EDGE_BOTTOM = 0.02f

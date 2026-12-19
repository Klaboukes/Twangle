package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * The outline of a string button: a circle (2.0's one look; 1.1's six styles each had their own, from
 * pebbles to neon tiles). The shape fills whatever box it is given; [StringChipSize] gives the box.
 */
val StringChipShape: Shape = CircleShape

/** A string button's size: 40 dp round. The tuner puts it inside a touch target of at least 48 dp each way. */
val StringChipSize: DpSize = DpSize(40.dp, 40.dp)

/**
 * A string button's fill when it isn't picked: the soft face's ([softFill], Phase 100; the high surface container
 * at 85 % on the background until then), as the round buttons above it. Its name is in the ink on it (Phase 65: it
 * was in the muted colour) and its edge the soft face's ([softEdge]); StylePaletteTest checks the name, light and
 * dark. In the high-contrast look ([isHighContrast], Phase 86) the background itself, the edge in the ink, as the
 * mock-up's pegs.
 */
fun stringChipFill(scheme: ColorScheme): Color = softFill(scheme)

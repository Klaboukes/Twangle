package io.github.klaboukes.twangle.core.designsystem.lens

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.klaboukes.twangle.core.designsystem.meter.ClassicDial
import io.github.klaboukes.twangle.core.designsystem.meter.ClassicLook
import io.github.klaboukes.twangle.core.designsystem.meter.FanGeometry
import io.github.klaboukes.twangle.core.designsystem.meter.LightArcLook
import io.github.klaboukes.twangle.core.settings.LensLook

/**
 * What the meter draws in its box for [look] (docs/architecture/v2-plan.md, *The meter*), from one [reading]: the
 * box is the meter's (on the page, no frame; ♭ and ♯ drawn by the meter), [wide] when the window is wider than tall
 * (the Light arc's fan opens less wide there; the strobe fills any box; Classic's dial keeps its 2 : 1 shape, [lensLookWidth]). A look only
 * draws: it decides nothing about in tune, takes no touches and says nothing.
 *
 * Classic ([ClassicLook], the default since Phase 78), the Light arc ([LightArcLook]) and the strobe ([StrobeLook]).
 * The trail ([TrailLook]) was the default from Phase 71 to 77 and is a Practice tool since.
 */
@Composable
fun BoxScope.LensLookArt(look: LensLook, reading: LensReading, wide: Boolean) {
    when (look) {
        LensLook.CLASSIC -> ClassicLook(reading)
        LensLook.LIGHT_ARC -> LightArcLook(reading, wide)
        LensLook.STROBE -> StrobeLook(reading)
    }
}

/**
 * How wide [look] draws, centred in a box of [size]: Classic's dial keeps its 2 : 1 shape, so in a box wider than that
 * (on its side) it is narrower; the Light arc and the strobe fill the box. The meter stands ♭ and ♯ at its ends, so
 * they stay by the dial on its side as upright (2026-12-03: they stood at the screen's edges, far from it).
 */
fun lensLookWidth(look: LensLook, size: Size): Float = when (look) {
    LensLook.CLASSIC -> ClassicDial(size).width
    LensLook.LIGHT_ARC, LensLook.STROBE -> size.width
}

/** Whether [look] leaves room inside for the note ([lensNoteSpot]): the dial and the fan do, the strobe's bands fill the box. */
fun lensHasNoteInside(look: LensLook): Boolean = look != LensLook.STROBE

/**
 * Where focus mode's note stands inside [look] in a box of [size] (2026-12-03, the owner's pick F2 of
 * docs/design/side-layout-preview.html: no ruler in focus mode, the note big inside the dial, as on many tuners): a
 * rectangle as high as the note's capitals and as wide as it may be, clear of the look's marks, or null for the
 * strobe ([lensHasNoteInside]). Classic: over the needle's hub, inside the numbers, the needle sweeping across it. The
 * Light arc: under the inner lights, in the fan's mouth. [dp] is px to a dp.
 */
fun lensNoteSpot(look: LensLook, size: Size, wide: Boolean, dp: Float): Rect? = when (look) {
    LensLook.CLASSIC -> ClassicDial(size).let { dial ->
        val middle = dial.cy - CLASSIC_NOTE_UP * dial.u
        Rect(
            left = dial.cx - CLASSIC_NOTE_HALF_WIDTH * dial.u,
            top = middle - CLASSIC_NOTE_CAP / 2f * dial.u,
            right = dial.cx + CLASSIC_NOTE_HALF_WIDTH * dial.u,
            bottom = middle + CLASSIC_NOTE_CAP / 2f * dial.u,
        )
    }
    LensLook.LIGHT_ARC -> FanGeometry(size, wide, dp).let { fan ->
        val middle = fan.pivotY - FAN_NOTE_UP * fan.u
        Rect(
            left = fan.cx - FAN_NOTE_HALF_WIDTH * fan.u,
            top = middle - FAN_NOTE_CAP / 2f * fan.u,
            right = fan.cx + FAN_NOTE_HALF_WIDTH * fan.u,
            bottom = middle + FAN_NOTE_CAP / 2f * fan.u,
        )
    }
    LensLook.STROBE -> null
}

// In the dial's units (340 across): the hub's ring reaches 7 up, the numbers' inner edges about 104 out.
private const val CLASSIC_NOTE_UP = 42f
private const val CLASSIC_NOTE_CAP = 38f
private const val CLASSIC_NOTE_HALF_WIDTH = 50f

// In the fan's units (the outer lights 148 out): the middle inner light 78 up, the end ones' about 54.
private const val FAN_NOTE_UP = 62f
private const val FAN_NOTE_CAP = 18f
private const val FAN_NOTE_HALF_WIDTH = 30f

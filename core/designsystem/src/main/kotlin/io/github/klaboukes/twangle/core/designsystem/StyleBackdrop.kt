package io.github.klaboukes.twangle.core.designsystem

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The background behind the screens: Ink's stage, the theme's background colour, which fades with a change of
 * brightness as the rest of the colours do ([COLOR_FADE_MS]). 1.1's six styles each had a picture here (stone
 * layers, velvet, a supergraphic, silk lines, a grid, halftone dots); 2.0 had none (Phase 67), a flat colour.
 *
 * Since Phase 100 (docs/design/quieter-finish-preview.html) the stage has depth: a soft light a third of the way
 * down, where the note and the meter are, and the colour falling off toward the far edges ([stageCentre],
 * [stageEdge]), under a fine grain that takes the flatness (and the bands a dark gradient shows on a phone's
 * screen) away. Nothing of it moves. The high-contrast look (Phase 86) keeps its flat black or white.
 *
 * While the tuner hears a note the whole stage is tinted toward the reading's tone ([tint], Phase 71: amber far
 * off, green in tune), [SCREEN_TINT_SHARE] of the way at most, as [tintedBackground] does for the bar's and rail's
 * fields. The tint is read while drawing, so a reading redraws the stage without recomposing anything, and the
 * light, the fall-off and the grain are made once per size and colours ([drawWithCache]): a redraw allocates
 * nothing.
 *
 * [grain] false leaves the grain out: the store's feature graphic, which Play shows too small for it to be seen and
 * whose file it made ten times as large.
 */
@Composable
fun StyleBackdrop(modifier: Modifier = Modifier, tint: ScreenTint? = LocalScreenTint.current, grain: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    val flat = scheme.isHighContrast
    val centre = stageCentre(scheme)
    val middle = scheme.background
    val edge = stageEdge(scheme)
    val grainInk = scheme.onSurface
    val grainAlpha = if (scheme.isLightGround) GRAIN_ON_LIGHT else GRAIN_ON_DARK
    val tile = remember(flat, grain) { if (flat || !grain) null else grainTile() }
    Spacer(
        modifier.drawWithCache {
            val depth = if (flat) null else depthPaint(size.width, size.height, centre, middle, edge)
            val specks = tile?.let { grainPaint(it, grainInk, grainAlpha) }
            // Whole pixels per speck, so the grain stays crisp.
            val speck = (density * GRAIN_SPECK_DP).roundToInt().coerceAtLeast(1).toFloat()
            onDrawBehind {
                if (depth == null) {
                    drawRect(tint.over(middle))
                    return@onDrawBehind
                }
                drawIntoCanvas { canvas ->
                    canvas.drawRect(0f, 0f, size.width, size.height, depth)
                    if (specks != null) {
                        canvas.save()
                        canvas.scale(speck, speck)
                        canvas.drawRect(0f, 0f, size.width / speck, size.height / speck, specks)
                        canvas.restore()
                    }
                }
                // The reading's tone over all of it: the same share of the way as tintedBackground goes.
                val tone = tint?.tone
                if (tone != null) {
                    val share = SCREEN_TINT_SHARE * tone.tintAmount.coerceIn(0f, 1f)
                    if (share > 0f) drawRect(tone.tintColour, alpha = share)
                }
            }
        },
    )
}

/**
 * The stage's colour where its light is brightest in [scheme] ([StyleBackdrop]): on a dark ground the background
 * lifted a little toward the ink and the accent, on a light one toward white. The high-contrast look: the
 * background itself.
 */
fun stageCentre(scheme: ColorScheme): Color = when {
    scheme.isHighContrast -> scheme.background
    scheme.isLightGround -> Color.White.copy(alpha = LIGHT_ON_LIGHT).compositeOver(scheme.background)
    else -> lerp(scheme.onSurface, scheme.primary, LIGHT_ACCENT_SHARE).copy(alpha = LIGHT_ON_DARK).compositeOver(scheme.background)
}

/**
 * The stage's colour at its far edges in [scheme] ([StyleBackdrop]): on a dark ground the background halfway to
 * black, on a light one a touch of the ink over it. The navigation bar's and rail's calm fields are this colour, so
 * they lie on the edge they are at without showing as a lighter band. The high-contrast look: the background itself.
 */
fun stageEdge(scheme: ColorScheme): Color = when {
    scheme.isHighContrast -> scheme.background
    scheme.isLightGround -> scheme.onSurface.copy(alpha = SHADE_ON_LIGHT).compositeOver(scheme.background)
    else -> Color.Black.copy(alpha = SHADE_ON_DARK).compositeOver(scheme.background)
}

/**
 * The paint that fills a stage [width] by [height] px with its depth: [centre] at the light, [middle] (the
 * background itself) from [DEPTH_MIDDLE_AT] of the way out, [edge] at the far edge. The light is [LIGHT_DOWN] of
 * the way down an upright screen, the oval reaching past the sides and to just under the bottom edge (the
 * mock-up's `radial-gradient(130% 76% at 50% 30%)`); on a screen on its side it is nearer the middle and the
 * colour falls off toward the short ends, where the rail is. Dithered, since a dark gradient bands otherwise.
 */
private fun depthPaint(width: Float, height: Float, centre: Color, middle: Color, edge: Color): Paint {
    val upright = height >= width
    val gradient = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(centre.toArgb(), middle.toArgb(), edge.toArgb()),
        floatArrayOf(0f, DEPTH_MIDDLE_AT, 1f),
        Shader.TileMode.CLAMP,
    )
    // A circle of radius 1 at the origin, stretched to the oval and moved to the light's place.
    gradient.setLocalMatrix(
        Matrix().apply {
            if (upright) setScale(width * OVAL_ACROSS, height * OVAL_ALONG) else setScale(width * OVAL_ALONG_SIDEWAYS, height * OVAL_ACROSS)
            postTranslate(width / 2f, height * if (upright) LIGHT_DOWN else LIGHT_DOWN_SIDEWAYS)
        },
    )
    return Paint().apply {
        shader = gradient
        asFrameworkPaint().isDither = true
    }
}

/** The paint that lays [tile] over the stage, repeated, in [ink] at [alpha]; its specks drawn unsmoothed. */
private fun grainPaint(tile: ImageBitmap, ink: Color, alpha: Float): Paint = Paint().apply {
    shader = ImageShader(tile, TileMode.Repeated, TileMode.Repeated)
    filterQuality = FilterQuality.None
    colorFilter = ColorFilter.tint(ink)
    this.alpha = alpha
}

/**
 * The grain's tile, [GRAIN_TILE] specks square: each speck white at a strength of its own, a third of them not
 * there at all and a fifth in full ([grainStrength]). The same every time (a fixed seed), so a picture of the
 * screen is the same on every run.
 */
private fun grainTile(): ImageBitmap {
    val random = Random(GRAIN_SEED)
    val pixels = IntArray(GRAIN_TILE * GRAIN_TILE) { ((grainStrength(random.nextFloat()) * 255f).roundToInt() shl 24) or 0xFFFFFF }
    return Bitmap.createBitmap(pixels, GRAIN_TILE, GRAIN_TILE, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** How strongly a speck shows, 0 to 1, for a [random] number 0 to 1: the mock-up's noise, its faint third cut away. */
internal fun grainStrength(random: Float): Float = (random * 2.2f - 0.75f).coerceIn(0f, 1f)

/** How far out the stage is the background itself: nearer the light it is lighter, farther out darker. */
private const val DEPTH_MIDDLE_AT = 0.54f

/** The oval's reach, as a share of the screen: across an upright screen's width, and along its height. */
private const val OVAL_ACROSS = 1.3f
private const val OVAL_ALONG = 0.76f

/** Along a screen on its side the oval reaches a little past the short ends' middles, so they are darker but not black. */
private const val OVAL_ALONG_SIDEWAYS = 0.62f

/** How far down the light is: where the note and the meter are upright, nearer the middle on a screen on its side. */
private const val LIGHT_DOWN = 0.3f
private const val LIGHT_DOWN_SIDEWAYS = 0.45f

/** The light on a dark ground: the ink mixed this far toward the accent, at this strength over the background. */
private const val LIGHT_ACCENT_SHARE = 0.6f
private const val LIGHT_ON_DARK = 0.08f

/** The light on a light ground: white at this strength over the background. */
private const val LIGHT_ON_LIGHT = 0.6f

/**
 * The far edges: black at this strength over a dark background, the ink at this strength over a light one (more of
 * it and light Ink's accent, a picked tab's name, falls under 4.5:1 there; SoftFaceTest).
 */
private const val SHADE_ON_DARK = 0.5f
private const val SHADE_ON_LIGHT = 0.025f

/** The grain: specks of the ink at this strength at most, each [GRAIN_SPECK_DP] across, the tile [GRAIN_TILE] of them square. */
private const val GRAIN_ON_DARK = 0.055f
private const val GRAIN_ON_LIGHT = 0.03f
private const val GRAIN_SPECK_DP = 0.4f
private const val GRAIN_TILE = 128
private const val GRAIN_SEED = 97

/**
 * What tints the screen ([ScreenTint]): a colour and how much of it shows, 0 to 1 (0: no tint). Both are read
 * while drawing, on every frame a reading changes them, so reading them must allocate nothing.
 */
@Stable
interface ScreenTone {
    val tintColour: Color
    val tintAmount: Float
}

/**
 * The app's one screen tint (Phase 71): the screen that hears notes (the tuner) puts its [tone] here while it
 * shows and takes it away when it goes; the backdrop ([StyleBackdrop]) and the navigation bar's and rail's
 * calm fields, which lie over the backdrop, draw their colour through it ([over]), so no strip shows
 * untinted. Null: nothing tints the screen.
 */
@Stable
class ScreenTint {
    var tone: ScreenTone? by mutableStateOf(null)
}

/** The app's [ScreenTint], provided by the app around every screen; none in previews and UI tests that don't give one. */
val LocalScreenTint = staticCompositionLocalOf<ScreenTint?> { null }

/** [background] as the screen shows it now, with this tint's tone over it ([tintedBackground]); read it while drawing. */
fun ScreenTint?.over(background: Color): Color {
    val tone = this?.tone ?: return background
    return tintedBackground(background, tone.tintColour, tone.tintAmount)
}

/**
 * The background tinted toward [tone]: [SCREEN_TINT_SHARE] of the way at full [amount] (the mock-up's
 * `color-mix(tone 14%, background)`), none at 0, so the tint fades with the reading's presence. Allocates nothing.
 */
fun tintedBackground(background: Color, tone: Color, amount: Float): Color {
    val share = SCREEN_TINT_SHARE * amount.coerceIn(0f, 1f)
    if (share <= 0f) return background
    return Color(
        red = background.red + (tone.red - background.red) * share,
        green = background.green + (tone.green - background.green) * share,
        blue = background.blue + (tone.blue - background.blue) * share,
        alpha = background.alpha,
    )
}

/** How far the screen is tinted toward the reading's tone at most (docs/architecture/v2-plan.md, *The lens*, Colours). */
const val SCREEN_TINT_SHARE = 0.14f

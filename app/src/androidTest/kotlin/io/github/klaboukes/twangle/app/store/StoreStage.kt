package io.github.klaboukes.twangle.app.store

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import io.github.klaboukes.twangle.core.designsystem.SCREEN_TINT_SHARE
import io.github.klaboukes.twangle.core.designsystem.isHighContrast
import io.github.klaboukes.twangle.core.designsystem.stageCentre
import io.github.klaboukes.twangle.core.designsystem.stageEdge
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The app's stage (`StyleBackdrop` in dark Ink: its light, its fall-off and its grain) as it lies behind one saved
 * screen, and running on past that screen's edges, so a part cut from the screen lies on a store picture without its
 * edges showing. Until 2026-12-21 the canvas had one flat colour round the cut; since the stage has depth (Phase 100)
 * that showed every cut as a box.
 *
 * [window] is the app's window in pixels and [origin] where the saved screen starts in it (the status bar is cut off);
 * [tone] is what a heard note tints the stage toward, null without one.
 *
 * `StyleBackdrop` can only fill its own window, so its shape is written down here once more: the constants below are its
 * own. When the two part, the pictures fail (`StoreScreenshots.checkStage`) rather than show it.
 */
class StoreStage(
    private val window: IntSize,
    private val origin: IntOffset,
    private val scheme: ColorScheme,
    density: Float,
    private val tone: Color?,
) {
    private val speck = (density * GRAIN_SPECK_DP).roundToInt().coerceAtLeast(1).toFloat()

    /** The stage behind [area], in the saved screen's pixels; [area] may run past the screen on every side. */
    fun behind(area: IntRect): Bitmap {
        val bitmap = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (scheme.isHighContrast) {
            canvas.drawColor(scheme.background.toArgb())
            return bitmap
        }
        // From here on in the window's pixels.
        val left = (area.left + origin.x).toFloat()
        val top = (area.top + origin.y).toFloat()
        canvas.translate(-left, -top)
        val right = left + area.width
        val bottom = top + area.height
        canvas.drawRect(left, top, right, bottom, depth())
        canvas.save()
        canvas.scale(speck, speck)
        canvas.drawRect(left / speck, top / speck, right / speck, bottom / speck, grain())
        canvas.restore()
        if (tone != null) canvas.drawColor(tone.copy(alpha = SCREEN_TINT_SHARE).toArgb())
        return bitmap
    }

    private fun depth() = Paint().apply {
        shader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(stageCentre(scheme).toArgb(), scheme.background.toArgb(), stageEdge(scheme).toArgb()),
            floatArrayOf(0f, DEPTH_MIDDLE_AT, 1f),
            Shader.TileMode.CLAMP,
        ).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(window.width * OVAL_ACROSS, window.height * OVAL_ALONG)
                    postTranslate(window.width / 2f, window.height * LIGHT_DOWN)
                },
            )
        }
        isDither = true
    }

    private fun grain() = Paint().apply {
        val random = Random(GRAIN_SEED)
        val pixels = IntArray(GRAIN_TILE * GRAIN_TILE) {
            (((random.nextFloat() * 2.2f - 0.75f).coerceIn(0f, 1f) * 255f).roundToInt() shl 24) or 0xFFFFFF
        }
        val tile = Bitmap.createBitmap(pixels, GRAIN_TILE, GRAIN_TILE, Bitmap.Config.ARGB_8888)
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        isFilterBitmap = false
        colorFilter = PorterDuffColorFilter(scheme.onSurface.toArgb(), PorterDuff.Mode.SRC_IN)
        alpha = (GRAIN_ON_DARK * 255f).roundToInt()
    }

    /** `StyleBackdrop`'s own figures, for an upright dark screen. */
    private companion object {
        const val DEPTH_MIDDLE_AT = 0.54f
        const val OVAL_ACROSS = 1.3f
        const val OVAL_ALONG = 0.76f
        const val LIGHT_DOWN = 0.3f
        const val GRAIN_ON_DARK = 0.055f
        const val GRAIN_SPECK_DP = 0.4f
        const val GRAIN_TILE = 128
        const val GRAIN_SEED = 97
    }
}

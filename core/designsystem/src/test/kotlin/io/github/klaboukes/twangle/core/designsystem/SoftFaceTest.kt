package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quieter finish (Phase 100; docs/architecture/ui-meter-and-styles.md, *Visual styles*): the controls' soft
 * faces ([softFill], [softEdge]) and the stage's depth ([stageCentre], [stageEdge]), light and dark, and the
 * high-contrast look, which keeps its plain faces, strong edges and flat stage.
 */
class SoftFaceTest {

    private val ink = listOf(false, true).map { dark -> (if (dark) "dark" else "light") to paletteFor(dark).toColorScheme(dark) }
    private val highContrast = listOf(false, true).map { dark ->
        (if (dark) "high contrast dark" else "high contrast light") to paletteFor(dark, highContrast = true).toColorScheme(dark)
    }

    @Test
    fun `a soft face is opaque, so it stays as it is while the tuner tints the stage under it`() {
        for ((name, scheme) in ink + highContrast) assertEquals(name, 1f, softFill(scheme).alpha, 0f)
    }

    @Test
    fun `text reads on a soft face`() {
        for ((name, scheme) in ink) {
            val fill = softFill(scheme)
            // The ink and the muted text at the 7:1 the owner reads at low brightness (a card's description is
            // muted): dark Ink's own muted comes to 6.5:1 on the fill, so a soft face takes it toward the ink.
            assertContrast("$name ink on a soft face", scheme.onSurface, fill, LOW_BRIGHTNESS_TEXT)
            assertContrast("$name muted on a soft face", softFaceMuted(scheme), fill, LOW_BRIGHTNESS_TEXT)
            // The accent and the green (a chord's root, a tick) as text.
            assertContrast("$name accent on a soft face", scheme.primary, fill, AA_TEXT)
        }
    }

    @Test
    fun `the muted text on a soft face is the muted colour where that reads, and still below the ink where it does not`() {
        val (light, dark) = ink.map { it.second }
        assertEquals("light", light.onSurfaceVariant, softFaceMuted(light))
        assertTrue("dark: lighter than the muted colour", softFaceMuted(dark).luminance() > dark.onSurfaceVariant.luminance())
        // Still a step under the ink, so a card's name stands over its description.
        assertTrue("dark: under the ink", contrast(dark.onSurface, softFaceMuted(dark)) >= 1.5f)
        for ((name, scheme) in highContrast) assertEquals(name, scheme.onSurface, softFaceMuted(scheme))
    }

    @Test
    fun `a line between the rows on a soft face shows on it, and is the ink in the high-contrast look`() {
        for ((name, scheme) in ink) {
            val fill = softFill(scheme)
            val line = softFaceLine(scheme).compositeOver(fill)
            assertTrue("$name: ${contrast(line, fill)} to 1", contrast(line, fill) >= 1.2f)
        }
        for ((name, scheme) in highContrast) assertEquals(name, scheme.onSurface, softFaceLine(scheme))
    }

    @Test
    fun `a soft face lifts off the stage wherever it stands`() {
        for ((name, scheme) in ink) {
            val fill = softFill(scheme).luminance()
            for ((where, stage) in listOf("the light" to stageCentre(scheme), "the background" to scheme.background, "the far edge" to stageEdge(scheme))) {
                assertTrue("$name: a soft face is lighter than $where", fill > stage.luminance())
            }
        }
    }

    @Test
    fun `a soft face lifts off a floating panel as it does off the stage, and the ink still reads on it`() {
        for ((name, scheme) in ink) {
            val panel = scheme.surfaceContainerHigh
            val fill = softFill(scheme, ground = panel)
            assertEquals(name, 1f, fill.alpha, 0f)
            // Over the background alone a dark face was as dark as the panel (1.06:1, a little under it).
            assertTrue("$name: a face on a panel is lighter than the panel", fill.luminance() > panel.luminance())
            assertTrue("$name: ${contrast(fill, panel)} to 1 off the panel", contrast(fill, panel) >= contrast(softFill(scheme), scheme.background) - 0.1f)
            assertContrast("$name ink on a face on a panel", scheme.onSurface, fill, LOW_BRIGHTNESS_TEXT)
        }
        for ((name, scheme) in highContrast) assertEquals(name, scheme.background, softFill(scheme, ground = scheme.surfaceContainerHigh))
    }

    @Test
    fun `the high-contrast look keeps its plain face and its edge in the ink, thicker`() {
        for ((name, scheme) in highContrast) {
            assertEquals(name, scheme.background, softFill(scheme))
            val edge = softEdge(scheme, HIGH_CONTRAST_LINES)
            assertEquals(name, SolidColor(scheme.onSurface), edge.brush)
            assertEquals(name, 1.dp * HIGH_CONTRAST_LINES, edge.width)
        }
    }

    @Test
    fun `a soft edge is a hairline that never thickens in Ink`() {
        for ((name, scheme) in ink) assertEquals(name, 1.dp, softEdge(scheme, HIGH_CONTRAST_LINES).width)
    }

    @Test
    fun `the segmented switch's segments have no lines of their own in Ink and keep them in the high-contrast look`() {
        for ((name, scheme) in ink) assertEquals(name, Color.Transparent, segmentEdge(scheme))
        for ((name, scheme) in highContrast) assertEquals(name, scheme.outline, segmentEdge(scheme))
    }

    @Test
    fun `the stage is lightest at its light and darkest at its far edge`() {
        for ((name, scheme) in ink) {
            val centre = stageCentre(scheme).luminance()
            val middle = scheme.background.luminance()
            val edge = stageEdge(scheme).luminance()
            assertTrue("$name: $centre > $middle > $edge", centre > middle && middle > edge)
        }
    }

    @Test
    fun `text reads on the stage from its light to its far edge`() {
        for ((name, scheme) in ink) {
            for ((where, stage) in listOf("the light" to stageCentre(scheme), "the far edge" to stageEdge(scheme))) {
                assertContrast("$name ink on $where", scheme.onSurface, stage, LOW_BRIGHTNESS_TEXT)
                assertContrast("$name muted on $where", scheme.onSurfaceVariant, stage, AA_TEXT)
                // A picked tab's name is in the accent, on the far edge's colour.
                assertContrast("$name accent on $where", scheme.primary, stage, AA_TEXT)
            }
        }
    }

    @Test
    fun `the high-contrast look's stage is flat`() {
        for ((name, scheme) in highContrast) {
            assertEquals(name, scheme.background, stageCentre(scheme))
            assertEquals(name, scheme.background, stageEdge(scheme))
        }
    }

    @Test
    fun `a third of the grain's specks are not there and a fifth are in full`() {
        val strengths = (0 until 1000).map { grainStrength(it / 999f) }
        assertEquals(0f, strengths.first(), 0f)
        assertEquals(1f, strengths.last(), 0f)
        assertEquals(0.34f, strengths.count { it == 0f } / 1000f, 0.01f)
        assertEquals(0.2f, strengths.count { it == 1f } / 1000f, 0.01f)
        assertTrue(strengths.zipWithNext().all { (a, b) -> b >= a })
    }

    private fun assertContrast(what: String, fg: Color, bg: Color, minimum: Float) {
        val ratio = contrast(fg, bg)
        assertTrue("$what: $ratio to 1, needs $minimum", ratio >= minimum)
    }

    private companion object {
        const val AA_TEXT = 4.5f
        const val LOW_BRIGHTNESS_TEXT = 7f
    }
}

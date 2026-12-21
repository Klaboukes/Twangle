package io.github.klaboukes.twangle.core.designsystem.meter

import androidx.compose.ui.graphics.compositeOver
import io.github.klaboukes.twangle.core.designsystem.contrast
import io.github.klaboukes.twangle.core.designsystem.softFill
import io.github.klaboukes.twangle.core.designsystem.stageCentre
import io.github.klaboukes.twangle.core.designsystem.stageEdge
import io.github.klaboukes.twangle.core.designsystem.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlitLightTest {

    private fun roles(dark: Boolean): MeterRoles {
        val tokens = tokensFor(dark)
        val scheme = tokens.scheme
        return MeterRoles(scheme.onSurface, scheme.onSurfaceVariant, scheme.outlineVariant, scheme.primary, tokens.inTune, dark)
    }

    /** On Settings' dark Meter card they were gone (1.01 to 1, 2026-12-21): the card is lighter than the stage. */
    @Test
    fun `the Light arc's unlit lights show on the dark stage and on a dark Meter card`() {
        val scheme = tokensFor(dark = true).scheme
        for ((where, ground) in listOf(
            "the stage's light" to stageCentre(scheme),
            "the background" to scheme.background,
            "the far edge" to stageEdge(scheme),
            "a Meter card" to softFill(scheme),
        )) {
            val ratio = contrast(unlitLight(roles(dark = true)).compositeOver(ground), ground)
            assertTrue("on $where: $ratio to 1", ratio >= 1.2f)
        }
    }

    @Test
    fun `in light they are the track colour, quiet on white`() {
        val roles = roles(dark = false)
        assertEquals(roles.track.copy(alpha = 0.7f), unlitLight(roles))
    }
}

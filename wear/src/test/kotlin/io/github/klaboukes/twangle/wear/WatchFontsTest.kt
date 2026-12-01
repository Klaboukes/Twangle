package io.github.klaboukes.twangle.wear

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The watch draws in the phone's faces (Phase 95), copied into `:wear` rather than shared, as [WatchColors] are: this
 * fails if a copy drifts from the phone's file in `:core:designsystem` (copy it again).
 */
class WatchFontsTest {

    // Gradle runs unit tests in the module folder.
    private val watch = File("src/main/res/font")
    private val phone = File("../core/designsystem/src/main/res/font")

    @Test
    fun theWatchsNunitoIsThePhones() {
        assertArrayEquals(File(phone, "nunito.ttf").readBytes(), File(watch, "nunito.ttf").readBytes())
    }

    @Test
    fun theWatchsMusicSignsAreThePhones() {
        assertArrayEquals(File(phone, "music_signs.ttf").readBytes(), File(watch, "music_signs.ttf").readBytes())
    }

    /** Every text the watch's theme sets (the list, its settings, the picker), in the phone's Nunito, as the face. */
    @Test
    fun everyStyleOfTheWatchsThemeIsNunito() {
        val t = WatchTypography
        val styles = listOf(
            t.displayLarge, t.displayMedium, t.displaySmall, t.titleLarge, t.titleMedium, t.titleSmall,
            t.labelLarge, t.labelMedium, t.labelSmall, t.bodyLarge, t.bodyMedium, t.bodySmall, t.bodyExtraSmall,
            t.numeralExtraLarge, t.numeralLarge, t.numeralMedium, t.numeralSmall, t.numeralExtraSmall,
        ).map { it.fontFamily } + listOf(t.arcLarge, t.arcMedium, t.arcSmall).map { it.fontFamily }
        for (family in styles) assertEquals(WatchFont, family)
    }
}

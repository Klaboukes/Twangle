package io.github.klaboukes.twangle.wear

import org.junit.Assert.assertArrayEquals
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
}

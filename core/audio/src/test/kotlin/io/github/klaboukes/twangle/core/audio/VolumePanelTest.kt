package io.github.klaboukes.twangle.core.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumePanelTest {

    @Test
    fun theVolumePanelShowsOnlyAtVolumeZero() {
        assertTrue(AudioOutput.showsVolumePanel(volume = 0, screenReader = false))
        assertFalse(AudioOutput.showsVolumePanel(volume = 1, screenReader = false))
        assertFalse(AudioOutput.showsVolumePanel(volume = 15, screenReader = false))
    }

    /** Its window took TalkBack's focus to the screen's first stop (Phase 99). */
    @Test
    fun theVolumePanelNeverShowsWhileAScreenReaderIsOn() {
        assertFalse(AudioOutput.showsVolumePanel(volume = 0, screenReader = true))
    }
}

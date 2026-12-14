package io.github.klaboukes.twangle.core.audio

import io.github.klaboukes.twangle.core.audio.VolumeOffNotice.Companion.QUIET_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeOffNoticeTest {

    @Test
    fun saidOnlyAtVolumeZeroWithAScreenReader() {
        assertTrue(VolumeOffNotice.says(volume = 0, screenReader = true, nowMillis = 0, lastSaidMillis = null))
        assertFalse(VolumeOffNotice.says(volume = 1, screenReader = true, nowMillis = 0, lastSaidMillis = null))
        assertFalse(VolumeOffNotice.says(volume = 15, screenReader = true, nowMillis = 0, lastSaidMillis = null))
        // Without one the volume panel says it.
        assertFalse(VolumeOffNotice.says(volume = 0, screenReader = false, nowMillis = 0, lastSaidMillis = null))
    }

    /** The panel and the word never both: exactly one of them at volume 0. */
    @Test
    fun theWordAndThePanelNeverMeet() {
        for (screenReader in listOf(false, true)) {
            val panel = AudioOutput.showsVolumePanel(volume = 0, screenReader = screenReader)
            val word = VolumeOffNotice.says(volume = 0, screenReader = screenReader, nowMillis = 0, lastSaidMillis = null)
            assertTrue("screen reader $screenReader", panel != word)
        }
    }

    @Test
    fun notSaidAgainWithinTheQuietTime() {
        assertFalse(VolumeOffNotice.says(0, true, nowMillis = 1_000 + QUIET_MILLIS - 1, lastSaidMillis = 1_000))
        assertTrue(VolumeOffNotice.says(0, true, nowMillis = 1_000 + QUIET_MILLIS, lastSaidMillis = 1_000))
    }

    /** Six pegs' tones a few seconds apart, then one more after a pause: said twice in all. */
    @Test
    fun aRoundOfSoundsHearsItOnce() {
        var now = 10_000L
        val notice = VolumeOffNotice { now }
        val said = mutableListOf<Boolean>()
        repeat(6) {
            said += notice.saysNow(volume = 0, screenReader = true)
            now += 3_000
        }
        assertEquals(listOf(true, false, false, false, false, false), said)
        now += QUIET_MILLIS
        assertTrue(notice.saysNow(volume = 0, screenReader = true))
    }

    /** A start with the volume up, or with no screen reader, isn't a saying and doesn't start the quiet time. */
    @Test
    fun aStartThatSaysNothingLeavesTheNextFree() {
        var now = 0L
        val notice = VolumeOffNotice { now }
        assertFalse(notice.saysNow(volume = 5, screenReader = true))
        assertFalse(notice.saysNow(volume = 0, screenReader = false))
        now += 1_000
        assertTrue(notice.saysNow(volume = 0, screenReader = true))
    }
}

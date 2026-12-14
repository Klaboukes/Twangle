package io.github.klaboukes.twangle.core.audio

import android.media.MediaRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AudioSourceSelectorTest {

    @Test
    fun `unprocessed is tried first when supported, voice recognition second`() {
        assertEquals(
            listOf(AudioInput.UNPROCESSED, AudioInput.VOICE_RECOGNITION),
            AudioSourceSelector.candidates(supportsUnprocessed = true),
        )
    }

    @Test
    fun `only voice recognition when unprocessed is unsupported`() {
        assertEquals(listOf(AudioInput.VOICE_RECOGNITION), AudioSourceSelector.candidates(supportsUnprocessed = false))
    }

    @Test
    fun `with a screen reader on unprocessed is tried first even where the device doesn't report it`() {
        // TalkBack keeps quiet while another app records with voice recognition (found on the Galaxy S26), and on the
        // Galaxy Watch 5 it cut its speech as the tuner's microphone opened.
        assertEquals(
            listOf(AudioInput.UNPROCESSED, AudioInput.VOICE_RECOGNITION),
            AudioSourceSelector.candidates(supportsUnprocessed = false, screenReaderOn = true),
        )
        assertEquals(
            listOf(AudioInput.UNPROCESSED, AudioInput.VOICE_RECOGNITION),
            AudioSourceSelector.candidates(supportsUnprocessed = true, screenReaderOn = true),
        )
    }

    @Test
    fun `inputs map to the matching Android sources`() {
        assertEquals(MediaRecorder.AudioSource.UNPROCESSED, AudioInput.UNPROCESSED.androidSource)
        assertEquals(MediaRecorder.AudioSource.VOICE_RECOGNITION, AudioInput.VOICE_RECOGNITION.androidSource)
    }

    @Test
    fun `sources with AGC or noise suppression are never used`() {
        val forbidden = setOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        for (input in AudioInput.entries) {
            assertFalse("$input uses a processed source", input.androidSource in forbidden)
        }
    }
}

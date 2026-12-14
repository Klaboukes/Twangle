package io.github.klaboukes.twangle.core.audio

import android.media.AudioManager
import android.media.MediaRecorder

/**
 * A microphone input the tuner may use. Only sources without automatic gain control and noise
 * suppression are listed: those would distort pitch and level. `MIC` and `VOICE_COMMUNICATION`
 * are deliberately absent (CLAUDE.md, hard rule 5).
 */
enum class AudioInput(val androidSource: Int) {
    /** Raw microphone signal. Optional on Android; see [AudioSourceSelector.supportsUnprocessed]. */
    UNPROCESSED(MediaRecorder.AudioSource.UNPROCESSED),

    /** Tuned for speech recognition, which Android requires to have AGC and noise suppression off. */
    VOICE_RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION),
}

/** Picks which [AudioInput]s to try, best first. */
object AudioSourceSelector {

    /**
     * Inputs to try in order: [AudioInput.UNPROCESSED] when the device reports support for it,
     * then [AudioInput.VOICE_RECOGNITION] as the fallback. The recorder moves on to the next one if
     * an input fails to open, or records only zeros ([FallbackReader]).
     *
     * While a screen reader is on ([screenReaderOn]) unprocessed is tried first even where the device
     * doesn't report it: TalkBack keeps quiet about changes on screen (a live region, the tuner's reading)
     * while another app records with `VOICE_RECOGNITION` into the room, so a dictating player isn't talked
     * over, and the tuner's reading was never said (an Accessible Android review, found on the Galaxy S26,
     * Android 17, 2026-12-12); on the Galaxy Watch 5 it also cut what it was saying as the tuner's
     * microphone opened, the first "Play a string" (2026-12-14). Neither happens with unprocessed.
     * The S26 doesn't report unprocessed, yet records it as loud as voice recognition, and the watch
     * records it too; a device where it fails or records only zeros falls back as before.
     */
    fun candidates(supportsUnprocessed: Boolean, screenReaderOn: Boolean = false): List<AudioInput> =
        if (supportsUnprocessed || screenReaderOn) {
            listOf(AudioInput.UNPROCESSED, AudioInput.VOICE_RECOGNITION)
        } else {
            listOf(AudioInput.VOICE_RECOGNITION)
        }

    /** Whether the device says it supports the unprocessed source (it is optional on Android). */
    fun supportsUnprocessed(audioManager: AudioManager): Boolean =
        audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED).toBoolean()
}

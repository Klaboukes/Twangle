package io.github.klaboukes.twangle.core.audio

import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plays the sound guide's sounds (`GuideSounds` in `:core:dsp`), in the note being tuned: a high beat for a string too
 * high ([GuidePulse.LOOSEN]), a low one for too low ([GuidePulse.TIGHTEN]), a soft chord in tune ([GuidePulse.IN_TUNE]). The tuner calls it from its analysis thread a few times a second at most; [play] and [stop] return at once.
 */
interface GuideSoundPlayer {

    /**
     * True from [play] until the sound has left the speaker (or failed to play). While it is true the tuner sets the
     * microphone's frames aside, as for a reference tone: it would hear the guide's own sound.
     */
    val isSounding: StateFlow<Boolean>

    /**
     * Plays [pulse]'s sound now ([GuidePulse.NONE] plays nothing) for a string tuned to [targetHz], the in-tune chord
     * [inTuneSeconds] long, a beat as long as [closeness] says (0 far off, 1 at the in-tune window's edge;
     * `VibrationGuide.closeness`).
     */
    fun play(pulse: GuidePulse, targetHz: Float, inTuneSeconds: Float, closeness: Float = 0f)

    /** Stops a sound that is playing (a fade of a few ms), e.g. when the tuner is left. */
    fun stop()

    companion object {
        /** No sound: previews, and tests that don't listen for it. */
        val NONE: GuideSoundPlayer = object : GuideSoundPlayer {
            override val isSounding: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

            override fun play(pulse: GuidePulse, targetHz: Float, inTuneSeconds: Float, closeness: Float) = Unit

            override fun stop() = Unit
        }
    }
}

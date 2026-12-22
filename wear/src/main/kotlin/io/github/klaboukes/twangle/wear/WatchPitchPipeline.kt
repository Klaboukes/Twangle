package io.github.klaboukes.twangle.wear

import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.watching
import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import io.github.klaboukes.twangle.core.dsp.guide.GuideTiming
import io.github.klaboukes.twangle.core.dsp.guide.VibrationGuide
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.pitch.AnalysisSettings
import io.github.klaboukes.twangle.core.dsp.pitch.PitchChain
import io.github.klaboukes.twangle.core.dsp.pitch.PitchRange
import io.github.klaboukes.twangle.core.dsp.pitch.SignalGate
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import io.github.klaboukes.twangle.core.dsp.smoothing.StayInTune
import io.github.klaboukes.twangle.core.dsp.smoothing.StringTracker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Where the pipeline reads the pitch of A from, once a frame: whole Hz in [NoteMapper]'s range ([watchA4]). A plain
 * float (no lambda's boxed `Float`), so the frame loop allocates nothing.
 */
fun interface WatchA4Source {
    fun hz(): Float

    companion object {
        /** 440 Hz, always. */
        val DEFAULT = WatchA4Source { NoteMapper.DEFAULT_A4_HZ }
    }
}

/**
 * The watch's chromatic tuner chain, the phone's pitch engine from `:core:dsp` without the phone's
 * extras (reception, tips, strum check): microphone → [PitchChain] (the phone's own frame chain:
 * `FrameAssembler` → [SignalGate] → `SustainCheck` → YIN → noise floor, standard range) →
 * [PitchSmoother] → note and cents (docs/architecture/signal-pipeline.md), and
 * the phone's [InTuneDetector] (within 2 cents for 300 ms, released past 4, a string plucked again past 7 for
 * half a second) for the in-tune ring.
 *
 * Whether a string *stayed* in tune, a second in all within that window ([StayInTune], as on the phone), goes with the
 * reading, so a string counts as tuned only then. Silence keeps the time, the motor's and the voice's frames count as
 * unheard, and another string starts it over.
 *
 * With Any note ([tuning] null) the watch names any note, but is worn by a player with a guitar, so its smoother knows
 * the strings of standard tuning as the phone's does in guitar mode: the next string plucked over the last one still
 * ringing, two octaves or a twelfth away (low E → high E, low E → B, A → high E), is followed as soon as its frames rise
 * 7 dB, rather than held for a second as a likely slip (`PitchSmoother.strings`, docs/architecture/signal-pipeline.md,
 * *Smoothing*).
 *
 * With a tuning picked (Phase 95, [tuning], read every frame so a new pick takes effect on the next) the watch tunes as
 * the phone does in guitar mode: the smoother knows that tuning's strings, the string played is picked by itself
 * ([StringTracker], the phone's), and the note shown is that string's, its cents measured against it, unwrapped, an
 * octave-off reading folded onto it. A tuning whose lowest string needs it (a bass, a cello, a 7-string) listens in the
 * low range ([PitchRange.forLowestNote]: the longer window, twice the CPU), as on the phone. A new pick starts afresh:
 * the reading shown goes at once.
 *
 * Notes and strings are measured against the pitch of A ([a4Hz], Phase 95: the phone's reference pitch, 415–466 Hz),
 * read every frame as the tuning is: a new pitch starts afresh in the same way, with the low range chosen again for it
 * (a bass's low B at 415 Hz may need it where at 440 it doesn't).
 *
 * Frame sizes follow the recorder's sample rate ([AnalysisSettings.forSampleRate]), so a watch
 * that records at 16 kHz gets the same ≈ 85 ms window and ≈ 21 ms hop as a phone at 48 kHz, also
 * when the microphone opens at another rate than the recorder expected.
 *
 * A note that is lost for a moment stays on screen for [HOLD_SECONDS], and keeps "in tune" if
 * the same note comes back, so the watch never flickers between a reading and "Play a note".
 *
 * The moment a note comes in tune the watch taps the wrist ([WatchInTuneTap]), and the microphone,
 * in the same case, hears the motor's short buzz. So the pipeline looks away for as long as that
 * buzz can be in a frame ([TAP_SECONDS] plus one window): the reading, already in tune, holds still
 * meanwhile instead of being nudged a few cents (`WatchPitchPipelineTest` mixes a motor's buzz in at
 * the tap).
 *
 * While a screen reader's voice plays ([screenReaderSpeech], Phase 81: TalkBack saying the reading through the
 * watch's speaker) and for [ScreenReaderSpeech.TAIL_SECONDS] after, the frames are passed by the same way and the
 * reading holds still; the smoothing then starts afresh, so nothing of the voice is read as a note and a spoken
 * reading can't set off the next one. The voice is watched only while [states] is collected, and only while a screen
 * reader is on (Wear OS's TalkBack plays with the phone's usage: checked on the Galaxy Watch 5, 2026-11-07).
 *
 * With the vibration guide on ([guideOn], Phase 85), [guideVibrator] taps the wrist while a note is shown: once to
 * tighten, twice to loosen, quicker as it nears the note, quiet within its last 2 cents, one long buzz on coming in tune
 * ([VibrationGuide] with the watch's [GuideTiming.WATCH], fed what the watch shows each frame, so the taps, the word and
 * the colour agree); the buzz then takes the place of the screen's in-tune tap. The microphone hears every pulse, so the
 * pipeline looks away for each as for the tap ([guideFrames]: the pulse's length plus the tap's margins and one window),
 * the reading holding still; with nothing shown the guide is quiet, so the motor can never make a note on its own.
 * While a screen reader's voice is set aside the guide waits (its time stands still), so it never taps on a stale
 * reading. It stops the moment [states] ends or [guideOn] turns false.
 *
 * Everything is made once per collection and the per-frame loop allocates nothing: a new
 * [WatchTunerState] is only emitted when what the watch shows changes (the note or the whole
 * cents, or whether it is in tune or has stayed so), a few times a second at most while a note rings. DSP runs on [dspDispatcher].
 */
class WatchPitchPipeline(
    private val recorder: AudioRecorder,
    private val a4Hz: WatchA4Source = WatchA4Source.DEFAULT,
    private val dspDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
    private val guideVibrator: WatchGuideVibrator = WatchGuideVibrator.NONE,
    private val guideOn: () -> Boolean = { false },
    private val tuning: () -> Tuning? = { null },
) {

    /** [WatchTunerState.Listening] first, then each change of the reading. Failures end the flow. */
    fun states(): Flow<WatchTunerState> = flow {
        var analysis = Analysis(supportedRate())
        val smoother = PitchSmoother()
        val strings = StringTracker()
        var mapper = NoteMapper(a4Hz.hz())
        val inTune = InTuneDetector()
        val stay = StayInTune()
        var stayMidi = NO_NOTE
        val guide = VibrationGuide(GuideTiming.WATCH)
        var guiding = false
        var lostFrames = 0
        var shownMidi = NO_NOTE
        var shownCents = 0
        var shownInTune = false
        var shownStayed = false
        var shownString = NO_STRING
        var picked = tuning()
        var range = rangeFor(picked, mapper)
        smoother.strings = picked ?: Tunings.STANDARD
        analysis.listenIn(range)
        // Frames still to pass by: the motor (the in-tune tap or the guide's pulse) may be heard.
        var tapFrames = 0
        // Frames still to pass by: a screen reader's voice plays, or its echo may still be in the room.
        var spokenFrames = 0
        var first = true

        /**
         * One frame of the vibration guide, on what the watch shows now ([on]: whether it is on): plays its pulse and
         * looks away while the motor may be heard. Off, it starts afresh and stops what it played.
         */
        fun guideFrame(on: Boolean) {
            if (!on) {
                if (guiding) {
                    guide.reset()
                    guideVibrator.stop()
                    guiding = false
                }
                return
            }
            guiding = true
            val heard = shownMidi != NO_NOTE
            val cue = watchGuideCue(heard, shownInTune, shownCents)
            val pulse = guide.update(cue, shownCents.toFloat(), shownMidi, analysis.frameSeconds)
            if (pulse != GuidePulse.NONE) {
                guideVibrator.play(pulse)
                tapFrames = maxOf(tapFrames, analysis.guideFrames(pulse))
            }
        }

        emit(WatchTunerState.Listening)
        try {
            screenReaderSpeech.watching { speaking ->
                recorder.chunks().collect { chunk ->
                    if (first) {
                        first = false
                        // The microphone may have opened at another rate than expected (AudioRecorder.config).
                        val rate = supportedRate()
                        if (rate != analysis.rate) analysis = Analysis(rate).also { it.listenIn(range) }
                    }
                    val chain = analysis.chain
                    val frameSeconds = analysis.frameSeconds
                    val holdFrames = analysis.holdFrames
                    var pos = 0
                    while (pos < chunk.size) {
                        pos += chain.push(chunk, pos, chunk.size - pos)
                        if (!chain.isFrameReady) continue
                        val now = tuning()
                        val a4 = a4Hz.hz()
                        if (now !== picked || a4 != mapper.a4Hz) {
                            // Another tuning (or Any note) or pitch of A picked: start afresh, letting go of the reading
                            // shown at once. (A new mapper only then, never per frame.)
                            picked = now
                            if (a4 != mapper.a4Hz) mapper = NoteMapper(a4)
                            smoother.strings = now ?: Tunings.STANDARD
                            smoother.reset()
                            strings.reset()
                            stay.reset()
                            range = rangeFor(now, mapper)
                            analysis.listenIn(range)
                            lostFrames = holdFrames
                        }
                        val guided = guideOn()
                        if (speaking.value) spokenFrames = analysis.speechTailFrames + 1
                        if (spokenFrames > 0) {
                            // These frames may hear the screen reader's voice: the reading holds as it is, and the
                            // smoothing starts afresh after it, so nothing of the voice carries over. The guide waits.
                            chain.skipFrame()
                            stay.unheard(frameSeconds)
                            if (tapFrames > 0) tapFrames--
                            if (--spokenFrames == 0) smoother.reset()
                            if (!guided) guideFrame(false)
                            continue
                        }
                        if (tapFrames > 0) {
                            // These frames may hear the motor: the reading holds as it is, and the guide goes on with it.
                            chain.skipFrame()
                            stay.unheard(frameSeconds)
                            tapFrames--
                            guideFrame(guided)
                            continue
                        }
                        chain.analyse()
                        val pitch = chain.pitch
                        if (pitch.isPitched) {
                            smoother.update(mapper.midiOf(pitch.frequencyHz), pitch.confidence, chain.isAboveThreshold, chain.levelDbfs, chain.isSettling)
                        } else {
                            smoother.noReading(chain.sustained, chain.levelDbfs)
                        }
                        if (!smoother.hasReading && shownMidi != NO_NOTE && lostFrames < holdFrames) {
                            // The note is lost for a moment: keep showing it, glow and all, so a brief
                            // dropout doesn't flicker to "Play a note" and back.
                            lostFrames++
                            guideFrame(guided)
                            continue
                        }
                        lostFrames = 0
                        // The target: the nearest note, or with a tuning picked the string being played, as on the phone.
                        val strung = picked
                        var midi = NO_NOTE
                        var exactCents = 0f
                        var string = NO_STRING
                        if (!smoother.hasReading) {
                            strings.reset()
                        } else if (strung == null) {
                            midi = smoother.note.midi
                            exactCents = smoother.cents
                        } else {
                            string = strings.track(smoother.midi, strung)
                            midi = strung.strings[string].midi
                            exactCents = strung.centsFromString(StringTracker.onString(smoother.midi, midi), string)
                        }
                        val cents = exactCents.roundToInt()
                        // A new note or string (or none) has to earn "in tune" again, as on the phone; the same note
                        // back after a dropout keeps it.
                        if (midi != shownMidi || string != shownString) inTune.reset()
                        val isInTune = midi != NO_NOTE && inTune.update(exactCents, frameSeconds, chain.isSettling)
                        var stayed = false
                        if (midi != NO_NOTE) {
                            // Kept through silence, so short plucks add up; another string starts over.
                            if (midi != stayMidi) stay.reset()
                            stayMidi = midi
                            stayed = stay.update(exactCents, frameSeconds, inTune.enterCents, inTune.exitCents, chain.isSettling) && isInTune
                        }
                        if (midi != shownMidi || string != shownString || cents != shownCents || isInTune != shownInTune || stayed != shownStayed) {
                            // The screen taps as the note comes in tune, unless the guide's buzz says so instead.
                            if (isInTune && !shownInTune && !guided) tapFrames = analysis.tapFrames
                            shownMidi = midi
                            shownString = string
                            shownCents = cents
                            shownInTune = isInTune
                            shownStayed = stayed
                            emit(
                                if (midi == NO_NOTE) {
                                    WatchTunerState.Listening
                                } else {
                                    WatchTunerState.Detected(Note(midi), cents, isInTune, string.takeIf { it != NO_STRING }, stayed)
                                },
                            )
                        }
                        guideFrame(guided)
                    }
                }
            }
        } finally {
            // The tuner stopped listening (the screen went, the microphone failed): the guide stops at once.
            guideFrame(false)
        }
    }.flowOn(dspDispatcher)

    private fun supportedRate(): Int = recorder.config.sampleRate.also { rate ->
        if (rate !in AnalysisSettings.MIN_SAMPLE_RATE..AnalysisSettings.MAX_SAMPLE_RATE) {
            throw AudioRecorderException.InitializationFailed("Unsupported sample rate $rate Hz")
        }
    }

    // The frame-size-dependent part of the chain at one sample rate, made once per collection
    // (again only if the microphone opened at another rate).
    private class Analysis(val rate: Int) {
        private val settings = AnalysisSettings.forSampleRate(rate)

        // The phone's frame chain: the standard range (no hum canceller: its 62 Hz floor keeps hum out), or the low
        // range for a tuning that needs it ([listenIn]; its longer window and hum canceller made the first time).
        val chain = PitchChain(rate)
        val frameSeconds = settings.hopSeconds
        val holdFrames = ceil(HOLD_SECONDS / frameSeconds).toInt()

        private val standard = MotorFrames(settings.windowSize.toFloat() / rate, frameSeconds)
        private val low = MotorFrames(AnalysisSettings.forSampleRate(rate, PitchRange.LOW).windowSize.toFloat() / rate, frameSeconds)
        private var motor = standard

        /** Listens in [range] from the next frame on: the chain's window, and how long the motor may be heard in it. */
        fun listenIn(range: PitchRange) {
            if (chain.range != range) chain.range = range
            motor = if (range == PitchRange.LOW) low else standard
        }

        /** Every frame whose window may hold some of the tap's buzz. */
        val tapFrames: Int get() = motor.tap

        /** How many frames from now may hear [pulse] on the motor. */
        fun guideFrames(pulse: GuidePulse): Int = when (pulse) {
            GuidePulse.NONE -> 0
            GuidePulse.TIGHTEN -> motor.tighten
            GuidePulse.LOOSEN -> motor.loosen
            GuidePulse.IN_TUNE -> motor.buzz
        }

        // A screen reader's voice's tail (its echo, one window).
        val speechTailFrames = ScreenReaderSpeech.tailFrames(frameSeconds)
    }

    /** How many frames of [frameSeconds] may hear the motor, with a window of [windowSeconds]: the tap, and each of the guide's pulses (its length on the motor plus the tap's margins). */
    private class MotorFrames(windowSeconds: Float, frameSeconds: Float) {
        val tap = ceil((TAP_SECONDS + windowSeconds) / frameSeconds).toInt()
        val tighten = ceil((MOTOR_MARGIN_SECONDS + GuideTiming.WATCH.tapSeconds + windowSeconds) / frameSeconds).toInt()
        val loosen = ceil((MOTOR_MARGIN_SECONDS + GuideTiming.WATCH.pairLengthSeconds + windowSeconds) / frameSeconds).toInt()
        val buzz = ceil((MOTOR_MARGIN_SECONDS + GuideTiming.WATCH.buzzSeconds + windowSeconds) / frameSeconds).toInt()
    }

    private companion object {
        const val NO_NOTE = Int.MIN_VALUE
        const val NO_STRING = -1

        /** How low [tuning] needs the watch to listen: the low range when its lowest string is below the standard range's reach, as on the phone (`TunerOptions.pitchRange`). */
        fun rangeFor(tuning: Tuning?, mapper: NoteMapper): PitchRange =
            if (tuning == null) PitchRange.STANDARD else PitchRange.forLowestNote(mapper.frequencyOf(tuning.lowestNote))

        /**
         * How long a lost note stays on screen, on top of the smoother's own hold: as long as the
         * phone's in-tune glow outlasts a dropout (`InTuneGlowRule`, 600 ms).
         */
        const val HOLD_SECONDS = 0.6f

        /**
         * How long after a note comes in tune the wrist tap's buzz may still be heard: the screen
         * plays the tap a frame or a few after the reading (up to 60 ms), the microphone's frames
         * hear the motor 45–90 ms after that, it drives the motor for [TAP_MILLIS] and rings out
         * for some 50 ms more. Measured on the Galaxy Watch 5 (2026-11-03): the buzz was over by
         * 280 ms after the tap was asked for. About 450 ms of frames with the window.
         */
        const val TAP_SECONDS = (60 + 90 + TAP_MILLIS + 60) / 1000f

        /**
         * The same margins around one of the guide's pulses ([TAP_SECONDS] without the tap's own length): the guide
         * plays from this thread, sooner than the screen's tap, but a chunk's frames heard before the call still
         * count down meanwhile, so the screen's 60 ms stays as a margin.
         */
        const val MOTOR_MARGIN_SECONDS = (60 + 90 + 60) / 1000f
    }
}

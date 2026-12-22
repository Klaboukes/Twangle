package io.github.klaboukes.twangle.feature.practice

import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.watching
import io.github.klaboukes.twangle.core.dsp.chord.Chord
import io.github.klaboukes.twangle.core.dsp.chord.ChordSettler
import io.github.klaboukes.twangle.core.dsp.pitch.PitchRange
import io.github.klaboukes.twangle.core.dsp.strum.StrumKind
import io.github.klaboukes.twangle.core.dsp.strum.StrumWatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.math.ceil

/**
 * Listen in Chords (2.0, Phase 74; the chord name of 1.1's tuner, moved here after the owner's guitar check of
 * 2026-11-03): the microphone's chunks through [StrumWatcher] with every sudden sound a chord (the player tapped
 * Listen, so nothing is decided), each frame named by `ChordDetector` and settled by 1.1's [ChordSettler] (a name shows
 * once it wins 4 of a strum's last 6 readings). [chords] hands on each chord as it is settled, a new one only when it
 * differs from the last; a strum that names nothing (one string, a knock) hands on nothing. The microphone is open
 * only while [chords] is collected, and the analysis is made at the rate it opened at. DSP runs on [dspDispatcher];
 * nothing allocates per chunk but the chord handed on.
 *
 * While a screen reader's voice plays ([screenReaderSpeech], Phase 81: TalkBack saying the chord through the speaker)
 * and for [ScreenReaderSpeech.TAIL_SECONDS] after, the chunks are set aside, as the tuner's strum check sets them aside;
 * the strum analysis then starts afresh, so nothing of the voice is named.
 */
class ChordListener(
    private val recorder: AudioRecorder,
    private val dspDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
) {
    private val strummed = MutableStateFlow(0)

    /** Counts the strums heard, a chord named or not, so the screen stays on while the player plays ([ChordsListenButton]). */
    val strums: StateFlow<Int> = strummed.asStateFlow()

    /** The chords strummed, at concert pitch [a4Hz], heard in [range] (the low range for a bass). */
    fun chords(a4Hz: Float, range: PitchRange = PitchRange.STANDARD): Flow<Chord> = flow {
        // A screen reader's voice is watched for as long as this listens.
        screenReaderSpeech.watching { speaking ->
            // Made at the first chunk: the recorder knows its rate only once the microphone opened (it may open at
            // another rate than the one it had before, AndroidAudioRecorder.config).
            var made: StrumWatcher? = null
            val settler = ChordSettler()
            var tailSamples = 0L
            // Samples still to set aside: the voice plays, or its echo may still be in the room.
            var ignoredSamples = 0L
            var last: Chord? = null
            recorder.chunks().collect { chunk ->
                val watcher = made ?: StrumWatcher(recorder.config.sampleRate).also {
                    it.start(openStringsHz = null, a4Hz = a4Hz, every = StrumKind.CHORD, range = range)
                    tailSamples = ceil(ScreenReaderSpeech.TAIL_SECONDS.toDouble() * it.sampleRate).toLong()
                    made = it
                }
                if (speaking.value) ignoredSamples = maxOf(ignoredSamples, tailSamples + chunk.size)
                if (ignoredSamples > 0L) {
                    ignoredSamples -= chunk.size
                    if (ignoredSamples <= 0L) {
                        // Afresh after the voice: no strum or reading of it carries over.
                        ignoredSamples = 0L
                        watcher.start(openStringsHz = null, a4Hz = a4Hz, every = StrumKind.CHORD, range = range)
                        settler.reset()
                    }
                    return@collect
                }
                var at = 0
                while (at < chunk.size) {
                    at += watcher.push(chunk, at, chunk.size - at)
                    while (true) {
                        val event = watcher.next()
                        if (event == StrumWatcher.Event.NOTHING) break
                        if (event == StrumWatcher.Event.STRUM) strummed.value++
                        val reading = event == StrumWatcher.Event.READING
                        settler.update(
                            seconds = if (reading) watcher.readingSeconds else watcher.seconds,
                            strumCount = watcher.strumCount,
                            ringing = watcher.isRinging,
                            reading = reading,
                            chord = if (reading) watcher.readingChord else null,
                            bass = if (reading) watcher.readingBass else null,
                        )
                        val shown = settler.shown?.chord
                        if (shown != null && shown != last) {
                            last = shown
                            emit(shown)
                        }
                    }
                }
            }
        }
    }.flowOn(dspDispatcher)
}

package io.github.klaboukes.twangle.feature.practice

import io.github.klaboukes.twangle.core.audio.AudioConfig
import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.chord.Chord
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.synth.PluckSynth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** [ChordListener]: synthetic strums through a fake microphone are named, one after another; one string names nothing. */
class ChordListenerTest {

    private val rate = 48_000

    private fun midiHz(vararg midi: Int) = FloatArray(midi.size) { (440.0 * 2.0.pow((midi[it] - 69) / 12.0)).toFloat() }

    /** 0.3 s of quiet, then a downstroke over [hz] (15 ms a string), [seconds] long, recorded at [rate] Hz. */
    private fun strum(hz: FloatArray, seconds: Double = 3.0, rate: Int = this.rate): FloatArray {
        val start = (0.3 * rate).roundToInt()
        val length = (seconds * rate).roundToInt()
        val out = FloatArray(start + length)
        val tone = FloatArray(length)
        val synth = PluckSynth(rate, durationSeconds = 4f)
        for (i in hz.indices) {
            val delay = (i * 0.015 * rate).roundToInt()
            tone.fill(0f)
            synth.start(hz[i])
            synth.render(tone, delay, length - delay)
            for (n in 0 until length) out[start + n] += tone[n]
        }
        val loudest = out.maxOf { abs(it) }
        for (n in out.indices) out[n] *= 0.4f / loudest
        return out
    }

    private suspend fun kotlinx.coroutines.test.TestScope.heard(signal: FloatArray): List<Chord> =
        ChordListener(FakeAudioRecorder(signal), StandardTestDispatcher(testScheduler)).chords(440f).toList()

    @Test
    fun `strummed chords are named one after another`() = runTest {
        // A minor (x02210: A2 E3 A3 C4 E4), then G (320003: G2 B2 D3 G3 B3 G4).
        val am = strum(midiHz(45, 52, 57, 60, 64))
        val g = strum(midiHz(43, 47, 50, 55, 59, 67))
        assertEquals(
            listOf(Chord.of(PitchClass.A, ChordQuality.MINOR), Chord.of(PitchClass.G, ChordQuality.MAJOR)),
            heard(am + g),
        )
    }

    @Test
    fun `the same chord twice is handed on once, and one string names nothing`() = runTest {
        val c = strum(midiHz(48, 52, 55, 60, 64))
        assertEquals(listOf(Chord.of(PitchClass.C, ChordQuality.MAJOR)), heard(c + c))
        assertEquals(emptyList<Chord>(), heard(strum(midiHz(45))))
    }

    @Test
    fun `every strum is counted, one that names nothing too`() = runTest {
        // The screen stays on while the player plays, whatever is named.
        val listener = ChordListener(FakeAudioRecorder(strum(midiHz(45)) + strum(midiHz(48, 52, 55, 60, 64))), StandardTestDispatcher(testScheduler))
        assertEquals(0, listener.strums.value)
        listener.chords(440f).toList()
        assertTrue("two strums, ${listener.strums.value} counted", listener.strums.value >= 2)
    }

    @Test
    fun `a microphone that fails ends the chords with the recorder's own failure`() = runTest {
        // Phase 89: Listen catches this to turn off and say the microphone is busy, so it must arrive as it was thrown.
        val failure = runCatching {
            ChordListener(FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy()), StandardTestDispatcher(testScheduler))
                .chords(440f).toList()
        }.exceptionOrNull()
        assertTrue("got $failure", failure is AudioRecorderException.MicrophoneBusy)
    }

    @Test
    fun `a microphone that opens at another rate is heard at that rate`() = runTest {
        // The recorder said 48 kHz before it opened, then opened at 44.1 kHz (its usual rate refused that time): the
        // strum's notes are at 44.1 kHz, and read at 48 kHz they were 1.5 semitones sharp.
        val am = strum(midiHz(45, 52, 57, 60, 64), rate = 44_100)
        val recorder = FakeAudioRecorder(am, AudioConfig.forSampleRate(48_000), openedConfig = AudioConfig.forSampleRate(44_100))
        assertEquals(
            listOf(Chord.of(PitchClass.A, ChordQuality.MINOR)),
            ChordListener(recorder, StandardTestDispatcher(testScheduler)).chords(440f).toList(),
        )
    }

    // Phase 81: TalkBack saying the chord through the speaker is never named as one.

    private val am get() = strum(midiHz(45, 52, 57, 60, 64))
    private val g get() = strum(midiHz(43, 47, 50, 55, 59, 67))

    /** What [ChordListener] names of [signal] while [speech] says the voice plays; [stopAtMillis] stops it then. */
    private suspend fun TestScope.heardOver(signal: FloatArray, speech: FakeScreenReaderSpeech, stopAtMillis: Long? = null): List<Chord> {
        if (stopAtMillis != null) {
            backgroundScope.launch {
                delay(stopAtMillis)
                speech.isSpeaking = false
            }
        }
        return ChordListener(FakeAudioRecorder(signal), StandardTestDispatcher(testScheduler), speech).chords(440f).toList()
    }

    @Test
    fun `nothing is named while the voice speaks`() = runTest {
        val speech = FakeScreenReaderSpeech(speaking = true)
        assertEquals(emptyList<Chord>(), heardOver(am + g, speech))
        assertEquals("let go of with the microphone", 0, speech.watchers)
    }

    @Test
    fun `a strum after the voice and its tail is named`() = runTest {
        // A minor rings while the voice speaks (0–3 s); G is strummed at 3.6 s, after the tail.
        val speech = FakeScreenReaderSpeech(speaking = true)
        assertEquals(listOf(Chord.of(PitchClass.G, ChordQuality.MAJOR)), heardOver(am + g, speech, stopAtMillis = 3_000))
    }

    @Test
    fun `a strum within the tail is not named`() = runTest {
        // The voice stops 0.15 s before G's strum: its echo may still be in the room then.
        val speech = FakeScreenReaderSpeech(speaking = true)
        assertEquals(emptyList<Chord>(), heardOver(am + g, speech, stopAtMillis = 3_450))
    }

    @Test
    fun `with no screen reader speaking it names what it named before`() = runTest {
        assertEquals(heard(am + g), heardOver(am + g, FakeScreenReaderSpeech()))
    }
}

package io.github.klaboukes.twangle.wear

import io.github.klaboukes.twangle.core.audio.AudioConfig
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow

class WatchPitchPipelineTest {

    /** Every state the pipeline sends while the fake recorder plays [signal] once. */
    private suspend fun TestScope.statesFor(signal: FloatArray, config: AudioConfig = AudioConfig(), tuning: Tuning? = null): List<WatchTunerState> =
        WatchPitchPipeline(FakeAudioRecorder(signal, config), dspDispatcher = StandardTestDispatcher(testScheduler), tuning = { tuning })
            .states().toList()

    private fun List<WatchTunerState>.lastDetected(): WatchTunerState.Detected {
        val detected = filterIsInstance<WatchTunerState.Detected>()
        if (detected.isEmpty()) fail("no note detected in $this")
        return detected.last()
    }

    private fun centsBetween(hz: Float, referenceHz: Float): Float = 1200f * log2(hz / referenceHz)

    @Test
    fun `starts listening, then names A4 in tune`() = runTest {
        val states = statesFor(TestSignals.sine(440f, length = 48_000))

        assertEquals(WatchTunerState.Listening, states.first())
        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 4), 0, inTune = true), states.lastDetected())
    }

    @Test
    fun `cents off match the played pitch within one cent`() = runTest {
        for (hz in floatArrayOf(82.41f * 1.006f, 196f * 0.99f, 445f, 659.26f * 1.02f)) {
            val reading = statesFor(TestSignals.sawtooth(hz, length = 48_000)).lastDetected()
            val target = 440f * Math.pow(2.0, (reading.note.midi - 69) / 12.0).toFloat()
            val expected = centsBetween(hz, target)
            assertTrue("$hz Hz read ${reading.cents} cents, expected $expected", abs(reading.cents - expected) <= 1f)
        }
    }

    @Test
    fun `a steady note sends only a few states, not one per frame`() = runTest {
        // Two seconds of a held note is about 94 frames.
        val states = statesFor(TestSignals.sine(196f, length = 96_000))

        assertEquals(Note.of(PitchClass.G, 3), states.lastDetected().note)
        assertTrue("sent ${states.size} states", states.size <= 6)
    }

    @Test
    fun `silence stays listening`() = runTest {
        assertEquals(listOf(WatchTunerState.Listening), statesFor(FloatArray(48_000)))
    }

    @Test
    fun `a watch microphone at 16 kHz reads the same note`() = runTest {
        val rate = 16_000
        val states = statesFor(TestSignals.sine(220f, length = rate, sampleRate = rate), AudioConfig.forSampleRate(rate))

        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 3), 0, inTune = true), states.lastDetected())
    }

    @Test
    fun `a microphone that opens at 16 kHz instead of 48 kHz reads the same note`() = runTest {
        val rate = 16_000
        val recorder = FakeAudioRecorder(
            TestSignals.sine(220f, length = rate, sampleRate = rate),
            AudioConfig(),
            openedConfig = AudioConfig.forSampleRate(rate),
        )
        val states = WatchPitchPipeline(recorder, dspDispatcher = StandardTestDispatcher(testScheduler)).states().toList()

        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 3), 0, inTune = true), states.lastDetected())
    }

    @Test
    fun `in tune only after 300 ms within 2 cents`() = runTest {
        val states = statesFor(TestSignals.sine(440f * 1.00087f, length = 48_000)) // +1.5 cents
        val readings = states.filterIsInstance<WatchTunerState.Detected>()

        assertFalse("not in tune at once", readings.first().inTune)
        assertTrue(readings.last().inTune)
    }

    @Test
    fun `a string has stayed in tune only after about a second, not as it comes in tune`() = runTest {
        val states = statesOver(TestSignals.sine(440f, length = 48_000 * 3), FakeScreenReaderSpeech())
        val firstAt = states.first { it.second is WatchTunerState.Detected }.first
        val inTuneAt = states.first { (it.second as? WatchTunerState.Detected)?.inTune == true }
        val stayedAt = states.first { (it.second as? WatchTunerState.Detected)?.stayedInTune == true }.first
        assertFalse((inTuneAt.second as WatchTunerState.Detected).stayedInTune)
        assertTrue("in tune at ${inTuneAt.first} ms, stayed at $stayedAt ms", stayedAt >= inTuneAt.first + 400)
        assertTrue("read from $firstAt ms, stayed at $stayedAt ms", stayedAt - firstAt in 850..1_600)
    }

    @Test
    fun `a string turned past the note comes in tune for a moment but never stays`() = runTest {
        // 0.6 s right on, then 20 cents sharp.
        val states = statesFor(TestSignals.sine(440f, length = 28_800) + TestSignals.sine(440f * 2f.pow(20f / 1200f), length = 96_000))
        val readings = states.filterIsInstance<WatchTunerState.Detected>()
        assertTrue("in tune for a moment: $readings", readings.any { it.inTune })
        assertTrue(readings.none { it.stayedInTune })
        assertFalse(readings.last().inTune)
    }

    @Test
    fun `a note 3 and a half cents off is not in tune, as it was before Phase 97`() = runTest {
        val states = statesFor(TestSignals.sine(440f * 1.002f, length = 48_000)) // +3.5 cents

        assertTrue(states.filterIsInstance<WatchTunerState.Detected>().none { it.inTune })
    }

    /**
     * Phase 97's in-tune window on the watch, where no real recording was made: its own chain at the 16 kHz it records
     * at (and at 48 kHz), every string of a guitar's standard tuning and, in the low range, of a 5-string bass, each a
     * plucked string dying away over 2 s after a moment of quiet. A string 1.4 cents off either way shows in tune and
     * keeps it while it rings; one 3.2 cents off never does. So the 2 cents can be reached and held on the watch and
     * down to a bass's low B, with the cent of error the synthetic tests allow on neither side of the edge.
     */
    @Test
    fun `two cents is reached and held on the watch, at 16 kHz and in the low range`() = runTest {
        for (rate in intArrayOf(16_000, 48_000)) {
            for (tuning in listOf(Tunings.STANDARD, Instruments.BASS_5.defaultTuning)) {
                for ((index, string) in tuning.strings.withIndex()) {
                    for (off in floatArrayOf(-1.4f, 1.4f, -3.2f, 3.2f)) {
                        val hz = 440f * 2f.pow((string.midi - 69) / 12f + off / 1200f)
                        val pluck = TestSignals.pluck(hz, length = rate * 3, sampleRate = rate, decaySeconds = 2.0)
                        val signal = FloatArray(rate * 3 / 10) + pluck
                        val readings = statesFor(signal, AudioConfig.forSampleRate(rate), tuning).filterIsInstance<WatchTunerState.Detected>()
                        val at = "${tuning.strings[index]} $off cents at $rate Hz"
                        assertTrue("$at: nothing read", readings.isNotEmpty())
                        assertTrue("$at: read as string ${readings.last().string}", readings.all { it.string == index })
                        assertTrue("$at: read ${readings.last().cents}", abs(readings.last().cents - off) <= 1f)
                        if (abs(off) < 2f) {
                            val first = readings.indexOfFirst { it.inTune }
                            assertTrue("$at: never in tune", first >= 0)
                            assertTrue("$at: in tune went again", readings.drop(first).all { it.inTune })
                        } else {
                            assertTrue("$at: shown in tune", readings.none { it.inTune })
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `a note 20 cents off is never in tune`() = runTest {
        val states = statesFor(TestSignals.sine(440f * 1.0116f, length = 48_000)) // +20 cents

        assertTrue(states.filterIsInstance<WatchTunerState.Detected>().none { it.inTune })
        assertEquals(20, states.lastDetected().cents)
    }

    @Test
    fun `a short dropout of the same note keeps the reading and its glow`() = runTest {
        val a4 = TestSignals.sine(440f, length = 48_000)
        val gap = FloatArray(48_000 * 4 / 10) // 400 ms of silence
        val states = statesFor(a4 + gap + a4)
        val afterFirstInTune = states.drop(states.indexOfFirst { it is WatchTunerState.Detected && it.inTune })

        assertTrue("never back to listening: $afterFirstInTune", afterFirstInTune.none { it == WatchTunerState.Listening })
        assertTrue(afterFirstInTune.filterIsInstance<WatchTunerState.Detected>().all { it.inTune })
    }

    @Test
    fun `after the note stops it goes back to listening within a second or so`() = runTest {
        val states = statesFor(TestSignals.sine(440f, length = 48_000) + FloatArray(48_000 * 12 / 10))

        assertEquals(WatchTunerState.Listening, states.last())
    }

    @Test
    fun `the high E plucked over a ringing low E, a little louder, is followed as on the phone in guitar mode`() = runTest {
        // A second of the low E, then the high E joins it 8.5 dB louder for half a second (the frames
        // rise about 9 dB, short of a lone pluck's 10): with the standard tuning's strings the watch
        // shows the high E (without them the smoother would hold the low E for a second as a likely slip,
        // longer than the high E rings here: PitchSmootherTest). Any note knows them, and so does the
        // guitar's standard tuning picked, which shows it as the high E string.
        val low = TestSignals.sine(82.41f, length = 72_000, amplitude = 0.05f)
        val high = TestSignals.sine(329.63f, length = 24_000, amplitude = 0.05f * 2.66f)
        val signal = FloatArray(low.size) { low[it] + if (it >= 48_000) high[it - 48_000] else 0f } + FloatArray(48_000 / 2)
        val highE = Note.of(PitchClass.E, 4)
        val lowE = Note.of(PitchClass.E, 2)

        val anyNote = statesFor(signal).filterIsInstance<WatchTunerState.Detected>()
        assertTrue("the low E first: $anyNote", anyNote.first().note == lowE)
        assertTrue("never showed the high E: $anyNote", anyNote.any { it.note == highE })
        val guitar = statesFor(signal, tuning = Tunings.STANDARD).filterIsInstance<WatchTunerState.Detected>()
        assertEquals("the low E string first: $guitar", 0, guitar.first().string)
        assertTrue("never showed the high E string: $guitar", guitar.any { it.note == highE && it.string == 5 })
    }

    // Phase 95: a tuning picked, its strings picked by themselves as on the phone.

    @Test
    fun `with a tuning picked a flat A string reads as the A string, its cents against it`() = runTest {
        // The A string 18 cents flat (A2 is 110 Hz).
        val reading = statesFor(TestSignals.sawtooth(110f * 2f.pow(-18f / 1200f), length = 48_000), tuning = Tunings.STANDARD).lastDetected()

        assertEquals(Note.of(PitchClass.A, 2), reading.note)
        assertEquals(1, reading.string)
        assertTrue("read ${reading.cents}", abs(reading.cents + 18) <= 1)
    }

    @Test
    fun `a string tuned far off reads against its string, beyond 50 cents`() = runTest {
        // Drop D's low string still at E (two semitones sharp of D2): the nearest string is D2, +200 cents.
        val reading = statesFor(TestSignals.sawtooth(82.41f, length = 48_000), tuning = Tunings.DROP_D).lastDetected()

        assertEquals(0, reading.string)
        assertEquals(Note.of(PitchClass.D, 2), reading.note)
        assertTrue("read ${reading.cents}", abs(reading.cents - 200) <= 1)
    }

    @Test
    fun `the octave above a string reads as that string`() = runTest {
        // The G string, then heard an octave high (G4, 392 Hz, as a phone's mic can hear it): still the G string, in
        // tune, as on the phone, never the high E three semitones under it.
        val signal = TestSignals.sine(196f, length = 48_000) + TestSignals.sine(392f, length = 48_000)
        val readings = statesFor(signal, tuning = Tunings.STANDARD).filterIsInstance<WatchTunerState.Detected>()

        assertTrue("$readings", readings.all { it.string == 3 && it.note == Note.of(PitchClass.G, 3) })
        assertEquals(0, readings.last().cents)
        assertTrue(readings.last().inTune)
    }

    @Test
    fun `a bass listens low enough for its B string on a 16 kHz watch`() = runTest {
        // The 5-string bass's B0 (30.9 Hz), below the standard range's 62 Hz: the low range reaches it.
        val rate = 16_000
        val bass = Instruments.BASS_5.defaultTuning
        val states = statesFor(TestSignals.sawtooth(30.87f, length = rate * 2, sampleRate = rate), AudioConfig.forSampleRate(rate), tuning = bass)
        val reading = states.lastDetected()

        assertEquals(0, reading.string)
        assertTrue("read ${reading.cents}", abs(reading.cents) <= 1)
    }

    @Test
    fun `a new pick lets go of the reading at once and reads the next string against the new tuning`() = runTest {
        // Two seconds of A2; the guitar is picked after about 1.4 s (the tuning is read once a frame, ≈ 21 ms).
        var frames = 0
        val pipeline = WatchPitchPipeline(
            FakeAudioRecorder(TestSignals.sine(110f, length = 96_000)),
            dspDispatcher = StandardTestDispatcher(testScheduler),
            tuning = { if (frames++ < 66) null else Tunings.STANDARD },
        )
        val states = pipeline.states().toList()
        val beforePick = states.filterIsInstance<WatchTunerState.Detected>().first()
        val afterPick = states.dropWhile { it !is WatchTunerState.Detected || it.string == null }

        assertEquals("a note first: $states", null, beforePick.string)
        assertEquals("the reading went at once: $states", WatchTunerState.Listening, states[states.indexOf(afterPick.first()) - 1])
        assertEquals(1, afterPick.lastDetected().string)
    }

    // Phase 95: the pitch of A, the phone's reference pitch.

    @Test
    fun `with A at 442 Hz a 442 Hz tone reads A4 right on, and 440 Hz reads 8 cents flat`() = runTest {
        fun TestScope.at442(hz: Float) = WatchPitchPipeline(
            FakeAudioRecorder(TestSignals.sine(hz, length = 48_000)),
            a4Hz = { 442f },
            dspDispatcher = StandardTestDispatcher(testScheduler),
        )
        val onPitch = at442(442f).states().toList().lastDetected()
        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 4), 0, inTune = true), onPitch)

        val flat = at442(440f).states().toList().lastDetected()
        assertEquals(Note.of(PitchClass.A, 4), flat.note)
        // 1200 · log2(440 / 442) = −7.85 cents.
        assertTrue("read ${flat.cents}", abs(flat.cents + 8) <= 1)
    }

    @Test
    fun `strings are measured against the pitch of A too`() = runTest {
        // The A string at 432 Hz's A (108 Hz), with the guitar picked and A at 432.
        val reading = WatchPitchPipeline(
            FakeAudioRecorder(TestSignals.sawtooth(108f, length = 48_000)),
            a4Hz = { 432f },
            dspDispatcher = StandardTestDispatcher(testScheduler),
            tuning = { Tunings.STANDARD },
        ).states().toList().lastDetected()
        assertEquals(1, reading.string)
        assertTrue("read ${reading.cents}", abs(reading.cents) <= 1)
    }

    @Test
    fun `a new pitch of A lets go of the reading at once and reads against the new one`() = runTest {
        // Two seconds of 442 Hz; A goes from 440 to 442 after about 1.4 s (read once a frame, ≈ 21 ms).
        var frames = 0
        val states = WatchPitchPipeline(
            FakeAudioRecorder(TestSignals.sine(442f, length = 96_000)),
            a4Hz = { if (frames++ < 66) 440f else 442f },
            dspDispatcher = StandardTestDispatcher(testScheduler),
        ).states().toList()
        // The reading let go of: the last Listening, after the first readings against 440.
        val letGo = states.indexOfLast { it is WatchTunerState.Listening }
        val before = states.subList(0, letGo).filterIsInstance<WatchTunerState.Detected>()
        assertTrue("read against 440 first, 8 cents sharp: $states", before.isNotEmpty() && abs(before.last().cents - 8) <= 1)
        assertTrue("then read again after letting go: $states", states.drop(letGo).any { it is WatchTunerState.Detected })
        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 4), 0, inTune = true), states.lastDetected())
    }

    @Test
    fun `a new note has to earn in tune again`() = runTest {
        val a4 = TestSignals.sine(440f, length = 48_000)
        val e4 = TestSignals.sine(329.63f, length = 48_000)
        val states = statesFor(a4 + e4)
        val firstE4 = states.filterIsInstance<WatchTunerState.Detected>().first { it.note == Note.of(PitchClass.E, 4) }

        assertFalse(firstE4.inTune)
        assertTrue(states.lastDetected().inTune)
    }

    // Phase 81: TalkBack saying the reading through the watch's speaker is never read as a note.

    /** Every state, with the virtual time it came at, while [speech] says the voice plays (from [speakFrom] to [speakUntil] ms). */
    private suspend fun TestScope.statesOver(
        signal: FloatArray,
        speech: FakeScreenReaderSpeech,
        speakFrom: Long? = null,
        speakUntil: Long? = null,
    ): List<Pair<Long, WatchTunerState>> {
        if (speakFrom != null) backgroundScope.launch { delay(speakFrom); speech.isSpeaking = true }
        if (speakUntil != null) backgroundScope.launch { delay(speakUntil); speech.isSpeaking = false }
        val states = mutableListOf<Pair<Long, WatchTunerState>>()
        WatchPitchPipeline(FakeAudioRecorder(signal), dspDispatcher = StandardTestDispatcher(testScheduler), screenReaderSpeech = speech)
            .states().collect { states += testScheduler.currentTime to it }
        return states
    }

    @Test
    fun `nothing is read while the voice speaks, nor in its tail, and the note is after`() = runTest {
        val speech = FakeScreenReaderSpeech(speaking = true)
        val states = statesOver(TestSignals.sine(440f, length = 48_000 * 3), speech, speakUntil = 1_000)
        val firstAt = states.first { it.second is WatchTunerState.Detected }.first
        val tailMillis = (ScreenReaderSpeech.TAIL_SECONDS * 1000).toLong()
        assertTrue("first reading at $firstAt ms, after the voice and its tail", firstAt >= 1_000 + tailMillis)
        assertEquals(WatchTunerState.Detected(Note.of(PitchClass.A, 4), 0, inTune = true), states.map { it.second }.lastDetected().copy(stayedInTune = false))
        assertEquals("let go of with the microphone", 0, speech.watchers)
    }

    @Test
    fun `a voice over a note holds the reading still and is never read`() = runTest {
        // A4 rings; TalkBack speaks (heard as E5) from 1.3 s to 2.5 s, its voice in the sound from 1.5 s to 2.5 s.
        val a4 = TestSignals.sine(440f, length = 48_000 * 3 / 2)
        val voice = TestSignals.sawtooth(659.26f, length = 48_000)
        val speech = FakeScreenReaderSpeech()
        val states = statesOver(a4 + voice + a4, speech, speakFrom = 1_300, speakUntil = 2_500).map { it.second }
        val detected = states.filterIsInstance<WatchTunerState.Detected>()
        assertTrue("the voice is no note: $states", detected.none { it.note != Note.of(PitchClass.A, 4) })
        assertTrue("never back to listening: $states", states.drop(1).none { it == WatchTunerState.Listening })
        assertTrue(states.lastDetected().inTune)
    }

    @Test
    fun `with no screen reader speaking the watch reads what it read before`() = runTest {
        val signal = TestSignals.sine(440f, length = 48_000)
        assertEquals(statesFor(signal), statesOver(signal, FakeScreenReaderSpeech()).map { it.second })
    }

    @Test
    fun `an unsupported sample rate fails the flow`() = runTest {
        val pipeline = WatchPitchPipeline(FakeAudioRecorder(FloatArray(10), AudioConfig(sampleRate = 4_000)))
        try {
            pipeline.states().toList()
            fail("expected a failure")
        } catch (e: AudioRecorderException.InitializationFailed) {
            assertTrue(e.message.orEmpty().contains("4000"))
        }
    }

    /**
     * The microphone hears the watch's own motor. A watch's vibration motor (a linear resonant
     * actuator) rings at its resonance, about 150–250 Hz; the tap drives it for [TAP_MILLIS], then
     * it dies away; the microphone sits in the same case, so it picks the buzz up through the body.
     * Modelled as a sine at [hz] at full strength for [TAP_MILLIS], then fading (7 ms decay) for
     * 50 ms more, its peak [level] times the note's peak: as the Galaxy Watch 5 heard its own tap
     * (2026-11-03, lying on a table), some 250 times the quiet room, halving every 5 ms after the
     * drive and down to the room in about 45 ms.
     */
    private fun motorBuzz(hz: Float, level: Float, notePeak: Float): FloatArray {
        val drive = (48_000 * TAP_MILLIS / 1000).toInt()
        val sine = TestSignals.sine(hz, length = drive + 48_000 * 50 / 1000, amplitude = level * notePeak)
        return FloatArray(sine.size) { i -> if (i < drive) sine[i] else sine[i] * exp(-(i - drive) / (48_000 * 0.007)).toFloat() }
    }

    /**
     * Plays [signal] like the fake recorder, chunk by chunk in virtual time, and mixes [buzz] in from
     * [latencyMillis] after [tap] was called (the motor starting a little after the tap is asked for):
     * the loop of a real watch, whose microphone hears the tap its own reading set off.
     */
    private class WristRecorder(
        private val signal: FloatArray,
        private val buzz: FloatArray,
        latencyMillis: Int,
        override val config: AudioConfig = AudioConfig(),
    ) : AudioRecorder {
        private val latency = config.sampleRate * latencyMillis / 1000
        private var played = 0
        var buzzAt = -1
            private set

        fun tap() {
            // Only the first tap buzzes here; the test counts any further ones.
            if (buzzAt < 0) buzzAt = played + latency
        }

        override fun chunks(): Flow<FloatArray> = flow {
            val chunk = FloatArray(config.chunkSize)
            while (played < signal.size) {
                // Waits first, so a tap asked for meanwhile starts after the chunks heard so far.
                delay(chunk.size * 1000L / config.sampleRate)
                for (i in chunk.indices) {
                    val n = played + i
                    var sample = if (n < signal.size) signal[n] else 0f
                    if (buzzAt in 0..n && n - buzzAt < buzz.size) sample += buzz[n - buzzAt]
                    chunk[i] = sample
                }
                played += chunk.size
                emit(chunk)
            }
        }
    }

    private class TapRun(val taps: Int, val buzzAt: Int, val afterTap: List<WatchTunerState>)

    /** Runs [signal] through the pipeline and the watch's tap rule, the motor buzzing on the tap. */
    private suspend fun TestScope.tapRun(signal: FloatArray, buzz: FloatArray, latencyMillis: Int): TapRun {
        val recorder = WristRecorder(signal, buzz, latencyMillis)
        val rule = WatchInTuneTap()
        var taps = 0
        val afterTap = mutableListOf<WatchTunerState>()
        WatchPitchPipeline(recorder, dspDispatcher = StandardTestDispatcher(testScheduler)).states().collect { state ->
            if (taps > 0) afterTap += state
            if (rule.update(state, testScheduler.currentTime)) {
                taps++
                recorder.tap()
            }
        }
        return TapRun(taps, recorder.buzzAt, afterTap)
    }

    /**
     * Steady across the tap: one tap only (the buzz never earns a second), and every reading after it
     * the same note, still in tune, within a cent of [cleanCents] (the rounding of the whole cents),
     * and at [cleanCents] once the buzz has passed. Without the pipeline looking away during the tap
     * a buzz near a string's own partials nudged the number by up to 3 cents for a few frames (a
     * 250 Hz buzz on the plucked D string, 60 ms late), though the note always stayed in tune.
     */
    private fun assertSteadyAcrossTheTap(name: String, signal: FloatArray, buzz: FloatArray, latencyMillis: Int, cleanCents: Int) = runTest {
        val run = tapRun(signal, buzz, latencyMillis)
        assertEquals("$name: taps", 1, run.taps)
        assertTrue("$name: the buzz came while the note rang (at ${run.buzzAt})", run.buzzAt in 0 until signal.size - buzz.size)
        for (state in run.afterTap) {
            assertTrue("$name: after the tap $state", state is WatchTunerState.Detected && state.inTune)
            val cents = (state as WatchTunerState.Detected).cents
            assertTrue("$name: read $cents cents after the tap, $cleanCents before", abs(cents - cleanCents) <= 1)
        }
        val last = run.afterTap.lastOrNull() as WatchTunerState.Detected?
        assertTrue("$name: back at $cleanCents cents, not ${last?.cents}", last == null || last.cents == cleanCents)
    }

    @Test
    fun `the wrist tap leaves the reading steady on every string`() {
        // Each string of a guitar in standard tuning, held (a bright sawtooth) and plucked (dying
        // away), the motor buzzing across a watch motor's range at half the note's level, starting at
        // once or up to MAX_LATENCY_MILLIS late.
        for (hz in floatArrayOf(82.41f, 110f, 146.83f, 196f, 246.94f, 329.63f)) {
            val held = TestSignals.sawtooth(hz, length = 72_000)
            val plucked = TestSignals.pluck(hz, length = 72_000, decaySeconds = 2.0)
            for ((kind, signal) in listOf("held" to held, "plucked" to plucked)) {
                val peak = signal.maxOf { abs(it) }
                for (buzzHz in floatArrayOf(150f, 175f, 200f, 225f, 250f)) {
                    for (latency in intArrayOf(0, 45, 90, MAX_LATENCY_MILLIS)) {
                        assertSteadyAcrossTheTap(
                            "$kind $hz Hz, $buzzHz Hz buzz $latency ms late",
                            signal,
                            motorBuzz(buzzHz, level = 0.5f, notePeak = peak),
                            latency,
                            cleanCents = 0,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `the wrist tap leaves a note a few cents off where it was`() {
        // +1.5 cents earns "in tune" (within 2); the tap must not push it out (past 4).
        val signal = TestSignals.sawtooth(196f * 1.00087f, length = 72_000)
        var clean = 0
        runTest { clean = statesFor(signal).lastDetected().cents }
        assertSteadyAcrossTheTap("G3 +1.5 cents", signal, motorBuzz(175f, level = 0.5f, notePeak = 0.5f), latencyMillis = 15, cleanCents = clean)
    }

    @Test
    fun `even a buzz far louder than the note leaves the reading steady`() {
        // The motor heard as loud as the string, or louder: on a table the Galaxy Watch 5's own tap
        // came in at a quarter of full scale, far above a guitar across the room. As late as it can be.
        for (hz in floatArrayOf(110f, 146.83f, 196f, 246.94f)) {
            val plucked = TestSignals.pluck(hz, length = 72_000, decaySeconds = 2.0)
            val peak = plucked.maxOf { abs(it) }
            for (level in floatArrayOf(1f, 2f, 10f)) {
                for (buzzHz in floatArrayOf(150f, 200f, 250f)) {
                    for (latency in intArrayOf(20, MAX_LATENCY_MILLIS)) {
                        assertSteadyAcrossTheTap(
                            "$hz Hz, $buzzHz Hz buzz at $level×, $latency ms late",
                            plucked,
                            motorBuzz(buzzHz, level, peak),
                            latency,
                            cleanCents = 0,
                        )
                    }
                }
            }
        }
    }

    private companion object {
        /**
         * The latest the buzz can start after the reading came in tune, on the Galaxy Watch 5
         * (2026-11-03): up to 60 ms for the screen to play the tap, then 45–90 ms (measured) before
         * the microphone's frames hear the motor.
         */
        const val MAX_LATENCY_MILLIS = 150
    }
}

package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.synth.StringVoices
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.core.settings.SettingsRepository
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.settings.UnderMeter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

@OptIn(ExperimentalCoroutinesApi::class)
class TunerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** One second of A2 (110 Hz, the 5th string): a whole number of periods, so looping it has no click. */
    private fun a2Recorder() = FakeAudioRecorder(TestSignals.sawtooth(110f, length = 48_000), loop = true)

    private val settings = FakeSettingsRepository()
    private val tones = FakeTonePlayer()

    private fun TestScope.viewModel(recorder: FakeAudioRecorder) =
        TunerViewModel(recorder, settings, tones, StandardTestDispatcher(testScheduler))

    private fun TunerViewModel.detected(): TunerUiState.Detected {
        val state = state.value
        assertTrue("expected Detected, was $state", state is TunerUiState.Detected)
        return state as TunerUiState.Detected
    }

    @Test
    fun `asks for permission and keeps the mic closed until it is granted`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)

        assertEquals(TunerUiState.PermissionRequired, vm.state.value)
        assertFalse(recorder.isRecording.value)
        assertEquals(0, recorder.startCount)
    }

    @Test
    fun `detects the played string in auto mode`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)

        val state = vm.detected()
        assertEquals(TunerMode.AUTO, state.mode)
        assertEquals(Tunings.STANDARD, state.tuning)
        assertEquals(1, state.targetString)
        assertEquals("A", state.noteName)
        assertEquals(2, state.octave)
        assertTrue("off by ${state.cents} c", abs(state.cents) < 1f)
        assertEquals(110f, state.frequencyHz, 0.1f)
    }

    @Test
    fun `a bass tuning makes the tuner hear its low E without reopening the mic`() = runTest(dispatcher) {
        // One second of E1 (41.2 Hz), the bass's lowest string, below the guitar's range.
        val recorder = FakeAudioRecorder(TestSignals.sawtooth(41.2034f, length = 48_000), loop = true)
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(400)
        val guitar = vm.state.value
        assertFalse("guitar range heard $guitar", guitar is TunerUiState.Detected && guitar.octave == 1)

        vm.setTuning(Instruments.BASS_4.defaultTuning)
        advanceTimeBy(400)
        val state = vm.detected()
        assertEquals(0, state.targetString)
        assertEquals("E", state.noteName)
        assertEquals(1, state.octave)
        assertTrue("off by ${state.cents} c", abs(state.cents) < 1f)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `switching to chromatic keeps the mic open`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)

        vm.setMode(TunerMode.CHROMATIC)
        advanceTimeBy(100)

        val state = vm.detected()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        assertEquals(TunerMode.CHROMATIC, state.mode)
        assertNull(state.targetString)
        assertEquals("A", state.noteName)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `switching modes saves the mode`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())

        vm.setMode(TunerMode.CHROMATIC)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, settings.current.mode)

        vm.setMode(TunerMode.AUTO)
        runCurrent()
        assertEquals(TunerMode.AUTO, settings.current.mode)
    }

    @Test
    fun `shows the mode the screen already read before the settings arrive`() = runTest(dispatcher) {
        settings.current = AppSettings(mode = TunerMode.CHROMATIC)
        val vm = TunerViewModel(a2Recorder(), settings, tones, StandardTestDispatcher(testScheduler), settings.current)

        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
    }

    @Test
    fun `a mode saved elsewhere after a pick on the switch shows at once`() = runTest(dispatcher) {
        // Phase 89: picking an instrument or tuning in Practice saves guitar mode from outside the tuner.
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        vm.setMode(TunerMode.CHROMATIC)
        advanceTimeBy(500)
        assertEquals(TunerMode.CHROMATIC, vm.detected().mode)

        settings.setMode(TunerMode.AUTO)
        runCurrent()
        assertEquals(TunerMode.AUTO, vm.mode.value)
        advanceTimeBy(500)
        assertEquals(TunerMode.AUTO, vm.detected().mode)
        assertEquals(1, vm.detected().targetString)

        // The switch still works after it.
        vm.setMode(TunerMode.CHROMATIC)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        assertEquals(TunerMode.CHROMATIC, settings.current.mode)
    }

    @Test
    fun `a pick on the switch holds while its save is under way`() = runTest(dispatcher) {
        val saving = CompletableDeferred<Unit>()
        val saved = settings
        val slow = object : SettingsRepository by saved {
            override suspend fun setMode(mode: TunerMode) {
                saving.await()
                saved.setMode(mode)
            }
        }
        val vm = TunerViewModel(a2Recorder(), slow, tones, StandardTestDispatcher(testScheduler))
        runCurrent()

        vm.setMode(TunerMode.CHROMATIC)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        // Another setting saved meanwhile (the old mode with it) doesn't undo the pick.
        settings.setA4(442f)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)

        saving.complete(Unit)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        settings.setMode(TunerMode.AUTO)
        runCurrent()
        assertEquals(TunerMode.AUTO, vm.mode.value)
    }

    @Test
    fun `a pick whose save failed stays when another setting changes`() = runTest(dispatcher) {
        // A full phone: the mode isn't saved, but the switch and the readings follow the tap.
        val vm = viewModel(a2Recorder())
        runCurrent()
        settings.failWrites = true
        vm.setMode(TunerMode.CHROMATIC)
        runCurrent()
        assertEquals(TunerMode.AUTO, settings.current.mode)
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        // Another setting changed elsewhere (Settings has room again): the pick doesn't flip back (Phase 91).
        settings.failWrites = false
        settings.setA4(442f)
        runCurrent()
        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        // A mode saved elsewhere still shows at once.
        settings.setMode(TunerMode.CHROMATIC)
        runCurrent()
        settings.setMode(TunerMode.AUTO)
        runCurrent()
        assertEquals(TunerMode.AUTO, vm.mode.value)
    }

    @Test
    fun `the settings are read once for everything the tuner shows`() = runTest(dispatcher) {
        // Phase 91: until then each option collected the repository on its own, 17 times.
        var readings = 0
        val counted = object : SettingsRepository by settings {
            override val settings: Flow<AppSettings> = flow {
                readings++
                emitAll(this@TunerViewModelTest.settings.settings)
            }
        }
        val vm = TunerViewModel(a2Recorder(), counted, tones, StandardTestDispatcher(testScheduler))
        vm.onPermissionChanged(true)
        for (shown in listOf(vm.state, vm.keepScreenOn, vm.vibrateInTune, vm.stringTickOff, vm.underMeter, vm.lensLook, vm.inTunePrecision)) {
            backgroundScope.launch { shown.collect {} }
        }
        advanceTimeBy(500)
        assertTrue(vm.state.value is TunerUiState.Detected)
        settings.setA4(442f)
        advanceTimeBy(500)
        assertEquals(442f, vm.detected().a4Hz)
        assertEquals(1, readings)
    }

    @Test
    fun `starts in the saved mode`() = runTest(dispatcher) {
        settings.current = AppSettings(mode = TunerMode.CHROMATIC)
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()

        assertEquals(TunerMode.CHROMATIC, vm.mode.value)
        assertEquals(TunerMode.CHROMATIC, (vm.state.value as TunerUiState.Listening).mode)
        advanceTimeBy(500)
        assertEquals(TunerMode.CHROMATIC, vm.detected().mode)
        assertNull(vm.detected().targetString)
    }

    @Test
    fun `silence is listening`() = runTest(dispatcher) {
        val vm = viewModel(FakeAudioRecorder.silence())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)

        assertEquals(TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD), vm.state.value)
    }

    @Test
    fun `mic is opened only while the screen collects, plus 5 seconds`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        runCurrent()
        assertFalse("nothing collects yet", recorder.isRecording.value)

        val ui = launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertTrue(recorder.isRecording.value)

        ui.cancel()
        advanceTimeBy(4_900)
        assertTrue("kept for quick returns, e.g. rotation", recorder.isRecording.value)
        advanceTimeBy(200)
        runCurrent()
        assertFalse("released after 5 s in the background", recorder.isRecording.value)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `back after the microphone was let go of, the last note is not shown again`() = runTest(dispatcher) {
        // Phase 91: the state kept the last note heard, and the screen showed it for a frame before listening again.
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        val ui = launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertTrue(vm.state.value is TunerUiState.Detected)

        ui.cancel()
        advanceTimeBy(5_100)
        runCurrent()
        assertFalse(recorder.isRecording.value)
        assertEquals(TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD), vm.state.value)

        // Within the 5 s, the note stays as it was (the screen turned, nothing let go of).
        val back = launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertTrue(vm.state.value is TunerUiState.Detected)
        back.cancel()
        advanceTimeBy(4_000)
        assertTrue(vm.state.value is TunerUiState.Detected)
        assertEquals(2, recorder.startCount)
        advanceTimeBy(1_100)
        runCurrent()
    }

    @Test
    fun `losing the permission closes the mic`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertTrue(recorder.isRecording.value)

        vm.onPermissionChanged(false)
        runCurrent()
        assertFalse(recorder.isRecording.value)
        assertEquals(TunerUiState.PermissionRequired, vm.state.value)
    }

    @Test
    fun `a mic silenced mid-session shows busy instead of listening`() = runTest(dispatcher) {
        // A note, then Android hands the mic to a call: the recorder ends with MicrophoneBusy.
        val recorder = FakeAudioRecorder(
            TestSignals.sawtooth(110f, length = 48_000),
            failure = AudioRecorderException.MicrophoneBusy(),
        )
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertTrue(vm.state.value is TunerUiState.Detected)

        advanceTimeBy(1_000)

        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)
        assertFalse(recorder.isRecording.value)
    }

    @Test
    fun `a busy mic shows an error and retry opens it again`() = runTest(dispatcher) {
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)

        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(110f, length = 48_000)
        recorder.loop = true
        vm.retry()
        advanceTimeBy(500)

        assertEquals(2, recorder.startCount)
        assertTrue(vm.state.value is TunerUiState.Detected)
    }

    @Test
    fun `a mic that went busy while the tuner was away listens again by itself when it comes back`() = runTest(dispatcher) {
        // Home pressed: Android silences the recording in the background, which reads as busy, while the microphone is
        // still kept for the 5 s grace.
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        // Paused, then stopped, as Android leaves a screen.
        vm.setInFront(false)
        vm.setShown(false)
        advanceTimeBy(100)
        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)

        // The microphone is free again, but nothing tries it while the tuner is away.
        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(110f, length = 48_000)
        recorder.loop = true
        advanceTimeBy(2_000)
        assertEquals(1, recorder.startCount)
        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)

        // Back within the grace: started, then in front again, it listens again, with no Try again.
        vm.setShown(true)
        advanceTimeBy(500)
        assertEquals("not before it is in front", 1, recorder.startCount)
        vm.setInFront(true)
        advanceTimeBy(500)
        assertEquals(2, recorder.startCount)
        assertTrue(vm.state.value is TunerUiState.Detected)
    }

    @Test
    fun `a mic silenced while something was in front of the tuner listens again by itself when it is back in front`() =
        runTest(dispatcher) {
            // An assistant over the tuner, or the other app of a split screen picked: the screen is still shown (never
            // stopped), but Android silences the recording, which reads as busy.
            val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
            val vm = viewModel(recorder)
            vm.onPermissionChanged(true)
            backgroundScope.launch { vm.state.collect {} }
            vm.setInFront(false)
            advanceTimeBy(100)
            assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)

            // The assistant still holds the microphone: nothing tries it meanwhile.
            recorder.failure = null
            recorder.signal = TestSignals.sawtooth(110f, length = 48_000)
            recorder.loop = true
            advanceTimeBy(2_000)
            assertEquals(1, recorder.startCount)

            // The assistant closed: in front again, it listens again, with no Try again.
            vm.setInFront(true)
            advanceTimeBy(500)
            assertEquals(2, recorder.startCount)
            assertTrue(vm.state.value is TunerUiState.Detected)
        }

    @Test
    fun `a mic still busy when the tuner is back in front waits for the next return or Try again`() = runTest(dispatcher) {
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        vm.setInFront(false)
        advanceTimeBy(100)
        // Back in front, but the other app still records: one more try, then no endless retries.
        vm.setInFront(true)
        advanceTimeBy(2_000)
        assertEquals(2, recorder.startCount)
        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)

        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(110f, length = 48_000)
        recorder.loop = true
        vm.setInFront(false)
        vm.setInFront(true)
        advanceTimeBy(500)
        assertEquals(3, recorder.startCount)
        assertTrue(vm.state.value is TunerUiState.Detected)
    }

    @Test
    fun `a mic that fails while the tuner is on screen waits for Try again`() = runTest(dispatcher) {
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        vm.setShown(true)
        vm.setInFront(true)
        advanceTimeBy(100)
        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(110f, length = 48_000)
        recorder.loop = true
        // Reported in front again without having left it (a second report): no new try, and no endless retries either.
        vm.setShown(true)
        vm.setInFront(true)
        advanceTimeBy(2_000)

        assertEquals(1, recorder.startCount)
        assertEquals(TunerUiState.Error(TunerError.MIC_BUSY), vm.state.value)
    }

    @Test
    fun `uses the saved tuning and A4`() = runTest(dispatcher) {
        settings.current = AppSettings(a4Hz = 442f, tuning = Tunings.DROP_D)
        val vm = viewModel(FakeAudioRecorder(TestSignals.sawtooth(110.5f, length = 48_000), loop = true))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)

        val state = vm.detected()
        assertEquals(Tunings.DROP_D, state.tuning)
        assertEquals(442f, state.a4Hz)
        // A2 at A4 = 442 Hz is 110.5 Hz.
        assertEquals("A", state.noteName)
        assertTrue("off by ${state.cents} c", abs(state.cents) < 1f)
    }

    @Test
    fun `a new A4 applies while listening, without reopening the mic`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertTrue(abs(vm.detected().cents) < 1f)

        settings.setA4(442f)
        advanceTimeBy(500)

        val state = vm.detected()
        assertEquals(442f, state.a4Hz)
        // 110 Hz is 7.85 cents flat of A2 once A4 is 442 Hz.
        assertEquals(-7.85f, state.cents, 1f)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `picking an instrument saves it with its standard tuning and tunes its strings`() = runTest(dispatcher) {
        // G3 (196 Hz): the violin's lowest string.
        val recorder = FakeAudioRecorder(TestSignals.sawtooth(195.998f, length = 48_000), loop = true)
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertEquals(Instruments.GUITAR, vm.instrument.value)

        vm.setInstrument(Instruments.VIOLIN)
        advanceTimeBy(500)

        assertEquals(Instruments.VIOLIN, settings.current.instrument)
        assertEquals(Instruments.VIOLIN.defaultTuning, settings.current.tuning)
        assertEquals(Instruments.VIOLIN, vm.instrument.value)
        val state = vm.detected()
        assertEquals(Instruments.VIOLIN.defaultTuning, state.tuning)
        assertEquals(0, state.targetString)
        assertEquals("G", state.noteName)
        assertEquals(3, state.octave)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `picking another instrument releases the lock`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        vm.toggleString(5)
        advanceTimeBy(500)
        assertEquals(5, vm.detected().lockedString)

        vm.setInstrument(Instruments.BASS_4)
        advanceTimeBy(500)

        val state = vm.state.value
        val locked = (state as? TunerUiState.Detected)?.lockedString ?: (state as? TunerUiState.Listening)?.lockedString
        assertNull(locked)
    }

    @Test
    fun `the panel knows the saved tuning without the microphone`() = runTest(dispatcher) {
        settings.current = AppSettings(tuning = Tunings.DROP_D, notationChoice = Notation.SOLFEGE)
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        runCurrent()

        assertEquals(PanelTuning(Tunings.DROP_D, Notation.SOLFEGE), vm.panelTuning.value)
        assertEquals("the mic stays closed", 0, recorder.startCount)
    }

    @Test
    fun `a refused microphone is saved once and known from the start`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        assertFalse(vm.micRefused.value)

        vm.onMicRefused()
        runCurrent()
        assertTrue(settings.current.micRefused)
        assertTrue(vm.micRefused.value)

        val started = TunerViewModel(a2Recorder(), FakeSettingsRepository(), FakeTonePlayer(), saved = AppSettings(micRefused = true))
        assertTrue("the saved value before the settings arrive", started.micRefused.value)
    }

    @Test
    fun `the options start as the settings read at start, never the defaults for a frame`() = runTest(dispatcher) {
        val saved = AppSettings(
            inTunePrecision = InTunePrecision.entries.first { it != InTunePrecision.DEFAULT },
            stringTickOff = true,
            underMeter = UnderMeter.CENTS,
            keepScreenOn = !AppSettings().keepScreenOn,
            vibrateInTune = !AppSettings().vibrateInTune,
        )
        val vm = TunerViewModel(a2Recorder(), FakeSettingsRepository(saved), FakeTonePlayer(), StandardTestDispatcher(testScheduler), saved = saved)

        // Before anything has been read or collected: what the screen shows on its first frame.
        assertEquals(saved.inTunePrecision, vm.inTunePrecision.value)
        assertEquals(true, vm.stringTickOff.value)
        assertEquals(saved.underMeter, vm.underMeter.value)
        assertEquals(saved.keepScreenOn, vm.keepScreenOn.value)
        assertEquals(saved.vibrateInTune, vm.vibrateInTune.value)
    }

    @Test
    fun `the instrument starts as the saved one before the settings arrive`() = runTest(dispatcher) {
        val vm = TunerViewModel(
            a2Recorder(),
            FakeSettingsRepository(AppSettings(instrument = Instruments.CELLO, tuning = Instruments.CELLO.defaultTuning)),
            FakeTonePlayer(),
            StandardTestDispatcher(testScheduler),
            saved = AppSettings(instrument = Instruments.CELLO, tuning = Instruments.CELLO.defaultTuning),
        )

        assertEquals(Instruments.CELLO, vm.instrument.value)
    }

    @Test
    fun `choosing a tuning saves it and retargets the strings`() = runTest(dispatcher) {
        // D2 (73.42 Hz): the 6th string in Drop D, but 2 semitones flat of E2 in standard.
        val vm = viewModel(FakeAudioRecorder(TestSignals.sawtooth(73.416f, length = 48_000), loop = true))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertEquals("E", vm.detected().noteName)

        vm.setTuning(Tunings.DROP_D)
        advanceTimeBy(500)

        assertEquals(Tunings.DROP_D, settings.current.tuning)
        val state = vm.detected()
        assertEquals(Tunings.DROP_D, state.tuning)
        assertEquals(0, state.targetString)
        assertEquals("D", state.noteName)
        assertTrue("off by ${state.cents} c", abs(state.cents) < 1f)
    }

    @Test
    fun `tapping a string locks it and tapping it again unlocks`() = runTest(dispatcher) {
        // A2 is played, but the 4th string (D3) is locked: the needle shows the distance to D3.
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }

        vm.toggleString(2)
        advanceTimeBy(500)
        val locked = vm.detected()
        assertEquals(2, locked.targetString)
        assertEquals(2, locked.lockedString)
        assertEquals(-500f, locked.cents, 1f)

        vm.toggleString(2)
        advanceTimeBy(500)
        val auto = vm.detected()
        assertEquals(1, auto.targetString)
        assertNull(auto.lockedString)
    }

    @Test
    fun `changing the tuning releases the lock`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        vm.toggleString(4)
        advanceTimeBy(500)
        assertEquals(4, vm.detected().lockedString)

        vm.setTuning(Tunings.DROP_D)
        advanceTimeBy(500)

        assertNull(vm.detected().lockedString)
        assertEquals(1, vm.detected().targetString)
    }

    @Test
    fun `a new notation applies while listening`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertEquals("A", vm.detected().noteName)

        settings.setNotation(Notation.SOLFEGE)
        advanceTimeBy(100)

        assertEquals("La", vm.detected().noteName)
        assertEquals(Notation.SOLFEGE, vm.detected().notation)
    }

    @Test
    fun `note names follow the app's language until the player picks a notation`() = runTest(dispatcher) {
        val vm = TunerViewModel(a2Recorder(), settings, tones, StandardTestDispatcher(testScheduler), language = "fr")
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertEquals("French players get Do Re Mi", "La", vm.detected().noteName)

        vm.setLanguage("de")
        advanceTimeBy(100)
        assertEquals(Notation.GERMAN, vm.detected().notation)

        settings.setNotation(Notation.FLATS)
        advanceTimeBy(100)
        assertEquals("the player's own pick wins", Notation.FLATS, vm.detected().notation)
        vm.setLanguage("it")
        advanceTimeBy(100)
        assertEquals("and keeps winning", Notation.FLATS, vm.detected().notation)

        settings.setNotation(null)
        advanceTimeBy(100)
        assertEquals("Automatic follows the language again", Notation.SOLFEGE, vm.detected().notation)
    }

    @Test
    fun `the in-tune precision applies while listening, and the hint follows it`() = runTest(dispatcher) {
        // 110 Hz is 3.9 cents flat of A2 once A4 is 441 Hz: not in tune within everyone's 2 cents, in tune with Relaxed tuning.
        settings.setA4(441f)
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)
        assertEquals(-3.9f, vm.detected().cents, 0.5f)
        assertFalse(vm.detected().inTune)
        assertEquals(TunerHint.TUNE_UP, vm.detected().hint)

        settings.setInTunePrecision(InTunePrecision.RELAXED)
        advanceTimeBy(1_000)

        assertTrue(vm.detected().inTune)
        assertEquals(TunerHint.IN_TUNE, vm.detected().hint)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `keepScreenOn follows the setting`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.keepScreenOn.collect {} }
        runCurrent()
        assertTrue("on by default", vm.keepScreenOn.value)

        settings.setKeepScreenOn(false)
        runCurrent()
        assertFalse(vm.keepScreenOn.value)
    }

    @Test
    fun `inTunePrecision follows the setting, 2 cents by default, for the meter's in-tune window`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.inTunePrecision.collect {} }
        runCurrent()
        assertEquals(InTunePrecision.PRECISE, vm.inTunePrecision.value)

        settings.setInTunePrecision(InTunePrecision.RELAXED)
        runCurrent()
        assertEquals(InTunePrecision.RELAXED, vm.inTunePrecision.value)
    }

    @Test
    fun `the string tick-off follows the setting, off by default`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.stringTickOff.collect {} }
        runCurrent()
        assertFalse("off by default", vm.stringTickOff.value)

        settings.setStringTickOff(true)
        runCurrent()
        assertTrue(vm.stringTickOff.value)
    }

    @Test
    fun `what goes under the meter follows the setting, the words by default`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.underMeter.collect {} }
        runCurrent()
        assertEquals("the words by default", UnderMeter.WORDS, vm.underMeter.value)

        settings.setUnderMeter(UnderMeter.CENTS)
        runCurrent()
        assertEquals(UnderMeter.CENTS, vm.underMeter.value)
    }

    @Test
    fun `vibrateInTune follows the setting`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.vibrateInTune.collect {} }
        runCurrent()
        assertTrue("on by default", vm.vibrateInTune.value)

        settings.setVibrateInTune(false)
        runCurrent()
        assertFalse(vm.vibrateInTune.value)
    }

    // Reference tone (Phase 17): a long-press plays a string, a tap stops it, the mic is ignored meanwhile.

    @Test
    fun `a long-press plays the string's note at the current A4 and marks it sounding`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()

        vm.playString(1)
        runCurrent()
        assertEquals(listOf(110f), tones.played)
        assertEquals(1, vm.soundingString.value)

        settings.setA4(432f)
        settings.setTuning(Tunings.DROP_D)
        runCurrent()
        vm.playString(0)
        runCurrent()
        // D2 at A4 = 432 Hz: 432 × 2^((38 − 69) / 12).
        assertEquals(432.0 * Math.pow(2.0, -31.0 / 12.0), tones.played.last().toDouble(), 0.01)
        assertEquals(0, vm.soundingString.value)

        tones.finish()
        runCurrent()
        assertNull("the tone died away", vm.soundingString.value)
    }

    @Test
    fun `with repeating on a held string's tone plays again after a gap until a tap stops it`() = runTest(dispatcher) {
        settings.setRepeatTone(true)
        val vm = viewModel(a2Recorder())
        runCurrent()

        vm.playString(1)
        runCurrent()
        assertEquals(listOf(110f), tones.played)
        tones.finish()
        runCurrent()
        assertEquals("the string stays the one sounding in the gap", 1, vm.soundingString.value)
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS + 1)
        assertEquals("played again after the gap", listOf(110f, 110f), tones.played)

        // A tap in the next gap only stops it: no lock, no more tones.
        tones.finish()
        runCurrent()
        vm.toggleString(3)
        runCurrent()
        assertNull(vm.soundingString.value)
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS * 3)
        assertEquals(2, tones.played.size)
    }

    @Test
    fun `a repeating tone stops by itself after its last repeat`() = runTest(dispatcher) {
        settings.setRepeatTone(true)
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.playString(0)
        runCurrent()
        repeat(TunerViewModel.TONE_REPEATS + 3) {
            tones.finish()
            runCurrent()
            advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS + 1)
        }
        assertEquals(TunerViewModel.TONE_REPEATS + 1, tones.played.size)
        assertNull(vm.soundingString.value)
    }

    @Test
    fun `a repeating tone the phone cut short doesn't play again`() = runTest(dispatcher) {
        settings.setRepeatTone(true)
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.playString(1)
        runCurrent()
        tones.cutOff()
        runCurrent()
        assertNull("not the string sounding any more", vm.soundingString.value)
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS * 3)
        assertEquals("silent after a call or unplugged headphones", 1, tones.played.size)

        // Held again, it repeats as before.
        vm.playString(1)
        runCurrent()
        tones.finish()
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS + 1)
        assertEquals(3, tones.played.size)
    }

    @Test
    fun `without repeating a tone plays once, and another string's tone takes over a repeat`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.playString(0)
        runCurrent()
        tones.finish()
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS * 3)
        assertEquals("off by default", 1, tones.played.size)
        assertNull(vm.soundingString.value)

        settings.setRepeatTone(true)
        runCurrent()
        vm.playString(0)
        runCurrent()
        vm.playString(5)
        runCurrent()
        tones.finish()
        runCurrent()
        assertEquals(5, vm.soundingString.value)
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS + 1)
        assertEquals("the high E again, not the low one", 4, tones.played.size)
        assertEquals(tones.played[2], tones.played[3])
    }

    @Test
    fun `a string is played in the picked instrument's voice`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()

        vm.playString(0)
        runCurrent()
        assertEquals(listOf(StringVoices.STEEL_GUITAR), tones.voices)

        vm.setInstrument(Instruments.VIOLIN)
        runCurrent()
        vm.playString(3)
        runCurrent()
        assertEquals(StringVoices.VIOLIN, tones.voices.last())
        // E5 at A4 = 440 Hz.
        assertEquals(440.0 * Math.pow(2.0, 7.0 / 12.0), tones.played.last().toDouble(), 0.01)

        vm.setInstrument(Instruments.BASS_4)
        runCurrent()
        vm.playString(0)
        runCurrent()
        assertEquals(StringVoices.ELECTRIC_BASS, tones.voices.last())
        assertEquals(listOf(false, false, false), tones.octavePairs)
    }

    @Test
    fun `a 12-string's course plays as its pair, an octave apart on the lower four`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.setInstrument(Instruments.GUITAR_12)
        runCurrent()
        for (string in 0 until 6) {
            vm.playString(string)
            runCurrent()
        }
        assertEquals(List(6) { StringVoices.TWELVE_STRING }, tones.voices)
        assertEquals(listOf(true, true, true, true, false, false), tones.octavePairs)
        // The course's own note, E2 for the low pair: the voice adds the octave string.
        assertEquals(82.41, tones.played.first().toDouble(), 0.01)
    }

    @Test
    fun `a tap while a tone sounds only stops it, and the next tap locks as before`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        backgroundScope.launch { vm.state.collect {} }
        vm.onPermissionChanged(true)
        runCurrent()
        vm.playString(2)
        runCurrent()

        vm.toggleString(4)
        runCurrent()
        assertEquals(1, tones.stopCount)
        assertFalse(tones.isPlaying.value)
        assertNull(vm.soundingString.value)
        advanceTimeBy(1_000)
        assertEquals("the stopping tap locked nothing", null, (vm.state.value as? TunerUiState.Detected)?.lockedString)

        vm.toggleString(4)
        advanceTimeBy(200)
        assertEquals(4, vm.detected().lockedString)
    }

    @Test
    fun `while a tone sounds the tuner keeps the mic open but shows no reading`() = runTest(dispatcher) {
        val recorder = a2Recorder()
        val vm = viewModel(recorder)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        vm.detected()

        vm.playString(1)
        advanceTimeBy(1_000)
        assertTrue("listening while the tone sounds, was ${vm.state.value}", vm.state.value is TunerUiState.Listening)
        assertTrue(recorder.isRecording.value)
        assertEquals(1, recorder.startCount)

        // The tone has left the speaker; its echo may still be in the room for a moment.
        tones.finish()
        advanceTimeBy((TunerViewModel.TONE_TAIL_SECONDS * 1000 / 2).toLong())
        assertTrue("still listening in the tail, was ${vm.state.value}", vm.state.value is TunerUiState.Listening)

        advanceTimeBy(500)
        assertEquals("A", vm.detected().noteName)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `a new tuning or chromatic mode stops the tone`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.playString(0)
        runCurrent()

        vm.setTuning(Tunings.DROP_D)
        runCurrent()
        assertFalse("a new tuning stops it", tones.isPlaying.value)
        assertNull(vm.soundingString.value)

        vm.playString(0)
        runCurrent()
        vm.setMode(TunerMode.CHROMATIC)
        runCurrent()
        assertFalse("chromatic mode stops it", tones.isPlaying.value)
    }

    @Test
    fun `stopTone stops a sounding tone and leaves a silent player alone`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.stopTone()
        assertEquals(0, tones.stopCount)

        vm.playString(5)
        runCurrent()
        vm.stopTone()
        runCurrent()
        assertEquals(1, tones.stopCount)
        assertNull(vm.soundingString.value)
    }

    @Test
    fun `a string the tuning doesn't have plays nothing`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        runCurrent()
        vm.playString(6)
        runCurrent()
        assertTrue(tones.played.isEmpty())
        assertNull(vm.soundingString.value)
    }

    // --- Strings ticked off as they're tuned (Phase 65) -------------------------------------------

    @Test
    fun `a string held in tune is ticked off`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        assertNull("nothing ticked before a note", vm.tunedStrings.value)

        advanceTimeBy(1_800)
        assertEquals(TunedStrings(Tunings.STANDARD, 0b10L), vm.tunedStrings.value)
    }

    @Test
    fun `a note sliding through the string ticks nothing`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        // From 100 to 120 Hz in one second: through A2's in-tune window (±5 cents) in about 30 ms, then silence.
        val glide = FloatArray(48_000)
        var phase = 0.0
        for (i in glide.indices) {
            phase += (100.0 + 20.0 * i / glide.size) / 48_000
            glide[i] = (2.0 * (phase - kotlin.math.floor(phase)) - 1.0).toFloat() * 0.5f
        }
        val vm = viewModel(FakeAudioRecorder(glide + FloatArray(48_000)))
        vm.onPermissionChanged(true)
        val seen = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }

        advanceTimeBy(2_000)
        assertTrue("the needle passed 0", seen.any { it is TunerUiState.Detected && it.targetString == 1 && abs(it.cents) < 5f })
        assertFalse(seen.any { it is TunerUiState.Detected && it.inTune })
        assertNull(vm.tunedStrings.value)
    }

    @Test
    fun `chromatic mode ticks nothing`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        val vm = viewModel(a2Recorder())
        vm.setMode(TunerMode.CHROMATIC)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }

        advanceTimeBy(1_000)
        assertTrue(vm.detected().inTune)
        assertNull(vm.tunedStrings.value)
    }

    @Test
    fun `a new tuning or A4 clears the ticks`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_800)
        assertEquals(TunedStrings(Tunings.STANDARD, 0b10L), vm.tunedStrings.value)

        // Open G has no A string: the A2 heard is no string's note in tune.
        vm.setTuning(Tunings.OPEN_G)
        advanceTimeBy(1_800)
        assertNull(vm.tunedStrings.value)

        vm.setTuning(Tunings.STANDARD)
        advanceTimeBy(1_800)
        assertEquals(TunedStrings(Tunings.STANDARD, 0b10L), vm.tunedStrings.value)

        // 110 Hz is 7.85 cents flat of A2 once A4 is 442 Hz.
        settings.setA4(442f)
        advanceTimeBy(1_800)
        assertNull(vm.tunedStrings.value)
    }

    @Test
    fun `the ticks stay while a tool is on, and go when the tuner is left`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        val ui = launch { vm.state.collect {} }
        advanceTimeBy(1_800)
        val ticked = TunedStrings(Tunings.STANDARD, 0b10L)
        assertEquals(ticked, vm.tunedStrings.value)

        vm.setIntonationCheck(true)
        advanceTimeBy(500)
        vm.setIntonationCheck(false)
        advanceTimeBy(100)
        assertEquals("kept for the tuner, which shows them again", ticked, vm.tunedStrings.value)

        ui.cancel()
        advanceTimeBy(4_900)
        assertEquals("kept for quick returns, e.g. rotation", ticked, vm.tunedStrings.value)
        advanceTimeBy(200)
        runCurrent()
        assertNull("gone once the tuner stopped listening", vm.tunedStrings.value)
    }

    @Test
    fun `a ticked string played clearly out of tune loses its tick, but not for a moment's wobble`() = runTest(dispatcher) {
        settings.setStringTickOff(true)
        fun tone(hz: Float, seconds: Float) = TestSignals.sawtooth(hz, length = (48_000 * seconds).toInt())
        // 20 cents sharp of A2: well past the in-tune window's 7-cent exit margin.
        val sharp = 110f * 2f.pow(20f / 1200f)
        val signal = tone(110f, 1.5f) + tone(sharp, 0.5f) + tone(110f, 1f) + tone(sharp, 2.5f) + tone(110f, 1.5f)
        val vm = viewModel(FakeAudioRecorder(signal))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        val ticked = TunedStrings(Tunings.STANDARD, 0b10L)

        advanceTimeBy(1_500)
        assertEquals(ticked, vm.tunedStrings.value)
        advanceTimeBy(1_400)
        assertEquals("half a second off and back keeps the tick", ticked, vm.tunedStrings.value)

        advanceTimeBy(2_400)
        assertEquals(1, vm.detected().targetString)
        assertTrue(vm.detected().cents > 7f)
        assertNull("off for over a second: the tick goes", vm.tunedStrings.value)

        advanceTimeBy(1_400)
        assertEquals("back in tune: ticked again", ticked, vm.tunedStrings.value)
    }

    @Test
    fun `with the string tick-off off, the default, no string is ticked`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder())
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }

        advanceTimeBy(1_000)
        assertTrue(vm.detected().inTune)
        assertNull(vm.tunedStrings.value)

        settings.setStringTickOff(true)
        advanceTimeBy(100)
        assertEquals("kept meanwhile, so turning it on shows them", TunedStrings(Tunings.STANDARD, 0b10L), vm.tunedStrings.value)
    }

    // --- The last reading held (Phase 102) ---------------------------------------------------------

    @Test
    fun `a string that falls quiet keeps its reading for 2 seconds, then the tuner waits`() = runTest(dispatcher) {
        val vm = viewModel(FakeAudioRecorder(note(a2Hz, 1f, gap = 4f)))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(900)
        assertFalse("heard", vm.detected().held)

        advanceTimeBy(1_600)
        val held = vm.detected()
        assertTrue("1.5 s after it fell quiet", held.held)
        assertEquals("A", held.noteName)
        assertEquals("faint", 0f, held.reception, RECEPTION_STEP)

        advanceTimeBy(1_000)
        assertTrue("was ${vm.state.value}", vm.state.value is TunerUiState.Listening)
    }

    @Test
    fun `another string played ends the hold at once, never blank in between`() = runTest(dispatcher) {
        val vm = viewModel(FakeAudioRecorder(note(a2Hz, 1f, gap = 0.8f) + note(e2Hz, 1f)))
        vm.onPermissionChanged(true)
        val seen = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }
        advanceTimeBy(2_500)
        assertEquals(0, vm.detected().targetString)
        assertFalse(vm.detected().held)
        assertTrue("held in the gap", seen.any { it is TunerUiState.Detected && it.held && it.targetString == 1 })
        val first = seen.indexOfFirst { it is TunerUiState.Detected }
        assertTrue("never blank between the two", seen.drop(first).all { it is TunerUiState.Detected })
    }

    @Test
    fun `a hold gives way to a lock, a tone and the strum check`() = runTest(dispatcher) {
        for (act in listOf<(TunerViewModel) -> Unit>({ it.toggleString(3) }, { it.playString(1) }, { it.setStrumCheck(true) })) {
            val vm = viewModel(FakeAudioRecorder(note(a2Hz, 1f, gap = 4f)))
            vm.onPermissionChanged(true)
            backgroundScope.launch { vm.state.collect {} }
            advanceTimeBy(1_500)
            assertTrue(vm.detected().held)
            act(vm)
            advanceTimeBy(100)
            assertTrue("was ${vm.state.value}", vm.state.value is TunerUiState.Listening)
            tones.finish()
        }
    }

    // --- String by string (Phase 98) ---------------------------------------------------------------

    private val e2Hz = 82.40689f
    private val a2Hz = 110f

    /** [seconds] of a steady note at [hz], then [gap] seconds of silence. */
    private fun note(hz: Float, seconds: Float, gap: Float = 0f): FloatArray =
        TestSignals.sawtooth(hz, length = (seconds * 48_000).toInt()) + FloatArray((gap * 48_000).toInt())

    private fun TunerViewModel.lock(): Int? = when (val shown = state.value) {
        is TunerUiState.Detected -> shown.lockedString
        is TunerUiState.Listening -> shown.lockedString
        else -> error("no lock in $shown")
    }

    @Test
    fun `string by string locks the lowest string, moves on once it is in tune, and waits while it rings on`() = runTest(dispatcher) {
        settings.setStringByString(true)
        // The low E in tune, ringing on for 4 s, then the A string in tune, then quiet.
        val vm = viewModel(FakeAudioRecorder(note(e2Hz, 4f) + note(a2Hz, 4f, gap = 3f)))
        vm.onPermissionChanged(true)
        val seen = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }
        backgroundScope.launch { vm.tunedStrings.collect {} }

        advanceTimeBy(300)
        assertTrue(vm.stringByString.value)
        assertEquals("the lowest string first", 0, vm.lock())
        advanceTimeBy(3_000)
        assertEquals(TunedStrings(Tunings.STANDARD, 0b1L), vm.tunedStrings.value)
        assertEquals("on to the A string", 1, vm.lock())
        assertTrue("the low E ringing on is not read against the A string", vm.state.value is TunerUiState.Listening)
        assertFalse(seen.any { it is TunerUiState.Detected && it.targetString == 1 && it.frequencyHz < 100f })

        advanceTimeBy(4_300)
        assertEquals(TunedStrings(Tunings.STANDARD, 0b11L), vm.tunedStrings.value)
        assertEquals("on to the D string", 2, vm.lock())
        assertTrue(seen.any { it is TunerUiState.Detected && it.targetString == 1 && it.inTune })
    }

    @Test
    fun `string by string shows in tune for a pause after the string falls quiet`() = runTest(dispatcher) {
        settings.setStringByString(true)
        val vm = viewModel(FakeAudioRecorder(note(e2Hz, 1.6f, gap = 4f)))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(2_300)
        assertTrue("still in tune 0.7 s after it fell quiet", vm.detected().inTune)
        assertEquals(0, vm.lock())
        advanceTimeBy(1_500)
        assertTrue(vm.state.value is TunerUiState.Listening)
        assertEquals(1, vm.lock())
    }

    /** A note gliding from [from] to [to] cents off [hz] in [seconds]: a peg turned while the string rings. */
    private fun glide(hz: Float, from: Float, to: Float, seconds: Float): FloatArray {
        var phase = 0.0
        val length = (seconds * 48_000).toInt()
        return FloatArray(length) { i ->
            val cents = from + (to - from) * i / length
            phase = (phase + hz * 2.0.pow(cents / 1200.0) / 48_000) % 1.0
            (0.5 * (2 * phase - 1)).toFloat()
        }
    }

    @Test
    fun `string by string a peg turned past the note stays on its string, whatever comes after`() = runTest(dispatcher) {
        settings.setStringByString(true)
        // Wound from 15 cents flat to 15 sharp in 6 s (in tune shows as it passes), let die away, then quiet.
        val vm = viewModel(FakeAudioRecorder(glide(e2Hz, -15f, 15f, 6f) + FloatArray(48_000 * 4)))
        vm.onPermissionChanged(true)
        val seen = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }
        backgroundScope.launch { vm.tunedStrings.collect {} }
        advanceTimeBy(9_500)
        assertTrue("in tune shows as it passes", seen.any { it is TunerUiState.Detected && it.inTune })
        assertEquals(0, vm.lock())
        assertNull("nothing ticked off", vm.tunedStrings.value)
    }

    @Test
    fun `string by string another string played ends the pause at once`() = runTest(dispatcher) {
        settings.setStringByString(true)
        // The A string plucked as soon as the low E was in tune.
        val vm = viewModel(FakeAudioRecorder(note(e2Hz, 1.6f, gap = 0.1f) + note(a2Hz, 3f)))
        vm.onPermissionChanged(true)
        val seen = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }
        backgroundScope.launch { vm.tunedStrings.collect {} }
        advanceTimeBy(3_300)
        val a = vm.detected()
        assertEquals(1, a.targetString)
        assertTrue("the A string in tune, was $a", a.inTune)
        assertFalse("never against the low E", seen.any { it is TunerUiState.Detected && it.targetString == 0 && it.cents > 50f })
        assertEquals(TunedStrings(Tunings.STANDARD, 0b11L), vm.tunedStrings.value)
    }

    @Test
    fun `string by string reads a slack string against the string it waits for, not its neighbour`() = runTest(dispatcher) {
        settings.setStringByString(true)
        // The low E in tune, a pause, then the A string far too slack: 87 Hz, nearest the low E's 82 Hz.
        val vm = viewModel(FakeAudioRecorder(note(e2Hz, 1.5f, gap = 0.6f) + note(87f, 3f)))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        backgroundScope.launch { vm.tunedStrings.collect {} }

        advanceTimeBy(3_500)
        val slack = vm.detected()
        assertEquals(1, slack.targetString)
        assertEquals("tighten", TunerHint.TUNE_UP, slack.hint)
        assertTrue("${slack.cents} c", slack.cents < -400f)
        assertEquals("the low E keeps its tick", TunedStrings(Tunings.STANDARD, 0b1L), vm.tunedStrings.value)
    }

    @Test
    fun `string by string goes on from a tapped string, and lets go with every string in tune`() = runTest(dispatcher) {
        settings.setStringByString(true)
        // Quiet, then the top E in tune, then quiet again.
        val vm = viewModel(FakeAudioRecorder(FloatArray(24_000) + note(329.6276f, 2f, gap = 2f)))
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(300)
        assertEquals(0, vm.lock())

        // The top E tapped and tuned: the order goes on from it, back to the lowest left.
        vm.toggleString(5)
        advanceTimeBy(100)
        assertEquals(5, vm.lock())
        advanceTimeBy(3_200)
        assertEquals(0, vm.lock())

        // A tap on the locked string lets it go: the order rests.
        vm.toggleString(0)
        advanceTimeBy(500)
        assertNull(vm.lock())
    }

    @Test
    fun `string by string follows the screen reader until set, and turned off lets its lock go`() = runTest(dispatcher) {
        val speech = io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech(on = true)
        val vm = TunerViewModel(a2Recorder(), settings, tones, StandardTestDispatcher(testScheduler), screenReaderSpeech = speech)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        backgroundScope.launch { vm.stringTickOff.collect {} }
        advanceTimeBy(300)
        assertTrue(vm.stringByString.value)
        assertTrue("the ticks show with it", vm.stringTickOff.value)
        assertEquals(0, vm.lock())

        settings.setStringByString(false)
        advanceTimeBy(500)
        assertFalse(vm.stringByString.value)
        assertNull(vm.lock())
        assertEquals("the A string heard by itself again", 1, vm.detected().targetString)
    }

    @Test
    fun `string by string leaves chromatic mode alone`() = runTest(dispatcher) {
        settings.setStringByString(true)
        val vm = viewModel(a2Recorder())
        vm.setMode(TunerMode.CHROMATIC)
        vm.onPermissionChanged(true)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)
        assertNull(vm.detected().lockedString)
        assertNull(vm.detected().targetString)
    }
}

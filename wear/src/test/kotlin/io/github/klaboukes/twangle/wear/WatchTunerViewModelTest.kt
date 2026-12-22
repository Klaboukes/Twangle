package io.github.klaboukes.twangle.wear

import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class WatchTunerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** E4 (329.63 Hz) on a loop, like a string that keeps ringing: 31 whole chunks, which are 218 whole waves, so the loop's ends meet without a click. */
    private fun e4Recorder() = FakeAudioRecorder(TestSignals.sawtooth(329.63f, length = 31 * 1_024), loop = true)

    private fun TestScope.viewModel(recorder: FakeAudioRecorder) =
        WatchTunerViewModel(recorder, StandardTestDispatcher(testScheduler))

    @Test
    fun `the mic stays closed until the screen collects`() = runTest(dispatcher) {
        val recorder = e4Recorder()
        viewModel(recorder)
        advanceTimeBy(1_000)

        assertFalse(recorder.isRecording.value)
        assertEquals(0, recorder.startCount)
    }

    @Test
    fun `shows the note while collected`() = runTest(dispatcher) {
        val vm = viewModel(e4Recorder())
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)

        val state = vm.state.value
        assertTrue("expected Detected, was $state", state is WatchTunerState.Detected)
        assertEquals(Note.of(PitchClass.E, 4), (state as WatchTunerState.Detected).note)
    }

    @Test
    fun `releases the mic 5 s after the screen stops collecting`() = runTest(dispatcher) {
        val recorder = e4Recorder()
        val vm = viewModel(recorder)
        val screen = backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertTrue(recorder.isRecording.value)

        screen.cancel()
        advanceTimeBy(WatchTunerViewModel.STOP_TIMEOUT_MILLIS - 100)
        assertTrue("a quick trip away keeps the mic", recorder.isRecording.value)
        advanceTimeBy(200)
        assertFalse(recorder.isRecording.value)
        assertEquals(1, recorder.startCount)
    }

    @Test
    fun `lets go of the mic at once when the screen turns off, and listens again when it comes on`() = runTest(dispatcher) {
        val recorder = e4Recorder()
        val vm = viewModel(recorder)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)
        assertTrue(vm.state.value is WatchTunerState.Detected)

        vm.setScreenOn(false)
        advanceTimeBy(1)
        assertFalse("no 5 s grace when the screen goes off", recorder.isRecording.value)
        assertEquals(WatchTunerState.Listening, vm.state.value)

        advanceTimeBy(10_000)
        assertEquals(1, recorder.startCount)

        vm.setScreenOn(true)
        advanceTimeBy(1_000)
        assertTrue(recorder.isRecording.value)
        assertEquals(2, recorder.startCount)
        assertTrue(vm.state.value is WatchTunerState.Detected)
    }

    @Test
    fun `screen off before the tuner shows keeps the mic closed`() = runTest(dispatcher) {
        val recorder = e4Recorder()
        val vm = viewModel(recorder)
        vm.setScreenOn(false)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)

        assertEquals(0, recorder.startCount)
        assertEquals(WatchTunerState.Listening, vm.state.value)
    }

    @Test
    fun `a busy mic shows an error, and retry opens it again`() = runTest(dispatcher) {
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertEquals(WatchTunerState.Failed(WatchTunerError.MICROPHONE_BUSY), vm.state.value)

        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(329.63f, length = 48_000)
        recorder.loop = true
        vm.retry()
        advanceTimeBy(1_000)

        assertEquals(2, recorder.startCount)
        assertTrue(vm.state.value is WatchTunerState.Detected)
    }

    @Test
    fun `coming back on screen after a failure opens the mic again, but leaves a working mic alone`() = runTest(dispatcher) {
        val recorder = FakeAudioRecorder(failure = AudioRecorderException.MicrophoneBusy())
        val vm = viewModel(recorder)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertEquals(WatchTunerState.Failed(WatchTunerError.MICROPHONE_BUSY), vm.state.value)

        recorder.failure = null
        recorder.signal = TestSignals.sawtooth(329.63f, length = 48_000)
        recorder.loop = true
        vm.shown()
        advanceTimeBy(1_000)
        assertEquals(2, recorder.startCount)
        assertTrue(vm.state.value is WatchTunerState.Detected)

        vm.shown()
        advanceTimeBy(1_000)
        assertEquals("a working mic isn't restarted", 2, recorder.startCount)
    }

    // Phase 85: the vibration guide.

    /** The guide's motor, counting what it plays and how often it is stopped. */
    private class CountingMotor : WatchGuideVibrator {
        val played = mutableListOf<GuidePulse>()
        var stops = 0

        override fun play(pulse: GuidePulse) {
            if (pulse != GuidePulse.NONE) played += pulse
        }

        override fun stop() {
            stops++
        }
    }

    /** A string 20 cents flat, held on a loop: the guide taps to tighten. */
    private fun flatRecorder() = FakeAudioRecorder(TestSignals.sawtooth(110f * 0.98851f, length = 48_000), loop = true)

    private fun TestScope.guidedViewModel(
        recorder: FakeAudioRecorder,
        motor: CountingMotor,
        speech: FakeScreenReaderSpeech = FakeScreenReaderSpeech(),
        store: WatchTunerStore = WatchTunerStore.inMemory(),
    ) = WatchTunerViewModel(recorder, StandardTestDispatcher(testScheduler), speech, store, motor)

    @Test
    fun `the guide is on by itself while a screen reader is, until the player chooses`() = runTest(dispatcher) {
        val speech = FakeScreenReaderSpeech(on = false)
        val vm = guidedViewModel(e4Recorder(), CountingMotor(), speech)
        advanceTimeBy(1)
        assertFalse(vm.guideOn.value)
        speech.isOn = true
        advanceTimeBy(1)
        assertTrue("on with TalkBack", vm.guideOn.value)

        vm.setVibrationGuide(false)
        advanceTimeBy(1)
        assertFalse("the player's choice wins", vm.guideOn.value)
        speech.isOn = false
        vm.setVibrationGuide(true)
        advanceTimeBy(1)
        assertTrue(vm.guideOn.value)
    }

    @Test
    fun `off by default, the guide plays nothing`() = runTest(dispatcher) {
        val motor = CountingMotor()
        val vm = guidedViewModel(flatRecorder(), motor)
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(3_000)
        assertTrue(vm.state.value is WatchTunerState.Detected)
        assertTrue(motor.played.isEmpty())
    }

    @Test
    fun `on, a flat string taps, and leaving the page stops it at once`() = runTest(dispatcher) {
        val motor = CountingMotor()
        val vm = guidedViewModel(flatRecorder(), motor, store = WatchTunerStore.inMemory(choice = true))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(3_000)
        assertTrue("taps: ${motor.played}", motor.played.size >= 2)
        assertTrue(motor.played.all { it == GuidePulse.TIGHTEN })

        vm.setShown(false)
        assertEquals(1, motor.stops)
        val before = motor.played.size
        advanceTimeBy(3_000)
        assertEquals("nothing while the page is away", before, motor.played.size)

        vm.setShown(true)
        advanceTimeBy(2_000)
        assertTrue("taps again on coming back", motor.played.size > before)
    }

    @Test
    fun `the screen going off stops the guide with the microphone`() = runTest(dispatcher) {
        val motor = CountingMotor()
        val vm = guidedViewModel(flatRecorder(), motor, store = WatchTunerStore.inMemory(choice = true))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(2_000)
        assertTrue(motor.played.isNotEmpty())

        vm.setScreenOn(false)
        advanceTimeBy(1)
        assertTrue("stopped", motor.stops >= 1)
        val before = motor.played.size
        advanceTimeBy(3_000)
        assertEquals(before, motor.played.size)
    }

    @Test
    fun `failures map to what the watch says`() {
        assertEquals(WatchTunerError.PERMISSION_MISSING, WatchTunerError.of(AudioRecorderException.PermissionMissing()))
        assertEquals(WatchTunerError.MICROPHONE_BUSY, WatchTunerError.of(AudioRecorderException.MicrophoneBusy()))
        assertEquals(WatchTunerError.MICROPHONE_UNAVAILABLE, WatchTunerError.of(AudioRecorderException.ReadFailed(-3)))
        assertEquals(WatchTunerError.MICROPHONE_UNAVAILABLE, WatchTunerError.of(AudioRecorderException.InitializationFailed("x")))
    }

    @Test
    fun `a microphone failure is logged and shown`() = runTest {
        val logged = mutableListOf<Throwable>()
        val busy = AudioRecorderException.MicrophoneBusy()
        val shown = flow<WatchTunerState> {
            emit(WatchTunerState.Listening)
            throw busy
        }.showingMicFailures { logged += it }.toList()
        assertEquals(listOf(WatchTunerState.Listening, WatchTunerState.Failed(WatchTunerError.MICROPHONE_BUSY)), shown)
        assertEquals(listOf<Throwable>(busy), logged)
    }

    // Until Phase 91 a bug in the watch app's own code showed as an unavailable microphone, logged nowhere and never in
    // Play's crash reports; the phone has thrown it on since Phase 89.
    @Test
    fun `any other failure is logged and thrown on, not shown as an unavailable microphone`() = runTest {
        val logged = mutableListOf<Throwable>()
        val bug = IllegalStateException("a bug")
        val shown = mutableListOf<WatchTunerState>()
        try {
            flow<WatchTunerState> { throw bug }.showingMicFailures { logged += it }.collect { shown += it }
            fail("the bug was swallowed")
        } catch (e: IllegalStateException) {
            assertSame(bug, e)
        }
        assertEquals(emptyList<WatchTunerState>(), shown)
        assertEquals(listOf<Throwable>(bug), logged)
    }

    @Test
    fun `note names and the cents' digits`() {
        val aSharp = Note.of(PitchClass.A_SHARP, 2)
        assertEquals("A♯", WatchNoteName.letter(aSharp))
        assertEquals("La♯", WatchNoteName.letter(aSharp, Notation.forLanguage("fr")))
        assertEquals("H", WatchNoteName.letter(Note.of(PitchClass.B, 3), Notation.forLanguage("de")))
        assertEquals(1f, WatchNoteName.sizeFor("A♯"))
        assertEquals(0.8f, WatchNoteName.sizeFor("La♯"))
        assertEquals(0.65f, WatchNoteName.sizeFor("Sol♯"))
        assertEquals("2", WatchNoteName.octave(aSharp))
        assertEquals("12", digits(12, Locale.ROOT))
        // In the digits of the app's language, like its texts; the octave stays 0–9.
        val arabic = Locale.forLanguageTag("ar-u-nu-arab")
        assertEquals("١٢", digits(12, arabic))
        // A string in its tuning's spelling (Phase 95): Half step down writes flats.
        assertEquals("E♭", WatchNoteName.letter(Note.of(PitchClass.D_SHARP, 2), Notation.DEFAULT, Tunings.HALF_STEP_DOWN))
        assertEquals("Mi♭", WatchNoteName.letter(Note.of(PitchClass.D_SHARP, 2), Notation.forLanguage("it"), Tunings.HALF_STEP_DOWN))
    }

    // Phase 95: what the watch tunes.

    @Test
    fun `the kept tuning is read first, and a pick is kept on the watch`() = runTest(dispatcher) {
        val store = WatchTunerStore.inMemory()
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = store)
        advanceTimeBy(100)
        assertEquals("the screen waits for this", PickedTuning(null), vm.pickedTuning.value)
        assertEquals(null, vm.tuning)

        vm.pickTuning(Tunings.DROP_D)
        advanceTimeBy(100)
        assertEquals(Tunings.DROP_D, vm.tuning)
        assertEquals("drop_d", store.tuning.first())

        vm.pickTuning(null)
        advanceTimeBy(100)
        assertEquals(null, vm.tuning)
        assertEquals(null, store.tuning.first())
    }

    /** [kept] held back until [released] completes, as a slow file would. */
    private class SlowTuningStore(
        private val kept: WatchTunerStore,
        val released: CompletableDeferred<Unit> = CompletableDeferred(),
    ) : WatchTunerStore by kept {
        override val tuning: Flow<String?> = flow {
            released.await()
            emitAll(kept.tuning)
        }
    }

    // Phase 96: whether the tuning is known and what it is came from two reads, so the screen could show Any note a frame.
    @Test
    fun `the tuning is known only together with what it is`() = runTest(dispatcher) {
        val store = SlowTuningStore(WatchTunerStore.inMemory(tuningId = Tunings.STANDARD.id))
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = store)
        val seen = mutableListOf<PickedTuning?>()
        backgroundScope.launch { vm.pickedTuning.collect { seen += it } }
        advanceTimeBy(100)
        assertEquals("not known yet: the screen waits", null, vm.pickedTuning.value)

        store.released.complete(Unit)
        advanceTimeBy(100)
        assertEquals(PickedTuning(Tunings.STANDARD), vm.pickedTuning.value)
        assertEquals("never Any note on the way", listOf(null, PickedTuning(Tunings.STANDARD)), seen)
    }

    @Test
    fun `a tuning picked before the kept one arrives stays`() = runTest(dispatcher) {
        val store = SlowTuningStore(WatchTunerStore.inMemory(tuningId = Tunings.STANDARD.id))
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = store)
        advanceTimeBy(100)
        vm.pickTuning(Tunings.DROP_D)
        store.released.complete(Unit)
        advanceTimeBy(100)
        assertEquals(Tunings.DROP_D, vm.tuning)
    }

    /** A DataStore on a full disk: it reads as nothing kept, and every write fails. */
    private class FullDiskData : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("No space left on device")
    }

    @Test
    fun `a tuning picked while the watch's storage is full still takes effect`() = runTest(dispatcher) {
        val recorder = e4Recorder()
        val vm = WatchTunerViewModel(recorder, StandardTestDispatcher(testScheduler), store = DataStoreWatchTunerStore(FullDiskData()))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertEquals(PickedTuning(Tunings.STANDARD), vm.pickedTuning.value)

        vm.pickTuning(Tunings.DROP_D)
        assertEquals("held at once, before any write", PickedTuning(Tunings.DROP_D), vm.pickedTuning.value)
        advanceTimeBy(2_500)
        assertEquals("the failed write doesn't take it back", Tunings.DROP_D, vm.tuning)
        // The tuner tunes it: E4 is Drop D's high E string too.
        val reading = vm.state.value as WatchTunerState.Detected
        assertEquals(5, reading.string)
        assertEquals(setOf(5), vm.tunedStrings.value)
    }

    @Test
    fun `the pitch of A is 440 by default, steps 1 Hz within the phone's range, and is kept on the watch`() = runTest(dispatcher) {
        val store = WatchTunerStore.inMemory()
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = store)
        advanceTimeBy(100)
        assertEquals(440f, vm.a4Hz.value)

        vm.stepA4(2)
        advanceTimeBy(100)
        assertEquals(442f, vm.a4Hz.value)
        assertEquals(442f, store.a4Hz.first())

        vm.stepA4(-100)
        advanceTimeBy(100)
        assertEquals(415f, vm.a4Hz.value)
        assertEquals(415f, store.a4Hz.first())
    }

    @Test
    fun `a kept pitch of A comes back, and the tuner reads against it`() = runTest(dispatcher) {
        // E4 at A = 442 is 2 cents higher than at 440 (329.63 · 442/440 = 331.13 Hz).
        val recorder = FakeAudioRecorder(TestSignals.sawtooth(331.13f, length = 48_000), loop = true)
        val vm = WatchTunerViewModel(recorder, StandardTestDispatcher(testScheduler), store = WatchTunerStore.inMemory(a4Hz = 442f))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(1_000)

        assertEquals(442f, vm.a4Hz.value)
        val state = vm.state.value as WatchTunerState.Detected
        assertEquals(Note.of(PitchClass.E, 4), state.note)
        assertEquals(0, state.cents)
    }

    @Test
    fun `a kept tuning no preset has any more reads as Any note`() = runTest(dispatcher) {
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = WatchTunerStore.inMemory(tuningId = "gone"))
        advanceTimeBy(100)
        assertEquals(null, vm.tuning)
        assertEquals("known, as Any note", PickedTuning(null), vm.pickedTuning.value)
    }

    @Test
    fun `the high E string in tune turns its bead green, until another tuning or the next visit`() = runTest(dispatcher) {
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = WatchTunerStore.inMemory(tuningId = Tunings.STANDARD.id))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(700)
        val first = vm.state.value as WatchTunerState.Detected
        assertEquals(5, first.string)
        assertTrue("in tune", first.inTune)
        assertEquals("but not for a second yet", emptySet<Int>(), vm.tunedStrings.value)
        advanceTimeBy(1_800)
        assertTrue((vm.state.value as WatchTunerState.Detected).stayedInTune)
        assertEquals(setOf(5), vm.tunedStrings.value)

        vm.pickTuning(Tunings.DROP_D)
        advanceTimeBy(30)
        assertEquals("another tuning starts afresh", emptySet<Int>(), vm.tunedStrings.value)
        advanceTimeBy(2_500)
        assertEquals("its own high E string, in tune again", setOf(5), vm.tunedStrings.value)

        vm.shown()
        advanceTimeBy(1)
        assertEquals("a new visit starts afresh", emptySet<Int>(), vm.tunedStrings.value)
    }

    /** 329.63 Hz is E4 at 440; at 415 the string is a semitone sharp, so its green would be wrong. */
    @Test
    fun `another pitch of A has every string wait again`() = runTest(dispatcher) {
        val vm = WatchTunerViewModel(e4Recorder(), StandardTestDispatcher(testScheduler), store = WatchTunerStore.inMemory(tuningId = Tunings.STANDARD.id))
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(2_500)
        assertEquals(setOf(5), vm.tunedStrings.value)

        vm.stepA4(-25)
        advanceTimeBy(2_500)
        assertEquals(emptySet<Int>(), vm.tunedStrings.value)
        vm.stepA4(25)
        advanceTimeBy(2_500)
        assertEquals("in tune again at 440", setOf(5), vm.tunedStrings.value)
    }

    @Test
    fun `without a motor the guide is neither offered nor on`() = runTest(dispatcher) {
        val still = object : WatchGuideVibrator by WatchGuideVibrator.NONE {
            override val hasMotor = false
        }
        val vm = WatchTunerViewModel(
            e4Recorder(),
            StandardTestDispatcher(testScheduler),
            FakeScreenReaderSpeech(on = true),
            WatchTunerStore.inMemory(choice = true),
            still,
        )
        advanceTimeBy(100)
        assertFalse(vm.guideOffered)
        assertFalse(vm.guideOn.value)
    }

    @Test
    fun `a reading of another tuning's string never counts`() {
        val tuned = WatchTunedStrings(Tunings.STANDARD, setOf(0))
        val inTuneOnFive = WatchTunerState.Detected(Note.of(PitchClass.E, 4), 0, inTune = true, string = 5, stayedInTune = true)

        assertEquals(setOf(0, 5), tuned.after(inTuneOnFive, Tunings.STANDARD).strings)
        assertEquals(setOf(0), tuned.after(inTuneOnFive.copy(stayedInTune = false), Tunings.STANDARD).strings)
        // A ukulele has four strings: a stale string 5 is no bead of it.
        val ukulele = Instruments.UKULELE.defaultTuning
        assertEquals(emptySet<Int>(), tuned.after(inTuneOnFive, ukulele).strings)
        assertEquals(emptySet<Int>(), tuned.of(ukulele))
        assertEquals(emptySet<Int>(), tuned.after(inTuneOnFive, null).strings)
    }
}

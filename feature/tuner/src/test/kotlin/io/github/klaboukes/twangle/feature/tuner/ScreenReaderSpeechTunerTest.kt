package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The tuner sets the microphone's frames aside while a screen reader's voice plays and for its tail (Phase 81), so
 * TalkBack saying a reading through the speaker is never read as a note and can't set off the next one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScreenReaderSpeechTunerTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** One second of A2 (110 Hz, the 5th string), looped: what the microphone hears, string or speech alike. */
    private fun a2Recorder() = FakeAudioRecorder(TestSignals.sawtooth(110f, length = 48_000), loop = true)

    private val tailMillis = (ScreenReaderSpeech.TAIL_SECONDS * 1000).toLong()

    private fun TestScope.viewModel(recorder: FakeAudioRecorder, speech: ScreenReaderSpeech) =
        TunerViewModel(
            recorder, FakeSettingsRepository(), FakeTonePlayer(), StandardTestDispatcher(testScheduler),
            screenReaderSpeech = speech,
        ).also { it.onPermissionChanged(true) }

    private fun TunerViewModel.shows(): TunerUiState = state.value

    @Test
    fun `the string tick-off follows the screen reader until the player sets it`() = runTest(dispatcher) {
        // Phase 98: a player who can't see the pegs has no other way to know which strings are done.
        val speech = FakeScreenReaderSpeech(on = true)
        val settings = FakeSettingsRepository()
        val vm = TunerViewModel(
            a2Recorder(), settings, FakeTonePlayer(), StandardTestDispatcher(testScheduler),
            screenReaderSpeech = speech,
        )
        backgroundScope.launch { vm.stringTickOff.collect {} }
        runCurrent()
        assertTrue("on while TalkBack is", vm.stringTickOff.value)
        speech.isOn = false
        runCurrent()
        assertFalse("off without it", vm.stringTickOff.value)
        speech.isOn = true
        settings.setStringTickOff(false)
        runCurrent()
        assertTrue("on while going string by string, which follows TalkBack too", vm.stringTickOff.value)
        settings.setStringByString(false)
        runCurrent()
        assertFalse("the player's choice holds", vm.stringTickOff.value)
    }

    @Test
    fun `going string by string, in tune stays while TalkBack says it and for a pause, and the string ringing on is not read after`() =
        runTest(dispatcher) {
            // Phase 98: with TalkBack on, string by string is on until the player sets it.
            val speech = FakeScreenReaderSpeech(on = true)
            val recorder = FakeAudioRecorder(TestSignals.sawtooth(82.40689f, length = 48_000 * 8))
            val vm = viewModel(recorder, speech)
            backgroundScope.launch { vm.state.collect {} }
            advanceTimeBy(1_600)
            val inTune = vm.shows() as TunerUiState.Detected
            assertTrue("the low E stayed in tune, was $inTune", inTune.stayedInTune)
            assertEquals(0, inTune.lockedString)

            // TalkBack says "In tune, E 2, 1 of 6 tuned": the green stays, and the lock (the owner, 2026-12-15: it went
            // on at once, with no time to see the string was in tune).
            val seen = mutableListOf<TunerUiState>()
            val watching = backgroundScope.launch { vm.state.collect { seen += it } }
            speech.isSpeaking = true
            advanceTimeBy(1_600)
            speech.isSpeaking = false
            advanceTimeBy((StringOrder.PAUSE_SECONDS * 1000).toLong() - 100)
            assertTrue("in tune throughout, was $seen", seen.all { it is TunerUiState.Detected && it.inTune && it.lockedString == 0 })
            watching.cancel()
            // The pause is over and the low E still rings: never read against the A string.
            advanceTimeBy(600)
            val after = vm.shows()
            assertTrue("waits for the A string, was $after", after is TunerUiState.Listening && after.lockedString == 1)
        }

    @Test
    fun `while the voice speaks the tuner keeps the mic open but shows no reading, then reads again after the tail`() =
        runTest(dispatcher) {
            val recorder = a2Recorder()
            val speech = FakeScreenReaderSpeech()
            val vm = viewModel(recorder, speech)
            backgroundScope.launch { vm.state.collect {} }
            advanceTimeBy(500)
            assertTrue("a note before the voice, was ${vm.shows()}", vm.shows() is TunerUiState.Detected)

            // TalkBack starts saying the reading: the very next frames are set aside.
            speech.isSpeaking = true
            advanceTimeBy(50)
            assertTrue("listening as soon as the voice plays, was ${vm.shows()}", vm.shows() is TunerUiState.Listening)
            advanceTimeBy(1_500)
            assertTrue("listening while it speaks, was ${vm.shows()}", vm.shows() is TunerUiState.Listening)
            assertTrue(recorder.isRecording.value)
            assertEquals("the mic never reopens", 1, recorder.startCount)

            // The voice has stopped; its echo may still be in the room for a moment.
            speech.isSpeaking = false
            advanceTimeBy(tailMillis / 2)
            assertTrue("still listening in the tail, was ${vm.shows()}", vm.shows() is TunerUiState.Listening)
            advanceTimeBy(tailMillis / 2 - 40)
            assertTrue("still listening at the tail's end, was ${vm.shows()}", vm.shows() is TunerUiState.Listening)

            advanceTimeBy(500)
            val after = vm.shows()
            assertTrue("reads again after the tail, was $after", after is TunerUiState.Detected)
            assertEquals("A", (after as TunerUiState.Detected).noteName)
            assertEquals(1, recorder.startCount)
        }

    @Test
    fun `a voice already speaking when the tuner opens is set aside from the first frame`() = runTest(dispatcher) {
        val vm = viewModel(a2Recorder(), FakeScreenReaderSpeech(speaking = true))
        val states = mutableListOf<TunerUiState>()
        backgroundScope.launch { vm.state.collect { states += it } }
        advanceTimeBy(2_000)
        assertTrue("no note while it speaks: $states", states.none { it is TunerUiState.Detected })
    }

    @Test
    fun `the voice is watched only while the tuner listens`() = runTest(dispatcher) {
        val speech = FakeScreenReaderSpeech()
        val vm = viewModel(a2Recorder(), speech)
        assertEquals("nothing watched before the tuner shows", 0, speech.watchers)
        val collecting = backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(500)
        assertEquals(1, speech.watchers)

        collecting.cancel()
        advanceTimeBy(6_000)
        assertEquals("let go of with the microphone", 0, speech.watchers)
    }

    @Test
    fun `with no screen reader speaking the tuner shows what it showed before`() = runTest(dispatcher) {
        val withNone = mutableListOf<TunerUiState>()
        val withQuiet = mutableListOf<TunerUiState>()
        val none = viewModel(a2Recorder(), ScreenReaderSpeech.NONE)
        val quiet = viewModel(a2Recorder(), FakeScreenReaderSpeech())
        backgroundScope.launch { none.state.collect { withNone += it } }
        backgroundScope.launch { quiet.state.collect { withQuiet += it } }
        advanceTimeBy(2_000)
        assertTrue(withNone.any { it is TunerUiState.Detected })
        assertEquals(withNone, withQuiet)
        assertFalse(withQuiet.isEmpty())
    }
}

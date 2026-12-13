package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.FakeSpokenGuide
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import io.github.klaboukes.twangle.core.settings.AppSettings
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
import java.util.Locale

/**
 * Twangle's own voice (Phase 98, the spoken guide): open only while its switch is on, no screen reader is and the tuner
 * shows; it says what the screen gives it only then; and the tuner sets its speech aside as it sets TalkBack's aside.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpokenGuideTunerTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** One second of A2 (110 Hz, the 5th string), looped: what the microphone hears, string or speech alike. */
    private fun a2Recorder() = FakeAudioRecorder(TestSignals.sawtooth(110f, length = 48_000), loop = true)

    private val tailMillis = (ScreenReaderSpeech.TAIL_SECONDS * 1000).toLong()

    private fun TestScope.viewModel(
        guide: FakeSpokenGuide,
        settings: FakeSettingsRepository = FakeSettingsRepository(AppSettings(spokenGuide = true)),
        speech: FakeScreenReaderSpeech = FakeScreenReaderSpeech(),
        recorder: FakeAudioRecorder = a2Recorder(),
    ) = TunerViewModel(
        recorder, settings, FakeTonePlayer(), StandardTestDispatcher(testScheduler),
        screenReaderSpeech = speech,
        spokenGuide = guide,
    ).also { it.onPermissionChanged(true) }

    @Test
    fun `off until the player turns it on, then open in the app's language and saying what it is given`() = runTest(dispatcher) {
        val guide = FakeSpokenGuide()
        val settings = FakeSettingsRepository()
        val vm = viewModel(guide, settings)
        runCurrent()
        vm.say("Play a string")
        assertFalse("closed while off", guide.isOpen)
        assertEquals(emptyList<String>(), guide.said)

        vm.setSpeechLocale(Locale.forLanguageTag("nl-NL"))
        settings.setSpokenGuide(true)
        runCurrent()
        assertTrue("open once turned on", guide.isOpen)
        assertEquals(Locale.forLanguageTag("nl-NL"), guide.locale)
        vm.say("Strakker, E 2, 12 cent te laag")
        assertEquals(listOf("Strakker, E 2, 12 cent te laag"), guide.said)

        settings.setSpokenGuide(false)
        runCurrent()
        assertFalse("closed once turned off", guide.isOpen)
    }

    @Test
    fun `quiet while a screen reader is on, which says the same words`() = runTest(dispatcher) {
        val guide = FakeSpokenGuide()
        val speech = FakeScreenReaderSpeech(on = true)
        val vm = viewModel(guide, speech = speech)
        runCurrent()
        vm.say("In tune")
        assertFalse(guide.isOpen)
        assertEquals(emptyList<String>(), guide.said)

        speech.isOn = false
        runCurrent()
        vm.say("In tune")
        assertEquals(listOf("In tune"), guide.said)

        speech.isOn = true
        runCurrent()
        assertFalse("closed the moment TalkBack comes on", guide.isOpen)
    }

    @Test
    fun `closed while the tuner is not shown, and when it goes for good`() = runTest(dispatcher) {
        val guide = FakeSpokenGuide()
        val vm = viewModel(guide)
        runCurrent()
        assertTrue(guide.isOpen)
        vm.setShown(false)
        runCurrent()
        assertFalse(guide.isOpen)
        vm.say("Tighten, 12 cents")
        assertEquals(emptyList<String>(), guide.said)
        vm.setShown(true)
        runCurrent()
        assertTrue(guide.isOpen)
        assertEquals("opened once a visit", 2, guide.opens)
    }

    @Test
    fun `a new language only changes the voice's language`() = runTest(dispatcher) {
        val guide = FakeSpokenGuide()
        val vm = viewModel(guide)
        vm.setSpeechLocale(Locale.ENGLISH)
        runCurrent()
        vm.setSpeechLocale(Locale.forLanguageTag("pt-BR"))
        runCurrent()
        assertTrue(guide.isOpen)
        assertEquals(Locale.forLanguageTag("pt-BR"), guide.locale)
    }

    @Test
    fun `while its voice speaks the tuner keeps the mic open but shows no reading, then reads again after the tail`() =
        runTest(dispatcher) {
            val recorder = a2Recorder()
            val guide = FakeSpokenGuide()
            val vm = viewModel(guide, recorder = recorder)
            backgroundScope.launch { vm.state.collect {} }
            advanceTimeBy(500)
            assertTrue("a note before the voice, was ${vm.state.value}", vm.state.value is TunerUiState.Detected)

            guide.isSpeaking = true
            advanceTimeBy(50)
            assertTrue("listening as soon as the voice plays, was ${vm.state.value}", vm.state.value is TunerUiState.Listening)
            advanceTimeBy(1_500)
            assertTrue("listening while it speaks, was ${vm.state.value}", vm.state.value is TunerUiState.Listening)

            guide.isSpeaking = false
            advanceTimeBy(tailMillis - 40)
            assertTrue("still listening in the tail, was ${vm.state.value}", vm.state.value is TunerUiState.Listening)
            advanceTimeBy(500)
            val after = vm.state.value
            assertTrue("reads again after the tail, was $after", after is TunerUiState.Detected)
            assertEquals("the mic never reopens", 1, recorder.startCount)
        }
}

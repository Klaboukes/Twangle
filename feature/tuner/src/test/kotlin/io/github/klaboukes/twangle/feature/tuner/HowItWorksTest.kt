package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

/**
 * Phase 99: the first time the tuner opens with a screen reader on, it says how its helpers work, once per install;
 * never for a player without one. The ViewModel says when ([TunerViewModel.howItWorks]); the word's latch
 * ([HowItWorksLatch]) says it before the first hint only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HowItWorksTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(settings: FakeSettingsRepository, speech: FakeScreenReaderSpeech) = TunerViewModel(
        FakeAudioRecorder(FloatArray(4_800), loop = true), settings, FakeTonePlayer(), StandardTestDispatcher(testScheduler),
        screenReaderSpeech = speech,
    )

    @Test
    fun `nothing without a screen reader`() = runTest(dispatcher) {
        val vm = viewModel(FakeSettingsRepository(), FakeScreenReaderSpeech(on = false))
        runCurrent()
        assertEquals(HowItWorks.NONE, vm.howItWorks.value)
    }

    @Test
    fun `with a screen reader the taps and the switches, once, and remembered`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository()
        val speech = FakeScreenReaderSpeech(on = true)
        val vm = viewModel(settings, speech)
        runCurrent()
        assertEquals("the vibration guide is on by itself with TalkBack", HowItWorks.TAPS, vm.howItWorks.value)

        vm.onHowItWorksSaid()
        assertEquals("not asked again while the save is under way", HowItWorks.NONE, vm.howItWorks.value)
        runCurrent()
        assertTrue("saved", settings.current.howItWorksSaid)

        // A later visit, a new ViewModel on the same settings: said already.
        val later = viewModel(settings, speech)
        runCurrent()
        assertEquals(HowItWorks.NONE, later.howItWorks.value)
    }

    @Test
    fun `the guide turned off by the player leaves only where the switches are`() = runTest(dispatcher) {
        val vm = viewModel(FakeSettingsRepository(AppSettings(vibrationGuide = false)), FakeScreenReaderSpeech(on = true))
        runCurrent()
        assertEquals(HowItWorks.SWITCHES, vm.howItWorks.value)
    }

    @Test
    fun `a screen reader turned on later gets it then`() = runTest(dispatcher) {
        val speech = FakeScreenReaderSpeech(on = false)
        val vm = viewModel(FakeSettingsRepository(), speech)
        runCurrent()
        assertEquals(HowItWorks.NONE, vm.howItWorks.value)
        speech.isOn = true
        runCurrent()
        assertEquals(HowItWorks.TAPS, vm.howItWorks.value)
    }

    @Test
    fun `the latch says it with the first hint and keeps it while the save comes`() {
        val latch = HowItWorksLatch()
        assertNull("nothing before the hint", latch.sayNow(HowItWorks.TAPS, null))
        assertFalse(latch.commit(null, null))

        val said = latch.sayNow(HowItWorks.TAPS, "Play the E 2 string")
        assertEquals(HowItWorks.TAPS, said)
        assertTrue("the first time it starts", latch.commit(said, "Play the E 2 string"))
        // Remembered as said: the tuner no longer asks for it, but the words stay with this hint.
        val still = latch.sayNow(HowItWorks.NONE, "Play the E 2 string")
        assertEquals(HowItWorks.TAPS, still)
        assertFalse("started once", latch.commit(still, "Play the E 2 string"))
    }

    @Test
    fun `a note ends it for good`() {
        val latch = HowItWorksLatch()
        latch.commit(latch.sayNow(HowItWorks.TAPS, "Play the E 2 string"), "Play the E 2 string")
        // A note is heard: no plain hint.
        latch.commit(latch.sayNow(HowItWorks.TAPS, null), null)
        assertNull("not again after the pluck", latch.sayNow(HowItWorks.TAPS, "Play the E 2 string"))
    }

    @Test
    fun `another hint ends it too`() {
        val latch = HowItWorksLatch()
        latch.commit(latch.sayNow(HowItWorks.TAPS, "Play the E 2 string"), "Play the E 2 string")
        // A peg tapped: another string locked.
        val other = latch.sayNow(HowItWorks.TAPS, "Play the A 2 string")
        assertNull("the new hint alone", other)
        latch.commit(other, "Play the A 2 string")
        assertNull(latch.sayNow(HowItWorks.TAPS, "Play the E 2 string"))
    }

    @Test
    fun `nothing is due, nothing is said`() {
        val latch = HowItWorksLatch()
        assertNull(latch.sayNow(HowItWorks.NONE, "Play a string"))
        assertFalse(latch.commit(null, "Play a string"))
        // Due later in the visit (TalkBack turned on): said then.
        assertEquals(HowItWorks.TAPS, latch.sayNow(HowItWorks.TAPS, "Play a string"))
    }
}

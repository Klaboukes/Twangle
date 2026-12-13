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
 * ([HowItWorksLatch]) says it once the first hint has settled, and counts it as said once TalkBack had it.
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
        runCurrent()
        assertEquals("not asked again", HowItWorks.NONE, vm.howItWorks.value)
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
    fun `the latch waits for the hint to settle, then keeps the words with it while the save comes`() {
        val latch = HowItWorksLatch()
        assertNull("nothing before the hint", latch.sayNow(HowItWorks.TAPS, null, settled = false))
        latch.commit(null, null)
        assertNull("nothing before the hint settled", latch.sayNow(HowItWorks.TAPS, E2, settled = false))
        latch.commit(null, E2)

        val said = latch.sayNow(HowItWorks.TAPS, E2, settled = true)
        assertEquals(HowItWorks.TAPS, said)
        latch.commit(said, E2)
        assertFalse("not heard before TalkBack has the words", latch.heard())
        latch.given()
        assertTrue("heard once TalkBack had them a while", latch.heard())
        assertFalse("reported once", latch.heard())
        // Remembered as said: the tuner no longer asks for it, but the words stay with this hint.
        val still = latch.sayNow(HowItWorks.NONE, E2, settled = false)
        assertEquals(HowItWorks.TAPS, still)
        latch.commit(still, E2)
    }

    /** The listen of 2026-12-13: "Play a string" became "Play the E 2 string" before TalkBack had the words. */
    @Test
    fun `words ended before TalkBack had them start again once a hint settles`() {
        val latch = HowItWorksLatch()
        latch.commit(latch.sayNow(HowItWorks.TAPS, PLAY, settled = true), PLAY)
        // One string at a time locks the lowest string: another hint before the live region announced anything.
        val other = latch.sayNow(HowItWorks.TAPS, E2, settled = false)
        assertNull(other)
        latch.commit(other, E2)
        assertFalse("never heard", latch.heard())
        assertEquals("again once the new hint settled", HowItWorks.TAPS, latch.sayNow(HowItWorks.TAPS, E2, settled = true))
    }

    @Test
    fun `a note after TalkBack had them ends them for this visit, unsaid if too soon`() {
        val latch = HowItWorksLatch()
        latch.commit(latch.sayNow(HowItWorks.TAPS, E2, settled = true), E2)
        latch.given()
        // A note is heard: no plain hint.
        latch.commit(latch.sayNow(HowItWorks.TAPS, null, settled = false), null)
        assertFalse("not heard: they come again next visit", latch.heard())
        assertNull("not again this visit", latch.sayNow(HowItWorks.TAPS, E2, settled = true))
    }

    @Test
    fun `another hint after TalkBack had them ends them too`() {
        val latch = HowItWorksLatch()
        latch.commit(latch.sayNow(HowItWorks.TAPS, E2, settled = true), E2)
        latch.given()
        // A peg tapped: another string locked.
        val other = latch.sayNow(HowItWorks.TAPS, A2, settled = true)
        assertNull("the new hint alone", other)
        latch.commit(other, A2)
        assertNull(latch.sayNow(HowItWorks.TAPS, A2, settled = true))
    }

    @Test
    fun `nothing is due, nothing is said`() {
        val latch = HowItWorksLatch()
        assertNull(latch.sayNow(HowItWorks.NONE, PLAY, settled = true))
        latch.commit(null, PLAY)
        assertFalse(latch.heard())
        // Due later in the visit (TalkBack turned on): said then.
        assertEquals(HowItWorks.TAPS, latch.sayNow(HowItWorks.TAPS, PLAY, settled = true))
    }

    private companion object {
        const val PLAY = "Play a string"
        const val E2 = "Play the E 2 string"
        const val A2 = "Play the A 2 string"
    }
}

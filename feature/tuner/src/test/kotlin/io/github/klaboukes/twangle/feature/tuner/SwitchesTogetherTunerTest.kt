package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeGuideSoundPlayer
import io.github.klaboukes.twangle.core.audio.FakeSpokenGuide
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.feature.tuner.components.GuideVibrator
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The switches for tuning without looking, together (2026-12-13): each has tests of its own, these the pairs that meet.
 * Every sound Twangle makes itself (its voice, a string's note, repeated or not) sets the microphone's readings aside,
 * and with them every guide: no tap or step plays over the voice or the note, and the guides come back after.
 * The table of how every switch goes with the others is in docs/architecture/ui-tuner.md, *Tuning without looking:
 * the switches together*.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SwitchesTogetherTunerTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Records what the vibration guide plays. */
    private class FakeGuideVibrator : GuideVibrator {
        val played = mutableListOf<GuidePulse>()

        override fun play(pulse: GuidePulse) {
            if (pulse != GuidePulse.NONE) played += pulse
        }

        override fun stop() = Unit
    }

    /** About 31 cents flat of A2 (110 Hz), looped: the guides say "tighten" all along. */
    private fun flatA2() = FakeAudioRecorder(TestSignals.sawtooth(108f, length = 48_000), loop = true)

    private val speechTailMillis = (ScreenReaderSpeech.TAIL_SECONDS * 1000).toLong()
    private val toneTailMillis = (TunerViewModel.TONE_TAIL_SECONDS * 1000).toLong()

    private fun TestScope.viewModel(
        settings: AppSettings,
        sounds: FakeGuideSoundPlayer,
        vibrator: GuideVibrator,
        tones: FakeTonePlayer = FakeTonePlayer(),
        voice: FakeSpokenGuide = FakeSpokenGuide(),
    ) = TunerViewModel(
        flatA2(), FakeSettingsRepository(settings), tones, StandardTestDispatcher(testScheduler),
        guideVibrator = vibrator,
        guideSounds = sounds,
        spokenGuide = voice,
    ).also { it.onPermissionChanged(true) }

    @Test
    fun `the guides wait while the spoken guide speaks, and go on after it`() = runTest(dispatcher) {
        val sounds = FakeGuideSoundPlayer(backgroundScope)
        val taps = FakeGuideVibrator()
        val voice = FakeSpokenGuide()
        val vm = viewModel(
            AppSettings(spokenGuide = true, soundGuide = true, vibrationGuide = true),
            sounds, taps, voice = voice,
        )
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(2_000)
        assertTrue("the guides play before the voice: ${sounds.played}", sounds.played.isNotEmpty())
        assertTrue(voice.isOpen)

        voice.isSpeaking = true
        advanceTimeBy(100)
        val soundsBefore = sounds.played.size
        val tapsBefore = taps.played.size
        advanceTimeBy(2_000)
        assertEquals("no step over the voice", soundsBefore, sounds.played.size)
        assertEquals("no tap over the voice", tapsBefore, taps.played.size)

        voice.isSpeaking = false
        advanceTimeBy(speechTailMillis + 2_000)
        assertTrue("steps again after the voice: ${sounds.played}", sounds.played.size > soundsBefore)
        assertTrue("taps again after the voice: ${taps.played}", taps.played.size > tapsBefore)
        assertTrue(sounds.played.all { it == GuidePulse.TIGHTEN })
    }

    @Test
    fun `a repeating string's note keeps every guide quiet, gaps included, until a tap stops it`() = runTest(dispatcher) {
        val sounds = FakeGuideSoundPlayer(backgroundScope)
        val taps = FakeGuideVibrator()
        val tones = FakeTonePlayer()
        val vm = viewModel(
            AppSettings(repeatTone = true, soundGuide = true, vibrationGuide = true),
            sounds, taps, tones = tones,
        )
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(2_000)
        assertTrue("the guides play before the note: ${sounds.played}", sounds.played.isNotEmpty())

        vm.playString(1)
        advanceTimeBy(100)
        val soundsBefore = sounds.played.size
        val tapsBefore = taps.played.size
        // The note, the gap after it, and the note again.
        advanceTimeBy(1_000)
        tones.finish()
        advanceTimeBy(TunerViewModel.TONE_REPEAT_GAP_MS + 1)
        assertEquals("played again after the gap", listOf(110f, 110f), tones.played)
        advanceTimeBy(1_000)
        assertEquals("no step over the note or in its gap", soundsBefore, sounds.played.size)
        assertEquals("no tap over the note or in its gap", tapsBefore, taps.played.size)

        // A tap only stops the note; the guides go on once its tail has passed.
        vm.toggleString(1)
        runCurrent()
        assertEquals("the tap stopped the note", null, vm.soundingString.value)
        advanceTimeBy(toneTailMillis + 2_000)
        assertTrue("steps again after the note: ${sounds.played}", sounds.played.size > soundsBefore)
        assertTrue("taps again after the note: ${taps.played}", taps.played.size > tapsBefore)
    }
}

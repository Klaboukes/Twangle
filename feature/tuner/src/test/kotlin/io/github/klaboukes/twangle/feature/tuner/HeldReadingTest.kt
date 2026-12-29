package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.TunerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long, and when, the last reading stays on the screen after the string is no longer heard (Phase 102). */
class HeldReadingTest {

    private val frame = 0.02f
    private val hold = HeldReading(frame)
    private val listening = TunerUiState.Listening(TunerMode.AUTO, Tunings.STANDARD)

    private fun note(string: Int = 0, midi: Int = 40, cents: Float = -12f) = TunerUiState.Detected(
        mode = TunerMode.AUTO, tuning = Tunings.STANDARD, noteName = "E", octave = 2, frequencyHz = 82f, cents = cents,
        targetString = string, inTune = false, reception = 0.8f, targetMidi = midi,
    )

    private fun play(state: TunerUiState, seconds: Float, mayHold: Boolean = true): List<TunerUiState> =
        List((seconds / frame + 0.5f).toInt()) { hold.shown(state, mayHold) }

    private fun held(states: List<TunerUiState>) = states.count { it is TunerUiState.Detected && it.held }

    @Test
    fun `a steady reading stays for the hold, then the tuner listens`() {
        val live = note()
        assertTrue("heard, it is shown as it is", play(live, 1f).all { it === live })
        val after = play(listening, 4f)
        assertEquals(HeldReading.HOLD_SECONDS, held(after) * frame, 2 * frame)
        assertEquals(-12f, (after.first() as TunerUiState.Detected).cents)
        assertSame(listening, after.last())
    }

    @Test
    fun `it turns faint smoothly and stays so`() {
        play(note(), 1f)
        val reception = play(listening, 1.5f).map { (it as TunerUiState.Detected).reception }
        assertTrue("no jump: ${reception.first()}", reception.first() > 0.7f)
        assertTrue(reception.zipWithNext().all { (a, b) -> b <= a })
        assertEquals(0f, reception.last())
    }

    @Test
    fun `a note heard for a moment goes at once`() {
        play(note(), 0.2f)
        assertSame(listening, hold.shown(listening, true))
    }

    @Test
    fun `notes that keep changing, as a voice does, are not held`() {
        for (midi in 40..50) play(note(midi = midi), 0.1f)
        assertSame(listening, hold.shown(listening, true))
    }

    @Test
    fun `a note back during its hold holds again, however short`() {
        play(note(), 1f)
        play(listening, 1f)
        play(note(), 0.04f)
        assertEquals(HeldReading.HOLD_SECONDS, held(play(listening, 4f)) * frame, 2 * frame)
    }

    @Test
    fun `anything else asked of the player ends it for good`() {
        val changes = listOf(
            listening.copy(lockedString = 1), listening.copy(tuning = Tunings.DROP_D), listening.copy(a4Hz = 432f),
            listening.copy(mode = TunerMode.CHROMATIC), listening.copy(notation = Notation.SOLFEGE),
            TunerUiState.Error(TunerError.MIC_BUSY), TunerUiState.IntonationCheck(Tunings.STANDARD),
        )
        for (change in changes) {
            play(note(), 1f)
            hold.shown(listening, true)
            assertSame(change, hold.shown(change, true))
            assertSame("gone for good", listening, hold.shown(listening, true))
        }
        play(note(), 1f)
        assertSame("a tone or a voice", listening, hold.shown(listening, false))
        assertSame(listening, hold.shown(listening, true))
    }

    @Test
    fun `a tip about the sound shows with it`() {
        play(note(), 1f)
        val shown = hold.shown(listening.copy(tip = ReceptionTip.TOO_SOFT), true) as TunerUiState.Detected
        assertEquals(ReceptionTip.TOO_SOFT, shown.tip)
    }
}

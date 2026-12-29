package io.github.klaboukes.twangle.feature.tuner

/**
 * Keeps the last steady reading on the screen for [HOLD_SECONDS] after the string is no longer heard (Phase 102; a
 * player with a quiet amp: "hold the note longer, giving it more time to settle"), so there is time to read it and the
 * tuner doesn't go blank between two plucks. Fed on the DSP thread with every state the tuner is about to show
 * ([shown]), one a hop, [frameSeconds] apart, after everything that follows the sound itself (the guides, the strings
 * ticked off, one string at a time, the rating's wait) has had the true one: only the picture is held.
 *
 * - **Only a steady reading:** its note was shown for [STEADY_SECONDS] at least, so a voice or a knock read as a note
 *   for a moment goes at once, as before. A note back during its hold goes on where it was.
 * - **Drawn faint:** its [TunerUiState.Detected.reception] falls to 0 over [FADE_SECONDS], the look of a note barely
 *   heard, so a needle that stands still because nothing is heard isn't taken for a live one. The texts never fade.
 * - **It gives way** to any note heard, and at once to anything else that changes what is asked of the player: another
 *   mode, tuning, A4, notation or lock ("Next: A2"), a tool, an error, or `mayHold` false (a reference tone, a voice,
 *   the strum check).
 *
 * Allocates only the state it returns. Not thread-safe; one per listening session.
 */
internal class HeldReading(private val frameSeconds: Float) {
    private var last: TunerUiState.Detected? = null
    private var steadyFrames = 0
    private var lostFrames = 0

    /** What the screen shows for [state]; [mayHold]: a reading may stay in its place while nothing is heard. */
    fun shown(state: TunerUiState, mayHold: Boolean): TunerUiState {
        val before = last
        if (state is TunerUiState.Detected) {
            steadyFrames = if (before != null && before.targetMidi == state.targetMidi && before.targetString == state.targetString) steadyFrames + 1 else 1
            lostFrames = 0
            last = state
            return state
        }
        if (before == null) return state
        val holds = mayHold && state is TunerUiState.Listening && before.belongsTo(state) &&
            steadyFrames * frameSeconds >= STEADY_SECONDS && lostFrames * frameSeconds < HOLD_SECONDS
        if (!holds) {
            last = null
            return state
        }
        lostFrames++
        val left = (1f - lostFrames * frameSeconds / FADE_SECONDS).coerceAtLeast(0f)
        return before.copy(reception = before.reception * left, tip = state.tip, held = true)
    }

    // Whether the tuner still asks for what this reading answered.
    private fun TunerUiState.Detected.belongsTo(listening: TunerUiState.Listening): Boolean =
        mode == listening.mode && tuning == listening.tuning && a4Hz == listening.a4Hz &&
            lockedString == listening.lockedString && notation == listening.notation

    companion object {
        /** How long a reading stays once the string isn't heard: time to read it, gone before it reads as a stuck needle. */
        const val HOLD_SECONDS = 2f

        /** How long a note must have been shown to be held: longer than a word's vowel reads as one note. */
        const val STEADY_SECONDS = 0.3f

        /** How long the held reading takes to turn faint. */
        const val FADE_SECONDS = 0.3f
    }
}

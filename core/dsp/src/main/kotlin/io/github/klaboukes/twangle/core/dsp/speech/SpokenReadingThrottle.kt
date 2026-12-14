package io.github.klaboukes.twangle.core.dsp.speech

import kotlin.math.max

/**
 * Decides when TalkBack hears a new reading. The screen changes ~47 times a second; announcing
 * each change would make the screen reader talk non-stop. [key] says what situation a text belongs
 * to (target note and in-tune, or null while nothing is heard):
 * - the first text is spoken straight away;
 * - a new situation is spoken once it has lasted [settleMillis] ([listeningSettleMillis] for "no
 *   note", so a short drop-out isn't announced); a played note's reading once it has lasted
 *   [readingSettleMillis], or [unsettledMillis] while its word hasn't settled ([SpokenReadingKey.side]
 *   null), so the first thing said after a pluck is what to do, never the note and cents alone a
 *   moment before the word (Phase 94: at 400 ms, 25 of 1,530 simulated plucks said that first);
 * - a played note's reading ([SpokenReadingKey]) is spoken once per situation: while only its cents
 *   move, TalkBack keeps the text it was given, cents included, until the note, the word (Tighten ↔
 *   Loosen, in tune) or what else it says in words changes, so a sound TalkBack's own voice slipped
 *   into a reading can't set off the next one in a loop (Phase 81; the watch's "calmly" rule);
 * - a reading far off its string whose half steps alone moved ([SpokenReadingKey.farOff], held steady by
 *   [FarOffSteps]) once it has lasted [readingSettleMillis] and at most every [repeatMillis]: a string being wound
 *   up hears its progress at a steady pace (Phase 99), however fast the peg turns;
 * - any other text within the same situation (Listen's tempo, the tuner's waiting line) at most
 *   every [repeatMillis].
 *
 * A text for "no note" that is one of the last two said with no note ("Play a string" again after a
 * pluck dies away, or after a tip, "Play a bit louder", that comes and goes with the room's sounds) is
 * still published, so TalkBack reads it when the player touches it, but not [announced]: hearing it
 * after every pluck only talks over the next one (Phase 65), and a tip flipping with the waiting line
 * had TalkBack talk every few seconds with nothing played, its own voice clearing the tip it had just
 * said (Phase 81). A no-note text not among them (a locked string's hint) is announced.
 *
 * [sameNote] says whether a reading published is of the note the reading said before it was, so the phone can say it
 * shorter (2026-12-12: "Tighten, 12 cents" rather than "Tighten, E 2, 12 cents flat").
 *
 * Use: ask [delayFor] whenever the text changes, wait that long, then [publish]. Not thread-safe.
 * Shared by the phone (`PacedSpeech` in `:core:designsystem`) and the watch (`WatchPacedSpeech`), so
 * both are paced alike; a reading's key is a [SpokenReadingKey].
 */
class SpokenReadingThrottle(
    private val settleMillis: Long = DEFAULT_SETTLE_MILLIS,
    private val listeningSettleMillis: Long = DEFAULT_LISTENING_SETTLE_MILLIS,
    private val repeatMillis: Long = DEFAULT_REPEAT_MILLIS,
    private val readingSettleMillis: Long = settleMillis,
    private val unsettledMillis: Long = DEFAULT_UNSETTLED_SETTLE_MILLIS,
) {
    /** The text TalkBack was last given, or null before the first one. */
    var published: String? = null
        private set

    /**
     * Whether TalkBack should say [published] as it comes (a live region) or only hold it for when the
     * player touches it: false for a "no note" text said already (one of the last two said with no note).
     */
    var announced: Boolean = true
        private set

    /**
     * Whether [published] is a reading ([SpokenReadingKey]) of the same note as the reading published before it, with
     * anything said in between ("Play a string" while the player turns the peg). The first reading, and the first of
     * each other note, is false.
     */
    var sameNote: Boolean = false
        private set

    private var publishedKey: Any? = null
    private var lastReadingNote: String? = null
    private var lastIdleText: String? = null
    private var idleTextBefore: String? = null
    private var publishedAtMillis = 0L
    private var candidateKey: Any? = NO_KEY
    private var candidateSinceMillis = 0L

    /** How long to wait before [text] may be published (0 = now), or null if it already is or is held. */
    fun delayFor(text: String, key: Any?, nowMillis: Long): Long? {
        if (text == published) return null
        if (key != candidateKey) {
            candidateKey = key
            candidateSinceMillis = nowMillis
        }
        val readyAtMillis = when {
            published == null -> nowMillis
            // Only the cents of a reading moved: said already, held as it was.
            key is SpokenReadingKey && key == publishedKey -> return null
            key == publishedKey -> publishedAtMillis + repeatMillis
            // A far-off string a half step nearer (or further): said again, at the steady pace.
            key is SpokenReadingKey && publishedKey is SpokenReadingKey && key.onlyFarOffMovedFrom(publishedKey as SpokenReadingKey) ->
                max(candidateSinceMillis + readingSettleMillis, publishedAtMillis + repeatMillis)
            key == null -> candidateSinceMillis + listeningSettleMillis
            key is SpokenReadingKey && key.side == null -> candidateSinceMillis + unsettledMillis
            key is SpokenReadingKey -> candidateSinceMillis + readingSettleMillis
            else -> candidateSinceMillis + settleMillis
        }
        return max(0L, readyAtMillis - nowMillis)
    }

    /**
     * Publishes [text] for [key]. A no-note text (key null) may stand for a shorter one ([standsFor]) that counts as said
     * with it: the tuner's first opening under a screen reader says how its helpers work before "Play the E 2 string"
     * (Phase 99), and the bare "Play the E 2 string" after the first pluck dies away is then said already, not announced.
     */
    fun publish(text: String, key: Any?, nowMillis: Long, standsFor: String = text) {
        // A no-note text said already, after a reading or flipping with a tip: not again.
        announced = !(key == null && published != null && (text == lastIdleText || text == idleTextBefore))
        if (key == null && standsFor != lastIdleText) {
            idleTextBefore = lastIdleText
            lastIdleText = standsFor
        }
        val note = (key as? SpokenReadingKey)?.note
        sameNote = note != null && note == lastReadingNote
        if (note != null) lastReadingNote = note
        published = text
        publishedKey = key
        publishedAtMillis = nowMillis
        // What is said is the situation now: a later one is timed from when it comes.
        candidateKey = key
        candidateSinceMillis = nowMillis
    }

    companion object {
        const val DEFAULT_SETTLE_MILLIS = 400L

        /**
         * How long the phone's reading must hold before it is said (`PacedSpeech`): less than [DEFAULT_SETTLE_MILLIS],
         * since its word is held steady already where it comes from (the tuner's `SteadyHint`: a direction shows after
         * 0.2 s, in tune after the 0.3 s hold, and either stays at least 0.5 s). Phase 94, from the real recordings
         * (`SpokenPluckTest` in `:feature:tuner`, 30 takes each detuned −25 to +25 cents): at 300 ms the first word comes
         * about 0.1 s sooner and no more plucks say two readings in their first second than at 400; at 275 ms five times
         * as many do (the attack's word, then the settled one). The watch's word has no such hold, so it keeps 400.
         */
        const val HELD_WORD_SETTLE_MILLIS = 300L

        /** How long a reading whose word hasn't settled yet must hold before it is said: about never after a pluck. */
        const val DEFAULT_UNSETTLED_SETTLE_MILLIS = 1_000L
        const val DEFAULT_LISTENING_SETTLE_MILLIS = 1_500L
        const val DEFAULT_REPEAT_MILLIS = 2_000L

        private val NO_KEY = Any()
    }
}

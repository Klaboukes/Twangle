package io.github.klaboukes.twangle.feature.tuner

/**
 * What the tuner says about its helpers the first time it opens with a screen reader on (Phase 99, once per install,
 * [TunerViewModel.howItWorks]): with the vibration guide on, what its taps mean and where the switches are ([TAPS]);
 * with the guide turned off by the player, only where the switches are ([SWITCHES]); [NONE] otherwise, which is always
 * for a player without a screen reader.
 */
enum class HowItWorks { NONE, TAPS, SWITCHES }

/**
 * Whether the tuner's word says [HowItWorks] before its hint this visit (Phase 99), kept in [TunerContentState].
 *
 * The words start only once the waiting hint has *settled* (the same hint for [SETTLE_MILLIS] with the tuner's window
 * in front, so after Android's microphone question and after "Play a string" became "Play the E 2 string"), so they
 * reach TalkBack as a change of the live region, which it announces, never as its first words, which it doesn't (the
 * listen of 2026-12-13: on a fresh install they were never heard, yet saved as said). They stay with that hint and
 * end with the first thing that isn't it (a note, a reference tone, a strum's count, another string locked). Ended
 * before TalkBack was [given] them, they may start again once a hint settles; ended after, not again this visit. They
 * count as said ([heard], then [TunerViewModel.onHowItWorksSaid]) only after TalkBack has had them for
 * [HEARD_MILLIS]; ended before that, they come again next visit. Only touched on the main thread; the composition
 * reads it, effects move it.
 */
internal class HowItWorksLatch {
    /** What is being said with [hint], once it started; null before, and again if it ended before TalkBack had it. */
    private var saying: HowItWorks? = null

    /** The hint the words go with. */
    private var hint: String? = null

    /** Whether TalkBack has been given the words (the live region announced them). */
    private var given = false

    /** Whether the words have been reported as heard. */
    private var heard = false

    /** Whether the words have ended this visit after TalkBack had them. */
    private var done = false

    /**
     * What to say with [plainHint] (the waiting hint while nothing else is shown, or null) now that [due] is what the
     * tuner wants said, or null for nothing; [settled]: [plainHint] has stayed for [SETTLE_MILLIS] with the window in
     * front. Pure: [commit] what it returned.
     */
    fun sayNow(due: HowItWorks, plainHint: String?, settled: Boolean): HowItWorks? = when {
        done || plainHint == null -> null
        saying != null -> saying.takeIf { plainHint == hint }
        due != HowItWorks.NONE && settled -> due
        else -> null
    }

    /** Records what [sayNow] gave for [plainHint]. */
    fun commit(said: HowItWorks?, plainHint: String?) {
        if (said == null) {
            if (saying != null) {
                if (given) done = true
                saying = null
                hint = null
            }
        } else if (saying == null) {
            saying = said
            hint = plainHint
        }
    }

    /** TalkBack's live region now has the words: from here on they end for good with their hint. */
    fun given() {
        if (saying != null) given = true
    }

    /**
     * The words have stood in the live region for [HEARD_MILLIS] since they were [given]: true once, the moment the
     * tuner remembers them as said.
     */
    fun heard(): Boolean {
        if (saying == null || !given || heard) return false
        heard = true
        return true
    }

    companion object {
        /**
         * How long the waiting hint stays the same, with the tuner's window in front, before the words start: past
         * TalkBack saying the window ("Twangle") and the hint's own first change ("Play a string" to "Play the E 2
         * string" as one string at a time locks the lowest), which on the Xiaomi came within half a second.
         */
        const val SETTLE_MILLIS = 1_500L

        /**
         * How long TalkBack has had the words before they count as said. TalkBack starts a polite live region's change
         * within a few hundred ms, and while it speaks the tuner sets the microphone's frames aside, so a pluck can't
         * cut the words off once they are under way; only a peg tapped or the tuner left can.
         */
        const val HEARD_MILLIS = 3_000L
    }
}

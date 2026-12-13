package io.github.klaboukes.twangle.feature.tuner

/**
 * What the tuner says about its helpers the first time it opens with a screen reader on (Phase 99, once per install,
 * [TunerViewModel.howItWorks]): with the vibration guide on, what its taps mean and where the switches are ([TAPS]);
 * with the guide turned off by the player, only where the switches are ([SWITCHES]); [NONE] otherwise, which is always
 * for a player without a screen reader.
 */
enum class HowItWorks { NONE, TAPS, SWITCHES }

/**
 * Whether the tuner's word says [HowItWorks] before its hint this visit (Phase 99), kept in [TunerContentState]. The
 * words go with the first hint while nothing has been heard, and end for good with the first thing that isn't that
 * hint (a note, a reference tone, a strum's count, another string locked): said once, then never repeated, whatever
 * the saved setting does meanwhile. Only touched on the main thread; the composition reads it, a `SideEffect` moves it.
 */
internal class HowItWorksLatch {
    /** What is being said with [hint], once it started; null before. */
    private var saying: HowItWorks? = null

    /** The hint the words go with. */
    private var hint: String? = null

    /** Whether the words have ended this visit. */
    private var done = false

    /**
     * What to say with [plainHint] (the waiting hint while nothing else is shown, or null) now that [due] is what the
     * tuner wants said, or null for nothing. Pure: [commit] what it returned.
     */
    fun sayNow(due: HowItWorks, plainHint: String?): HowItWorks? = when {
        done || plainHint == null -> null
        saying != null -> saying.takeIf { plainHint == hint }
        due != HowItWorks.NONE -> due
        else -> null
    }

    /**
     * Records what [sayNow] gave for [plainHint]; true the first time the words start, when the tuner remembers them as
     * said ([TunerViewModel.onHowItWorksSaid]).
     */
    fun commit(said: HowItWorks?, plainHint: String?): Boolean {
        if (said == null) {
            if (saying != null) done = true
            return false
        }
        if (saying != null) return false
        saying = said
        hint = plainHint
        return true
    }
}

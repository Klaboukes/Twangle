package io.github.klaboukes.twangle.core.dsp.recordings

import org.junit.Test

/**
 * Phase 97's *The in-tune window*, measured for the owner's choice between 2, 3 and 5 cents (2026-12-06:
 * 2 for everyone, 5 kept as a choice; [theWindowAsBuilt] is what was built with it): the
 * real plucks of the fixtures, each heard with the guitar detuned from −10 to +10 cents, through
 * the tuner as it is and its in-tune rule at each window ([DetunedPluck] says how, and what counts
 * as the truth). How soon and how steadily a string in tune by a strobe shows *in tune*, whether
 * one 3 cents or more off ever does, and the edge between; on the phone ([ShownBy.PHONE]) and by
 * the rule alone, as the watch shows it ([ShownBy.RULE]). `InTuneWindowTest` holds the totals.
 * Prints only, asserts nothing. Not part of `test`; run with
 * `./gradlew :core:dsp:benchmark --tests '*InTuneWindowReport*'`.
 */
internal class InTuneWindowReport {

    private val offsets = DetunedPluck.offsets(InTuneWindowTest.STEP_CENTS)

    private fun heard(plucks: List<RealPluck>, windows: List<InTuneWindow> = InTuneWindow.ALL): List<DetunedPluck.Heard> =
        plucks.flatMap { pluck -> DetunedPluck(pluck).let { take -> offsets.map { take.heard(it, windows) } } }

    private val quiet: List<DetunedPluck.Heard> by lazy { heard(RealPlucks.quietRoom) }

    private val bands = listOf(TrueBand.IN_TUNE, TrueBand.ONE_TO_TWO, TrueBand.TWO_TO_THREE, TrueBand.OFF)

    @Test
    fun theTakes() {
        println("=== The takes: how long each is watched after its pluck (3 s, or to its end), where the strobe shows the string over")
        println("    0.5 s to there (cents from its note at A4 = 440 Hz: the truth each detuning is counted from), and how far the string")
        println("    itself moves while it rings (the strobe's 0.5-1 s minus its last second).")
        for (pluck in RealPlucks.all) {
            val take = DetunedPluck(pluck)
            println("  %-24s watched %.2f s   strobe %6.2f   the string moves %6.2f".format(pluck.name.removePrefix("guitar-"), take.reachSeconds, take.strobeCents, take.glideCents))
        }
    }

    @Test
    fun theWindows() {
        println("=== The in-tune window at 2, 3 and 5 cents, the 24 quiet-room takes, each detuned -10 to +10 cents in steps of ${InTuneWindowTest.STEP_CENTS}")
        println("    (${quiet.size} plucks). Per band of how far the string truly is from its target by the strobe, and per window:")
        println("    plucks; how many showed in tune while a reading showed, within 3 s; s from the pluck to it, median and slowest; of the")
        println("    time from then to the last reading the part it was on, mean and least; plucks with a drop-out, drop-outs in all, of which")
        println("    came back; s it was on, median and longest; plucks for which Tighten or Loosen showed first (or alone).")
        println()
        println("--- On the phone (the word, the green, the tick, TalkBack's word, both guides)")
        table("every string", quiet, bands + TrueBand.PARTS_OF_OFF)
        println()
        println("--- By the rule alone (what the watch shows: no word line holds it back)")
        table("every string", quiet, bands + TrueBand.PARTS_OF_OFF, ShownBy.RULE)
        println()
        println("Strings 3 cents or more off for which the phone showed in tune: on how many the string itself came within the window at")
        println("such a moment (the strobe's figure over the 0.3 s before it), so the string passed through and the reading was not wrong")
        for (window in InTuneWindow.ALL) {
            val line = StringBuilder("  %-8s".format(window))
            for (band in listOf(TrueBand.OFF) + TrueBand.PARTS_OF_OFF) {
                val figures = InTuneFigures(quiet.filter { it in band }, window)
                line.append("   %s: %d of %d".format(band, figures.stringPassedThrough, figures.showing))
            }
            println(line)
        }
    }

    @Test
    fun perString() {
        println("=== Per string and touch (two takes each), on the phone: the same figures for a string within 1 cent of its target by")
        println("    the strobe, 1 to 2, 2 to 3 and 3 or more off.")
        for ((group, plucks) in quiet.groupBy { "${it.take.pluck.string} ${it.take.pluck.touch.label}" }) {
            println()
            table(group, plucks, bands)
        }
        println()
        println("A string within 1 cent of its target, s from the pluck to in tune, median (slowest), per window: on the phone | by the rule")
        for ((group, plucks) in quiet.groupBy { "${it.take.pluck.string} ${it.take.pluck.touch.label}" }) {
            val line = StringBuilder("  %-10s".format(group))
            for (by in ShownBy.entries) {
                line.append(" |")
                for (window in InTuneWindow.ALL) {
                    val f = InTuneFigures(plucks.filter { it in TrueBand.IN_TUNE }, window, by)
                    line.append("  %s: %s (%s)".format(window, fmt(f.medianFirstSeconds), fmt(f.slowestFirstSeconds)))
                }
            }
            println(line)
        }
    }

    @Test
    fun theNoisyRoom() {
        println("=== The six noisy-room takes (a TV on), the same way, on the phone. The strobe hears the TV too, so its figure is less sure here.")
        table("noisy room", heard(RealPlucks.all.filter { !it.touch.quietRoom }), bands)
    }

    @Test
    fun pluckedAgain() {
        println("=== Each quiet-room take plucked again 1.5 s after its pluck, as a player does while tuning, on the phone; times count")
        println("    from the second pluck, and in tune still on from the first one counts as shown at 0 s.")
        table("plucked again", heard(RealPlucks.quietRoom.map { it.pluckedAgain() }), bands)
    }

    /**
     * The window as built after the owner's choice, beside what it was built from: 2 cents let go past 3 (the
     * Precise setting until then), let go past 4, and past 4 with a new pluck's sharp start allowed for (past 7
     * for half a second after the attack of a string plucked again while in tune): what each step buys and costs.
     */
    @Test
    fun theWindowAsBuilt() {
        println("=== 2 cents: let go past 3 (Precise before Phase 97), past 4, and past 4 with 7 for 0.5 s after a new pluck's attack (as")
        println("    built), on the phone and by the rule alone (the watch): the first pluck, then each take plucked again 1.5 s on.")
        val windows = listOf(InTuneWindow.TWO_OUT_AT_THREE, InTuneWindow.TWO_NO_PLUCK_EDGE, InTuneWindow.TWO)
        val first = heard(RealPlucks.quietRoom, windows)
        val again = heard(RealPlucks.quietRoom.map { it.pluckedAgain() }, windows)
        for (by in ShownBy.entries) {
            println()
            println("--- ${if (by == ShownBy.PHONE) "On the phone" else "By the rule alone (the watch)"}")
            table("first pluck", first, bands + TrueBand.PARTS_OF_OFF, by, windows)
            table("plucked again", again, bands, by, windows)
        }
        println()
        println("Each take with its string on its target by the strobe, plucked again: the frames from 0.3 s before the second pluck to 1 s")
        println("after it, as built, on the phone (# in tune, - a reading that is not, . nothing shown), and every fourth frame's reading")
        for (pluck in RealPlucks.quietRoom) {
            val take = DetunedPluck(pluck.pluckedAgain())
            val heard = take.heard(take.strobeCents, windows)
            val on = heard.on(InTuneWindow.TWO)
            val at = take.seconds.indices.filter { take.seconds[it] in -0.3f..1f }
            val line = at.joinToString("") { if (on[it]) "#" else if (heard.cents[it].isNaN()) "." else "-" }
            val cents = at.filterIndexed { n, _ -> n % 4 == 0 }.joinToString(" ") { if (heard.cents[it].isNaN()) "-" else "%.0f".format(heard.cents[it]) }
            println("  %-12s %s  %s".format(pluck.name.removePrefix("guitar-"), line, cents))
        }
    }

    @Test
    fun frameByFrame() {
        println("=== Every quiet-room take with its string exactly on its target by the strobe, and 1, 2 and 3 cents sharp of it: the")
        println("    reading at 0.25, 0.5, 1, 1.5, 2 and 2.5 s after the pluck (cents from the target), then frame by frame from the")
        println("    pluck to 3 s at each window, on the phone: # in tune, - a reading that is not, . nothing shown")
        for (pluck in RealPlucks.quietRoom) {
            val take = DetunedPluck(pluck)
            for (sharp in listOf(0f, 1f, 2f, 3f)) {
                val heard = take.heard(take.strobeCents - sharp)
                val at = listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 2.5f).joinToString(" ") { t ->
                    val i = take.seconds.indexOfFirst { it >= t }
                    "%5s".format(if (i < 0 || heard.cents[i].isNaN()) "-" else "%.1f".format(heard.cents[i]))
                }
                println("  %-12s +%.0f  reads %s".format(pluck.name.removePrefix("guitar-"), sharp, at))
                for (window in InTuneWindow.ALL) {
                    val on = heard.on(window)
                    val line = take.seconds.indices.filter { take.seconds[it] in 0f..InTuneShowing.WITHIN_SECONDS }.joinToString("") { if (on[it]) "#" else if (heard.cents[it].isNaN()) "." else "-" }
                    println("      %-8s %s".format(window, line))
                }
            }
        }
    }

    private fun table(title: String, plucks: List<DetunedPluck.Heard>, bands: List<TrueBand>, by: ShownBy = ShownBy.PHONE, windows: List<InTuneWindow> = InTuneWindow.ALL) {
        println("%-14s %-10s %-8s %6s %12s %13s %13s %22s %13s %10s".format(title, "truly off", "window", "plucks", "showed", "first med/max", "on mean/least", "drop-outs (plucks/all/back)", "s on med/max", "word first"))
        for (band in bands) {
            val inBand = plucks.filter { it in band }
            for (window in windows) {
                val f = InTuneFigures(inBand, window, by)
                println(
                    "%-14s %-10s %-8s %6d %5d (%3.0f %%) %6s %6s %6s %6s %12d %4d %4d %10s %6s %10s".format(
                        "", band, window, f.plucks, f.showing, 100 * f.showingShare, fmt(f.medianFirstSeconds), fmt(f.slowestFirstSeconds),
                        pct(f.meanShareOn), pct(f.leastShareOn), f.withDropOut, f.dropOuts, f.returns, fmt(f.medianSecondsOn), fmt(f.longestSecondsOn),
                        if (by == ShownBy.PHONE) f.directionFirst.toString() else "",
                    ),
                )
            }
        }
    }

    private fun fmt(value: Float): String = if (value.isNaN()) "-" else "%.2f".format(value)

    private fun pct(value: Float): String = if (value.isNaN()) "-" else "%.0f %%".format(100 * value)
}

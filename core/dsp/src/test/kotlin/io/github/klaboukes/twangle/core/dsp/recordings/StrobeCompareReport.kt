package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.music.centsBetween
import io.github.klaboukes.twangle.core.dsp.music.nearestNote
import io.github.klaboukes.twangle.core.dsp.pitch.AnalysisSettings
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The tuner's reading against what a strobe tuner locks to, on the real plucks of the fixtures
 * (docs/architecture/testing.md, *Real recordings*), after a player's review of 2026-12-05: "the app
 * and my Peterson strobe tuner do not agree on in tune", "the needle goes pretty wild". A strobe shows
 * the string's fundamental, partial 1 ([SimulatedStrobe], itself checked on synthetic strings by
 * `SimulatedStrobeTest`); the tuner's reading weighs partials 1 to 3. What it found is in
 * docs/architecture/signal-pipeline.md, *Edge cases*, **Against a strobe tuner**, and the figures
 * `StrobeYardstickTest` holds are [yardstick]'s. Prints only, asserts nothing. Not part of `test`; run
 * with `./gradlew :core:dsp:benchmark --tests '*StrobeCompareReport*'`.
 */
internal class StrobeCompareReport {

    private val mapper = NoteMapper()

    /** One frame of a take: seconds after the pluck and the reading shown, in cents from the nominal note. */
    private class Point(val seconds: Float, val shown: Float)

    private fun points(pluck: RealPluck, frames: List<TunerChain.Frame> = pluck.frames()): List<Point> {
        val nominal = RealPlucks.nominalHz(pluck.string)
        return frames.filter { it.isShown && pluck.secondsOf(it) in FROM_SECONDS..TO_SECONDS && mapper.nearestNote(it.shownHz) == pluck.string }
            .map { frame -> Point(pluck.secondsOf(frame), NoteMapper.centsBetween(frame.shownHz, nominal)) }
    }

    @Test
    fun yardstick() {
        println("=== The yardstick, as StrobeYardstickTest holds it. sweep: highest minus lowest reading shown from the first one")
        println("    to 0.5 s after the pluck. Then per stretch of time after the pluck: the median reading shown minus where the")
        println("    strobe shows the string over that same stretch (+: the tuner reads sharper), cents.")
        println()
        println("%-18s %6s".format("take", "sweep") + StrobeYardstick.STRETCHES.joinToString("") { "%11s".format("%.1f-%.0fs".format(it.start, it.endInclusive)) })
        val groups = LinkedHashMap<String, MutableList<StrobeYardstick>>()
        for (pluck in RealPlucks.quietRoom) {
            val figures = StrobeYardstick(pluck)
            println(
                "%-18s %6s".format(pluck.name.removePrefix("guitar-"), fmt(figures.sweep)) +
                    StrobeYardstick.STRETCHES.joinToString("") { stretch -> "%11s".format(figures.stretches.firstOrNull { it.from == stretch.start }?.let { fmt(it.sharp) } ?: "-") },
            )
            groups.getOrPut("${pluck.string} ${pluck.touch.label}") { ArrayList() } += figures
        }
        println()
        println("Per string and touch, the worse of its two takes: the sweep, and the stretch furthest from the strobe")
        for ((group, list) in groups) {
            println("  %-12s sweep %6s   sharp of the strobe %6s".format(group, fmt(list.maxOf { it.sweep }, 2), fmt(list.map { it.furthest.sharp }.maxBy { abs(it) }, 2)))
        }
        val all = groups.values.flatten()
        println("  takes whose every stretch is within 2 cents of the strobe: ${all.count { abs(it.furthest.sharp) <= 2f }} of ${all.size}; whose sweep is within 5 cents: ${all.count { it.sweep <= 5f }}")
    }

    /** Phase 97's second step: the reading led by the fundamental against the detector's own, take by take. */
    @Test
    fun theLead() {
        println("=== The fundamental's lead (FundamentalLead) against the detector's own reading (the tuner until Phase 97), cents.")
        println("    Per take, first without the lead, then with it: sweep to 0.5 s, the reading minus the strobe per stretch, the")
        println("    wobble from 0.5 s; then the part of the frames from 0.5 s whose reading was the fundamental's own.")
        println()
        println("%-18s | %-36s | %-36s | %s".format("take", "the detector's own", "led by the fundamental", "led"))
        var worst = 0f
        var over = 0
        val wobbles = FloatArray(2)
        val livelier = mutableListOf<String>()
        for (pluck in RealPlucks.quietRoom) {
            val line = StringBuilder("%-18s".format(pluck.name.removePrefix("guitar-")))
            var led = Float.NaN
            var ownWobble = Float.NaN
            for ((i, lead) in listOf(false, true).withIndex()) {
                val figures = StrobeYardstick(pluck, pluck.frames(leadWithFundamental = lead))
                line.append(" | %5.1f %s  %5.2f".format(figures.sweep, StrobeYardstick.STRETCHES.joinToString(" ") { stretch -> "%6s".format(figures.stretches.firstOrNull { it.from == stretch.start }?.let { fmt(it.sharp, 2) } ?: "-") }, figures.wobble))
                wobbles[i] += figures.wobble / RealPlucks.quietRoom.size
                if (!lead) ownWobble = figures.wobble
                if (lead && figures.wobble > ownWobble) livelier += "%s %.3f (%.3f)".format(pluck.name.removePrefix("guitar-"), figures.wobble, ownWobble)
                if (lead) {
                    led = figures.ledShare
                    worst = maxOf(worst, abs(figures.furthest.sharp))
                    if (abs(figures.furthest.sharp) > 2f) over++
                }
            }
            println(line.append(" | %3.0f %%".format(100 * led)))
        }
        println("  led: takes with a stretch over 2 cents from the strobe: $over, the worst %.2f; mean wobble %.3f, the detector's own %.3f".format(worst, wobbles[1], wobbles[0]))
        println("  takes that wobble more led than by the detector's own (in brackets): ${livelier.size}: ${livelier.joinToString(", ")}")
        println()
        println("Frame by frame from the pluck to 3 s, every take: L the fundamental leads, h the detector's reading moved by the usual offset,")
        println("- the detector's reading as it is (before the fundamental has led), . no pitch")
        for (pluck in RealPlucks.all) {
            val frames = pluck.frames().filter { pluck.secondsOf(it) in 0f..TO_SECONDS }
            println("%-24s %s".format(pluck.name.removePrefix("guitar-"), frames.joinToString("") { if (it.rawHz <= 0f) "." else if (it.led) "L" else if (it.rawHz != it.detectedHz) "h" else "-" }))
        }
        println()
        println("The noisy-room takes: the readings shown from the pluck on, cents from the string's note, lowest to highest")
        for (pluck in RealPlucks.all.filter { !it.touch.quietRoom }) {
            val line = StringBuilder("  %-22s".format(pluck.name.removePrefix("guitar-")))
            for (lead in listOf(false, true)) {
                val cents = pluck.frames(leadWithFundamental = lead).filter { it.isShown && pluck.secondsOf(it) >= 0f }.map { NoteMapper.centsBetween(it.shownHz, RealPlucks.nominalHz(pluck.string)) }
                line.append(" | %s %6.1f to %5.1f (%d readings)".format(if (lead) "led" else "the detector's own", cents.min(), cents.max(), cents.size))
            }
            println(line)
        }
        println()
        println("What RealPluckTest holds, the detector's own and led: when the first reading shows (s after the pluck), from when the")
        println("reading stays within 2 cents of the one at 2 s (s); then the drift: the furthest the reading is from that one from 0.5 s")
        println("on (cents), in brackets how far the strobe's own figure (over the 0.3 s before) was from its figure at 2 s at that moment,")
        println("the string's own movement, and after 'beyond' the furthest the reading went past the string's movement at any moment")
        val beyond = FloatArray(4)
        for (pluck in RealPlucks.quietRoom) {
            val line = StringBuilder("  %-18s".format(pluck.name.removePrefix("guitar-")))
            for ((i, lead) in listOf(false, true).withIndex()) {
                val frames = pluck.frames(leadWithFundamental = lead)
                val figures = StrobeYardstick(pluck, frames)
                line.append(" | %s first %.2f settles %.2f drift %s (string %s) beyond %s".format(if (lead) "led" else "own", pluck.secondsOf(pluck.firstShown(frames)!!), pluck.settleSeconds(frames, 2f), fmt(figures.drift, 2), fmt(figures.driftOfString, 2), fmt(figures.beyondString, 2)))
                beyond[2 * i] += abs(figures.beyondString) / RealPlucks.quietRoom.size
                beyond[2 * i + 1] = maxOf(beyond[2 * i + 1], abs(figures.beyondString))
            }
            println(line)
        }
        println("  beyond the string's movement: mean %.2f own, %.2f led; furthest %.2f own, %.2f led".format(beyond[0], beyond[2], beyond[1], beyond[3]))
        println()
        println("Moment by moment from 0.5 s to 3 s: the reading shown minus the strobe's figure over the 0.3 s before it (the needle's")
        println("own window and smoothing), rms and furthest, the detector's own and led")
        val moment = FloatArray(4)
        for (pluck in RealPlucks.quietRoom) {
            val line = StringBuilder("  %-18s".format(pluck.name.removePrefix("guitar-")))
            for ((i, lead) in listOf(false, true).withIndex()) {
                val nominal = RealPlucks.nominalHz(pluck.string)
                val off = pluck.frames(leadWithFundamental = lead).filter { it.isShown && pluck.secondsOf(it) in MOVE_FROM_SECONDS..minOf(TO_SECONDS, pluck.strobe.endSeconds) }
                    .map { NoteMapper.centsBetween(it.shownHz, nominal) - pluck.strobe.cents(pluck.secondsOf(it) - 0.3f, pluck.secondsOf(it)) }.filter { !it.isNaN() }
                val rms = sqrt(off.map { it * it }.average()).toFloat()
                line.append(" | %s rms %.2f furthest %s".format(if (lead) "led" else "own", rms, fmt(off.maxBy { abs(it) }, 2)))
                moment[2 * i] += rms / RealPlucks.quietRoom.size
                moment[2 * i + 1] = maxOf(moment[2 * i + 1], off.maxOf { abs(it) })
            }
            println(line)
        }
        println("  mean rms %.2f own, %.2f led; furthest %.2f own, %.2f led".format(moment[0], moment[2], moment[1], moment[3]))
        println()
        println("Each quiet-room take plucked again 1.5 s after its pluck, the second pluck: the sweep to 0.5 s (from the reading held")
        println("through the attack), and the reading minus the strobe 0.5-1 s and 1-2 s")
        for (pluck in RealPlucks.quietRoom) {
            val again = pluck.pluckedAgain()
            val line = StringBuilder("  %-18s".format(pluck.name.removePrefix("guitar-")))
            for (lead in listOf(false, true)) {
                val figures = StrobeYardstick(again, again.frames(leadWithFundamental = lead))
                line.append(" | %s sweep %4.1f, %s".format(if (lead) "led" else "own", figures.sweep, figures.stretches.take(2).joinToString(" ") { fmt(it.sharp, 2) }))
            }
            println(line)
        }
    }

    /** Phase 97's third step: a pluck's first half second with the calm start against the tuner before it, take by take. */
    @Test
    fun theCalmStart() {
        println("=== The calm start (FundamentalLead's attack, settling and opening look; the smoother holding through an attack)")
        println("    against the tuner before it (the fundamental leading, the first reading the detector's own), cents and seconds.")
        println("    Per take, before then with it: when the first reading shows, the sweep from it to 0.5 s, from when the reading")
        println("    stays within 2 cents of the one at 2 s, the furthest it goes beyond the string's own movement from 0.5 s on.")
        println("    Then the take plucked again after 1.5 s: its sweep before and with it, and in brackets how far the string")
        println("    itself is, by the strobe, from where it was before the second pluck (the 0.3 s before it) to the 0.1 s before")
        println("    the first reading after it.")
        println()
        val worst = LinkedHashMap<String, Array<FloatArray>>()
        for (pluck in RealPlucks.quietRoom) {
            val line = StringBuilder("  %-18s".format(pluck.name.removePrefix("guitar-")))
            val again = pluck.pluckedAgain()
            val sweeps = FloatArray(2)
            var first = 0f
            for ((i, calm) in listOf(false, true).withIndex()) {
                val frames = pluck.frames(calmStart = calm)
                val figures = StrobeYardstick(pluck, frames)
                first = pluck.secondsOf(pluck.firstShown(frames)!!)
                val settles = pluck.settleSeconds(frames, 2f)
                line.append(" | %s first %.2f sweep %5.1f settles %.2f beyond %s".format(if (calm) "calm" else "before", first, figures.sweep, settles, fmt(figures.beyondString, 2)))
                sweeps[i] = StrobeYardstick(again, again.frames(calmStart = calm)).sweep
                val a = worst.getOrPut("${pluck.string} ${pluck.touch.label}") { Array(2) { FloatArray(6) } }[i]
                a[0] = maxOf(a[0], first); a[1] = maxOf(a[1], figures.sweep); a[2] = maxOf(a[2], settles)
                a[3] = maxOf(a[3], abs(figures.beyondString)); a[4] = maxOf(a[4], abs(figures.furthest.sharp)); a[5] = maxOf(a[5], sweeps[i])
            }
            val string = pluck.strobe.cents(first - 0.1f, first) - pluck.strobe.cents(1.2f, 1.5f)
            println(line.append(" | again sweep %4.1f → %4.1f (string %s)".format(sweeps[0], sweeps[1], fmt(string))))
        }
        println()
        println("Per string and touch, the worse of its two takes, before → with the calm start")
        for ((group, both) in worst) {
            val (b, c) = both
            println("  %-10s first %.2f → %.2f  sweep %5.1f → %4.1f  settles %.2f → %.2f  beyond %.2f → %.2f  furthest from the strobe %.2f → %.2f  again sweep %4.1f → %4.1f".format(group, b[0], c[0], b[1], c[1], b[2], c[2], b[3], c[3], b[4], c[4], b[5], c[5]))
        }
        println()
        println("The noisy-room takes, before → with the calm start: when the first reading shows, and the readings shown from the pluck on,")
        println("lowest to highest, cents from the string's note")
        for (pluck in RealPlucks.all.filter { !it.touch.quietRoom }) {
            val line = StringBuilder("  %-22s".format(pluck.name.removePrefix("guitar-")))
            for (calm in listOf(false, true)) {
                val frames = pluck.frames(calmStart = calm)
                val cents = frames.filter { it.isShown && pluck.secondsOf(it) >= 0f }.map { NoteMapper.centsBetween(it.shownHz, RealPlucks.nominalHz(pluck.string)) }
                line.append(" | %s first %.2f, %5.1f to %5.1f".format(if (calm) "calm" else "before", pluck.secondsOf(pluck.firstShown(frames)!!), cents.min(), cents.max()))
            }
            println(line)
        }
        println()
        println("Frame by frame, the first 0.6 s of every take: seconds after the pluck, the frame's level (dBFS), the detector's reading,")
        println("the chain's (s: settling, O or L: the fundamental's own, h: the detector's moved by the usual offset, -: the detector's),")
        println("the reading shown, and the strobe's figure over the 0.1 s before; cents from the string's note")
        for (pluck in RealPlucks.all) {
            val nominal = RealPlucks.nominalHz(pluck.string)
            println("  ${pluck.name}")
            fun cents(hz: Float) = if (hz > 0f) "%+6.1f".format(NoteMapper.centsBetween(hz, nominal)) else "     ."
            for (frame in pluck.frames()) {
                val t = pluck.secondsOf(frame)
                if (t < 0f || t > 0.6f) continue
                val mark = if (frame.rawHz <= 0f) "." else if (frame.settling) "s" else if (frame.led) "L" else if (frame.rawHz != frame.detectedHz) "h" else "-"
                println("    %4.2f %6.1f  detector %s  chain %s %s  shown %s  strobe %s".format(t, frame.levelDbfs, cents(frame.detectedHz), cents(frame.rawHz), mark, cents(frame.shownHz), fmt(pluck.strobe.cents(t - 0.1f, t))))
            }
        }
    }

    @Test
    fun theReference() {
        println("=== How sure the strobe figure is, quiet-room takes, cents from the nominal note, 1 s to 3 s after the pluck (or")
        println("    the take's end). strobe: the fundamental's mean frequency, each moment weighed by its power (SimulatedStrobe).")
        println("    turn: the same unweighted, the pattern's whole turn from start to end, the report's figure before Phase 97.")
        println("    yin: the recording low-passed to partial 1 and read by YIN frame by frame, the median, and in brackets how")
        println("    far those frames scatter (half the spread of their middle two thirds). Then the fundamental's level: at 0.5 s,")
        println("    at its lowest from 0.5 s to 3 s and when, at the end, and the room's at the note before the pluck (dBFS). Last,")
        println("    the fundamental's lines in the spectrum of that 1 s to 3 s (one Hann window over all of it, so lines under")
        println("    about 0.7 Hz apart show as one): cents from the note and dBFS, those within 12 dB of the strongest.")
        println()
        println("%-18s %7s %7s %14s | %6s %14s %6s %6s | %s".format("take", "strobe", "turn", "yin", "0.5s", "lowest (at)", "end", "room", "lines"))
        for (pluck in RealPlucks.quietRoom) {
            val strobe = pluck.strobe
            val to = minOf(TO_SECONDS, strobe.endSeconds)
            val yin = generateSequence(1f) { it + 0.02f }.takeWhile { it <= to }.map { pluck.fundamentalAt(it) }.filter { !it.isNaN() }
                .map { NoteMapper.centsBetween(it, RealPlucks.nominalHz(pluck.string)) }.filter { abs(it) < 50f }.toList().sorted()
            val scatter = if (yin.size < 6) Float.NaN else (yin[yin.size * 5 / 6] - yin[yin.size / 6]) / 2
            val levels = generateSequence(MOVE_FROM_SECONDS) { it + 0.02f }.takeWhile { it <= to }.map { it to strobe.levelDbfs(it) }.toList()
            val lowest = levels.minBy { it.second }
            println(
                "%-18s %7s %7s %14s | %6.0f %14s %6.0f %6.0f | %s".format(
                    pluck.name.removePrefix("guitar-"), fmt(strobe.cents(1f, to), 2), fmt(strobe.cents(1f, to, weighted = false), 2),
                    "${fmt(median(yin), 2)} (${"%.1f".format(scatter)})", strobe.levelDbfs(MOVE_FROM_SECONDS), "%.0f (%.1f s)".format(lowest.second, lowest.first),
                    strobe.levelDbfs(to), strobe.levelDbfs(-0.05f), lines(pluck, 1f, to),
                ),
            )
        }
    }

    /**
     * The fundamental's lines from [from] to [to] seconds after the pluck: the spectrum under one Hann
     * window over the whole stretch, read every 0.05 Hz within 3 Hz of the note; its peaks within
     * 12 dB of the strongest, as cents from the note and dBFS.
     */
    private fun lines(pluck: RealPluck, from: Float, to: Float): String {
        val nominal = RealPlucks.nominalHz(pluck.string).toDouble()
        val rate = pluck.sampleRate
        val start = pluck.onsetSample + (from * rate).toInt()
        val length = minOf(pluck.samples.size, pluck.onsetSample + (to * rate).toInt()) - start
        val hann = DoubleArray(length) { 0.5 - 0.5 * cos(2 * PI * it / (length - 1)) }
        val scale = 2 / hann.sum()
        val hz = DoubleArray(121) { nominal + (it - 60) * 0.05 }
        val db = DoubleArray(hz.size) { i ->
            val omega = 2 * PI * hz[i] / rate
            var re = 0.0
            var im = 0.0
            for (n in 0 until length) {
                val v = hann[n] * pluck.samples[start + n]
                re += v * cos(omega * n)
                im -= v * sin(omega * n)
            }
            20 * log10(scale * sqrt(re * re + im * im) + 1e-12)
        }
        val top = db.max()
        return (1 until db.size - 1).filter { db[it] > db[it - 1] && db[it] >= db[it + 1] && db[it] > top - 12 }
            .joinToString(", ") { "%+.1f (%.0f)".format(1200 * log2(hz[it] / nominal), db[it]) }
    }

    @Test
    fun againstTheFundamental() {
        println("=== The reading shown against a strobe tuner's, quiet-room takes. A strobe shows the string's fundamental against")
        println("    the note (SimulatedStrobe: the fundamental's phase, as the pattern turns). 'strobe': the fundamental's mean")
        println("    frequency from 1 s to 3 s after the pluck (or the take's end), cents from the nominal note: where a player")
        println("    watching the pattern stand still would say the string is (theReference says how sure it is). Then, per")
        println("    stretch of time after the pluck: the median reading shown minus the strobe figure (+: the tuner reads sharper),")
        println("    and in brackets the fundamental's own mean over that stretch minus it (what the strobe shows drifting meanwhile).")
        println()
        println("%-18s %7s".format("take", "strobe") + BINS.joinToString("") { "%17s".format("%.2f-%.1fs".format(it.start, it.endInclusive)) })
        val perGroup = LinkedHashMap<String, MutableList<FloatArray>>()
        val sameMoment = LinkedHashMap<String, MutableList<FloatArray>>()
        for (pluck in RealPlucks.quietRoom) {
            val points = points(pluck)
            val strobe = pluck.strobe
            val reference = strobe.cents(1f, minOf(TO_SECONDS, strobe.endSeconds))
            val diffs = FloatArray(BINS.size) { b -> median(points.filter { it.seconds in BINS[b] }.map { it.shown }) - reference }
            val own = FloatArray(BINS.size) { b ->
                val to = minOf(BINS[b].endInclusive, strobe.endSeconds)
                if (to - BINS[b].start < 0.2f) Float.NaN else strobe.cents(BINS[b].start, to) - reference
            }
            println(
                "%-18s %7s".format(pluck.name.removePrefix("guitar-"), fmt(reference)) +
                    BINS.indices.joinToString("") { "%17s".format("${fmt(diffs[it])} (${fmt(own[it])})") },
            )
            val group = "${pluck.string} ${pluck.touch.label}"
            perGroup.getOrPut(group) { ArrayList() } += diffs
            sameMoment.getOrPut(group) { ArrayList() } += FloatArray(BINS.size) { diffs[it] - own[it] }
        }
        for ((title, table) in listOf(
            "the reading shown minus the strobe's settled figure (how far off a string ends up when tuned by the needle at that moment)" to perGroup,
            "the reading shown minus what the strobe shows at that same moment" to sameMoment,
        )) {
            println()
            println("Per string and touch (the mean of its takes), $title:")
            println("%-18s %7s".format("string, touch", "") + BINS.joinToString("") { "%17s".format("%.2f-%.1fs".format(it.start, it.endInclusive)) })
            for ((group, list) in table) {
                println("%-18s %7s".format(group, "") + BINS.indices.joinToString("") { b -> "%17s".format(fmt(list.map { it[b] }.filter { !it.isNaN() }.average().toFloat())) })
            }
            for (b in BINS.indices) {
                val all = table.values.flatten().map { it[b] }.filter { !it.isNaN() }
                println(
                    "  %.2f-%.1f s: mean %s, mean of |difference| %.1f, worst %s; takes over 2 cents off: %d of %d, over 5: %d".format(
                        BINS[b].start, BINS[b].endInclusive, fmt(all.average().toFloat()), all.map { abs(it) }.average(),
                        fmt(all.maxBy { abs(it) }), all.count { abs(it) > 2f }, all.size, all.count { abs(it) > 5f },
                    ),
                )
            }
        }
    }

    @Test
    fun needleMovement() {
        println("=== How much the needle moves while a string rings, in cents. attack: highest minus lowest reading from the first")
        println("    one shown to ${MOVE_FROM_SECONDS} s after the pluck. Then from ${MOVE_FROM_SECONDS} s to 3 s (or the last reading): glide: the first quarter")
        println("    second's median minus the last half second's (the slow fall as the string settles). range: highest minus")
        println("    lowest. in 0.5 s: the largest highest-minus-lowest inside any half second (the liveliest moment). wobble: rms")
        println("    about a half-second running median (the quick movement, the glide taken out). The same for the strobe (the")
        println("    fundamental's frequency over the last 0.2 s, about what the needle's window and smoothing span), and the")
        println("    range, liveliest half second and wobble of the detector's raw readings before the smoother.")
        println()
        println("%-18s | %-34s | %-34s | %-21s".format("take", "shown", "strobe (fundamental)", "raw"))
        println("%-18s | %6s %6s %6s %7s %6s | %6s %6s %6s %7s %6s | %6s %7s %6s".format("", "attack", "glide", "range", "in0.5s", "wobble", "attack", "glide", "range", "in0.5s", "wobble", "range", "in0.5s", "wobble"))
        val sums = LinkedHashMap<String, MutableList<FloatArray>>()
        for (pluck in RealPlucks.quietRoom) {
            val frames = pluck.frames()
            val nominal = RealPlucks.nominalHz(pluck.string)
            val all = points(pluck, frames).filter { it.seconds >= MOVE_FROM_SECONDS }
            val early = frames.filter { it.isShown && pluck.secondsOf(it) in 0f..MOVE_FROM_SECONDS && mapper.nearestNote(it.shownHz) == pluck.string }
                .map { NoteMapper.centsBetween(it.shownHz, nominal) }
            val attack = if (early.isEmpty()) Float.NaN else early.max() - early.min()
            val raw = frames.filter { it.isShown && it.rawHz > 0f && pluck.secondsOf(it) in MOVE_FROM_SECONDS..TO_SECONDS && mapper.nearestNote(it.rawHz) == pluck.string }
                .map { pluck.secondsOf(it) to NoteMapper.centsBetween(it.rawHz, nominal) }
            val strobe = pluck.strobe
            val strobeEarly = strobe.series(0.3f, MOVE_FROM_SECONDS).map { it.second }
            val strobeAttack = if (strobeEarly.isEmpty()) Float.NaN else strobeEarly.max() - strobeEarly.min()
            val shown = Movement(all.map { it.seconds to it.shown })
            val f1 = Movement(strobe.series(MOVE_FROM_SECONDS, TO_SECONDS))
            val rawMove = Movement(raw)
            println(
                "%-18s | %6s %6s %6s %7s %6s | %6s %6s %6s %7s %6s | %6s %7s %6s".format(
                    pluck.name.removePrefix("guitar-"), fmt(attack), fmt(shown.glide), fmt(shown.range), fmt(shown.inHalfSecond), fmt(shown.wobble, 2),
                    fmt(strobeAttack), fmt(f1.glide), fmt(f1.range), fmt(f1.inHalfSecond), fmt(f1.wobble, 2), fmt(rawMove.range), fmt(rawMove.inHalfSecond), fmt(rawMove.wobble, 2),
                ),
            )
            sums.getOrPut("${pluck.string} ${pluck.touch.label}") { ArrayList() } +=
                floatArrayOf(attack, shown.glide, shown.range, shown.inHalfSecond, shown.wobble, strobeAttack, f1.glide, f1.range, f1.inHalfSecond, f1.wobble)
        }
        println()
        println("Per string and touch (mean of its takes): attack, glide, range, in 0.5 s, wobble; shown | strobe")
        for ((group, list) in sums) {
            val mean = Array(10) { i -> fmt(list.map { it[i] }.filter { !it.isNaN() }.average().toFloat(), if (i % 5 == 4) 2 else 1) }
            println("  %-16s %6s %6s %6s %7s %6s | %6s %6s %6s %7s %6s".format(group, *mean))
        }
    }

    @Test
    fun slowerSmoothing() {
        println("=== What a slower needle would do: the smoother's last stage (an exponential average, a step of 0.3 of the way")
        println("    per reading today, about 0.06 s) made slower. Mean over each string's quiet-room takes, cents, from")
        println("    ${MOVE_FROM_SECONDS} s to 3 s: range, the largest move inside any half second, wobble; then the cost: when the first")
        println("    reading shows (s after the pluck) and how far the reading at 0.5 s and at 1 s is from today's at that moment (lag).")
        println()
        println("%-10s %-12s %6s %7s %6s %7s %9s %9s".format("string", "step (time)", "range", "in0.5s", "wobble", "first", "lag 0.5s", "lag 1s"))
        for (string in RealPlucks.strings) {
            val takes = RealPlucks.quietRoom.filter { it.string == string }
            val today = takes.map { it.frames() }
            for (alpha in ALPHAS) {
                val rows = takes.mapIndexed { index, pluck ->
                    val settings = AnalysisSettings.forSampleRate(pluck.sampleRate)
                    val frames = TunerChain(settings, smoother = { PitchSmoother(emaAlpha = alpha).apply { strings = Tunings.STANDARD } }).run(pluck.samples)
                    val move = Movement(points(pluck, frames).filter { it.seconds >= MOVE_FROM_SECONDS }.map { it.seconds to it.shown })
                    val first = pluck.firstShown(frames)?.let { pluck.secondsOf(it) } ?: Float.NaN
                    fun lag(seconds: Float): Float {
                        val now = pluck.shownAt(today[index], seconds)
                        val then = pluck.shownAt(frames, seconds)
                        return if (now == null || then == null || !now.isShown || !then.isShown) Float.NaN else NoteMapper.centsBetween(then.shownHz, now.shownHz)
                    }
                    floatArrayOf(move.range, move.inHalfSecond, move.wobble, first, lag(0.5f), lag(1f))
                }
                val mean = FloatArray(6) { i -> rows.map { it[i] }.filter { !it.isNaN() }.average().toFloat() }
                val hopSeconds = AnalysisSettings.forSampleRate(takes.first().sampleRate).let { it.hopSize / it.sampleRate.toFloat() }
                val timeConstant = -hopSeconds / kotlin.math.ln(1f - alpha)
                println(
                    "%-10s %-12s %6s %7s %6s %7s %9s %9s".format(
                        string, "%.2f (%.2fs)".format(alpha, timeConstant), fmt(mean[0]), fmt(mean[1]), fmt(mean[2], 2), "%.2f".format(mean[3]), fmt(mean[4]), fmt(mean[5]),
                    ),
                )
            }
        }
    }

    /** How a series of (seconds, cents) moves: see [needleMovement]. */
    private class Movement(series: List<Pair<Float, Float>>) {
        val glide: Float
        val range: Float
        val inHalfSecond: Float
        val wobble: Float

        init {
            if (series.size < 8) {
                glide = Float.NaN; range = Float.NaN; inHalfSecond = Float.NaN; wobble = Float.NaN
            } else {
                val start = series.first().first
                val end = series.last().first
                glide = median(series.filter { it.first < start + 0.25f }.map { it.second }) - median(series.filter { it.first > end - 0.5f }.map { it.second })
                range = series.maxOf { it.second } - series.minOf { it.second }
                var most = 0f
                var sum = 0.0
                for ((t, value) in series) {
                    val ahead = series.filter { it.first >= t && it.first < t + 0.5f }.map { it.second }
                    most = maxOf(most, ahead.max() - ahead.min())
                    val around = median(series.filter { abs(it.first - t) <= 0.25f }.map { it.second })
                    sum += (value - around) * (value - around)
                }
                inHalfSecond = most
                wobble = sqrt(sum / series.size).toFloat()
            }
        }
    }

    private companion object {
        const val FROM_SECONDS = 0.25f
        const val TO_SECONDS = 3f
        const val MOVE_FROM_SECONDS = 0.5f
        val BINS = listOf(0.25f..0.5f, 0.5f..1f, 1f..2f, 2f..3f)
        val ALPHAS = floatArrayOf(0.3f, 0.15f, 0.08f, 0.04f)

        fun median(values: List<Float>): Float = StrobeYardstick.median(values)

        fun fmt(value: Float, decimals: Int = 1): String = if (value.isNaN()) "-" else "%+.${decimals}f".format(value)
    }
}

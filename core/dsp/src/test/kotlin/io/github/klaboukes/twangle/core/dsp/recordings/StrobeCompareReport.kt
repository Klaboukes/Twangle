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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The tuner's reading against what a strobe tuner locks to, on the real plucks of the fixtures
 * (docs/architecture/testing.md, *Real recordings*), after a player's review of 2026-12-05: "the app
 * and my Peterson strobe tuner do not agree on in tune", "the needle goes pretty wild". A strobe shows
 * the string's fundamental, partial 1 (simulated by [Strobe], checked against [RealPluck.fundamentalAt]);
 * the tuner's reading weighs partials 1 to 3. What it found is in docs/architecture/signal-pipeline.md,
 * *Edge cases*, **Against a strobe tuner**. Prints only, asserts nothing. Not part of `test`; run with
 * `./gradlew :core:dsp:benchmark --tests '*StrobeCompareReport*'`.
 */
internal class StrobeCompareReport {

    private val mapper = NoteMapper()

    /** One frame of a take: seconds after the pluck, the reading shown and partial 1, in cents from the nominal note. */
    private class Point(val seconds: Float, val shown: Float, val fundamental: Float)

    private fun points(pluck: RealPluck, frames: List<TunerChain.Frame> = pluck.frames(), withFundamental: Boolean = true): List<Point> {
        val nominal = RealPlucks.nominalHz(pluck.string)
        return frames.filter { it.isShown && pluck.secondsOf(it) in FROM_SECONDS..TO_SECONDS && mapper.nearestNote(it.shownHz) == pluck.string }
            .map { frame ->
                val seconds = pluck.secondsOf(frame)
                val f1 = if (withFundamental) pluck.fundamentalAt(seconds) else Float.NaN
                val f1Cents = if (f1.isNaN()) Float.NaN else NoteMapper.centsBetween(f1, nominal).takeIf { abs(it) < 50f } ?: Float.NaN
                Point(seconds, NoteMapper.centsBetween(frame.shownHz, nominal), f1Cents)
            }
    }

    @Test
    fun againstTheFundamental() {
        println("=== The reading shown against a strobe tuner's, quiet-room takes. A strobe shows the string's fundamental against")
        println("    the note (Strobe below: the fundamental's phase, as the pattern turns). 'strobe': the fundamental's mean")
        println("    frequency from 1 s to 3 s after the pluck (or the take's end), cents from the nominal note: where a player")
        println("    watching the pattern stand still would say the string is. 'yin': the same from the recording low-passed to")
        println("    partial 1 and read by YIN frame by frame, the median, as a check on the first. Then, per stretch of time")
        println("    after the pluck: the median reading shown minus the strobe figure (+: the tuner reads sharper), and in")
        println("    brackets the fundamental's own mean over that stretch minus it (what the strobe shows drifting meanwhile).")
        println()
        println("%-18s %7s %6s".format("take", "strobe", "yin") + BINS.joinToString("") { "%17s".format("%.2f-%.1fs".format(it.start, it.endInclusive)) })
        val perGroup = LinkedHashMap<String, MutableList<FloatArray>>()
        val sameMoment = LinkedHashMap<String, MutableList<FloatArray>>()
        for (pluck in RealPlucks.quietRoom) {
            val points = points(pluck)
            val strobe = Strobe(pluck)
            val reference = strobe.cents(1f, minOf(TO_SECONDS, strobe.endSeconds))
            val yin = median(points.filter { it.seconds >= 1f && !it.fundamental.isNaN() }.map { it.fundamental })
            val diffs = FloatArray(BINS.size) { b -> median(points.filter { it.seconds in BINS[b] }.map { it.shown }) - reference }
            val own = FloatArray(BINS.size) { b ->
                val to = minOf(BINS[b].endInclusive, strobe.endSeconds)
                if (to - BINS[b].start < 0.2f) Float.NaN else strobe.cents(BINS[b].start, to) - reference
            }
            println(
                "%-18s %7s %6s".format(pluck.name.removePrefix("guitar-"), fmt(reference), fmt(yin)) +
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
            println("%-18s %14s".format("string, touch", "") + BINS.joinToString("") { "%17s".format("%.2f-%.1fs".format(it.start, it.endInclusive)) })
            for ((group, list) in table) {
                println("%-18s %14s".format(group, "") + BINS.indices.joinToString("") { b -> "%17s".format(fmt(list.map { it[b] }.filter { !it.isNaN() }.average().toFloat())) })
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
            val all = points(pluck, frames, withFundamental = false).filter { it.seconds >= MOVE_FROM_SECONDS }
            val early = frames.filter { it.isShown && pluck.secondsOf(it) in 0f..MOVE_FROM_SECONDS && mapper.nearestNote(it.shownHz) == pluck.string }
                .map { NoteMapper.centsBetween(it.shownHz, nominal) }
            val attack = if (early.isEmpty()) Float.NaN else early.max() - early.min()
            val raw = frames.filter { it.isShown && it.rawHz > 0f && pluck.secondsOf(it) in MOVE_FROM_SECONDS..TO_SECONDS && mapper.nearestNote(it.rawHz) == pluck.string }
                .map { pluck.secondsOf(it) to NoteMapper.centsBetween(it.rawHz, nominal) }
            val strobe = Strobe(pluck)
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
                    val move = Movement(points(pluck, frames, withFundamental = false).filter { it.seconds >= MOVE_FROM_SECONDS }.map { it.seconds to it.shown })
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

    /**
     * A strobe tuner's view of a take: the fundamental's phase against the nominal note, as a strobe's
     * pattern shows it (the pattern turns at the difference between the string and the note). The
     * recording is multiplied by a turning pointer at the nominal frequency and summed under a Hann
     * window of the tuner's own length (85 ms: the 2nd partial lies 7 bins or more away, 60 dB down),
     * every 10 ms; the pointer's angle, unwrapped, is the pattern's position, and its turn over a
     * stretch of time is the fundamental's mean frequency there, to a few hundredths of a cent on a
     * steady partial. Windows end at the times asked, as the tuner's frames do.
     */
    private class Strobe(pluck: RealPluck) {
        private val nominal = RealPlucks.nominalHz(pluck.string).toDouble()
        private val rate = pluck.sampleRate
        private val step = rate / 100
        private val window = AnalysisSettings.forSampleRate(rate).windowSize
        private val first = maxOf(window, pluck.onsetSample + (FROM_STROBE_SECONDS * rate).toInt())
        private val onset = pluck.onsetSample

        /** Unwrapped phase (radians) of the fundamental against the nominal note, for windows ending at [first] + k·[step]. */
        private val phase: DoubleArray

        init {
            val samples = pluck.samples
            val count = if (samples.size < first) 0 else (samples.size - first) / step + 1
            val omega = 2 * PI * nominal / rate
            val hann = DoubleArray(window) { 0.5 - 0.5 * cos(2 * PI * it / (window - 1)) }
            phase = DoubleArray(count)
            var previous = 0.0
            for (k in 0 until count) {
                val end = first + k * step
                var re = 0.0
                var im = 0.0
                for (j in 0 until window) {
                    val n = end - window + j
                    val v = hann[j] * samples[n]
                    re += v * cos(omega * n)
                    im -= v * sin(omega * n)
                }
                val angle = atan2(im, re)
                if (k == 0) phase[0] = angle else {
                    var d = angle - previous
                    while (d > PI) d -= 2 * PI
                    while (d < -PI) d += 2 * PI
                    phase[k] = phase[k - 1] + d
                }
                previous = angle
            }
        }

        private fun indexAt(seconds: Float): Int = ((onset + (seconds * rate).roundToInt() - first).toFloat() / step).roundToInt()

        /** The last moment (seconds after the pluck) the take reaches. */
        val endSeconds: Float get() = (first + (phase.size - 1) * step - onset) / rate.toFloat()

        /** The fundamental's mean frequency from [from] to [to] seconds after the pluck, in cents from the nominal note; NaN outside the take. */
        fun cents(from: Float, to: Float): Float {
            val a = indexAt(from)
            val b = indexAt(to)
            if (a < 0 || b >= phase.size || b <= a) return Float.NaN
            val hz = nominal + (phase[b] - phase[a]) / (2 * PI * (b - a) * step / rate.toDouble())
            return (1200 * ln(hz / nominal) / ln(2.0)).toFloat()
        }

        /** The pattern's speed as a player sees it: the frequency over the last [over] seconds, every 20 ms from [from] to [to]. */
        fun series(from: Float, to: Float, over: Float = 0.2f): List<Pair<Float, Float>> {
            val out = ArrayList<Pair<Float, Float>>()
            var t = from
            while (t <= minOf(to, endSeconds)) {
                val c = cents(t - over, t)
                if (!c.isNaN()) out += t to c
                t += 0.02f
            }
            return out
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
        const val FROM_STROBE_SECONDS = 0.05f
        const val TO_SECONDS = 3f
        const val MOVE_FROM_SECONDS = 0.5f
        val BINS = listOf(0.25f..0.5f, 0.5f..1f, 1f..2f, 2f..3f)
        val ALPHAS = floatArrayOf(0.3f, 0.15f, 0.08f, 0.04f)

        fun median(values: List<Float>): Float {
            if (values.isEmpty()) return Float.NaN
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
        }

        fun fmt(value: Float, decimals: Int = 1): String = if (value.isNaN()) "-" else "%+.${decimals}f".format(value)
    }
}

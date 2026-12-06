package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.pitch.AnalysisSettings
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import org.junit.Test
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The accuracy audit of 2026-12-06 (docs/architecture/signal-pipeline.md, *Accuracy audit*): figures
 * a second, independent look needs, not the tuner's own yardstick.
 *
 * - [framesForAnIndependentReference] writes what the chain reads on every recording, frame by frame,
 *   to `build/audit/` as CSV, for a reference worked out outside this code base.
 * - [againstTheCramerRaoBound] holds the detector's single frames, and the reading shown, against the
 *   best any unbiased estimator can do on a steady note in white noise.
 * - [theFundamentalAndTheStringsOwnSeries] prints, for every recording session, how far each string's
 *   fundamental lies from where its other partials point: what the choice of yardstick is worth on
 *   that guitar.
 *
 * Prints only, asserts nothing. Not part of `test`; run with
 * `./gradlew :core:dsp:benchmark --tests '*AccuracyAuditReport*'`.
 */
internal class AccuracyAuditReport {

    @Test
    fun framesForAnIndependentReference() {
        val folder = File("build/audit").apply { mkdirs() }
        val takes = StringBuilder("name,sampleRate,onsetSample,nominalHz,strobe_0.5_1,strobe_1_2,strobe_2_3\n")
        for (pluck in RealPlucks.all) {
            val frames = pluck.frames()
            val nominal = RealPlucks.nominalHz(pluck.string)
            val strobe = pluck.strobe
            val stretches = StrobeYardstick.STRETCHES.map { strobe.cents(it.start, minOf(it.endInclusive, strobe.endSeconds)) }
            takes.append("${pluck.name},${pluck.sampleRate},${pluck.onsetSample},$nominal,${stretches.joinToString(",")}\n")
            val csv = StringBuilder("endSample,seconds,levelDbfs,detectedHz,rawHz,shownHz,led,settling\n")
            for (frame in frames) {
                csv.append("${frame.endSample},${pluck.secondsOf(frame)},${frame.levelDbfs},${frame.detectedHz},${frame.rawHz},${frame.shownHz},${if (frame.led) 1 else 0},${if (frame.settling) 1 else 0}\n")
            }
            File(folder, "${pluck.name}.csv").writeText(csv.toString())
        }
        File(folder, "takes.csv").writeText(takes.toString())
        println("wrote ${RealPlucks.all.size} takes to ${folder.absolutePath}")
    }

    @Test
    fun againstTheCramerRaoBound() {
        val settings = AnalysisSettings.forSampleRate(RATE)
        val detector = settings.newPitchDetector()
        val n = settings.windowSize
        println("=== One frame of the detector ($n samples at $RATE Hz) on a steady note in white noise, $TRIALS notes each, every one")
        println("    up to 50 cents off its pitch at a phase of its own. rms and bias: of the reading, cents. bound: the Cramér–Rao")
        println("    bound for a harmonic note's pitch from that frame, cents (Rife & Boorstyn 1974; Christensen & Jakobsson 2009:")
        println("    var(w0) >= 24 s^2 / (N (N^2 - 1) sum k^2 A_k^2)). x: rms / bound. off: readings over 50 cents away, left out.")
        println("%-9s %-7s %5s %9s %9s %9s %7s %5s".format("note", "sound", "SNR", "rms", "bias", "bound", "x", "off"))
        val random = Random(97)
        for (sound in SOUNDS) {
            for (hz in NOTES) {
                for (snrDb in SNRS) {
                    var sum = 0.0
                    var squares = 0.0
                    var count = 0
                    var off = 0
                    var bound = 0.0
                    repeat(TRIALS) {
                        val f = hz * 2.0.pow((random.nextDouble() - 0.5) / 12)
                        val amplitudes = sound.amplitudes(f)
                        val sigma = sigmaFor(amplitudes, snrDb)
                        val frame = note(f, amplitudes, n, sigma, random)
                        bound = boundCents(f, amplitudes, sigma, n)
                        val result = detector.detect(frame)
                        val error = if (result.isPitched) CENTS * ln(result.frequencyHz / f) / LN_2 else Double.NaN
                        if (error.isNaN() || abs(error) > 50) {
                            off++
                        } else {
                            sum += error
                            squares += error * error
                            count++
                        }
                    }
                    val rms = sqrt(squares / maxOf(1, count))
                    println("%-9.2f %-7s %5.0f %9.3f %+9.3f %9.3f %7.1f %5d".format(hz, sound.name, snrDb, rms, sum / maxOf(1, count), bound, rms / bound, off))
                }
            }
        }

        println()
        println("=== The reading shown, 1 to 2 s into a steady note in white noise ($CHAIN_TRIALS notes each). bound85: the bound for one")
        println("    85 ms frame; bound600: for the 0.6 s the fundamental's look spans (24 pairs and a window).")
        println("%-9s %-7s %5s %9s %9s %9s %9s".format("note", "sound", "SNR", "rms", "bias", "bound85", "bound600"))
        val span = LOOK_PAIRS * settings.hopSize + n
        for (sound in SOUNDS) {
            for (hz in NOTES) {
                for (snrDb in SNRS) {
                    var sum = 0.0
                    var squares = 0.0
                    var count = 0
                    var bound = 0.0
                    var longBound = 0.0
                    repeat(CHAIN_TRIALS) {
                        val f = hz * 2.0.pow((random.nextDouble() - 0.5) / 12)
                        val amplitudes = sound.amplitudes(f)
                        val sigma = sigmaFor(amplitudes, snrDb)
                        val stream = note(f, amplitudes, 2 * RATE, sigma, random)
                        bound = boundCents(f, amplitudes, sigma, n)
                        longBound = boundCents(f, amplitudes, sigma, span)
                        for (frame in TunerChain(settings).run(stream)) {
                            if (!frame.isShown || frame.endSample < RATE) continue
                            val error = CENTS * ln(frame.shownHz / f) / LN_2
                            if (abs(error) > 50) continue
                            sum += error
                            squares += error * error
                            count++
                        }
                    }
                    println("%-9.2f %-7s %5.0f %9.3f %+9.3f %9.3f %9.3f".format(hz, sound.name, snrDb, sqrt(squares / maxOf(1, count)), sum / maxOf(1, count), bound, longBound))
                }
            }
        }
    }

    /**
     * A strobe tuner shows a string's fundamental, and so does the tuner since Phase 97. On an acoustic
     * guitar that fundamental is not where the string's other partials point: the body's resonances
     * move the partials near them (signal-pipeline.md, *Edge cases*, **A real guitar**). This prints,
     * for every recording session, how far apart the two lie and which of them repeats better from
     * take to take, so each new guitar shows how much the choice of yardstick matters on it.
     */
    @Test
    fun theFundamentalAndTheStringsOwnSeries() {
        println("=== The fundamental against the string's own series, $SERIES_FROM to $SERIES_TO s after the pluck, cents from the string's note.")
        println("    fund: the fundamental, as the simulated strobe shows it. series: partials 2 to $PARTIALS, each divided by k·√(1 + B·k²),")
        println("    weighed by power × k² (B: the session's median fit for that string through partials 3 and up). shown: the tuner's")
        println("    median reading. apart: fund − series. Then per string the highest minus the lowest of the takes.")
        val sessions = listOf(RecordingSet("the first session", "guitar", RealPlucks.all)) + RecordingSets.all
        for (session in sessions) {
            println()
            println("--- ${session.name} (${session.instrument}; ${session.phones.joinToString(" / ")})")
            for ((string, takes) in session.quietRoom.groupBy { it.string }) {
                val measured = takes.mapNotNull { pluck -> partialsOf(pluck)?.let { pluck to it } }
                if (measured.isEmpty()) continue
                val stiffness = median(measured.mapNotNull { stiffnessOf(it.second) })
                val b = if (stiffness.isNaN()) 0.0 else stiffness.coerceAtLeast(0.0)
                println("%-34s %8s %8s %8s %8s   B = %.1e".format(string, "fund", "series", "apart", "shown", b))
                val funds = ArrayList<Double>()
                val serieses = ArrayList<Double>()
                val showns = ArrayList<Double>()
                for ((pluck, lines) in measured) {
                    val nominal = RealPlucks.nominalHz(pluck.string).toDouble()
                    // The yardstick's own figure: where a fundamental is two lines, the spectrum's line here is the stronger one alone.
                    val fund = pluck.strobe.cents(SERIES_FROM, minOf(SERIES_TO, pluck.strobe.endSeconds)).toDouble()
                    val series = seriesOf(lines, b)?.let { cents(it, nominal) } ?: Double.NaN
                    val frames = pluck.frames()
                    val readings = frames.filter { it.isShown && pluck.secondsOf(it) in SERIES_FROM..SERIES_TO }.map { cents(it.shownHz.toDouble(), nominal) }
                    val shown = median(readings)
                    println("%-34s %8.2f %8.2f %8.2f %8.2f".format(pluck.name, fund, series, fund - series, shown))
                    funds += fund
                    if (!series.isNaN()) serieses += series
                    if (!shown.isNaN()) showns += shown
                }
                println("%-34s %8.2f %8s %8s %8s".format("  from take to take", spread(funds), spread(serieses).format2(), "", spread(showns).format2()))
            }
        }
    }

    private fun Double.format2(): String = if (isNaN()) "-" else "%.2f".format(this)

    private fun spread(values: List<Double>): Double = if (values.size < 2) Double.NaN else values.max() - values.min()

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return Double.NaN
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    private fun cents(hz: Double, reference: Double): Double = CENTS * ln(hz / reference) / LN_2

    /** One partial's line in a stretch's spectrum: its centre of weight, its height, and whether it stands 20 dB over the spectrum beside it. */
    private class Line(val hz: Double, val power: Double, val clear: Boolean)

    /** Partials 1 to [PARTIALS] of [pluck] from [SERIES_FROM] to [SERIES_TO] s after it; null where the take is too short or has no clear fundamental. */
    private fun partialsOf(pluck: RealPluck): List<Line>? {
        val rate = pluck.sampleRate
        val from = pluck.onsetSample + (SERIES_FROM * rate).toInt()
        val to = minOf(pluck.onsetSample + (SERIES_TO * rate).toInt(), pluck.samples.size)
        if (to - from < rate / 2) return null
        val n = to - from
        val segment = DoubleArray(n) { (0.5 - 0.5 * kotlin.math.cos(2 * PI * it / (n - 1))) * pluck.samples[from + it] }
        val nominal = RealPlucks.nominalHz(pluck.string).toDouble()
        val first = lineNear(segment, rate, nominal)
        if (!first.clear) return null
        return listOf(first) + (2..PARTIALS).map { k -> lineNear(segment, rate, k * first.hz) }
    }

    // The highest point of the spectrum within 3 % of [guess], then the centre of weight of the power within 1.5 % of it.
    private fun lineNear(segment: DoubleArray, rate: Int, guess: Double): Line {
        var peak = guess
        var peakPower = -1.0
        for (i in -100..100) {
            val hz = guess * (1 + i * 3e-4)
            val p = powerAt(segment, rate, hz)
            if (p > peakPower) {
                peakPower = p
                peak = hz
            }
        }
        var sum = 0.0
        var weighted = 0.0
        for (i in -150..150) {
            val hz = peak * (1 + i * 1e-4)
            val p = powerAt(segment, rate, hz)
            sum += p
            weighted += p * hz
        }
        val beside = median((0..20).map { powerAt(segment, rate, peak * (1.03 + it * 1.5e-3)) })
        return Line(weighted / sum, peakPower, peakPower >= 100 * beside)
    }

    private fun powerAt(segment: DoubleArray, rate: Int, hz: Double): Double {
        val omega = 2 * PI * hz / rate
        val stepRe = kotlin.math.cos(omega)
        val stepIm = -sin(omega)
        var re = 1.0
        var im = 0.0
        var sumRe = 0.0
        var sumIm = 0.0
        for (v in segment) {
            sumRe += v * re
            sumIm += v * im
            val turned = re * stepRe - im * stepIm
            im = re * stepIm + im * stepRe
            re = turned
        }
        return sumRe * sumRe + sumIm * sumIm
    }

    /** B of f_k = k·f0·√(1 + B·k²) through the clear partials from the 3rd up (least squares on (f_k / k)² against k²); null with fewer than four. */
    private fun stiffnessOf(lines: List<Line>): Double? {
        val points = (3..lines.size).filter { lines[it - 1].clear }.map { k -> (k * k).toDouble() to (lines[k - 1].hz / k).pow(2) }
        if (points.size < 4) return null
        val meanX = points.sumOf { it.first } / points.size
        val meanY = points.sumOf { it.second } / points.size
        val slope = points.sumOf { (it.first - meanX) * (it.second - meanY) } / points.sumOf { (it.first - meanX) * (it.first - meanX) }
        val intercept = meanY - slope * meanX
        return slope / intercept
    }

    /** The string's own pitch from its clear partials 2 and up, each brought back by its stiffness [b] and weighed by power × k²; null with fewer than two. */
    private fun seriesOf(lines: List<Line>, b: Double): Double? {
        var sum = 0.0
        var weights = 0.0
        var used = 0
        for (k in 2..lines.size) {
            val line = lines[k - 1]
            if (!line.clear) continue
            val weight = line.power * k * k
            sum += weight * line.hz / (k * sqrt(1 + b * k * k))
            weights += weight
            used++
        }
        return if (used < 2) null else sum / weights
    }

    private class Sound(val name: String, val amplitudes: (Double) -> DoubleArray)

    private companion object {
        const val RATE = 48_000
        const val TRIALS = 300
        const val CHAIN_TRIALS = 12
        const val LOOK_PAIRS = 24
        const val CENTS = 1200.0
        val LN_2 = ln(2.0)

        val NOTES = doubleArrayOf(82.41, 110.0, 196.0, 329.63, 659.26, 1318.5)
        val SNRS = doubleArrayOf(10.0, 20.0, 40.0)

        // A sine; a bright note, partials at 1/k up to the detector's 4 kHz low-pass (20 at most); a low
        // string as a phone hears it (TestSignals.WEAK_FUNDAMENTAL_HARMONICS).
        val SOUNDS = listOf(
            Sound("sine") { doubleArrayOf(1.0) },
            Sound("bright") { f -> DoubleArray(minOf(20, (4000 / f).toInt()).coerceAtLeast(1)) { 1.0 / (it + 1) } },
            Sound("weak1") { f -> doubleArrayOf(0.3, 1.0, 0.7, 0.4, 0.3, 0.2).let { all -> all.copyOf(minOf(all.size, (4000 / f).toInt()).coerceAtLeast(1)) } },
        )

        /** The noise's standard deviation that puts a note of these partial amplitudes [snrDb] over it. */
        fun sigmaFor(amplitudes: DoubleArray, snrDb: Double): Double {
            val power = amplitudes.sumOf { it * it / 2 } * SCALE * SCALE
            return sqrt(power / 10.0.pow(snrDb / 10))
        }

        /** [length] samples of a steady harmonic note at [hz], every partial at a phase of its own, in white Gaussian noise. */
        fun note(hz: Double, amplitudes: DoubleArray, length: Int, sigma: Double, random: Random): FloatArray {
            val phases = DoubleArray(amplitudes.size) { random.nextDouble() * 2 * PI }
            val step = 2 * PI * hz / RATE
            return FloatArray(length) { i ->
                var v = 0.0
                for (k in amplitudes.indices) v += amplitudes[k] * sin(phases[k] + (k + 1) * step * i)
                (SCALE * v + sigma * random.nextGaussian()).toFloat()
            }
        }

        /** The Cramér–Rao bound on a harmonic note's fundamental from [n] samples, as a standard deviation in cents. */
        fun boundCents(hz: Double, amplitudes: DoubleArray, sigma: Double, n: Int): Double {
            var weighted = 0.0
            for (k in amplitudes.indices) weighted += (k + 1.0) * (k + 1.0) * amplitudes[k] * amplitudes[k] * SCALE * SCALE
            val omegaDeviation = sqrt(24 * sigma * sigma / (n.toDouble() * (n.toDouble() * n - 1) * weighted))
            return CENTS / LN_2 * omegaDeviation / (2 * PI * hz / RATE)
        }

        const val SCALE = 0.1

        const val PARTIALS = 8
        const val SERIES_FROM = 0.5f
        const val SERIES_TO = 1.5f
    }
}

package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.music.centsBetween
import io.github.klaboukes.twangle.core.dsp.pitch.AnalysisSettings
import io.github.klaboukes.twangle.core.dsp.pitch.Clarity
import io.github.klaboukes.twangle.core.dsp.pitch.PitchChain
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * An experiment, not the tuner (Phase 97, 2026-12-21): a reading that moves from the fundamental
 * toward the low overtones (partials 2 to 4) as the fundamental fades, against the Peterson clip-on's
 * zero. Prints only; `./gradlew :core:dsp:benchmark --tests '*OvertoneLeanReport*'`. What it found:
 * docs/architecture/signal-pipeline.md, *Against a Peterson clip-on*, **Toward the overtones**.
 *
 * **Written down before any score was looked at:**
 * - *The rule.* Two whole chains hear the take, one led by the fundamental (the tuner), one by
 *   partials 2 to 4; the reading is `(1 - w)` of the first and `w` of the second, then the tuner's
 *   smoother. `w` grows evenly from 0 to 1 while the fundamental's *fade* goes from [Rule.startDb] to
 *   [Rule.startDb] + [Rule.spanDb]. The fade is how far the fundamental's strength, a mean over a
 *   quarter of a second, stayed under its best since the pluck for a whole second: a beat comes back
 *   within about that, a fade doesn't, so a beating fundamental doesn't swing the needle.
 * - *Two forms of strength.* [Form.SHARE]: the fundamental against partials 2 to 4. A body that pulls
 *   a partial's frequency also drains it (one coupling, Gough 1981, "The theory of string resonances
 *   on musical instruments", Acustica 49), so a fundamental that dies faster than its overtones is
 *   the one not to go by. [Form.LEVEL]: the fundamental's own level, the plain reading of "fades".
 * - *The split.* The figures and the form are set on the steel-string acoustic alone ([FIT], the
 *   guitar every figure of the lead was set on already) and scored once on the other instruments
 *   ([HELD_OUT]). No guitar is on both sides. The unplugged electric is scored apart: its readings
 *   are the detector's error, weak evidence about partials.
 * - *Picked:* the nearest to the clip's zero from 2 to 3 s whose mean distance grows by no more than
 *   0.05 cents from 0.5 to 1 and from 1 to 2 s, and its wobble by no more than 0.02.
 * - *Kept only if,* on the instruments held out: nearer from 2 to 3 s by a sign test (p under 0.05),
 *   no set further by more than 0.1 cents in any stretch, the needle as calm, and the synthetic tests'
 *   limits met.
 */
internal class OvertoneLeanReport {

    enum class Form { SHARE, LEVEL }

    class Rule(val form: Form, val startDb: Double, val spanDb: Double) {
        fun weight(fadeDb: Double): Double = ((fadeDb - startDb) / spanDb).coerceIn(0.0, 1.0)
        override fun toString() = "$form from $startDb over $spanDb dB"
    }

    /** One take or signal heard by both chains, frame by frame; [frames] then reads it by a rule. */
    class Heard(samples: FloatArray, private val settings: AnalysisSettings) {
        private class Step(val end: Int, val gateOpen: Boolean, val aboveThreshold: Boolean, val sustained: Boolean, val levelDbfs: Float, val confidence: Float, val fundamentalHz: Float, val overtonesHz: Float, val detectedHz: Float, val led: Boolean, val settling: Boolean, val fadeDb: DoubleArray)

        private val steps = ArrayList<Step>()

        init {
            val a = PitchChain(settings.sampleRate).also { it.range = settings.range }
            val b = PitchChain(settings.sampleRate, leadPartials = 2..4).also { it.range = settings.range }
            val strengths = List(Form.entries.size) { mutableListOf<Double>() }
            var missed = 0
            var off = 0
            var last = 0f
            var position = 0
            while (position < samples.size) {
                val took = a.push(samples, position, minOf(settings.hopSize, samples.size - position))
                require(b.push(samples, position, took) == took)
                position += took
                val ready = a.analyse()
                require(b.analyse() == ready)
                if (!ready) continue
                val pitched = a.pitch.isPitched
                missed = if (pitched) 0 else missed + 1
                // A new pluck or another note starts afresh, as the lead does; one frame's slip is passed by.
                val slips = pitched && last > 0f && abs(NoteMapper.centsBetween(a.detected.frequencyHz, last)) > 50f
                if (pitched) off = if (slips) off + 1 else 0
                if (a.isSettling || missed > 4 || off >= 3) strengths.forEach { it.clear() }
                if (off >= 3) off = 0
                if (pitched && off == 0) last = a.detected.frequencyHz
                if (pitched && off == 0 && !a.isSettling && position >= settings.windowSize) {
                    val hz = a.detected.frequencyHz.toDouble()
                    val one = power(samples, position, hz)
                    val over = (2..4).filter { it * hz < settings.sampleRate / 2.0 }.sumOf { power(samples, position, it * hz) }
                    strengths[Form.SHARE.ordinal] += db(one) - db(over)
                    strengths[Form.LEVEL.ordinal] += db(one)
                }
                steps += Step(
                    position, a.gateOpen, a.isAboveThreshold, a.sustained, a.levelDbfs, a.pitch.confidence, a.pitch.frequencyHz, b.pitch.frequencyHz,
                    a.detected.frequencyHz, a.isLed, a.isSettling, DoubleArray(strengths.size) { fade(strengths[it]) },
                )
            }
        }

        private fun db(power: Double) = 10 * log10(power + 1e-30)

        // How far the best quarter-second mean of the last second lies under the best since the pluck, dB.
        private fun fade(strength: List<Double>): Double {
            if (strength.size < MEAN_FRAMES + SECOND_FRAMES) return 0.0
            val means = strength.windowed(MEAN_FRAMES).map { it.average() }
            return means.max() - means.takeLast(SECOND_FRAMES).max()
        }

        private val hann = DoubleArray(settings.windowSize) { 0.5 - 0.5 * cos(2 * PI * it / (settings.windowSize - 1)) }

        private fun power(samples: FloatArray, end: Int, hz: Double): Double {
            var re = 0.0
            var im = 0.0
            val omega = 2 * PI * hz / settings.sampleRate
            for (i in hann.indices) {
                val v = hann[i] * samples[end - hann.size + i]
                re += v * cos(omega * i)
                im += v * sin(omega * i)
            }
            return re * re + im * im
        }

        /** What the tuner would show by [rule]; null: as it is. */
        fun frames(rule: Rule?): List<TunerChain.Frame> {
            val mapper = NoteMapper()
            val smoother = PitchSmoother().apply { strings = Tunings.STANDARD }
            return steps.map { s ->
                val w = rule?.weight(s.fadeDb[rule.form.ordinal]) ?: 0.0
                val hz = if (s.fundamentalHz <= 0f || w == 0.0) s.fundamentalHz else (s.fundamentalHz * (s.overtonesHz.toDouble() / s.fundamentalHz).pow(w)).toFloat()
                if (hz > 0f) smoother.update(mapper.midiOf(hz), s.confidence, s.aboveThreshold, s.levelDbfs, s.settling) else smoother.noReading(s.sustained, s.levelDbfs)
                TunerChain.Frame(
                    s.end, s.gateOpen, s.levelDbfs, hz, s.confidence, if (smoother.hasReading) mapper.frequencyOf(smoother.midi) else 0f,
                    Float.NaN, Float.NaN, Clarity.of(s.confidence), s.sustained, s.detectedHz, s.led, s.settling,
                )
            }
        }

        /** The weight's course by [rule], one per frame. */
        fun weights(rule: Rule): List<Double> = steps.map { rule.weight(it.fadeDb[rule.form.ordinal]) }

        private companion object {
            const val MEAN_FRAMES = 12
            const val SECOND_FRAMES = 47
        }
    }

    /** A take's figures by one reading: cents from the note per stretch (NaN where it has none), the wobble and the sweep. */
    private class Figures(val shown: List<Float>, val wobble: Float, val sweep: Float)

    private class Take(val set: String, val pluck: RealPluck) {
        val heard = Heard(pluck.samples, AnalysisSettings.forSampleRate(pluck.sampleRate))
        fun by(rule: Rule?): Figures {
            val y = StrobeYardstick(pluck, heard.frames(rule))
            return Figures(StrobeYardstick.STRETCHES.map { s -> y.stretches.firstOrNull { it.from == s.start }?.shown ?: Float.NaN }, y.wobble, y.sweep)
        }
        val now by lazy { by(null) }
        val note = pluck.string.toString()
    }

    private fun takes(sets: List<String>): List<Take> = sets.flatMap { name ->
        RecordingSets.all.first { it.name == name }.quietRoom.filter { it.hasPluck && !(name.startsWith("ukulele") && it.string.toString() == "G4") }.map { Take(name, it) }
    }

    private fun mean(values: List<Float>): Double = values.filter { !it.isNaN() }.average()

    /** The figures' choice, on the steel-string acoustic alone. */
    @Test
    fun setOnOneGuitar() {
        val takes = takes(FIT)
        // The report's own chain with nothing moved is the tuner's.
        for (t in takes) t.pluck.frames().zip(t.heard.frames(null)).forEach { (x, y) -> require(x.shownHz == y.shownHz && x.endSample == y.endSample) { "${t.pluck.name} at ${x.endSample}: ${x.shownHz} and ${y.shownHz}" } }
        println("=== Set on ${FIT.joinToString()} (${takes.size} takes): mean distance from the clip's zero per stretch, and minus the tuner's; the mean wobble, the most it grows")
        println("%-30s %8s %8s %8s %8s".format("", "0.5-1", "1-2", "2-3", "wobble"))
        println("%-30s".format("the tuner") + (0..2).joinToString("") { i -> " %8.2f".format(mean(takes.map { abs(it.now.shown[i]) })) } + " %8.3f".format(mean(takes.map { it.now.wobble })))
        for (form in Form.entries) for (start in STARTS.getValue(form)) for (span in listOf(3.0, 6.0)) {
            val rule = Rule(form, start, span)
            val by = takes.map { it.by(rule) }
            println(
                "%-30s".format(rule) + (0..2).joinToString("") { i -> " %+8.3f".format(mean(takes.indices.map { abs(by[it].shown[i]) - abs(takes[it].now.shown[i]) })) } +
                    " %+8.3f %+6.2f  moved %d".format(mean(takes.indices.map { by[it].wobble - takes[it].now.wobble }), takes.indices.map { by[it].wobble - takes[it].now.wobble }.filter { !it.isNaN() }.max(), takes.indices.count { k -> abs(by[k].shown[2] - takes[k].now.shown[2]) > 0.1f }),
            )
        }
    }

    private companion object {
        val FIT = listOf("steel-s26-peterson2", "steel-pickup-xiaomi")
        val HELD_OUT = listOf("nylon-xiaomi", "electric-cable-xiaomi", "ukulele-xiaomi")
        val STARTS = mapOf(Form.SHARE to listOf(2.0, 4.0, 6.0, 8.0), Form.LEVEL to listOf(6.0, 9.0, 12.0, 15.0))
    }
}

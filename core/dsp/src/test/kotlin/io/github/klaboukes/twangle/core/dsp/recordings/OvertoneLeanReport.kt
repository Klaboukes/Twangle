package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.music.centsBetween
import io.github.klaboukes.twangle.core.dsp.pitch.AnalysisSettings
import io.github.klaboukes.twangle.core.dsp.pitch.Clarity
import io.github.klaboukes.twangle.core.dsp.pitch.PitchChain
import io.github.klaboukes.twangle.core.dsp.pitch.PitchRange
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import io.github.klaboukes.twangle.core.dsp.pitch.flatFundamentalString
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
 * docs/architecture/signal-pipeline.md, *Against a Peterson clip-on*, **Toward the overtones as the
 * fundamental fades** (the tuner was left as it is; the first form is kept for longer takes).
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
 *
 * **A third form, added after those two were scored** and written down before it was: the picked
 * figures as they are, nothing set anew, but the reading follows the overtones' *movement* and keeps
 * the fundamental as its aim ([Rule.keepsGap]): it moves to the overtones plus the distance the
 * fundamental had from them while it was strong (the mean from half a second after the pluck until the
 * fade begins). A body's pull and a string's stiffness are the same however loud the string is, so
 * that distance should hold; what a dying fundamental does beyond it would be the dying. Three forms
 * on the same takes: it has to pass at a third of the p, 0.017.
 */
internal class OvertoneLeanReport {

    enum class Form { SHARE, LEVEL }

    class Rule(val form: Form, val startDb: Double, val spanDb: Double, val keepsGap: Boolean = false) {
        fun weight(fadeDb: Double): Double = ((fadeDb - startDb) / spanDb).coerceIn(0.0, 1.0)
        override fun toString() = "$form from $startDb over $spanDb dB" + if (keepsGap) ", the gap kept" else ""
    }

    /** One take or signal heard by both chains, frame by frame; [frames] then reads it by a rule. */
    class Heard(samples: FloatArray, private val settings: AnalysisSettings) {
        private class Step(val end: Int, val gateOpen: Boolean, val aboveThreshold: Boolean, val sustained: Boolean, val levelDbfs: Float, val confidence: Float, val fundamentalHz: Float, val overtonesHz: Float, val detectedHz: Float, val led: Boolean, val settling: Boolean, val fadeDb: DoubleArray, val sincePluck: Int)

        private val hann = DoubleArray(settings.windowSize) { 0.5 - 0.5 * cos(2 * PI * it / (settings.windowSize - 1)) }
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
                    a.detected.frequencyHz, a.isLed, a.isSettling, DoubleArray(strengths.size) { fade(strengths[it]) }, strengths[0].size,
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
            var gapSum = 0.0
            var gapCount = 0
            return steps.map { s ->
                val w = rule?.weight(s.fadeDb[rule.form.ordinal]) ?: 0.0
                if (s.sincePluck == 0) {
                    gapSum = 0.0
                    gapCount = 0
                } else if (rule?.keepsGap == true && s.fundamentalHz > 0f && s.sincePluck >= MEAN_FRAMES && s.fadeDb[rule.form.ordinal] <= 0.0) {
                    gapSum += NoteMapper.centsBetween(s.fundamentalHz, s.overtonesHz)
                    gapCount++
                }
                val gap = if (gapCount == 0) 0.0 else gapSum / gapCount
                val hz = if (s.fundamentalHz <= 0f || w == 0.0) s.fundamentalHz else (s.fundamentalHz * (s.overtonesHz * 2.0.pow(gap / 1200) / s.fundamentalHz).pow(w)).toFloat()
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

    /**
     * The rule picked on the steel-string ([PICKED]) on the instruments it was not set on, then the
     * other form's best ([SECOND]), a second look. Beside each, every reading moved by one and the
     * same amount, the rule's mean move: what being a little sharper late in the note does by itself.
     */
    @Test
    fun scoredOnTheOthers() {
        val held = takes(HELD_OUT)
        val apart = takes(APART)
        val fit = takes(FIT)
        for (rule in listOf(PICKED, SECOND, THIRD)) {
            println()
            println("=== $rule, against the clip's zero (cents). nearer: takes the rule reads nearer / further by more than 0.25;")
            println("    a string at a time: each string's mean distance, so its signed column repeats it")
            println("%-26s %-6s %3s %6s %6s %7s %9s %6s %14s".format("", "s", "n", "tuner", "rule", "diff", "nearer", "p", "signed"))
            val by = (held + apart + fit).associateWith { it.by(rule) }
            fun line(label: String, i: Int, pairs: List<Pair<Float, Float>>) {
                val p = pairs.filter { !it.first.isNaN() && !it.second.isNaN() }
                if (p.isEmpty()) return
                val nearer = p.count { abs(it.second) < abs(it.first) - 0.25f }
                val further = p.count { abs(it.second) > abs(it.first) + 0.25f }
                println("%-26s %-6s %3d %6.2f %6.2f %+7.2f %4d / %-3d %6.3f %+6.2f/%+.2f".format(label, STRETCH[i], p.size, p.map { abs(it.first) }.average(), p.map { abs(it.second) }.average(), p.map { abs(it.second) - abs(it.first) }.average(), nearer, further, signTest(nearer, further), p.map { it.first }.average(), p.map { it.second }.average()))
            }
            for (i in 0..2) line("all held out", i, held.map { it.now.shown[i] to by.getValue(it).shown[i] })
            val move = mean(held.map { by.getValue(it).shown[2] - it.now.shown[2] }).toFloat()
            line("  all moved by %+.2f".format(move), 2, held.map { it.now.shown[2] to it.now.shown[2] + move })
            val strings = held.groupBy { it.set to it.note }.values.map { g -> mean(g.map { abs(it.now.shown[2]) }).toFloat() to mean(g.map { abs(by.getValue(it).shown[2]) }).toFloat() }
            line("  a string at a time", 2, strings)
            for (set in HELD_OUT + APART + FIT) for (i in 0..2) line(set + if (set in FIT) " (set on)" else if (set in APART) " (apart)" else "", i, by.keys.filter { it.set == set }.map { it.now.shown[i] to by.getValue(it).shown[i] })
            for (g in held.groupBy { it.set.substringBefore('-') + " " + it.note }) line("  " + g.key, 2, g.value.map { it.now.shown[2] to by.getValue(it).shown[2] })
            calm(rule, held, "held out")
            calm(rule, OTHERS.flatMap { name -> RecordingSets.all.first { it.name == name }.quietRoom }.plus(RealPlucks.quietRoom).filter { it.hasPluck }.map { Take("other", it) }, "the first session, ${OTHERS.joinToString()}")
        }
    }

    /**
     * What `StrobeYardstickTest` holds on the first session, by each form: a take's wobble over the
     * same take's without the lead (0.06 at most) and by itself (0.25), and how far a stretch reads
     * from the simulated strobe (2 cents; the strobe sits on the fundamental, so a reading that
     * leaves it on purpose fails this one by design). And how much of the move is made by 3 s.
     */
    @Test
    fun onTheTunersOwnLimits() {
        val takes = RealPlucks.quietRoom.map { Take("first", it) }
        val without = takes.map { StrobeYardstick(it.pluck, it.pluck.frames(leadWithFundamental = false, calmStart = false)).wobble }
        val all = takes + takes(FIT + HELD_OUT)
        for (rule in listOf(null, PICKED, SECOND, THIRD)) {
            val y = takes.map { StrobeYardstick(it.pluck, it.heard.frames(rule)) }
            val over = y.indices.map { y[it].wobble - without[it] }
            println("%-45s wobble over the take's without the lead: %.2f at most, over 0.06 on %d; the liveliest %.2f; furthest from the simulated strobe %.2f".format(rule ?: "the tuner", over.max(), over.count { it > 0.06f }, y.maxOf { it.wobble }, y.maxOf { abs(it.furthest.sharp) }))
            if (rule == null) continue
            val at3 = all.mapNotNull { t -> t.heard.weights(rule).zip(t.heard.frames(null)).lastOrNull { it.second.isShown && t.pluck.secondsOf(it.second) in 2.5f..3f }?.first }
            println("%-45s its weight at the last reading from 2.5 to 3 s, ${at3.size} takes: %.2f on average, none yet on %d, whole on %d".format("", at3.average(), at3.count { it == 0.0 }, at3.count { it == 1.0 }))
        }
    }

    private fun calm(rule: Rule, takes: List<Take>, label: String) {
        val by = takes.map { it.by(rule) }
        val nowFrames = takes.map { it.heard.frames(null) }
        val byFrames = takes.map { it.heard.frames(rule) }
        val grows = takes.indices.map { by[it].wobble - takes[it].now.wobble }.filter { !it.isNaN() }
        val moves = takes.map { t -> t.heard.frames(rule).zip(t.heard.frames(null)).filter { it.first.isShown && it.second.isShown && t.pluck.secondsOf(it.first) in 0.5f..3f }.maxOfOrNull { abs(NoteMapper.centsBetween(it.first.shownHz, it.second.shownHz)) } ?: 0f }
        val still = takes.indices.filter { !takes[it].now.shown[1].isNaN() && !takes[it].now.shown[2].isNaN() }
        fun fall(of: (Int) -> Figures) = still.map { abs(of(it).shown[2] - of(it).shown[1]) }
        println("drift, $label: from 1-2 to 2-3 s the reading moves %.2f cents by the tuner (over 2 on %d of %d), %.2f by the rule (over 2 on %d)".format(fall { takes[it].now }.average(), fall { takes[it].now }.count { it > 2f }, still.size, fall { by[it] }.average(), fall { by[it] }.count { it > 2f }))
        // A string in tune by the reading at 1 to 2 s, left alone: whether the needle then goes past 4 cents, where *in tune* goes out.
        fun leaves(of: (Int) -> List<TunerChain.Frame>) = still.count { i ->
            val t = takes[i]
            val inTune = (if (of(i) === nowFrames[i]) t.now else by[i]).shown[1]
            of(i).any { it.isShown && t.pluck.secondsOf(it) in 2f..3f && abs(NoteMapper.centsBetween(it.shownHz, RealPlucks.nominalHz(t.pluck.string)) - inTune) > 4f }
        }
        println("in tune, $label: a string in tune at 1-2 s would go out of it by 3 s on %d of %d takes by the tuner, on %d by the rule".format(leaves { nowFrames[it] }, still.size, leaves { byFrames[it] }))
        println("calm, $label (${takes.size} takes): wobble %.3f -> %.3f, grows by %.2f at most, over 0.06 on %d; the sweep %+.2f at most; the rule moves the needle %.2f cents at most by 3 s, over 1 on %d takes, over 2 on %d".format(mean(takes.map { it.now.wobble }), mean(by.map { it.wobble }), grows.max(), grows.count { it > 0.06f }, takes.indices.map { by[it].sweep - takes[it].now.sweep }.filter { !it.isNaN() }.max(), moves.max(), moves.count { it > 1f }, moves.count { it > 2f }))
    }

    /** Synthetic strings whose fundamental is known, ringing 4 s: the furthest each reading is from it from half a second on, up to 3 s / to the end (the tests allow a cent, up to 3 s). */
    @Test
    fun onSyntheticStrings() {
        println("=== Synthetic: the furthest from the fundamental from 0.5 s, cents, up to 3 s / to the end: the tuner, $PICKED, $SECOND, $THIRD")
        fun line(label: String, signal: FloatArray, rate: Int, hz: Double, range: PitchRange = PitchRange.STANDARD, from: Float = 0.5f) {
            val heard = Heard(signal, AnalysisSettings.forSampleRate(rate, range))
            println("%-46s".format(label) + listOf(null, PICKED, SECOND, THIRD).joinToString("") { rule -> 
                val off = heard.frames(rule).filter { it.isShown && it.endSample >= from * rate }.map { it.endSample to abs(NoteMapper.centsBetween(it.shownHz, hz.toFloat())) }
                " %5.2f /%5.2f".format(off.filter { it.first <= 3 * rate }.maxOf { it.second }, off.maxOf { it.second })
            })
        }
        for (rate in listOf(48_000, 16_000)) for (hz in listOf(82.41, 110.0, 146.83, 196.0)) line("partials 6 cents sharp, $hz Hz at $rate", flatFundamentalString(hz, 6.0, 4f, rate), rate, hz)
        for (hz in listOf(30.87, 41.2, 55.0, 65.41)) line("partials 6 cents sharp, $hz Hz, low range", flatFundamentalString(hz, 6.0, 4f), 48_000, hz, PitchRange.LOW, 1.1f)
        for ((i, hz) in listOf(82.41, 110.0, 146.83, 196.0, 246.94, 329.63).withIndex()) for (times in listOf(1, 3)) {
            val b = Partials.MODEL_B[i] * times
            val signal = FloatArray(4 * 48_000) { n ->
                val t = n / 48_000.0
                (0.1 * (1..12).sumOf { k -> kotlin.math.exp(-t * (1 + (k - 1) / 2.0) / 1.5) / k * sin(2 * PI * k * hz * kotlin.math.sqrt(1 + b * k * k) * t) }).toFloat()
            }
            line("stiff $times x, $hz Hz", signal, 48_000, hz * kotlin.math.sqrt(1 + b))
        }
        // A fundamental beating 1 to 2.2 Hz under steady partials (FundamentalLeadTest): from the lines' power-weighted mean.
        for (apart in listOf(0.5, 1.0, 1.6, 2.2)) {
            val mean = (196.0 + 0.25 * (196.0 + apart)) / 1.25
            val signal = FloatArray(5 * 48_000) { n ->
                val t = n / 48_000.0
                (0.1 * sin(2 * PI * 196.0 * t) + 0.05 * sin(2 * PI * (196.0 + apart) * t + 0.7) + 0.2 * sin(4 * PI * mean * t) + 0.14 * sin(6 * PI * mean * t)).toFloat()
            }
            line("beating $apart Hz", signal, 48_000, mean)
        }
    }

    // A two-sided sign test: the chance of a split at least this uneven if either were as likely.
    private fun signTest(a: Int, b: Int): Double {
        var tail = 0.0
        var term = 0.5.pow(a + b)
        for (i in 0..minOf(a, b)) {
            tail += term
            term = term * (a + b - i) / (i + 1)
        }
        return minOf(1.0, 2 * tail)
    }

    private companion object {
        /** The pick by the rule above ([setOnOneGuitar], 2026-12-21): -0.23 cents from 2 to 3 s; the same over 3 dB came nearer (-0.38) but wobbled 0.022 more. */
        val PICKED = Rule(Form.LEVEL, 6.0, 6.0)

        /** The other form's best there, -0.10 cents. */
        val SECOND = Rule(Form.SHARE, 2.0, 6.0)

        /** The third form: the picked figures, the gap kept. */
        val THIRD = Rule(Form.LEVEL, 6.0, 6.0, keepsGap = true)

        val STRETCH = listOf("0.5-1", "1-2", "2-3")
        val APART = listOf("electric-xiaomi")
        val OTHERS = listOf("steel-s26", "steel-s26-peterson")
        val FIT = listOf("steel-s26-peterson2", "steel-pickup-xiaomi")
        val HELD_OUT = listOf("nylon-xiaomi", "electric-cable-xiaomi", "ukulele-xiaomi")
        val STARTS = mapOf(Form.SHARE to listOf(2.0, 4.0, 6.0, 8.0), Form.LEVEL to listOf(6.0, 9.0, 12.0, 15.0))
    }
}

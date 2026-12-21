package io.github.klaboukes.twangle.core.dsp.pitch

import io.github.klaboukes.twangle.core.dsp.allocatedBytes
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin

/**
 * A wound string as a phone hears it, plucked at sample 0: the fundamental at [fundamentalHz] and
 * weaker than partials 2 and 3 ([TestSignals.WEAK_FUNDAMENTAL_HARMONICS]), every partial above it
 * [partialsSharpCents] sharp of a whole multiple of it (on the owner's low E the body pulls partial 1
 * some 5 to 8 cents under where partials 2 and up point), dying away as [TestSignals.pluck] does.
 */
internal fun flatFundamentalString(fundamentalHz: Double, partialsSharpCents: Double, seconds: Float, rate: Int = TestSignals.SAMPLE_RATE, decaySeconds: Double = 2.0): FloatArray {
    val sharp = 2.0.pow(partialsSharpCents / 1200)
    val levels = TestSignals.WEAK_FUNDAMENTAL_HARMONICS
    return FloatArray((seconds * rate).toInt()) { n ->
        val t = n.toDouble() / rate
        var sum = 0.0
        for (k in 1..levels.size) {
            val hz = if (k == 1) fundamentalHz else k * fundamentalHz * sharp
            if (hz < rate / 2.0) sum += levels[k - 1] * exp(-t * (1 + (k - 1) / 2.0) / decaySeconds) * sin(2 * PI * hz * t)
        }
        (0.15 * sum).toFloat()
    }
}

/**
 * [FundamentalLead] through the tuner's whole chain ([TunerChain]), on synthetic strings whose
 * fundamental is known: where the fundamental can be read it is the reading, within a cent, and
 * where it cannot (it beats, the pitch moves, noise, a headset that cuts it off) the reading is no
 * worse than the detector's own. The real strings are `StrobeYardstickTest`'s.
 */
internal class FundamentalLeadTest {

    private fun cents(hz: Float, of: Double): Double = 1200 * log2(hz / of)

    private fun string(fundamentalHz: Double, partialsSharpCents: Double, seconds: Float, rate: Int = RATE): FloatArray =
        flatFundamentalString(fundamentalHz, partialsSharpCents, seconds, rate)

    private fun TunerChain.Frame.seconds(rate: Int = RATE): Float = endSample / rate.toFloat()

    @Test
    fun `a string whose partials are sharp of its fundamental reads the fundamental once it rings`() {
        // The guitar's wound strings and the G, the partials 6 cents sharp, at the phone's two rates and
        // at 16 kHz, where many watch microphones record.
        for (rate in listOf(48_000, 44_100, 16_000)) for (note in listOf(82.41, 110.0, 146.83, 196.0)) {
            val signal = string(note, partialsSharpCents = 6.0, seconds = 3f, rate = rate)
            val settings = AnalysisSettings.forSampleRate(rate)
            val own = TunerChain(settings, leadWithFundamental = false).run(signal).filter { it.isShown && it.seconds(rate) >= 0.5f }
            val led = TunerChain(settings).run(signal).filter { it.isShown && it.seconds(rate) >= 0.5f }
            // Without the lead the reading sits with the partials: what the lead is for.
            assertTrue("$note Hz at $rate Hz: the detector's own reading is ${own.minOf { cents(it.shownHz, note) }} cents sharp at least", own.all { cents(it.shownHz, note) > 2.0 })
            for (frame in led) {
                assertTrue("$note Hz at $rate Hz, ${frame.seconds(rate)} s: ${cents(frame.shownHz, note)} cents from the fundamental", abs(cents(frame.shownHz, note)) <= 1.0)
            }
            assertTrue("$note Hz at $rate Hz: led on ${led.count { it.led }} of ${led.size} frames", led.count { it.led } >= led.size * 9 / 10)
        }
    }

    @Test
    fun `led by the low overtones the reading sits with them`() {
        // The experiment of 2026-12-12 (the lead's partials): partials 2 to 4, each over its number, in
        // place of the fundamental. Their pairs read the partials, 6 cents sharp, within a cent.
        for (note in listOf(82.41, 146.83, 196.0, 329.63)) {
            val signal = string(note, partialsSharpCents = 6.0, seconds = 3f)
            val led = TunerChain(leadPartials = 2..4).run(signal).filter { it.isShown && it.seconds() >= 0.5f }
            assertTrue("$note Hz: no reading", led.isNotEmpty())
            for (frame in led) {
                assertTrue("$note Hz, ${frame.seconds()} s: ${cents(frame.shownHz, note)} cents from the fundamental", abs(cents(frame.shownHz, note) - 6.0) <= 1.0)
            }
        }
    }

    @Test
    fun `the low range's strings read their fundamental too`() {
        // A 5-string bass's low B, the bass's E and A, the cello's C, through the low range's long window,
        // whose first frame comes 0.17 s in. The low B leads later: its 2nd partial, 10 dB louder, lies
        // 5.3 bins of the window from it, and what leaks of it scatters each pair by up to 4 cents (a
        // cent is 0.018 Hz there) until it has died down a little; their mean it leaves alone.
        val settings = AnalysisSettings.forSampleRate(RATE, PitchRange.LOW)
        for ((note, from) in listOf(30.87 to 1.1f, 41.2 to 0.6f, 55.0 to 0.6f, 65.41 to 0.6f)) {
            val signal = string(note, partialsSharpCents = 6.0, seconds = 3f)
            val led = TunerChain(settings).run(signal).filter { it.isShown && it.seconds() >= from }
            for (frame in led) {
                assertTrue("$note Hz, ${frame.seconds()} s: ${cents(frame.shownHz, note)} cents from the fundamental", abs(cents(frame.shownHz, note)) <= 1.0)
            }
            assertTrue("$note Hz: led on ${led.count { it.led }} of ${led.size} frames", led.count { it.led } >= led.size * 9 / 10)
        }
    }

    @Test
    fun `a string in tune with its partials reads as it did`() {
        // Nothing to correct: the lead changes nothing a player could see.
        for (note in listOf(82.41, 196.0, 329.63, 659.26)) {
            val signal = TestSignals.pluck(note.toFloat(), length = 2 * RATE, decaySeconds = 2.0)
            val own = TunerChain(leadWithFundamental = false).run(signal)
            val led = TunerChain().run(signal)
            for ((a, b) in own.zip(led)) {
                assertEquals(a.isShown, b.isShown)
                if (a.isShown) assertTrue("$note Hz, ${a.seconds()} s: ${cents(b.shownHz, a.shownHz.toDouble())} cents apart", abs(cents(b.shownHz, a.shownHz.toDouble())) <= 0.3)
            }
        }
    }

    @Test
    fun `a string plucked again starts on the corrected reading`() {
        val note = 82.41
        val once = string(note, partialsSharpCents = 6.0, seconds = 1.5f)
        val frames = TunerChain().run(once + once)
        val first = frames.first { it.isShown }
        val again = frames.first { it.isShown && it.seconds() >= 1.5f + first.seconds() - 0.03f }
        // The first pluck's first reading is the detector's own, the second pluck's already the fundamental's.
        assertTrue("the first pluck's first reading is ${cents(first.shownHz, note)} cents sharp", cents(first.shownHz, note) > 3.0)
        for (frame in frames.filter { it.isShown && it.endSample >= again.endSample }) {
            assertTrue("plucked again, ${frame.seconds()} s: ${cents(frame.shownHz, note)} cents from the fundamental", abs(cents(frame.shownHz, note)) <= 1.5)
        }
    }

    @Test
    fun `another note starts without the last one's offset`() {
        val a = string(110.0, partialsSharpCents = 6.0, seconds = 1.5f)
        val d = TestSignals.pluck(146.83f, length = 2 * RATE, decaySeconds = 2.0)
        val frames = TunerChain().run(a + d).filter { it.endSample > a.size + 4096 && it.rawHz > 0f }
        assertTrue(frames.size > 60)
        for (frame in frames) {
            assertTrue("the D after the A, ${frame.seconds()} s: ${cents(frame.rawHz, 146.83)} cents off", abs(cents(frame.rawHz, 146.83f.toDouble())) <= 1.0)
        }
    }

    @Test
    fun `a peg being turned is followed, not held back by the look`() {
        // A string rising 10 and 30 cents a second to 20 cents sharp, then held. Half a second of
        // pairs would lag 2.5 and 7.5 cents: the look stops leading once its newest pairs leave its
        // mean. Held against the detector's own reading, which has the smoother's lag too. Measured:
        // 1.3 and 1.8 cents behind at most, in the turn's first half second, and 0.4 and 0.9 ahead
        // after it (the usual offset has learnt the smoother's lag), for a third of a second.
        val note = 110.0
        val levels = TestSignals.WEAK_FUNDAMENTAL_HARMONICS
        for ((speed, behind, ahead) in listOf(Triple(10.0, 1.5, 0.6), Triple(30.0, 2.0, 1.1))) {
            var phase = 0.0
            val signal = FloatArray(4 * RATE) { n ->
                val hz = note * 2.0.pow(minOf(20.0, speed * n / RATE) / 1200)
                phase += 2 * PI * hz / RATE
                var sum = 0.0
                for (k in 1..levels.size) sum += levels[k - 1] * sin(k * phase)
                (0.15 * sum).toFloat()
            }
            val own = TunerChain(leadWithFundamental = false).run(signal)
            val led = TunerChain().run(signal)
            val held = (20.0 / speed + 0.6).toFloat()
            for ((a, b) in own.zip(led)) {
                if (!b.isShown) continue
                val apart = cents(b.shownHz, a.shownHz.toDouble())
                assertTrue("$speed cents a second, ${b.seconds()} s: $apart cents from the detector's own reading", apart >= -behind && apart <= ahead)
                if (b.seconds() >= held) assertEquals("$speed cents a second, held, ${b.seconds()} s", 20.0, cents(b.shownHz, note), 0.5)
            }
        }
    }

    @Test
    fun `where the fundamental beats the reading does not follow it into the dip`() {
        // A G string's fundamental as two lines 1 Hz (9 cents) apart, the upper at half the lower: every
        // second its level dips 9.5 dB and its frequency swings 5 cents under the lower line's and back.
        // A strobe shows the lines' power-weighted mean. Out of the first dip the fundamental's level
        // rises, and a look that started there would lead 2.9 cents flat: a plucked string's fundamental
        // only fades, so a rising one leads nothing (RISE_DB).
        val lower = 196.0
        fun meanOf(apart: Double) = (lower + 0.25 * (lower + apart)) / 1.25
        val mean = meanOf(1.0)
        val upper = lower + 1.0
        // Partials 2 and 3 steady, so the detector's own reading hardly moves: the lead must not add much.
        fun steady(apart: Double) = FloatArray(5 * RATE) { n ->
            val t = n.toDouble() / RATE
            (0.1 * sin(2 * PI * lower * t) + 0.05 * sin(2 * PI * (lower + apart) * t + 0.7) + 0.2 * sin(2 * PI * 2 * meanOf(apart) * t) + 0.14 * sin(2 * PI * 3 * meanOf(apart) * t)).toFloat()
        }
        // Every partial two lines, as a string's two planes of vibration give: the detector's own reading swings 5 cents.
        val both = FloatArray(4 * RATE) { n ->
            val t = n.toDouble() / RATE
            var sum = 0.0
            for ((k, level) in listOf(1 to 0.1, 2 to 0.2, 3 to 0.14)) sum += level * sin(2 * PI * k * lower * t) + 0.5 * level * sin(2 * PI * k * upper * t + 0.7 * k)
            sum.toFloat()
        }
        fun furthest(signal: FloatArray, lead: Boolean, strobe: Double = mean): Double =
            TunerChain(leadWithFundamental = lead).run(signal).filter { it.isShown && it.seconds() >= 0.5f }.maxOf { abs(cents(it.shownHz, strobe)) }
        // The lines 1, 1.3, 1.6 and 2.2 Hz apart. Measured 0.87, 0.78, 1.09 and 1.34 cents from the
        // strobe's at most (the detector's own 0.14 to 0.28: its partials are steady here). The usual
        // offset learns from the pairs near a beat's top alone (USUAL_DIP_DB), which lie 0.4 to 0.8
        // cents to the weaker line's side of the strobe's figure. With every pair counted, as until
        // 2026-12-06, the reading swung through the beat instead where a second does not hold a whole
        // number of beats: 0.77, 1.02, 1.21 and 1.47 from the strobe's, and half as calm at 1.3 Hz.
        for ((apart, limit) in listOf(1.0 to 1.0, 1.3 to 1.0, 1.6 to 1.2, 2.2 to 1.5)) {
            val strays = furthest(steady(apart), true, meanOf(apart))
            assertTrue("partials steady, the lines $apart Hz apart: the reading strays $strays cents from the strobe's", strays <= limit)
        }
        // Measured 4.21, the detector's own 4.38: no worse than it was.
        assertTrue("every partial beating: the reading strays ${furthest(both, true)} cents, the detector's own ${furthest(both, false)}", furthest(both, true) <= furthest(both, false))
    }

    @Test
    fun `a fundamental that glides gets its offset before the look can lead`() {
        // A D string whose fundamental swells for its first half second (a rising fundamental leads
        // nothing, RISE_DB) and whose pitch falls 10 cents a second for a second and a half: by the
        // time it could lead, the look is half a second long, sure of the fundamental, and never
        // still. The owner's finger-plucked B did that, and read the detector's own for its first
        // 1.07 s. Now the usual offset comes in once the look is sure and the fundamental carries,
        // here from 0.62 s, and the look leads from 1.75 s. Measured against the fundamental at the
        // window's middle: 0.89 cents sharp at 0.98 s and 0.55 at 1.4 s, of which the smoother's lag
        // on the glide is 0.75 (the detector's own reads 6.75 sharp of a fundamental 6 flat of its
        // partials); until 2026-12-06 the reading was the detector's own until the glide ended.
        val note = 146.83
        val levels = TestSignals.WEAK_FUNDAMENTAL_HARMONICS
        fun glided(t: Double) = 10.0 * maxOf(0.0, 1.5 - t)
        var phase = 0.0
        val signal = FloatArray(3 * RATE) { n ->
            val t = n.toDouble() / RATE
            phase += 2 * PI * note * 2.0.pow(glided(t) / 1200) / RATE
            var sum = levels[0] * (1 - 0.7 * exp(-t / 0.2)) * sin(phase)
            for (k in 2..levels.size) sum += levels[k - 1] * exp(-t * (k - 1) / 4.0) * sin(k * phase * 2.0.pow(6.0 / 1200))
            (0.15 * sum).toFloat()
        }
        val own = TunerChain(leadWithFundamental = false).run(signal)
        val led = TunerChain().run(signal)
        for ((a, b) in own.zip(led)) {
            if (!b.isShown) continue
            val t = b.seconds().toDouble()
            val fundamental = note * 2.0.pow(glided(t - 2048.0 / RATE) / 1200)
            if (t < 1.5) assertFalse("$t s: the look led while the fundamental glided", b.led)
            if (t in 0.98..1.5) {
                assertTrue("$t s: the detector's own reading is ${cents(a.shownHz, fundamental)} cents sharp", cents(a.shownHz, fundamental) > 5.0)
                assertTrue("$t s: ${cents(b.shownHz, fundamental)} cents from the gliding fundamental", abs(cents(b.shownHz, fundamental)) <= 1.0)
            }
            if (t >= 1.7) assertEquals("$t s, the glide over", 0.0, cents(b.shownHz, note), 0.5)
        }
        assertTrue("the look never led", led.any { it.led })
    }

    @Test
    fun `a note in white noise reads as it did, whatever the noise`() {
        // EdgeCaseTest's notes in noise with other seeds than its own: its limits, 2 cents at 6 dB and 1 at 10.
        for ((snr, limit) in listOf(6f to 2.0, 10f to 1.0)) for (seed in 1L..4L) for (note in listOf(73.42f, 82.41f, 110f, 196f)) {
            val signal = TestSignals.withNoise(TestSignals.weakFundamental(note, length = 3 * RATE), snr, seed = seed)
            for (frame in TunerChain().run(signal).filter { it.isShown && it.seconds() >= 0.5f }) {
                assertTrue("$note Hz at $snr dB, seed $seed, ${frame.seconds()} s: ${cents(frame.shownHz, note.toDouble())} cents off", abs(cents(frame.shownHz, note.toDouble())) <= limit)
            }
        }
    }

    @Test
    fun `a note without its fundamental leads nothing`() {
        // What a small speaker or a headset's band leaves of a low A: partials 2 to 8 and the room.
        val signal = TestSignals.withNoise(TestSignals.harmonics(110f, floatArrayOf(0f, 1f, 0.7f, 0.5f, 0.4f, 0.3f, 0.2f, 0.1f), length = 3 * RATE), 30f, seed = 3)
        val frames = TunerChain().run(signal).filter { it.rawHz > 0f }
        assertTrue(frames.size > 100)
        for (frame in frames) {
            assertFalse("${frame.seconds()} s: led", frame.led)
            assertEquals("${frame.seconds()} s", frame.detectedHz, frame.rawHz)
            assertEquals("${frame.seconds()} s", 0.0, cents(frame.rawHz, 110.0), 1.0)
        }
    }

    @Test
    fun `a few frames without a pitch are a new pluck, half a second of them ends the note`() {
        val lead = FundamentalLead(RATE, 4096, 1024)
        assertEquals(5120, lead.frameSize)
        val note = 110.0
        val signal = string(note, partialsSharpCents = 6.0, seconds = 2f)
        val detected = PitchResult.of((note * 2.0.pow(5.0 / 1200)).toFloat(), 0.9f)
        val frame = FloatArray(lead.frameSize)
        fun feed(from: Int, frames: Int): PitchResult {
            var last = PitchResult.NONE
            for (i in 0 until frames) {
                signal.copyInto(frame, 0, from + i * 1024, from + i * 1024 + lead.frameSize)
                last = lead.lead(frame, detected, SignalGate.rmsDbfs(frame.copyOfRange(1024, frame.size)))
            }
            return last
        }
        // Told 5 cents sharp of the fundamental, the lead finds it; until then the reading is the detector's.
        assertEquals(detected, feed(4800, 1))
        val led = feed(5824, 40)
        assertTrue(lead.isLeading)
        assertEquals(0.0, cents(led.frequencyHz, note), 0.3)
        assertEquals(0.9f, led.confidence)
        // A buzz, a few frames without a pitch: the note goes on.
        repeat(FundamentalLead.MAX_MISSED) { lead.noPitch() }
        assertFalse(lead.isLeading)
        assertEquals(0.0, cents(feed(48_000, 1).frequencyHz, note), 0.5)
        assertTrue(lead.isLeading)
        // More of them, as a new pluck's attack gives: the look starts over, and until it is sure
        // the detector's reading is moved by the offset the last pluck found.
        repeat(FundamentalLead.MAX_MISSED + 1) { lead.noPitch() }
        assertEquals(0.0, cents(feed(48_000, 1).frequencyHz, note), 0.5)
        assertFalse(lead.isLeading)
        feed(49_024, 20)
        assertTrue(lead.isLeading)
        // Half a second of them: the note is over, and the next reading is the detector's own again.
        repeat(FundamentalLead.MAX_PAUSE + 1) { lead.noPitch() }
        assertEquals(detected, feed(48_000, 1))
        assertFalse(lead.isLeading)
        feed(49_024, 20)
        assertTrue(lead.isLeading)
        lead.reset()
        assertFalse(lead.isLeading)
        assertEquals(detected, feed(48_000, 1))
        assertEquals(PitchResult.NONE, lead.lead(frame, PitchResult.NONE, -20f))
    }

    /** Half a second of a room (white noise at [roomDbfs]), then [signal] plucked into it. */
    private fun plucked(signal: FloatArray, roomDbfs: Float = -70f, rate: Int = RATE, seed: Long = 5): FloatArray {
        val room = TestSignals.noise(rate / 2 + signal.size, rms = 10f.pow(roomDbfs / 20), seed = seed)
        return FloatArray(room.size) { room[it] + if (it >= rate / 2) signal[it - rate / 2] else 0f }
    }

    @Test
    fun `a pluck's first reading waits for its attack and is the fundamental's`() {
        // The wound strings and the G plucked into a quiet room, the partials 6 cents sharp, at the
        // phone's two rates and at 16 kHz. Before the calm start the first reading was the detector's
        // own, 5.8 cents sharp and 0.08 to 0.12 s after the pluck, and the needle swept those 5.8
        // cents to the fundamental inside the first half second. Now the attack's frames show
        // nothing, the first reading comes 0.20 s after the pluck and is the fundamental's (the
        // opening look), and the needle stays there.
        for (rate in listOf(48_000, 44_100, 16_000)) for (note in listOf(82.41, 110.0, 146.83, 196.0)) {
            val signal = plucked(string(note, partialsSharpCents = 6.0, seconds = 2f, rate = rate), rate = rate)
            val settings = AnalysisSettings.forSampleRate(rate)
            fun TunerChain.Frame.afterPluck() = (endSample - rate / 2) / rate.toFloat()
            fun sweep(frames: List<TunerChain.Frame>) = frames.filter { it.isShown && it.afterPluck() <= 0.5f }.map { cents(it.shownHz, note) }.let { it.max() - it.min() }
            val at = "$note Hz at $rate Hz"

            val frames = TunerChain(settings).run(signal)
            val first = frames.first { it.isShown }
            assertTrue("$at: first shown ${first.afterPluck()} s after the pluck", first.afterPluck() in 0.19f..0.22f)
            assertTrue("$at: the first reading is the fundamental's own", first.led)
            assertEquals("$at: the first reading, cents from the fundamental", 0.0, cents(first.shownHz, note), 0.2)
            assertTrue("$at: sweeps ${sweep(frames)} cents in its first half second", sweep(frames) <= 0.2)
            // The attack's frames: every pitched frame before the first reading, none from it on.
            val settling = frames.filter { it.settling }
            assertTrue("$at: ${settling.size} frames settling", settling.size in 5..FundamentalLead.SETTLE_FRAMES)
            assertTrue("$at: settling until ${settling.last().afterPluck()} s", settling.all { it.endSample < first.endSample && it.rawHz > 0f && !it.isShown })
            assertTrue(frames.filter { it.rawHz > 0f && it.endSample < first.endSample }.all { it.settling })

            val before = TunerChain(settings, calmStart = false).run(signal)
            val firstBefore = before.first { it.isShown }
            assertTrue("$at, without the calm start: first shown ${firstBefore.afterPluck()} s after the pluck", firstBefore.afterPluck() < 0.13f)
            assertTrue("$at, without the calm start: the first reading is ${cents(firstBefore.shownHz, note)} cents sharp", cents(firstBefore.shownHz, note) > 5.0)
            assertTrue("$at, without the calm start: sweeps ${sweep(before)} cents", sweep(before) > 5.0)
            assertTrue(before.none { it.settling })
        }
    }

    @Test
    fun `a pluck's loud sharp start lets go of the first reading`() {
        // A soft pluck as the nylon G and a steel high E gave it (2026-12-10): the fundamental starts 20
        // cents sharp and falls within a few tenths of a second, and its level falls with it, under
        // partials 2 and 3, so its share sinks and the look proper never leads. The first reading is
        // then the opening look for half a second. With every pair since the attack counted in full by
        // its power (until 2026-12-21) the first, loudest pairs held it: 2.6 cents sharp at 0.8 s at
        // 48 kHz and 4.7 at 0.7 s; with the older ones fading out 1.6 and 3.1.
        for (rate in listOf(48_000, 16_000)) for (note in listOf(82.41, 196.0, 329.63)) {
            fun sharp(t: Double) = 20.0 * exp(-t / 0.15)
            var phase = 0.0
            val string = FloatArray(2 * rate) { n ->
                val t = n.toDouble() / rate
                phase += 2 * PI * note * 2.0.pow(sharp(t) / 1200) / rate
                (0.1 * exp(-t / 2) * ((0.3 + 0.7 * exp(-t / 0.15)) * sin(phase) + 0.8 * sin(2 * phase) + 0.5 * sin(3 * phase))).toFloat()
            }
            val settings = AnalysisSettings.forSampleRate(rate)
            val frames = TunerChain(settings).run(plucked(string, rate = rate)).filter { it.isShown }
            fun TunerChain.Frame.afterPluck() = (endSample - rate / 2) / rate.toDouble()
            assertTrue("$note Hz at $rate Hz: the opening look is the first reading", frames.first().led)
            for (frame in frames.filter { it.afterPluck() >= 0.7 }) {
                // The fundamental at the window's middle.
                val fundamental = note * 2.0.pow(sharp(frame.afterPluck() - settings.windowSize / 2.0 / rate) / 1200)
                val limit = if (frame.afterPluck() < 0.8) 3.6 else 2.0
                assertTrue("$note Hz at $rate Hz, ${frame.afterPluck()} s: ${cents(frame.shownHz, fundamental)} cents from the fundamental", abs(cents(frame.shownHz, fundamental)) <= limit)
            }
        }
    }

    @Test
    fun `a note that comes without an attack is read as before`() {
        // The microphone opens on a string already ringing: no attack is heard, nothing settles, and
        // every frame reads as it does without the calm start.
        for (note in listOf(82.41, 196.0)) {
            val signal = string(note, partialsSharpCents = 6.0, seconds = 2f)
            val frames = TunerChain().run(signal)
            val before = TunerChain(calmStart = false).run(signal)
            assertTrue(frames.none { it.settling })
            for ((a, b) in frames.zip(before)) assertEquals("$note Hz, ${a.seconds()} s", b.shownHz, a.shownHz, 0f)
        }
    }

    @Test
    fun `where the room is nearly as loud as the fundamental the first reading is the detector's`() {
        // The low E's fundamental at -30 dBFS. Over a room 15 dB under it the opening look reads it;
        // over one 10 dB or less under it (a TV on) its pairs are the room's as much as the string's,
        // and the first reading is the detector's median, as sharp as the detector is, at the same moment.
        val note = 82.41
        for ((roomDbfs, opens) in listOf(-70f to true, -45f to true, -40f to false, -36f to false)) {
            val frames = TunerChain().run(plucked(string(note, partialsSharpCents = 6.0, seconds = 2f), roomDbfs))
            val first = frames.first { it.isShown }
            assertEquals("a room at $roomDbfs dBFS: first shown, s after the pluck", 0.2f, (first.endSample - RATE / 2) / RATE.toFloat(), 0.02f)
            assertEquals("a room at $roomDbfs dBFS: the first reading is the fundamental's", opens, first.led)
            val sharp = cents(first.shownHz, note)
            if (opens) assertEquals(0.0, sharp, 0.3) else assertEquals(5.8, sharp, 0.5)
        }
    }

    @Test
    fun `in the low range the first reading waits for the attack too, and is the detector's`() {
        // A known limit: the low range's window is twice as long, so the first pair clear of the
        // attack comes after the reading has settled. A bass's or a cello's first reading shows as
        // late as a guitar's (0.20 s; it was 0.14 to 0.18) and is the detector's median; the
        // fundamental's correction still arrives inside the first half second.
        val settings = AnalysisSettings.forSampleRate(RATE, PitchRange.LOW)
        for (note in listOf(30.87, 41.2, 55.0, 65.41)) {
            val frames = TunerChain(settings).run(plucked(string(note, partialsSharpCents = 6.0, seconds = 3f)))
            val first = frames.first { it.isShown }
            assertEquals("$note Hz: first shown, s after the pluck", 0.2f, (first.endSample - RATE / 2) / RATE.toFloat(), 0.02f)
            assertFalse("$note Hz: the first reading is the detector's", first.led)
            assertEquals("$note Hz: the first reading, cents sharp", 5.8, cents(first.shownHz, note), 0.4)
            assertTrue(frames.count { it.settling } in 3..FundamentalLead.SETTLE_FRAMES)
            val later = frames.filter { it.isShown && (it.endSample - RATE / 2) / RATE.toFloat() in 1.2f..2.5f }
            assertTrue("$note Hz: once it rings", later.all { abs(cents(it.shownHz, note)) <= 1.0 })
        }
    }

    @Test
    fun `a string plucked again over itself holds its reading through the new attack`() {
        // The A plucked again a second and a half later, as hard or twice as hard as the first time:
        // an attack, so the needle holds for its frames and goes on where it was. Half as hard, the
        // level rises under 10 dB over the ringing string: no attack is heard and the reading moves
        // with the pluck as it did, here by a cent.
        val note = 110.0
        val long = string(note, partialsSharpCents = 6.0, seconds = 3f)
        val half = long.size / 2
        for ((gain, attack) in listOf(0.5f to false, 1f to true, 2f to true)) {
            val twice = FloatArray(long.size) { long[it] + if (it >= half) gain * long[it - half] else 0f }
            val frames = TunerChain().run(plucked(twice))
            val around = frames.filter { it.endSample > RATE / 2 + half && it.endSample < RATE / 2 + half + RATE / 2 }
            assertTrue(around.all { it.isShown })
            assertEquals("plucked again $gain times as hard: heard as an attack", attack, around.any { it.settling })
            val furthest = around.maxOf { abs(cents(it.shownHz, note)) }
            if (attack) {
                assertTrue("plucked again $gain times as hard: $furthest cents from the fundamental", furthest <= 0.1)
                assertTrue(around.count { it.settling } in 5..FundamentalLead.SETTLE_FRAMES)
            } else {
                assertTrue("plucked again $gain times as hard: $furthest cents from the fundamental", furthest in 0.5..1.5)
            }
        }
    }

    @Test
    fun `leading allocates nothing`() {
        val lead = FundamentalLead(RATE, 4096, 1024)
        val signal = string(110.0, partialsSharpCents = 6.0, seconds = 2f)
        val frame = FloatArray(lead.frameSize)
        var hz = 0f
        var settling = 0
        fun run() {
            lead.reset()
            var from = 0
            while (from + lead.frameSize <= signal.size) {
                signal.copyInto(frame, 0, from, from + lead.frameSize)
                // Every tenth frame without a pitch, every seventh another note, and a pluck's attack
                // out of quiet every thirty frames: all of its paths.
                val frames = from / 1024
                val level = if (frames % 30 < 3) -60f else -20f
                if (frames % 10 == 9 || frames % 30 < 3) lead.noPitch(level) else hz += lead.lead(frame, PitchResult.of(if (frames % 7 == 6) 165f else 110.3f, 0.9f), level).frequencyHz
                if (lead.isSettling) settling++
                from += 1024
            }
        }
        repeat(3) { run() }
        assertEquals(0L, allocatedBytes { run() })
        assertTrue(hz > 0f)
        assertTrue("$settling frames settling", settling > 20)
    }

    private companion object {
        const val RATE = TestSignals.SAMPLE_RATE
    }
}

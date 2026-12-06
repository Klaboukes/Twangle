package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.testsignals.TestSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/**
 * Phase 97's *The in-tune window*, measured (2026-12-06) for the owner's choice between 2, 3 and 5
 * cents: the 24 quiet-room takes, each heard with the guitar detuned from −10 to +10 cents in
 * quarter-cent steps (1,944 plucks: at whole cents a take has two plucks within a cent of its
 * target, too few to say anything per string), through the tuner as it is and its in-tune rule at
 * each window ([DetunedPluck]; `InTuneWindowReport` prints every figure). Held here at what was
 * measured, so the build after the choice tightens the chosen window's figures instead of
 * claiming them. They are figures of these recordings (the owner's guitar through the Xiaomi
 * 12X), never constants in the tuner.
 *
 * What it found, on the phone. **A string within 1 cent of its target by the strobe** shows *in
 * tune* on every pluck at every window; half of them 0.52 to 0.54 s after the pluck (the first
 * reading at 0.22 s and the rule's 0.3 s hold), the slowest 0.94 s at 5 cents, 1.51 at 3 and 1.68
 * at 2 (a picked A, whose string falls 4 cents while it rings and starts that much sharp); once
 * shown it stays, but at 2 cents on 7 of the 192 plucks. **A string 3 cents or more off** shows
 * *in tune* on 637 of 1,368 plucks at 5 cents (every one 3 to 5 off, as the window means to, and
 * 58 % of those 5 to 7 off), on 259 at 3 and on 96 at 2, where two in three are a string that
 * itself passed through the window on its way down.
 */
internal class InTuneWindowTest {

    // ---- The counting itself, on series made by hand.

    private fun showing(pattern: String, hop: Float = 0.1f, startSeconds: Float = 0f, to: Float = InTuneShowing.WITHIN_SECONDS) =
        InTuneShowing(FloatArray(pattern.length) { startSeconds + it * hop }, BooleanArray(pattern.length) { pattern[it] == '#' }, hop, to)

    @Test
    fun `a pluck that never shows in tune has no figures`() {
        val never = showing("----------")
        assertFalse(never.shows)
        assertTrue(never.firstSeconds.isNaN())
        assertTrue(never.shareOn.isNaN())
        assertEquals(0, never.dropOuts)
        assertEquals(0f, never.secondsOn, 0f)
    }

    @Test
    fun `in tune from its first showing to the end is on all of that time`() {
        val steady = showing("-----#####")
        assertEquals(0.5f, steady.firstSeconds, 1e-4f)
        assertEquals(1f, steady.shareOn, 0f)
        assertEquals(0.5f, steady.secondsOn, 1e-4f)
        assertEquals(0, steady.dropOuts)
        assertEquals(0, steady.returns)
    }

    @Test
    fun `a drop-out counts once, and once more as a return when it comes back`() {
        val back = showing("--###--###")
        assertEquals(0.2f, back.firstSeconds, 1e-4f)
        assertEquals(1, back.dropOuts)
        assertEquals(1, back.returns)
        assertEquals(6 / 8f, back.shareOn, 1e-4f)
        val gone = showing("--###-----")
        assertEquals(1, gone.dropOuts)
        assertEquals(0, gone.returns)
        assertEquals(3 / 8f, gone.shareOn, 1e-4f)
        val twice = showing("#-#-#")
        assertEquals(2, twice.dropOuts)
        assertEquals(2, twice.returns)
    }

    @Test
    fun `only the frames from the pluck to the end of the watch count`() {
        // In tune before the pluck (the string before it still rang) and after the watch's end: neither counts.
        val around = showing("##---###--####", startSeconds = -0.3f, to = 0.6f)
        assertEquals(0.2f, around.firstSeconds, 1e-4f)
        assertEquals(0.3f, around.secondsOn, 1e-4f)
        assertEquals(1, around.dropOuts)
        assertEquals(0, around.returns)
        assertEquals(3 / 5f, around.shareOn, 1e-4f)
        // On at the pluck itself counts as shown from 0 s.
        assertEquals(0f, showing("###", startSeconds = 0f).firstSeconds, 0f)
    }

    // ---- The phone's word line, the copy of `TunerInterpreter`'s.

    private val hop = 1024 / 48_000f

    /** Feeds [cents] for [seconds] and returns the moments (s from the start of this stretch) at which the word changed, with the word. */
    private fun PhoneWord.feed(cents: Float, seconds: Float, heardSeconds: Float = 0f): List<Pair<Float, PhoneWord.Word?>> {
        val changes = mutableListOf<Pair<Float, PhoneWord.Word?>>()
        var was = shown
        var frame = 0
        while (frame * hop < seconds) {
            val now = update(cents, hop, if (frame == 0) heardSeconds else 0f)
            if (now != was) changes += frame * hop to now
            was = now
            frame++
        }
        return changes
    }

    @Test
    fun `a reading on its target shows in tune after the hold and no word before it`() {
        for (window in InTuneWindow.ALL) {
            val changes = PhoneWord(window).feed(0.4f, 1f)
            assertEquals("$window: $changes", 1, changes.size)
            assertEquals(PhoneWord.Word.IN_TUNE, changes[0].second)
            assertEquals("$window: in tune after the 0.3 s hold", 0.3f, changes[0].first, hop)
        }
    }

    @Test
    fun `a direction shows after its wait or with the attack counted at once, and in tune only after it has stood half a second`() {
        val word = PhoneWord(InTuneWindow.TWO)
        // Sharp of the window: Loosen once it has been wanted 0.2 s.
        assertEquals(listOf(PhoneWord.Word.LOOSEN), word.feed(4f, 0.4f).map { it.second })
        word.reset()
        // The attack already heard for 0.2 s: with the first reading.
        val counted = word.feed(4f, 0.1f, heardSeconds = 0.2f)
        assertEquals(0f, counted.single().first, 0f)
        assertFalse(word.ruleInTune)
        // Then inside the window: the rule has it after 0.3 s, the word only once Loosen has stood 0.5 s, 0.1 s later.
        assertTrue(word.feed(0.5f, 0.34f).isEmpty())
        assertTrue(word.ruleInTune)
        assertEquals(PhoneWord.Word.LOOSEN, word.shown)
        val then = word.feed(0.5f, 1f)
        assertEquals(PhoneWord.Word.IN_TUNE, then.single().second)
        assertEquals(0.5f - 0.1f - 0.34f, then.single().first, 2 * hop)
        // Past the exit: in tune goes, and Tighten shows after its 0.2 s (in tune has stood long enough).
        val out = word.feed(-3.5f, 0.6f)
        assertEquals(PhoneWord.Word.TIGHTEN, out.single().second)
        assertEquals(0.2f, out.single().first, hop)
    }

    @Test
    fun `between the window and its exit in tune stays, and a reading inside the window keeps the direction it had`() {
        val word = PhoneWord(InTuneWindow.TWO)
        word.feed(0f, 0.5f)
        assertEquals(PhoneWord.Word.IN_TUNE, word.shown)
        assertTrue(word.feed(2.8f, 1f).isEmpty())
        word.reset()
        // Flat, then within the window on the sharp side but not held yet: still Tighten.
        word.feed(-5f, 0.4f)
        word.feed(1.5f, 0.2f)
        assertEquals(PhoneWord.Word.TIGHTEN, word.shown)
    }

    // ---- The whole measuring, on a string whose pitch is known.

    /** A harmonic A string [sharpCents] off its note, plucked half a second into a quiet room: its fundamental is its pitch. */
    private fun syntheticA(sharpCents: Float): DetunedPluck {
        val rate = TestSignals.SAMPLE_RATE
        val string = Tunings.STANDARD.strings[1]
        val signal = TestSignals.pluck(RealPlucks.nominalHz(string) * 2f.pow(sharpCents / 1200f), length = (3.3f * rate).toInt(), sampleRate = rate, decaySeconds = 1.5)
        val room = TestSignals.noise(rate / 2 + signal.size, rms = 10f.pow(-70f / 20), seed = 5)
        val samples = FloatArray(room.size) { room[it] + if (it >= rate / 2) signal[it - rate / 2] else 0f }
        return DetunedPluck(RealPluck("synthetic-A2", string, Touch.PICK, 1, WavFile(rate, samples, ""), knownOnset = rate / 2))
    }

    @Test
    fun `a synthetic string a known amount off is counted from that amount`() {
        val take = syntheticA(sharpCents = 3f)
        assertEquals(3f, take.strobeCents, 0.1f)
        assertEquals(InTuneShowing.WITHIN_SECONDS, take.reachSeconds, 0f)
        assertEquals(0f, take.glideCents, 0.1f)
        assertEquals(1f, take.heard(2f).trueCents, 0.1f)
        assertEquals(-4f, take.heard(7f).trueCents, 0.1f)
    }

    @Test
    fun `a synthetic string on its target shows in tune half a second after the pluck and stays, at every window`() {
        val heard = syntheticA(sharpCents = 3f).heard(3f)
        for (window in InTuneWindow.ALL) for (by in ShownBy.entries) {
            val showing = heard.showing(window, by)
            assertTrue("$window, $by: in tune ${showing.firstSeconds} s after the pluck", showing.firstSeconds in 0.45f..0.56f)
            assertEquals("$window, $by", 1f, showing.shareOn, 0f)
            assertEquals("$window, $by", 0, showing.dropOuts)
        }
        assertTrue(InTuneWindow.ALL.none { heard.directionFirst(it) })
        assertTrue(heard.shownToSeconds > 2.9f)
        assertTrue("the string itself is ${heard.nearestOfString(InTuneWindow.TWO)} cents off while in tune shows", heard.nearestOfString(InTuneWindow.TWO) < 0.1f)
    }

    @Test
    fun `a synthetic string four cents sharp shows in tune at five cents only, and two and a half at three and five`() {
        val take = syntheticA(sharpCents = 3f)
        val four = take.heard(-1f)
        assertFalse(four.showing(InTuneWindow.TWO).shows)
        assertFalse(four.showing(InTuneWindow.THREE).shows)
        assertFalse(four.showing(InTuneWindow.THREE, ShownBy.RULE).shows)
        assertTrue(four.showing(InTuneWindow.FIVE).shows)
        assertTrue(four.directionFirst(InTuneWindow.TWO) && four.directionFirst(InTuneWindow.THREE))
        assertFalse(four.directionFirst(InTuneWindow.FIVE))
        assertTrue(four.nearestOfString(InTuneWindow.TWO).isNaN())
        assertEquals(4f, four.nearestOfString(InTuneWindow.FIVE), 0.1f)
        val twoAndAHalf = take.heard(0.5f)
        assertFalse(twoAndAHalf.showing(InTuneWindow.TWO).shows)
        assertTrue(twoAndAHalf.showing(InTuneWindow.THREE).shows)
        assertTrue(twoAndAHalf.showing(InTuneWindow.FIVE).shows)
        // The same string heard flat reads flat by as much: the detuning's sign is the target's.
        assertTrue(take.heard(7f).cents.filter { !it.isNaN() }.all { abs(it + 4f) < 0.5f })
    }

    // ---- The recordings.

    private val offsets = DetunedPluck.offsets(STEP_CENTS)

    @Test
    fun `the detunings are a quarter cent apart from ten flat to ten sharp, eight a take within a cent of its target`() {
        assertEquals(81, offsets.size)
        assertEquals(-10f, offsets.first(), 0f)
        assertEquals(10f, offsets.last(), 0f)
        assertEquals(24 * 81, quiet.size)
        assertEquals(24 * 8, quiet.count { it in TrueBand.IN_TUNE })
        assertEquals(1368, quiet.count { it in TrueBand.OFF })
        // Every band is the sum of its parts.
        assertEquals(quiet.count { it in TrueBand.OFF }, TrueBand.PARTS_OF_OFF.sumOf { band -> quiet.count { it in band } })
        // Every take's string is within 2.4 cents of its note by the strobe, so every band has every take.
        assertTrue(takes.all { abs(it.strobeCents) < 2.5f })
    }

    @Test
    fun `a string in tune by the strobe shows in tune on every pluck at every window`() {
        val inTune = quiet.filter { it in TrueBand.IN_TUNE }
        for (window in InTuneWindow.ALL) for (by in ShownBy.entries) {
            val figures = InTuneFigures(inTune, window, by)
            assertEquals("$window, $by", figures.plucks, figures.showing)
            // Measured: the median 0.54, 0.53 and 0.52 s at 2, 3 and 5 cents, on the phone and by the rule.
            assertTrue("$window, $by: half show in tune within ${figures.medianFirstSeconds} s", figures.medianFirstSeconds <= 0.56f)
        }
        // The slowest, a picked A whose string starts sharp and falls 4 cents: 1.68, 1.51 and 0.94 s.
        assertTrue(InTuneFigures(inTune, InTuneWindow.TWO).slowestFirstSeconds <= 1.75f)
        assertTrue(InTuneFigures(inTune, InTuneWindow.THREE).slowestFirstSeconds <= 1.6f)
        assertTrue(InTuneFigures(inTune, InTuneWindow.FIVE).slowestFirstSeconds <= 1f)
    }

    @Test
    fun `once shown it stays at three and five cents, and drops out on few plucks at two`() {
        val inTune = quiet.filter { it in TrueBand.IN_TUNE }
        assertEquals(0, InTuneFigures(inTune, InTuneWindow.FIVE).withDropOut)
        assertEquals(0, InTuneFigures(inTune, InTuneWindow.THREE).withDropOut)
        // Measured at 2 cents: 7 of the 192 plucks (8 by the rule), on 99 % of the time from its first showing.
        val two = InTuneFigures(inTune, InTuneWindow.TWO)
        assertTrue("${two.withDropOut} plucks with a drop-out at 2 cents", two.withDropOut in 1..9)
        assertTrue("on ${two.meanShareOn} of the time at 2 cents", two.meanShareOn >= 0.98f)
    }

    @Test
    fun `a narrower window shows a direction first more often on a string that is in tune`() {
        // The string starts sharp of where it rings (the picked A, G and B 4 to 6 cents), so the phone shows a
        // direction first. Measured: on 94, 63 and 32 of the 192 plucks at 2, 3 and 5 cents.
        val inTune = quiet.filter { it in TrueBand.IN_TUNE }
        val first = InTuneWindow.ALL.map { InTuneFigures(inTune, it).directionFirst }
        assertTrue("a direction first on $first plucks", first[0] in 85..100 && first[1] in 55..70 && first[2] in 25..38)
    }

    @Test
    fun `a string three cents or more off shows in tune on half the plucks at five cents and on few at two`() {
        val off = quiet.filter { it in TrueBand.OFF }
        fun shown(window: InTuneWindow, band: TrueBand? = null) = InTuneFigures(off.filter { band == null || it in band }, window).showing
        val (threeToFour, fourToFive, fiveToSeven, further) = TrueBand.PARTS_OF_OFF
        // Measured at 5 cents: 637 of 1,368; every one 3 to 5 off (the window means to), 224 of 384 from 5 to 7, 29 of 600 further.
        assertEquals(192, shown(InTuneWindow.FIVE, threeToFour))
        assertEquals(192, shown(InTuneWindow.FIVE, fourToFive))
        assertTrue("${shown(InTuneWindow.FIVE)} at 5 cents", shown(InTuneWindow.FIVE) in 600..660)
        assertTrue(shown(InTuneWindow.FIVE, fiveToSeven) >= 200)
        // At 3 cents: 259; 153 of 192 from 3 to 4 off, 71 from 4 to 5, 33 from 5 to 7, 2 further.
        assertTrue("${shown(InTuneWindow.THREE)} at 3 cents", shown(InTuneWindow.THREE) in 230..275)
        // At 2 cents: 96; 66 from 3 to 4 off, 17 from 4 to 5, 13 from 5 to 7, none further.
        assertTrue("${shown(InTuneWindow.TWO)} at 2 cents", shown(InTuneWindow.TWO) in 80..105)
        assertTrue(shown(InTuneWindow.TWO, threeToFour) <= 72)
        assertEquals(0, shown(InTuneWindow.TWO, further))
        // And for how long: half of them under 0.61 s at 2 cents, 0.98 at 3, 1.77 at 5.
        assertTrue(InTuneFigures(off, InTuneWindow.TWO).medianSecondsOn <= 0.7f)
        assertTrue(InTuneFigures(off, InTuneWindow.FIVE).medianSecondsOn >= 1.5f)
        // At 2 cents two in three (67 of 96) are a string that itself came within 2 cents at that moment, by the strobe.
        val two = InTuneFigures(off, InTuneWindow.TWO)
        assertTrue("${two.stringPassedThrough} of ${two.showing} passed through", two.stringPassedThrough * 3 >= two.showing * 2 - 3)
    }

    @Test
    fun `the phone never shows in tune before the rule has it, and at most half a second after`() {
        for (heard in quiet) for (window in InTuneWindow.ALL) {
            val phone = heard.showing(window, ShownBy.PHONE)
            val rule = heard.showing(window, ShownBy.RULE)
            val at = "${heard.take.pluck.name} at ${heard.offsetCents} cents, $window"
            if (!phone.shows) continue
            assertTrue("$at: the phone shows in tune and the rule does not", rule.shows)
            assertTrue("$at: the phone at ${phone.firstSeconds} s, the rule at ${rule.firstSeconds}", phone.firstSeconds >= rule.firstSeconds)
            assertTrue("$at: the phone at ${phone.firstSeconds} s, the rule at ${rule.firstSeconds}", phone.firstSeconds - rule.firstSeconds <= 0.5f + heard.take.hopSeconds)
        }
    }

    @Test
    fun `the phone's word line here counts as the tuner's own does`() {
        // The same count as SpokenPluckTest in :feature:tuner makes with the real TunerInterpreter: all 30
        // recordings, each detuned -10 to +10 cents in whole cents, every frame of the take; per window the
        // frames with in tune on and the sum of the first such frame's index. If these differ from that test's,
        // PhoneWord (or DetunedPluck's run of the smoother and the strings) no longer copies the tuner.
        val all = RealPlucks.all.map { DetunedPluck(it) }.flatMap { take -> (-10..10).map { take.heard(it.toFloat()) } }
        assertEquals(30 * 21, all.size)
        val counted = InTuneWindow.ALL.map { window -> all.sumOf { it.framesOn(window) } to all.sumOf { it.firstFrame(window) } }
        assertEquals(WORD_LINE_COUNTS, counted)
    }

    companion object {
        /** The detunings' step: a quarter cent, so each take has eight plucks within a cent of its target. */
        const val STEP_CENTS = 0.25f

        /** Per window (2, 3, 5 cents): the frames with *in tune* on and the sum of each pluck's first such frame, as `SpokenPluckTest` holds them too. */
        val WORD_LINE_COUNTS = listOf(12_008 to 17_083, 18_459 to 21_321, 30_563 to 28_727)

        private val takes: List<DetunedPluck> by lazy { RealPlucks.quietRoom.map { DetunedPluck(it) } }

        private val quiet: List<DetunedPluck.Heard> by lazy { takes.flatMap { take -> DetunedPluck.offsets(STEP_CENTS).map { take.heard(it) } } }
    }
}

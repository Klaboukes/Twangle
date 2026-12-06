package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.nearestNote
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The tuner on a real guitar: every recording in `src/test/resources/fixtures/` (the owner's
 * steel-string acoustic through the Xiaomi 12X's own recorder, 2026-10-29; docs/architecture/testing.md,
 * *Real recordings*) through the app's whole chain ([io.github.klaboukes.twangle.core.dsp.pitch.TunerChain])
 * at the file's rate: the right note from the first reading and never another, how soon the needle
 * shows and settles, and in the noisy room the needle holding the string as it sinks into the TV
 * and then going blank. The figures held here are what these recordings measured, with a margin
 * ([RealPluckReport] prints them, and `StrobeCompareReport`'s `theLead` beside the detector's own
 * reading); they are bounds on this guitar through this phone, never constants in the detector.
 *
 * Whether the reading is right is `StrobeYardstickTest`'s, against a strobe tuner. This test holds
 * how the reading gets to where it settles (the one at 2 s): how soon, and from half a second on
 * moving no further than the string itself does. Since Phase 97 the string's fundamental leads the
 * reading once the note rings, so it settles on what a strobe shows and moves as the fundamental
 * does: less than before on the wound strings, whose partials glided, a little more on the G, B and
 * high E, whose fundamentals move 2 to 4 cents in their first two seconds where their partials held
 * still.
 */
internal class RealPluckTest {

    private val mapper = NoteMapper()

    @Test
    fun `the session is complete, as the recorder writes it`() {
        val names = RealPlucks.all.map { it.name }.toSet()
        for (string in RealPlucks.strings) {
            for (take in 1..2) for (touch in listOf(Touch.PICK, Touch.FINGER)) {
                assertTrue("missing guitar-$string-${touch.fileName}-$take", "guitar-$string-${touch.fileName}-$take" in names)
            }
            assertTrue("missing guitar-$string-pick-noisy-1", "guitar-$string-pick-noisy-1" in names)
        }
        for (pluck in RealPlucks.all) {
            assertEquals("${pluck.name}: rate", 48_000, pluck.sampleRate)
            assertEquals("${pluck.name}: length", 4f, pluck.wav.seconds, 0.05f)
            assertTrue("${pluck.name}: comment '${pluck.wav.comment}'", "Xiaomi" in pluck.wav.comment && "UNPROCESSED" in pluck.wav.comment && "48000 Hz" in pluck.wav.comment)
            // The pluck's attack is inside the file, after the recorder's first 50 ms of silence.
            assertTrue("${pluck.name}: onset at ${pluck.onsetSeconds} s", pluck.onsetSeconds in 0.05f..2.5f)
            assertTrue("${pluck.name}: peak ${pluck.peakDbfs} dBFS", pluck.peakDbfs in -32f..-10f)
        }
    }

    @Test
    fun `every take, quiet or noisy, shows its own string from the first reading on, and never another note`() {
        for (pluck in RealPlucks.all) {
            val frames = pluck.frames().filter { pluck.secondsOf(it) >= 0f }
            val first = frames.firstOrNull { it.isShown }
            assertNotNull("${pluck.name}: nothing shown", first)
            for (frame in frames.filter { it.isShown }) {
                val shown = mapper.nearestNote(frame.shownHz)
                assertEquals("${pluck.name} at ${"%.2f".format(pluck.secondsOf(frame))} s: ${frame.shownHz} Hz shown as", pluck.string, shown)
            }
        }
    }

    @Test
    fun `the needle catches each string quickly and settles within the measured time`() {
        // The first reading comes 0.21–0.24 s after the pluck, in the quiet room and the noisy one:
        // the frame after the attack's nine (`FundamentalLead.SETTLE_FRAMES`, the calm start,
        // 2026-12-06; the attack's first frame ends up to a hop and a half after the pluck). Until
        // then it came 0.10–0.20 s after it, the attack's own reading. In the noisy room the picked
        // A takes 0.30 s as it did: the TV through its attack, which the detector reads only then.
        // Settling is the string's: a hard pick on a low string glides down for over a second
        // (docs/architecture/signal-pipeline.md, *Accuracy target*), a finger on the D, G or high E
        // has settled with its first reading.
        for (pluck in RealPlucks.all) {
            val frames = pluck.frames()
            val first = pluck.firstShown(frames)
            assertNotNull("${pluck.name}: nothing shown", first)
            val firstLimit = if (pluck.touch.quietRoom) FIRST_READING_SECONDS else FIRST_READING_NOISY_SECONDS
            assertTrue("${pluck.name}: first shown ${pluck.secondsOf(first!!)} s after the pluck (limit $firstLimit)", pluck.secondsOf(first) <= firstLimit)
            // Never the attack's own reading: nothing shows while the chain says it is settling.
            assertTrue("${pluck.name}: first shown ${pluck.secondsOf(first)} s after the pluck, in its attack", pluck.secondsOf(first) >= FIRST_READING_AT_LEAST_SECONDS && !first.settling)
            if (!pluck.touch.quietRoom) continue
            val settle = pluck.settleSeconds(frames, SETTLE_WITHIN_CENTS)
            val limit = SETTLE_SECONDS.getValue(pluck.string.toString() to pluck.touch)
            assertTrue("${pluck.name}: settled within $SETTLE_WITHIN_CENTS cents only from $settle s (limit $limit)", settle <= limit)
        }
    }

    @Test
    fun `in the noisy room the needle holds the string as it sinks into the TV, then goes blank`() {
        // The TV 20–25 dB under the pluck. As each string sank to within about 8 dB of it, the
        // detector read a whole number of the string's periods (G2 and then C2 for the G string, B2
        // for the B, A2 for the high E: a period the string and the TV's voice share) for 7–16
        // frames, above the gate, and the needle used to show them. Now a reading like that without
        // an attack is held as the string (PitchSmoother), so the needle shows the string to the
        // end and then nothing: the test above holds the note, this one the blank.
        for (pluck in RealPlucks.all.filter { !it.touch.quietRoom }) {
            val frames = pluck.frames()
            val last = frames.last { it.isShown }
            val after = frames.filter { it.endSample > last.endSample }
            assertTrue("${pluck.name}: shown again after the string was lost at ${pluck.secondsOf(last)} s", after.none { it.isShown })
            // The reading was lost to the detector finding nothing, not to another note.
            val lostTo = frames.filter { it.endSample > last.endSample }.take(PitchSmoother.DEFAULT_MAX_MISSED_FRAMES + 1)
            assertTrue("${pluck.name}: lost at ${pluck.secondsOf(last)} s with a pitch still found", lostTo.none { it.rawHz > 0f })
        }
    }

    @Test
    fun `in a quiet room the reading moves with the string from half a second on, and no further`() {
        // Until 2026-12-06 this held the reading against itself: within 2 to 6 cents of the one at
        // 2 s from half a second on. But the reading is the string's fundamental now (Phase 97), and
        // the string moves: a strobe tuner's own figure is 3.1 to 4.8 cents from its figure at 2 s
        // on the low E at the moment the reading is furthest, 2.2 to 7.4 on the A, 1.8 to 2 on the
        // picked D, 8 to 10 on the picked G, whose fundamental beats, 3.9 to 4.2 on the picked B and
        // 2.3 to 2.6 on the picked high E (`StrobeCompareReport`, `theLead`). So what is held is the
        // tuner's own part: how far the reading is from the settled one beyond what the strobe's
        // figure moved between that moment and 2 s (`StrobeYardstick.beyondString`). Following the
        // string, wholly or partly, is none; moving further than it, or the other way, is. Measured:
        // 1.05 cents or less on every take but a finger-plucked low E's (1.26). The picked low E's
        // came down from 2.13 with the calm start: the fundamental's reading arrived 0.44 s after
        // the pluck and the needle was still on its way there at half a second; now it is the first
        // reading. The rest is mostly the look's lag: its middle lies a quarter of a second back, so
        // while a string glides down the reading is up to a cent sharp of the strobe's in its first
        // second and no longer after.
        for (pluck in RealPlucks.quietRoom) {
            val frames = pluck.frames()
            assertNotNull("${pluck.name}: no settled reading", pluck.settled(frames))
            val half = pluck.shownAt(frames, 0.5f)
            assertTrue("${pluck.name}: nothing shown 0.5 s in", half != null && half.isShown)
            val figures = StrobeYardstick(pluck, frames)
            val limit = BEYOND_STRING_CENTS.getValue(pluck.string.toString() to pluck.touch)
            assertTrue(
                "${pluck.name}: the reading strays ${figures.beyondString} cents from the settled one beyond the string's own movement (limit $limit); furthest ${figures.drift}, the string ${figures.driftOfString}",
                abs(figures.beyondString) <= limit,
            )
        }
    }

    private companion object {
        /** Measured 0.21–0.24 s on the quiet takes (0.10–0.20 before the calm start): Phase 97's bound for the first reading. */
        const val FIRST_READING_SECONDS = 0.25f

        /** Measured 0.21–0.24 s on the noisy takes but the picked A, 0.30 s (0.11–0.16 and 0.30 before the calm start). */
        const val FIRST_READING_NOISY_SECONDS = 0.35f

        /** No reading shows sooner than this after a pluck: nine frames of attack from a frame that ends just after it. */
        const val FIRST_READING_AT_LEAST_SECONDS = 0.19f

        /** The Precise in-tune window: the needle has settled once it stays this close to where it ends up. */
        const val SETTLE_WITHIN_CENTS = 2f

        /**
         * By when the reading stays within [SETTLE_WITHIN_CENTS] of the settled one, per open string
         * and touch: the measured worst of the two takes (2026-12-06, with the calm start;
         * `StrobeCompareReport`'s `theCalmStart`) plus a margin. E2 pick 1.23, finger 1.51; A2 pick
         * 1.74, finger 1.11; D3 pick 0.94, finger 0.24; G3 pick 0.59, finger 0.25; B3 pick 0.70,
         * finger 1.02; E4 pick 0.66, finger 0.23. Before the calm start (the fundamental leading,
         * `theLead`): D3 finger 0.41; G3 pick 0.54, finger 0.24; B3 pick 0.67; E4 pick 0.68, finger
         * 0.16, the rest the same. **With the calm start the D with a finger came back down** (its
         * limit from 0.5 to 0.3, where it was before the lead): its first reading is the
         * fundamental's. A finger on the G or high E has settled with its first reading, which is
         * what their 0.22 to 0.25 s are. **The picked G's and B's went up 0.05 and 0.03 s within
         * their limits**, by the first reading's own delay, and they, the picked high E and the
         * finger-plucked B stay over what they were by the detector's own reading (0.38, 0.65, 0.43
         * and 0.64 s): the reading follows the fundamental, which on these strings is still on its
         * way down then, and goes no further than it (`BEYOND_STRING_CENTS`: under a cent).
         * By the detector's own reading (2026-10-29): E2 pick 1.40,
         * finger 1.43; A2 pick 1.60, finger 1.05; D3 pick 0.93, finger 0.20; G3 pick 0.38, finger
         * 0.24; B3 pick 0.65, finger 0.64; E4 pick 0.43, finger 0.16. So three limits went up with
         * Phase 97 (the D with a finger from 0.3, the picked G from 0.5, the picked high E from
         * 0.55): the reading now settles on the fundamental, which arrives 0.3 to 0.4 s after a first
         * pluck (the D, which sat 4 cents sharp of the strobe from its first reading on) and on the
         * G and high E glides down for its first 0.7 s where the partials held still. The picked
         * low E's came down. **The finger-plucked B's went up once more** (0.8 to 1.1, the same day):
         * on its second take the fundamental glides 4 cents down in its first second and a half, and
         * the reading now follows it from 0.4 s (it was the detector's own until 1.07 s, 0.6 flat of
         * the strobe), so it comes within 2 cents of where it ends at 1.02 s where it was 0.77; the
         * picked G's came down with the same change (0.76 to 0.54, the limit 0.85 to 0.65).
         */
        val SETTLE_SECONDS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 1.4f, ("E2" to Touch.FINGER) to 1.6f,
            ("A2" to Touch.PICK) to 1.8f, ("A2" to Touch.FINGER) to 1.25f,
            ("D3" to Touch.PICK) to 1.1f, ("D3" to Touch.FINGER) to 0.3f,
            ("G3" to Touch.PICK) to 0.65f, ("G3" to Touch.FINGER) to 0.3f,
            ("B3" to Touch.PICK) to 0.8f, ("B3" to Touch.FINGER) to 1.1f,
            ("E4" to Touch.PICK) to 0.72f, ("E4" to Touch.FINGER) to 0.25f,
        )

        /**
         * How far the reading may be from the settled one beyond the string's own movement, from
         * 0.5 s on, per open string and touch: the measured worse of the two takes (2026-12-06, with
         * the calm start; `StrobeCompareReport`'s `theCalmStart`) plus a margin. E2 pick 0.66 (2.13
         * before the calm start, the limit 2.5), finger 1.26; A2 pick 0.76, finger 0.67; D3 pick
         * 0.79, finger 0.30; G3 pick 0.49, finger 0.41; B3 pick 0.96, finger 0.98; E4 pick 0.96,
         * finger 1.05. By the detector's own reading: E2 pick 1.55, finger 1.48;
         * A2 pick 1.76, finger 0.58; D3 pick 1.54, finger 0.97; G3 pick 0.85, finger 0.42; B3 pick
         * 1.03, finger 0.35; E4 pick 0.23, finger 0.45; the takes' mean 0.77, with the lead 0.71.
         *
         * These replace the limits on the reading's distance from the settled one itself, which
         * were, per string, pick and finger: E2 6 and 4.5, A2 5 and 4.6, D3 2.6 and 2, G3 3.2 and
         * 2, B3 4.4 and 3.5, E4 3 and 2. Measured now: E2 5.6 and 4.0, A2 4.6 and 4.2, D3 2.2 and
         * 0.4, G3 2.2 and 1.1, B3 4.0 and 3.6, E4 2.5 and 1.1, of which the string's own movement
         * is all or nearly all but on the picked low E.
         */
        val BEYOND_STRING_CENTS: Map<Pair<String, Touch>, Float> = mapOf(
            ("E2" to Touch.PICK) to 1f, ("E2" to Touch.FINGER) to 1.6f,
            ("A2" to Touch.PICK) to 1.1f, ("A2" to Touch.FINGER) to 1f,
            ("D3" to Touch.PICK) to 1.1f, ("D3" to Touch.FINGER) to 0.6f,
            ("G3" to Touch.PICK) to 0.8f, ("G3" to Touch.FINGER) to 0.7f,
            ("B3" to Touch.PICK) to 1.3f, ("B3" to Touch.FINGER) to 1.3f,
            ("E4" to Touch.PICK) to 1.3f, ("E4" to Touch.FINGER) to 1.4f,
        )
    }
}

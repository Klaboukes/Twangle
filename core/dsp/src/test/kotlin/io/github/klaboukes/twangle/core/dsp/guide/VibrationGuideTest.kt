package io.github.klaboukes.twangle.core.dsp.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VibrationGuideTest {

    private val guide = VibrationGuide()

    /** What [guide] plays over [seconds] of frames with [cue] at [cents] on [midi], as (time from the run's start, pulse). */
    private fun run(
        cue: GuideCue,
        cents: Float,
        seconds: Float,
        midi: Int = E2,
        edgeCents: Float = VibrationGuide.DEFAULT_EDGE_CENTS,
    ): List<Pair<Float, GuidePulse>> {
        val played = mutableListOf<Pair<Float, GuidePulse>>()
        val frames = (seconds / FRAME).toInt()
        for (i in 0 until frames) {
            val pulse = guide.update(cue, cents, midi, FRAME, edgeCents)
            if (pulse != GuidePulse.NONE) played += i * FRAME to pulse
        }
        return played
    }

    private fun gaps(played: List<Pair<Float, GuidePulse>>): List<Float> = played.zipWithNext { a, b -> b.first - a.first }

    @Test
    fun `the time between groups eases from 700 ms far off to 300 ms at the window's edge`() {
        assertEquals(0.7f, VibrationGuide.intervalSeconds(30f), 1e-6f)
        assertEquals(0.7f, VibrationGuide.intervalSeconds(-80f), 1e-6f)
        // The window everyone has (2 cents): the quickest rate only at its edge.
        assertEquals(2f, VibrationGuide.DEFAULT_EDGE_CENTS, 0f)
        assertEquals(0.3f, VibrationGuide.intervalSeconds(2f), 1e-6f)
        assertEquals(0.3f, VibrationGuide.intervalSeconds(-1f), 1e-6f)
        assertEquals(0.5f, VibrationGuide.intervalSeconds(16f), 1e-6f)
        assertTrue(VibrationGuide.intervalSeconds(5f) > 0.3f)
        // Relaxed tuning's wider window: the quickest rate from its own edge.
        assertEquals(0.3f, VibrationGuide.intervalSeconds(5f, edgeCents = 5f), 1e-6f)
        assertEquals(0.5f, VibrationGuide.intervalSeconds(17.5f, edgeCents = 5f), 1e-6f)
        assertEquals(0.7f, VibrationGuide.intervalSeconds(Float.NaN), 1e-6f)
    }

    @Test
    fun `closeness goes from 0 far off to 1 at the window's edge, on the pace's line`() {
        assertEquals(0f, VibrationGuide.closeness(30f), 1e-6f)
        assertEquals(0f, VibrationGuide.closeness(-80f), 1e-6f)
        assertEquals(0.5f, VibrationGuide.closeness(-16f), 1e-6f)
        assertEquals(1f, VibrationGuide.closeness(2f), 1e-6f)
        assertEquals(1f, VibrationGuide.closeness(0.5f), 1e-6f)
        assertEquals("relaxed tuning's own edge", 1f, VibrationGuide.closeness(5f, edgeCents = 5f), 1e-6f)
        assertEquals(0.5f, VibrationGuide.closeness(17.5f, edgeCents = 5f), 1e-6f)
        assertEquals("no reading", 0f, VibrationGuide.closeness(Float.NaN), 1e-6f)
    }

    @Test
    fun `a flat string taps once per group, at once and then every interval`() {
        val played = run(GuideCue.TIGHTEN, -40f, 3f)
        assertEquals(GuidePulse.TIGHTEN, played.first().second)
        assertEquals(0f, played.first().first, 1e-6f)
        assertTrue(played.all { it.second == GuidePulse.TIGHTEN })
        // Every gap within a frame of 0.7 s.
        gaps(played).forEach { assertEquals(0.7f, it, FRAME + 1e-4f) }
        assertEquals(5, played.size)
    }

    @Test
    fun `a sharp string taps twice per group`() {
        val played = run(GuideCue.LOOSEN, 40f, 2f)
        assertTrue(played.isNotEmpty())
        assertTrue(played.all { it.second == GuidePulse.LOOSEN })
    }

    @Test
    fun `the groups come quicker as the string nears pitch`() {
        val far = gaps(run(GuideCue.TIGHTEN, -30f, 3f)).average()
        guide.reset()
        val middle = gaps(run(GuideCue.TIGHTEN, -15f, 3f)).average()
        guide.reset()
        val near = gaps(run(GuideCue.TIGHTEN, -5f, 3f)).average()
        assertTrue("$far > $middle > $near", far > middle && middle > near)
        // Never quicker than a double tap can be told apart.
        assertTrue(near >= 0.28)
    }

    @Test
    fun `nothing while no note is heard or its direction isn't settled`() {
        assertTrue(run(GuideCue.NONE, Float.NaN, 3f).isEmpty())
        assertTrue(run(GuideCue.WAIT, -20f, 3f).isEmpty())
    }

    @Test
    fun `in tune buzzes once, then stays quiet while it holds`() {
        run(GuideCue.TIGHTEN, -10f, 1f)
        val played = run(GuideCue.IN_TUNE, 0f, 5f)
        assertEquals(listOf(GuidePulse.IN_TUNE), played.map { it.second })
        // At once, even right after a tap.
        assertEquals(0f, played.single().first, 1e-6f)
    }

    @Test
    fun `leaving in tune starts the taps again, after the buzz`() {
        run(GuideCue.IN_TUNE, 0f, 0.1f)
        val played = run(GuideCue.LOOSEN, 8f, 2f)
        assertTrue(played.all { it.second == GuidePulse.LOOSEN })
        // Not before the buzz (0.375 s from its start) and a short stillness after it.
        val first = played.first().first + 0.1f
        assertTrue("first tap at $first s", first >= VibrationGuide.IN_TUNE_BUZZ_SECONDS + VibrationGuide.BUZZ_GAP_SECONDS - FRAME)
        assertTrue(first < 0.6f)
    }

    @Test
    fun `the same note in tune again right away doesn't buzz twice, a new note or a pause does`() {
        run(GuideCue.IN_TUNE, 0f, 1f)
        run(GuideCue.TIGHTEN, -8f, 0.5f)
        assertTrue(run(GuideCue.IN_TUNE, 0f, 1f).isEmpty())
        // Another string: its own buzz.
        assertEquals(listOf(GuidePulse.IN_TUNE), run(GuideCue.IN_TUNE, 0f, 1f, midi = A2).map { it.second })
        // The first string again after a pause of 2 s.
        run(GuideCue.NONE, Float.NaN, 2f)
        assertEquals(listOf(GuidePulse.IN_TUNE), run(GuideCue.IN_TUNE, 0f, 1f).map { it.second })
    }

    @Test
    fun `a new note starts afresh with a tap at once`() {
        run(GuideCue.TIGHTEN, -40f, 0.2f)
        val played = run(GuideCue.TIGHTEN, -40f, 0.5f, midi = A2)
        assertEquals(0f, played.first().first, 1e-6f)
    }

    @Test
    fun `a silence between plucks starts afresh too`() {
        run(GuideCue.TIGHTEN, -40f, 0.2f)
        run(GuideCue.NONE, Float.NaN, 0.1f)
        val played = run(GuideCue.TIGHTEN, -40f, 0.5f)
        assertEquals(0f, played.first().first, 1e-6f)
    }

    @Test
    fun `a swapped direction comes after the shortest gap`() {
        run(GuideCue.TIGHTEN, -40f, FRAME)
        val played = run(GuideCue.LOOSEN, 40f, 1f)
        assertEquals(GuidePulse.LOOSEN, played.first().second)
        assertEquals(VibrationGuide.NEAR_INTERVAL_SECONDS - FRAME, played.first().first, FRAME + 1e-4f)
    }

    @Test
    fun `a string drifting into tune taps ever quicker, then buzzes once`() {
        val played = mutableListOf<Pair<Float, GuidePulse>>()
        var t = 0f
        // From 40 cents flat to in tune over 4 s, then held 2 s.
        while (t < 6f) {
            val cents = if (t < 4f) -40f + 40f * t / 4f else 0f
            val cue = if (t < 4f && cents < -5f) GuideCue.TIGHTEN else if (t < 4f) GuideCue.WAIT else GuideCue.IN_TUNE
            val pulse = guide.update(cue, cents, E2, FRAME)
            if (pulse != GuidePulse.NONE) played += t to pulse
            t += FRAME
        }
        val taps = played.filter { it.second == GuidePulse.TIGHTEN }
        assertTrue(taps.size >= 5)
        val tapGaps = gaps(taps)
        assertTrue("gaps shrink: $tapGaps", tapGaps.first() > tapGaps.last())
        assertEquals(1, played.count { it.second == GuidePulse.IN_TUNE })
        assertEquals(GuidePulse.IN_TUNE, played.last().second)
    }

    @Test
    fun `the phone's timing is the guide's numbers`() {
        val phone = GuideTiming.PHONE
        assertEquals(VibrationGuide.TAP_SECONDS, phone.tapSeconds)
        assertEquals(VibrationGuide.PAIR_SECONDS, phone.pairSeconds)
        assertEquals(VibrationGuide.IN_TUNE_BUZZ_SECONDS, phone.buzzSeconds)
        assertEquals(VibrationGuide.FAR_INTERVAL_SECONDS, phone.farIntervalSeconds)
        assertEquals(VibrationGuide.NEAR_INTERVAL_SECONDS, phone.nearIntervalSeconds)
        assertEquals(phone, guide.timing)
    }

    @Test
    fun `both timings keep two singles from feeling like a double, and the buzz longer than any group`() {
        for (timing in listOf(GuideTiming.PHONE, GuideTiming.WATCH)) {
            assertTrue("$timing", timing.nearIntervalSeconds > 3 * timing.pairSeconds)
            assertTrue("$timing", timing.pairSeconds > timing.tapSeconds)
            assertTrue("$timing", timing.buzzSeconds > timing.pairLengthSeconds)
            assertTrue("$timing", timing.farIntervalSeconds > timing.nearIntervalSeconds)
            // Each group ends before the next can start.
            assertTrue("$timing", timing.nearIntervalSeconds > timing.pairLengthSeconds)
        }
    }

    @Test
    fun `the sound guide's beats slow down towards the note, and turn round soon`() {
        val beats = GuideTiming.BEATS
        assertEquals(0.6f, beats.intervalSeconds(40f), 1e-6f)
        assertEquals(1.3f, beats.intervalSeconds(-2f), 1e-6f)
        assertTrue(beats.intervalSeconds(20f) < beats.intervalSeconds(8f))
        val guide = VibrationGuide(beats)
        assertEquals(GuidePulse.TIGHTEN, guide.update(GuideCue.TIGHTEN, -3f, E2, FRAME))
        var seconds = 0f
        while (guide.update(GuideCue.LOOSEN, 3f, E2, FRAME) == GuidePulse.NONE) seconds += FRAME
        assertEquals("turned too far: heard before the next slow beat", 0.6f, seconds, 2 * FRAME)
    }

    @Test
    fun `on the watch the groups come 1_5 s apart far off, 0_8 s at the edge, and the taps follow the same rule`() {
        val watch = VibrationGuide(GuideTiming.WATCH)
        assertEquals(1.5f, GuideTiming.WATCH.intervalSeconds(40f), 1e-6f)
        assertEquals(0.8f, GuideTiming.WATCH.intervalSeconds(-2f), 1e-6f)
        val played = mutableListOf<Pair<Float, GuidePulse>>()
        for (i in 0 until (4f / FRAME).toInt()) {
            val pulse = watch.update(GuideCue.TIGHTEN, -40f, E2, FRAME)
            if (pulse != GuidePulse.NONE) played += i * FRAME to pulse
        }
        assertEquals(0f, played.first().first, 1e-6f)
        gaps(played).forEach { assertEquals(1.5f, it, FRAME + 1e-4f) }
        // In tune: one buzz, and the next tap not before its 600 ms and the 200 ms after it.
        assertEquals(GuidePulse.IN_TUNE, watch.update(GuideCue.IN_TUNE, 0f, E2, FRAME))
        var t = 0f
        var next = GuidePulse.NONE
        while (next == GuidePulse.NONE && t < 2f) {
            t += FRAME
            next = watch.update(GuideCue.LOOSEN, 8f, E2, FRAME)
        }
        assertEquals(GuidePulse.LOOSEN, next)
        assertTrue("first tap $t s after the buzz", t >= 0.8f - FRAME && t < 0.8f + 2 * FRAME)
    }

    @Test
    fun `held while its own sound plays, the time counts and nothing is forgotten`() {
        // A tap, then 0.4 s held (the sound guide's sound and its tail): the next tap 0.7 s after the first, not afresh.
        assertEquals(GuidePulse.TIGHTEN, guide.update(GuideCue.TIGHTEN, -40f, E2, FRAME))
        val held = (0.4f / FRAME).toInt()
        repeat(held) { guide.hold(FRAME) }
        val played = run(GuideCue.TIGHTEN, -40f, 1f)
        assertEquals(GuidePulse.TIGHTEN, played.first().second)
        assertEquals(0.7f - (held + 1) * FRAME, played.first().first, FRAME + 1e-4f)
    }

    @Test
    fun `a long in-tune sound held over doesn't ring again for the same note`() {
        assertEquals(listOf(GuidePulse.IN_TUNE), run(GuideCue.IN_TUNE, 0f, FRAME).map { it.second })
        // A 2 s bell and its tail, longer than the 1.5 s after which a note in tune again would ring again.
        repeat((2.3f / FRAME).toInt()) { guide.hold(FRAME) }
        assertTrue(run(GuideCue.IN_TUNE, 0f, 2f).isEmpty())
    }

    @Test
    fun `reset forgets the note`() {
        run(GuideCue.IN_TUNE, 0f, 1f)
        guide.reset()
        assertEquals(listOf(GuidePulse.IN_TUNE), run(GuideCue.IN_TUNE, 0f, 1f).map { it.second })
    }

    private companion object {
        /** 1024 samples at 48 kHz, the tuner's hop. */
        const val FRAME = 1024f / 48_000f
        const val E2 = 40
        const val A2 = 45
    }
}

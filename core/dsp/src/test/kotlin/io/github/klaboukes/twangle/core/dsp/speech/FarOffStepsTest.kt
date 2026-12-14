package io.github.klaboukes.twangle.core.dsp.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** Phase 99, *A string far off*: how far off a reading is said, and how often a string being wound up hears it. */
class FarOffStepsTest {

    /** The counts [cents] are said as, one after another, each held from the one before. */
    private fun counts(vararg cents: Float): List<Int> {
        var count = 0
        return cents.map { FarOffSteps.of(it, count).also { next -> count = next } }
    }

    @Test
    fun `within a half step the cents are said`() {
        for (cents in listOf(0f, -12f, 30f, -99.9f, 99f)) assertEquals("$cents", 0, FarOffSteps.of(cents, 0))
    }

    @Test
    fun `beyond a half step the nearest count of half steps, either way`() {
        assertEquals(1, FarOffSteps.of(-100f, 0))
        assertEquals(1, FarOffSteps.of(140f, 0))
        assertEquals(2, FarOffSteps.of(-150f, 0))
        assertEquals(7, FarOffSteps.of(-700f, 0))
        assertEquals(7, FarOffSteps.of(-730f, 0))
        assertEquals(FarOffSteps.OCTAVE, FarOffSteps.of(-1200f, 0))
        assertEquals(0, FarOffSteps.of(Float.NaN, 3))
    }

    /** A reading wobbling across the line between two counts (a pluck's pitch sinking as it dies away) keeps its count. */
    @Test
    fun `a wobble across a line between two counts keeps the count`() {
        assertEquals(List(7) { 7 }, counts(-700f, -660f, -640f, -655f, -636f, -664f, -651f))
        assertEquals(List(5) { 1 }, counts(-120f, -90f, -110f, -86f, -100f))
    }

    @Test
    fun `the count moves on 15 cents past the middle, and back to cents below 85`() {
        assertEquals(listOf(7, 7, 6, 6, 5), counts(-700f, -636f, -634f, -540f, -534f))
        assertEquals(listOf(2, 1, 1, 0), counts(-200f, -134f, -86f, -84f))
        // Further off too: the player turning the wrong way hears it.
        assertEquals(listOf(3, 3, 4), counts(-300f, -364f, -366f))
    }

    @Test
    fun `a jump skips the counts between`() {
        assertEquals(listOf(9, 4, 0), counts(-900f, -420f, -40f))
    }

    // --- The pacing: FarOffSteps through SpokenReadingThrottle, a frame every ~21 ms as the tuner sends them. ---

    private val frameMillis = 21L

    /** What TalkBack is given, as (when, count) pairs, while a string goes through [centsAt] for [millis]. */
    private fun said(millis: Long, centsAt: (Long) -> Float): List<Pair<Long, Int>> {
        val throttle = SpokenReadingThrottle(readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS)
        val said = mutableListOf<Pair<Long, Int>>()
        var count = 0
        var waitingSince = -1L
        var waitingFor: Pair<String, SpokenReadingKey>? = null
        var now = 0L
        while (now <= millis) {
            val cents = centsAt(now)
            count = FarOffSteps.of(cents, count)
            val text = if (count > 0) "Tighten, about $count half steps flat" else "Tighten, ${-cents.toInt()} cents flat"
            val key = SpokenReadingKey("D3", SpokenSide.FLAT, farOff = count)
            // As PacedSpeech does: a new text starts a wait; the wait done, it is published.
            if (waitingFor?.first != text) {
                val delay = throttle.delayFor(text, key, now)
                waitingFor = if (delay == null) null else text to key
                waitingSince = if (delay == null) -1 else now + delay
            }
            if (waitingFor != null && now >= waitingSince) {
                throttle.publish(waitingFor.first, waitingFor.second, now)
                said += now to waitingFor.second.farOff
                waitingFor = null
            }
            now += frameMillis
        }
        return said
    }

    @Test
    fun `a string wound up slowly hears each half step nearer`() {
        // From 7 half steps flat to the note in 21 s: a half step every 3 s.
        val said = said(22_000) { now -> -700f + now / 30f }
        assertEquals(listOf(7, 6, 5, 4, 3, 2, 1, 0), said.map { it.second })
    }

    @Test
    fun `wound up fast it is said no oftener than every 2 seconds, the latest count each time`() {
        // A half step every 0.5 s.
        val said = said(4_000) { now -> -700f + now / 5f }
        for ((before, after) in said.zipWithNext()) {
            assertTrue("${after.first - before.first} ms between $before and $after", after.first - before.first >= SpokenReadingThrottle.DEFAULT_REPEAT_MILLIS)
        }
        assertEquals(7, said.first().second)
        assertTrue("counts only come nearer: $said", said.map { it.second }.zipWithNext().all { (a, b) -> b < a })
    }

    @Test
    fun `a string held far off with its pitch wobbling is said once`() {
        // 6.5 half steps flat, ±12 cents: across the line between 6 and 7, never 15 cents past it.
        val said = said(20_000) { now -> -650f + 12f * sin(now / 300.0).toFloat() }
        assertEquals(1, said.size)
    }

    @Test
    fun `near the note nothing changes, the cents moving are never said again`() {
        val said = said(10_000) { now -> -60f + now / 200f }
        assertEquals(listOf(0), said.map { it.second })
    }
}

package io.github.klaboukes.twangle.core.dsp.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenReadingThrottleTest {

    private val throttle = SpokenReadingThrottle(settleMillis = 400, listeningSettleMillis = 1_500, repeatMillis = 2_000)

    @Test
    fun `the next string is said soon as it comes, and after that only once a drop-out has lasted`() {
        val inTune = SpokenReadingKey("E2", SpokenSide.IN_TUNE)
        val next = "Next: fifth string, A 2"
        throttle.publish("Play the sixth string, E 2", null, 0)
        throttle.publish("In tune, E 2, 1 of 6 tuned", inTune, 1_000)
        assertEquals(400L, throttle.delayFor(next, null, 5_000, prompt = true))
        throttle.publish(next, null, 5_400)
        assertTrue(throttle.announced)
        throttle.publish("Tighten, A 2, 12 cents flat", SpokenReadingKey("A2", SpokenSide.FLAT), 8_000)
        assertEquals(1_500L, throttle.delayFor(next, null, 10_000, prompt = true))
    }

    /** As the phone paces a plucked note: heard settling for 1.2 s first. */
    private fun settling() = SpokenReadingThrottle(readingSettleMillis = 300, noteSettleMillis = 1_200).also { it.publish("Play a string", null, 0) }

    @Test
    fun `a plucked note is heard settling before its first reading, what changes after that is said at once`() {
        val paced = settling()
        assertEquals(1_200L, paced.delayFor("Loosen, E 2, 6 cents sharp", eSharp, 1_000))
        assertEquals(700L, paced.delayFor("Loosen, E 2, 4 cents sharp", eSharp, 1_500))
        // Settled into tune meanwhile: only that is said, still 1.2 s after the pluck.
        assertEquals(500L, paced.delayFor("In tune, E 2", eInTune, 1_700))
        paced.publish("In tune, E 2", eInTune, 2_200)
        assertFalse(paced.holdsUnsaid)
        assertEquals("the peg turned", 300L, paced.delayFor("Loosen, E 2, 9 cents sharp", eSharp, 3_000))
        // Another string, and the same one after a silence, are plucks of their own.
        assertEquals(1_200L, paced.delayFor("Tighten, A 2, 9 cents flat", SpokenReadingKey("A2", SpokenSide.FLAT), 4_000))
        paced.delayFor("Play a string", null, 4_500)
        assertEquals(1_200L, paced.delayFor("Tighten, A 2, 9 cents flat", SpokenReadingKey("A2", SpokenSide.FLAT), 5_000))
    }

    @Test
    fun `a reading held back is said as soon as it may be, and not when its note dies away`() {
        val paced = settling()
        paced.hold(eInTune, 1_000)
        paced.hold(eInTune, 1_900)
        // In tune for a second: its time has run, only the note's settling is left.
        assertEquals(200L, paced.delayFor("In tune, E 2", eInTune, 2_000))
        val passing = settling()
        passing.delayFor("Tighten, E 2, 6 cents flat", eFlat, 1_000)
        passing.hold(eInTune, 1_700)
        passing.delayFor("Play a string", null, 2_000)
        assertFalse("neither the old word nor in tune", passing.holdsUnsaid)
    }

    @Test
    fun `a drop-out doesn't start the wait again`() {
        val paced = settling()
        paced.delayFor("Loosen, E 2, 6 cents sharp", eSharp, 1_000)
        paced.delayFor("Play a string", null, 1_600)
        assertEquals(400L, paced.delayFor("Loosen, E 2, 5 cents sharp", eSharp, 1_800))
    }

    @Test
    fun `a note that dies away before it has settled has its last reading said then`() {
        val paced = settling()
        paced.delayFor("Loosen, E 2, 6 cents sharp", eSharp, 1_000)
        paced.delayFor("Loosen, E 2, 4 cents sharp", eSharp, 1_600)
        assertTrue(paced.holdsUnsaid)
        paced.delayFor("Play a string", null, 1_700)
        val unsaid = paced.takeUnsaid()
        assertEquals("Loosen, E 2, 4 cents sharp", unsaid?.text)
        assertEquals(eSharp, unsaid?.key)
        assertNull("once", paced.takeUnsaid())
    }

    @Test
    fun `a blip whose word hadn't lasted is not said when it dies away`() {
        val paced = settling()
        paced.delayFor("Loosen, E 2, 6 cents sharp", eSharp, 1_000)
        paced.delayFor("Play a string", null, 1_200)
        assertNull(paced.takeUnsaid())
        paced.delayFor("E 2, 1 cent sharp", SpokenReadingKey("E2", null), 3_000)
        paced.delayFor("Play a string", null, 3_900)
        assertNull("no word", paced.takeUnsaid())
    }

    private fun publishAt(text: String, key: Any?, now: Long) {
        assertEquals(0L, throttle.delayFor(text, key, now))
        throttle.publish(text, key, now)
    }

    @Test
    fun `the first reading is spoken straight away`() {
        assertEquals(0L, throttle.delayFor("E 2, 3 cents flat", "E2", 0))
    }

    @Test
    fun `the same text again needs nothing`() {
        publishAt("E 2, 3 cents flat", "E2", 0)
        assertNull(throttle.delayFor("E 2, 3 cents flat", "E2", 5_000))
    }

    @Test
    fun `another text in the same situation is spoken at most every 2 seconds`() {
        // Listen's tempo, keyed by whether it has one: the number moving is said every 2 s.
        publishAt("Listening, 118 beats a minute", true, 0)
        assertEquals(1_500L, throttle.delayFor("Listening, 120 beats a minute", true, 500))
        assertEquals(500L, throttle.delayFor("Listening, 121 beats a minute", true, 1_500))
        assertEquals(0L, throttle.delayFor("Listening, 121 beats a minute", true, 2_100))
    }

    /**
     * With nothing played, a tip that comes and goes with the room's sounds ("Play a bit louder") is said the first
     * time; the waiting line coming back, and the tip again, are only held for a touch (Phase 81: on the Xiaomi TalkBack
     * said them in turn every few seconds, its own voice clearing the tip it had just said).
     */
    @Test
    fun `a tip flipping with the waiting line is said once`() {
        publishAt("Play a string", null, 0)
        throttle.publish("Play a bit louder", null, 3_000)
        assertTrue("the tip is new", throttle.announced)
        for (now in listOf(6_000L, 9_000L, 12_000L)) {
            throttle.publish("Play a string", null, now)
            assertFalse("Play a string at $now ms", throttle.announced)
            throttle.publish("Play a bit louder", null, now + 1_500)
            assertFalse("the tip again at ${now + 1_500} ms", throttle.announced)
        }
        // Something the player did: said.
        throttle.publish("Play the A string", null, 20_000)
        assertTrue(throttle.announced)
        // A reading is said as ever.
        throttle.publish("Tighten, E 2, 12 cents flat", SpokenReadingKey("E2", SpokenSide.FLAT), 22_000)
        assertTrue(throttle.announced)
    }

    private val eFlat = SpokenReadingKey("E2", SpokenSide.FLAT)
    private val eSharp = SpokenReadingKey("E2", SpokenSide.SHARP)
    private val eInTune = SpokenReadingKey("E2", SpokenSide.IN_TUNE)

    @Test
    fun `a reading's cents moving never change what TalkBack was given`() {
        publishAt("Tighten, E 2, 12 cents flat", eFlat, 0)
        for ((now, cents) in listOf(500L to 11, 2_500L to 14, 10_000L to 9, 60_000L to 3)) {
            assertNull("$cents cents flat at $now ms", throttle.delayFor("Tighten, E 2, $cents cents flat", eFlat, now))
        }
        assertEquals("Tighten, E 2, 12 cents flat", throttle.published)
    }

    // Until 2026-12-22 the second blip counted as having lasted since the first, and was said at once.
    @Test
    fun `a second blip within the same text is held as long as the first`() {
        publishAt("Tighten, E 2, 12 cents flat", eFlat, 0)
        assertEquals(400L, throttle.delayFor("Loosen, E 2, 1 cent sharp", eSharp, 3_000))
        assertNull("back before it had lasted", throttle.delayFor("Tighten, E 2, 12 cents flat", eFlat, 3_100))
        assertEquals(400L, throttle.delayFor("Loosen, E 2, 1 cent sharp", eSharp, 5_000))
        assertEquals("only once it lasts", 100L, throttle.delayFor("Loosen, E 2, 2 cents sharp", eSharp, 5_300))
        // A drop-out too: the string heard again in between starts its wait over.
        throttle.publish("Tighten, E 2, 12 cents flat", eFlat, 6_000)
        assertEquals(1_500L, throttle.delayFor("Play a string", null, 7_000))
        assertNull(throttle.delayFor("Tighten, E 2, 12 cents flat", eFlat, 7_200))
        assertEquals(1_500L, throttle.delayFor("Play a string", null, 9_000))
    }

    @Test
    fun `a tip or the trail's motion coming is a new situation, its cents moving are not`() {
        publishAt("Tighten, E 2, 12 cents flat", eFlat, 0)
        val wavering = eFlat.copy(words = "wavering")
        assertEquals(400L, throttle.delayFor("Tighten, E 2, 12 cents flat, wavering", wavering, 3_000))
        throttle.publish("Tighten, E 2, 12 cents flat, wavering", wavering, 3_400)
        assertNull(throttle.delayFor("Tighten, E 2, 15 cents flat, wavering", wavering, 9_000))
    }

    @Test
    fun `a played note is spoken once it has settled, with its cents of then`() {
        publishAt("Play a string", null, 0)
        // The pluck's first moment, before the word says which way: not said yet (Phase 94: not before a second).
        val unsettled = SpokenReadingKey("E2", null)
        assertEquals(1_000L, throttle.delayFor("E 2, 20 cents flat", unsettled, 1_000))
        // The word settles 200 ms in: a new situation, said 400 ms after that, with the cents it has then.
        assertEquals(400L, throttle.delayFor("Tighten, E 2, 15 cents flat", eFlat, 1_200))
        assertEquals(100L, throttle.delayFor("Tighten, E 2, 13 cents flat", eFlat, 1_500))
        throttle.publish("Tighten, E 2, 12 cents flat", eFlat, 1_600)
        assertNull(throttle.delayFor("Tighten, E 2, 11 cents flat", eFlat, 1_700))
    }

    @Test
    fun `in tune, Tighten to Loosen and a new note are each spoken`() {
        publishAt("Tighten, E 2, 12 cents flat", eFlat, 0)
        assertEquals(400L, throttle.delayFor("In tune, E 2", eInTune, 1_000))
        throttle.publish("In tune, E 2", eInTune, 1_400)
        assertNull(throttle.delayFor("In tune, E 2", eInTune, 3_000))
        assertEquals(400L, throttle.delayFor("Loosen, E 2, 8 cents sharp", eSharp, 5_000))
        throttle.publish("Loosen, E 2, 8 cents sharp", eSharp, 5_400)
        assertEquals(400L, throttle.delayFor("Tighten, E 2, 12 cents flat", eFlat, 6_000))
        throttle.publish("Tighten, E 2, 12 cents flat", eFlat, 6_400)
        assertEquals(400L, throttle.delayFor("Tighten, A 2, 5 cents flat", SpokenReadingKey("A2", SpokenSide.FLAT), 7_000))
    }

    @Test
    fun `a side that doesn't last 400 ms isn't spoken, and coming back says nothing new`() {
        publishAt("Tighten, E 2, 3 cents flat", eFlat, 0)
        assertEquals(400L, throttle.delayFor("Loosen, E 2, 2 cents sharp", eSharp, 1_000))
        // Back before it settled: the reading TalkBack has stays.
        assertNull(throttle.delayFor("Tighten, E 2, 4 cents flat", eFlat, 1_200))
        assertEquals("Tighten, E 2, 3 cents flat", throttle.published)
    }

    @Test
    fun `the same note plucked again after Play a string is spoken again`() {
        publishAt("Tighten, E 2, 12 cents flat", eFlat, 0)
        throttle.publish("Play a string", null, 3_000)
        assertEquals(400L, throttle.delayFor("Tighten, E 2, 9 cents flat", eFlat, 4_000))
    }

    @Test
    fun `a new note is spoken once it has lasted 400 ms`() {
        publishAt("E 2, 3 cents flat", "E2", 0)
        assertEquals(400L, throttle.delayFor("A 2, 5 cents sharp", "A2", 100))
        // The cents changing doesn't restart the wait; the note is still new.
        assertEquals(200L, throttle.delayFor("A 2, 4 cents sharp", "A2", 300))
    }

    @Test
    fun `becoming in tune counts as a new situation`() {
        publishAt("E 2, 6 cents flat", "E2/false", 0)
        assertEquals(400L, throttle.delayFor("In tune, E 2", "E2/true", 100))
    }

    @Test
    fun `losing the note is spoken only after 1·5 s, so short drop-outs stay quiet`() {
        publishAt("In tune, E 2", "E2/true", 0)
        assertEquals(1_500L, throttle.delayFor("Play a string", null, 3_000))
        // The note comes back before that: back to the same situation, nothing new to say.
        assertNull(throttle.delayFor("In tune, E 2", "E2/true", 3_200))
    }

    @Test
    fun `turning past the note is a new situation, spoken after 400 ms`() {
        publishAt("E 2, 12 cents flat", "E2/flat", 0)
        assertEquals(400L, throttle.delayFor("E 2, 12 cents sharp", "E2/sharp", 100))
    }

    @Test
    fun `the hint after a pluck dies away is published but not announced again`() {
        publishAt("Play a string", null, 0)
        assertTrue("the first hint is said", throttle.announced)
        throttle.publish("In tune, E 2", "E2/in tune", 1_000)
        assertTrue(throttle.announced)
        throttle.publish("Play a string", null, 4_500)
        assertEquals("Play a string", throttle.published)
        assertFalse("said once is enough", throttle.announced)
        // The next pluck is said as ever.
        throttle.publish("A 2, 5 cents sharp", "A2/sharp", 6_000)
        assertTrue(throttle.announced)
    }

    @Test
    fun `other words with no note are announced`() {
        publishAt("Play a string", null, 0)
        throttle.publish("In tune, E 2", "E2/in tune", 1_000)
        throttle.publish("Play a bit louder", null, 4_500)
        assertTrue("a tip is new", throttle.announced)
        // Straight from one text with no note to another: the player changed something (a string locked).
        throttle.publish("Play the A string", null, 8_000)
        assertTrue(throttle.announced)
    }

    /**
     * Phase 99: the tuner's first opening under a screen reader says how its helpers work, then what to play. That text
     * stands for the bare hint, so the hint after the first pluck dies away is said already.
     */
    @Test
    fun `a no-note text standing for the hint makes the hint said already`() {
        assertEquals(0L, throttle.delayFor("Taps help you. Play the E 2 string", null, 0))
        throttle.publish("Taps help you. Play the E 2 string", null, 0, standsFor = "Play the E 2 string")
        assertTrue("the first text is said", throttle.announced)
        throttle.publish("Tighten, E 2, 12 cents flat", "E2/flat", 3_000)
        throttle.publish("Play the E 2 string", null, 6_000)
        assertFalse("said with the first text", throttle.announced)
        // The next string's hint is new.
        throttle.publish("Tighten, E 2, 1 cent flat", "E2/flat", 8_000)
        throttle.publish("Next: A 2", null, 12_000)
        assertTrue(throttle.announced)
    }

    @Test
    fun `a text standing for the hint said just before it is still announced`() {
        publishAt("Play the E 2 string", null, 0)
        throttle.publish("Taps help you. Play the E 2 string", null, 1_500, standsFor = "Play the E 2 string")
        assertTrue("its own words are new", throttle.announced)
        throttle.publish("Tighten, E 2, 12 cents flat", "E2/flat", 3_000)
        throttle.publish("Play the E 2 string", null, 6_000)
        assertFalse(throttle.announced)
    }

    /**
     * Phase 94: the note and cents alone, before the word has settled, aren't said ahead of the word. A pluck's word
     * comes 0.2 to 0.5 s in; a reading still without one after a second is said as it is.
     */
    @Test
    fun `a reading without its word waits a second, so the word is what is said first`() {
        publishAt("Play a string", null, 0)
        val unsettled = SpokenReadingKey("E2", null)
        assertEquals(1_000L, throttle.delayFor("E 2, 2 cents flat", unsettled, 1_000))
        // In tune comes 300 ms in, before that: only it is said.
        assertEquals(400L, throttle.delayFor("In tune, E 2", eInTune, 1_300))
        throttle.publish("In tune, E 2", eInTune, 1_700)
        // A note that never settles on a word is still said, after a second.
        throttle.publish("Play a string", null, 5_000)
        assertEquals(1_000L, throttle.delayFor("A 2, 1 cent sharp", SpokenReadingKey("A2", null), 6_000))
        assertEquals(200L, throttle.delayFor("A 2, 2 cents sharp", SpokenReadingKey("A2", null), 6_800))
    }

    /** The phone's readings, whose word is held steady already, wait less than other new situations (Phase 94). */
    @Test
    fun `a reading may settle sooner than other texts`() {
        val phone = SpokenReadingThrottle(readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS)
        phone.publish("Play a string", null, 0)
        assertEquals(300L, phone.delayFor("Tighten, E 2, 12 cents flat", eFlat, 1_000))
        // Other texts with a situation of their own (Listen's tempo) keep the 400 ms.
        assertEquals(400L, phone.delayFor("Listening, 120 beats a minute", true, 2_000))
        // A reading without its word still waits its second.
        assertEquals(1_000L, phone.delayFor("E 2, 12 cents flat", SpokenReadingKey("E2", null), 3_000))
    }

    @Test
    fun `a reading of the note said last is the same note, through Play a string`() {
        publishAt("Tighten, E 2, 30 cents flat", eFlat, 0)
        assertFalse(throttle.sameNote)
        throttle.publish("In tune, E 2", eInTune, 1_400)
        assertTrue(throttle.sameNote)
        throttle.publish("Play a string", null, 3_000)
        assertFalse("not a reading", throttle.sameNote)
        throttle.publish("Tighten, E 2, 9 cents flat", eFlat, 4_400)
        assertTrue(throttle.sameNote)
    }

    @Test
    fun `another note, and back, is said whole each time`() {
        publishAt("Tighten, E 2, 30 cents flat", eFlat, 0)
        throttle.publish("Tighten, A 2, 5 cents flat", SpokenReadingKey("A2", SpokenSide.FLAT), 1_400)
        assertFalse(throttle.sameNote)
        throttle.publish("Loosen, E 2, 8 cents sharp", eSharp, 3_000)
        assertFalse(throttle.sameNote)
    }

    @Test
    fun `texts that aren't readings are never the same note`() {
        publishAt("Listening, 118 beats a minute", true, 0)
        throttle.publish("Listening, 121 beats a minute", true, 2_000)
        assertFalse(throttle.sameNote)
    }
    /**
     * Phase 99, *A string far off*: a reading far off its string whose half steps alone moved is said again once it has
     * held the settle time, and no sooner than 2 s after the reading before it; the cents alone still never.
     */
    @Test
    fun `a far-off string a half step nearer is said again at the steady pace`() {
        val seven = SpokenReadingKey("D3", SpokenSide.FLAT, farOff = 7)
        val six = seven.copy(farOff = 6)
        publishAt("Tighten, D 3, about 7 half steps flat", seven, 0)
        assertNull("the cents alone", throttle.delayFor("Tighten, D 3, about 7 half steps flat ", seven, 900))
        // Six half steps at 1 s: not before 2 s after the last.
        assertEquals(1_000L, throttle.delayFor("Tighten, about 6 half steps flat", six, 1_000))
        // At 5 s, long after: once it has held the settle time.
        val later = SpokenReadingThrottle(settleMillis = 400, repeatMillis = 2_000)
        later.publish("Tighten, D 3, about 7 half steps flat", seven, 0)
        assertEquals(400L, later.delayFor("Tighten, about 6 half steps flat", six, 5_000))
        assertTrue(six.onlyFarOffMovedFrom(seven))
        assertFalse("another side is a new situation", six.copy(side = SpokenSide.SHARP).onlyFarOffMovedFrom(seven))
        assertFalse(seven.onlyFarOffMovedFrom(seven))
    }
}

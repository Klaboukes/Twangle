package io.github.klaboukes.twangle.feature.tuner.components

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.pitch.Clarity
import io.github.klaboukes.twangle.core.dsp.pitch.PitchChain
import io.github.klaboukes.twangle.core.dsp.recordings.WavFile
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingKey
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import io.github.klaboukes.twangle.core.dsp.speech.SpokenSide
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.feature.tuner.PitchReading
import io.github.klaboukes.twangle.feature.tuner.TuneWord
import io.github.klaboukes.twangle.feature.tuner.TunerInterpreter
import io.github.klaboukes.twangle.feature.tuner.TunerOptions
import io.github.klaboukes.twangle.feature.tuner.TunerUiState
import io.github.klaboukes.twangle.feature.tuner.TuningCue
import io.github.klaboukes.twangle.feature.tuner.tuneWordFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What TalkBack would say after a real pluck, and when (Phase 94): the 30 real recordings of `:core:dsp`'s
 * fixtures (docs/architecture/testing.md, *Real recordings*: the owner's guitar, tuned, six strings, a pick and a
 * finger, a quiet room and a TV on), each heard as if the guitar were detuned −25 to +25 cents (A4 moved, which moves
 * every target), 1,530 plucks. Each goes through the tuner as on the phone, frame by frame: [PitchChain] →
 * [TunerInterpreter] (the smoothing, the string, the word held steady by `SteadyHint`) → the word under the lens
 * ([tuneWordFor]) → the reading's situation ([spokenReadingKey]) → [SpokenReadingThrottle], timed by the frames, as
 * `PacedSpeech` runs it on the clock.
 *
 * It decides how soon the phone may say a reading ([SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS]): sooner, but never
 * the pluck's first wobble (the attack's word, then the settled one, two readings in its first second), and never the
 * note and cents alone a moment before the word. And it holds what Phase 97's calm start did to the first word: no
 * later, and the settled one nearly twice as often.
 *
 * Every figure is at the window everyone has since Phase 97's *The in-tune window* (in tune within 2 cents, left past
 * 4), where they were measured at 5 cents before; what moved with it is named at each test. For that item it also
 * says the same plucks at windows of 3 and 5 cents ([Window]), and holds the word line's *in tune* against the copy
 * `:core:dsp`'s `InTuneWindowTest` measures with.
 */
class SpokenPluckTest {

    /** One recorded pluck's raw readings, one a hop. */
    private class Take(val name: String, val hopSeconds: Float, val readings: List<PitchReading>)

    /**
     * What one pluck had said: when (ms after its first reading) and in which situation; when its first reading came
     * ([firstReadingMs] into the recording), and the side its word was on two seconds after that ([settledSide]).
     */
    private class Said(
        val name: String,
        val offsetCents: Int,
        val readings: List<Pair<Long, SpokenReadingKey>>,
        val firstReadingMs: Long,
        val settledSide: SpokenSide?,
        /** How far the first reading said was from where the string rang 1.5 to 2.5 s after the first reading, in cents. */
        val firstOffCents: Float?,
        /** Where it rang then. */
        val settledCents: Float?,
    ) {
        val wordless: Boolean get() = readings.any { it.second.side == null }
        val twoInFirstSecond: Boolean get() = readings.count { it.first < FIRST_SECOND_MS } >= 2
        val firstWordMs: Long? get() = readings.firstOrNull { it.second.side != null }?.first

        /** The first word, in ms into the recording: the pluck is at the same moment whatever the tuner does. */
        val firstWordAtMs: Long? get() = firstWordMs?.let { firstReadingMs + it }

        /** Whether the first word said was not the one the reading settled on. */
        val firstWordWrong: Boolean get() = readings.firstOrNull { it.second.side != null }?.let { it.second.side != settledSide } ?: false
        override fun toString() = "$name at $offsetCents cents: ${readings.map { "${it.second.side}@${it.first}" }}"
    }

    @Test
    fun `no reading is said before its word`() {
        val wordless = sayAll(::phone).filter { it.wordless }
        assertTrue("said without the word: ${wordless.take(5)}", wordless.isEmpty())
        // Before Phase 94 some were: the note and cents alone, then the word a moment later.
        assertTrue(sayAll(::before).count { it.wordless } > 0)
    }

    @Test
    fun `the phone says the word sooner, and no more plucks say two readings in their first second`() {
        val now = sayAll(::phone)
        val then = sayAll(::before)
        val twiceNow = now.count { it.twoInFirstSecond }
        val twiceThen = then.count { it.twoInFirstSecond }
        val soonerMs = meanFirstWordMs(then) - meanFirstWordMs(now)
        println(
            "Phase 94 pacing on ${now.size} plucks: the first word ${meanFirstWordMs(then).roundToInt()} → " +
                "${meanFirstWordMs(now).roundToInt()} ms after the first reading; two readings in the first second: " +
                "$twiceThen → $twiceNow",
        )
        assertTrue("two readings in the first second: $twiceNow now, $twiceThen before", twiceNow <= twiceThen)
        assertTrue("the first word ${soonerMs.roundToInt()} ms sooner", soonerMs >= 80.0)
    }

    /**
     * Why not lower, when Phase 94 chose it: a pluck's attack held its word about that long, so the wobble would be
     * said (187 plucks against 47 at today's window of 2 cents; 233 against 41 at the 5 cents of then). Since Phase
     * 97's calm start the first reading comes after the attack, and a little lower says a second reading only a little
     * more often (92 against 87): the pacing could come down by what that is worth, and was left as it is.
     */
    @Test
    fun `a little lower would say the pluck's first wobble, before the calm start`() {
        fun lower() = SpokenReadingThrottle(readingSettleMillis = 250)
        val twiceLowerThen = sayAll(takesBefore, ::lower).count { it.twoInFirstSecond }
        val twiceThen = sayAll(takesBefore, ::phone).count { it.twoInFirstSecond }
        assertTrue("before the calm start, 250 ms: $twiceLowerThen plucks say two readings in their first second, 300 ms: $twiceThen", twiceLowerThen > 3 * twiceThen)
        val twiceLower = sayAll(::lower).count { it.twoInFirstSecond }
        val twiceNow = sayAll(::phone).count { it.twoInFirstSecond }
        println("A pacing of 250 ms, two readings in the first second: before the calm start $twiceLowerThen (300 ms: $twiceThen), now $twiceLower (300 ms: $twiceNow)")
        assertTrue("250 ms: $twiceLower plucks say two readings in their first second, 300 ms: $twiceNow", twiceLower >= twiceNow)
    }

    /**
     * The wait for a settled reading (the owner's guitar check, 2026-12-15: TalkBack said the pluck's first moment, and
     * the microphone, set aside while it talks, never heard the string settle). With it the first reading said is close
     * to where the string rings 1.5 to 2.5 s on, where at once two plucks in three were further off than the in-tune
     * window is wide; all but one pluck is still said, a short one as it dies away; and the first word is seldom another than
     * the settled one.
     */
    @Test
    fun `the first reading said is where the string settles`() {
        fun List<Said>.off() = mapNotNull { it.firstOffCents }.sorted()
        fun List<Float>.over(cents: Float) = 100f * count { it > cents } / size
        val line = StringBuilder("The wait for a settled reading:")
        for (wait in listOf(0L, 600L, 800L, 1_000L, 1_200L, 1_500L)) {
            val said = sayAll { SpokenReadingThrottle(readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS, noteSettleMillis = wait).waiting() }
            val off = said.off()
            line.append(" $wait ms: median ${off[off.size / 2]} c, over 2 c ${off.over(2f).roundToInt()} %, another word ${said.count { it.firstWordWrong }};")
        }
        println(line)
        val atOnce = sayAll { phone().waiting() }
        val settled = sayAll { settled().waiting() }
        // One of the 1,530, with the TV on, whose word never lasted before it went.
        assertTrue("the plucks not said: ${settled.filter { it.readings.isEmpty() }}", settled.count { it.readings.isEmpty() } <= 1)
        assertTrue("at once ${atOnce.off().over(2f)} % over 2 cents", atOnce.off().over(2f) > 60f)
        assertTrue("settled ${settled.off().over(2f)} % over 2 cents", settled.off().over(2f) < 12f)
        assertTrue("settled, the median ${settled.off().let { it[it.size / 2] }} cents", settled.off().let { it[it.size / 2] } < 1f)
        assertTrue("another word first: ${settled.count { it.firstWordWrong }}", settled.count { it.firstWordWrong } < atOnce.count { it.firstWordWrong } / 2)
    }

    /**
     * "In tune" is said once the string has stayed there for a second (2026-12-15). On the recordings a string whose
     * settled pitch is within a cent of its target still hears it on nearly every pluck, while one 3 cents or more off
     * hardly ever does.
     */
    @Test
    fun `in tune is said for a string that stays there`() {
        val said = sayAll(takes, { settled().waiting() }, holds = true)
        val near = said.filter { abs(it.settledCents ?: Float.NaN) <= 1f }
        val off = said.filter { abs(it.settledCents ?: 0f) >= 3f }
        fun Said.inTuneMs() = readings.firstOrNull { it.second.side == SpokenSide.IN_TUNE }?.first
        val times = near.mapNotNull { it.inTuneMs() }.sorted()
        val wrongly = off.count { it.inTuneMs() != null }
        println(
            "In tune said once it stayed: ${times.size} of ${near.size} plucks within a cent, the median ${times[times.size / 2]} ms, nine in ten by " +
                "${times[times.size * 9 / 10]} ms after the first reading; $wrongly of ${off.size} plucks 3 cents or more off; " +
                "no reading said ${said.count { it.readings.isEmpty() }}; not said by: ${near.filter { it.inTuneMs() == null }.groupingBy { it.name }.eachCount()}",
        )
        assertTrue("${times.size} of ${near.size}", times.size >= near.size * 8 / 10)
        assertTrue("$wrongly of ${off.size}", wrongly <= off.size / 50)
    }

    @Test
    fun `every recording is heard`() {
        assertEquals(30, takes.size)
        assertTrue(sayAll(::phone).all { it.readings.isNotEmpty() })
    }

    /**
     * Phase 97's calm start (`FundamentalLead`: a pluck's first reading waits for its attack to pass, so it shows 0.21
     * to 0.24 s after the pluck where it was 0.10 to 0.20, and is the one that stays). The word under the lens waits
     * 0.2 s for its side to hold and TalkBack 0.3 s more: counted from the first reading, the first word came 80 ms
     * later than before. So the word's wait counts the attack already heard (`TunerInterpreter`), and the first word
     * comes a little sooner than before (35 ms). It was not the settled word on 216 of the 1,530 plucks and is not on 116.
     *
     * The price, named: a second reading in the first second on 87 plucks where it was 47, and on 78 by the same
     * moment after the pluck (a second after the first reading as it came before the calm start). With the attack not
     * counted it stays 47, and the first word comes 78 ms later than before. A second reading is another word: the
     * reading crossed an edge of the in-tune window inside that second, as a string that starts sharp and settles
     * does. The direction now shows with the first reading, its 0.2 s already counted, where it had to hold 0.2 s
     * after it, so on those plucks the first word is said before the crossing and the next after it.
     *
     * Those are the figures at the window of 2 cents everyone has since *The in-tune window*. At the 5 cents this was
     * first measured at they were 18 ms sooner, 286 and 129, 81 and 41 (73 by the same moment). So two limits moved
     * with the window, both named in the pull request: the wrong first words came down from 135 allowed to 120 and
     * are held to 55 % of what they were before the calm start, where at 5 cents they were held to half (116 of 216
     * is 54 %; 129 of 286 was 45 %: the narrow window had fewer wrong first words to begin with, since fewer plucks
     * start inside it); and the second readings went from 85 allowed to the 90 the window of 2 cents already had.
     */
    @Test
    fun `with the calm start the first word comes no later and is the settled one more often`() {
        val now = sayAll(::phone)
        val then = sayAll(takesBefore, ::phone)
        val uncounted = sayAll(takes, ::phone, countAttack = false)
        fun atMs(said: List<Said>) = said.mapNotNull { it.firstWordAtMs }.average()
        fun readingAtMs(said: List<Said>) = said.map { it.firstReadingMs }.average()
        val wrongNow = now.count { it.firstWordWrong }
        val wrongThen = then.count { it.firstWordWrong }
        val twiceNow = now.count { it.twoInFirstSecond }
        val twiceThen = then.count { it.twoInFirstSecond }
        // The same, to the same moment after the pluck: a second after the first reading as it came before the calm start.
        val twiceBySameMoment = now.zip(then).count { (a, b) -> a.readings.count { a.firstReadingMs + it.first < b.firstReadingMs + FIRST_SECOND_MS } >= 2 }
        println(
            "Phase 97's calm start on ${now.size} plucks: the first reading ${(readingAtMs(now) - readingAtMs(then)).roundToInt()} ms " +
                "later, the first word ${(atMs(now) - atMs(then)).roundToInt()} ms later (${meanFirstWordMs(then).roundToInt()} → " +
                "${meanFirstWordMs(now).roundToInt()} ms after the first reading); a first word that was not the settled one: " +
                "$wrongThen → $wrongNow; two readings in the first second: $twiceThen → $twiceNow ($twiceBySameMoment by the same moment " +
                "after the pluck). Without the attack counted " +
                "towards the word's wait: the first word ${(atMs(uncounted) - atMs(then)).roundToInt()} ms later, not the settled " +
                "one ${uncounted.count { it.firstWordWrong }}, two readings ${uncounted.count { it.twoInFirstSecond }}",
        )
        assertTrue(now.all { it.firstWordMs != null } && then.all { it.firstWordMs != null })
        assertTrue("the first word comes ${atMs(now) - atMs(then)} ms later", atMs(now) <= atMs(then))
        assertTrue("without the attack counted the first word comes only ${atMs(uncounted) - atMs(then)} ms later", atMs(uncounted) - atMs(then) >= 60.0)
        assertTrue("a first word that was not the settled one: $wrongNow, before $wrongThen", wrongNow <= WRONG_FIRST_WORDS && 100 * wrongNow <= 55 * wrongThen)
        assertTrue("two readings in the first second: $twiceNow, before $twiceThen", twiceNow <= TWO_READINGS)
        assertTrue("two readings by the same moment after the pluck: $twiceBySameMoment", twiceBySameMoment <= twiceNow)
    }

    /**
     * Phase 97's *The in-tune window*, for TalkBack: the same 1,530 plucks said at windows of 2 cents (the one
     * everyone has, left past 4), 3 and 5 (Relaxed tuning). The window's width hardly matters to what is said: two
     * readings in the first second on 87 plucks at 2 cents, 85 at 3 and 81 at 5 (of the 210 plucks within 3 cents of
     * the tuning: 32, 33 and 29); the first word is not the one the pluck settles on on 116, 129 and 129; and it comes
     * a little sooner at a narrower window (390, 399 and 418 ms after the first reading), since fewer plucks wait for
     * *in tune*'s 0.3 s. A second reading is a string that starts outside the window and comes inside it within the
     * second, and a picked string starts 2 to 6 cents sharp of where it rings whatever the window is.
     *
     * And whether the 300 ms pacing should move with the window: no. A shorter or longer wait moves the count by the
     * same handful at every window (2 cents: 92 at 250 ms, 90 at 275, 87 at 300, 83 at 350, 76 at 400; 5 cents: 92,
     * 90, 81, 78, 71).
     */
    @Test
    fun `the in-tune window's width hardly changes what is said in the first second`() {
        val twice = LinkedHashMap<String, Int>()
        for (window in WINDOWS) {
            val said = sayAll(takes, ::phone, window = window)
            val line = StringBuilder("The in-tune window at ${window.name} on ${said.size} plucks: two readings in the first second ${said.count { it.twoInFirstSecond }}")
            line.append(" (${said.count { it.twoInFirstSecond && abs(it.offsetCents) <= NEAR_CENTS }} of the ${said.count { abs(it.offsetCents) <= NEAR_CENTS }} within $NEAR_CENTS cents of the tuning)")
            line.append(", a first word that was not the settled one ${said.count { it.firstWordWrong }}, the first word ${meanFirstWordMs(said).roundToInt()} ms after the first reading")
            line.append("; two readings at a pacing of")
            for (millis in listOf(250L, 275L, 350L, 400L)) {
                line.append(" $millis ms: ${sayAll(takes, { SpokenReadingThrottle(readingSettleMillis = millis) }, window = window).count { it.twoInFirstSecond }}")
            }
            println(line)
            twice[window.name] = said.count { it.twoInFirstSecond }
            assertTrue("${window.name}: no reading is said before its word", said.none { it.wordless })
            val wrongAllowed = if (window === TWO_CENTS) WRONG_FIRST_WORDS else WRONG_FIRST_WORDS_WIDER
            assertTrue("${window.name}: a first word that was not the settled one on ${said.count { it.firstWordWrong }}", said.count { it.firstWordWrong } <= wrongAllowed)
        }
        val (two, three, five) = twice.values.toList()
        assertTrue("two readings in the first second: $twice", two <= TWO_READINGS && three <= TWO_READINGS_AT_THREE && five <= TWO_READINGS_AT_FIVE)
    }

    /**
     * `:core:dsp` measures the in-tune window on these recordings against a strobe (`InTuneWindowTest`), and can't
     * see `TunerInterpreter`, so it runs a copy of the word line (`PhoneWord`). This holds the copy to the original:
     * all 30 recordings, each detuned −10 to +10 cents, every frame; per window the frames with *in tune* on and the
     * sum of each pluck's first such frame are the numbers that test holds for its copy.
     */
    @Test
    fun `the word line shows in tune as core dsp's copy of it counts`() {
        val counted = WINDOWS.map { window ->
            var framesOn = 0
            var firstFrames = 0
            for (take in takes) for (offset in -10..10) {
                val on = inTuneFrames(take, offset, window)
                framesOn += on.count { it }
                firstFrames += maxOf(0, on.indexOfFirst { it })
            }
            framesOn to firstFrames
        }
        assertEquals("the frames in tune and the sum of the first ones, at 2, 3 and 5 cents (InTuneWindowTest.WORD_LINE_COUNTS)", WORD_LINE_COUNTS, counted)
    }

    /** Whether the tuner shows *in tune*, per frame of [take] heard [offsetCents] flat at [window]. */
    private fun inTuneFrames(take: Take, offsetCents: Int, window: Window): BooleanArray {
        val options = options(offsetCents, window)
        val interpreter = interpreter(take, window)
        return BooleanArray(take.readings.size) { (interpreter.interpret(take.readings[it], options) as? TunerUiState.Detected)?.inTune == true }
    }

    /** A4 that many cents higher: every string's target too, so the guitar sounds that much flat. */
    private fun options(offsetCents: Int, window: Window) =
        TunerOptions(a4Hz = NoteMapper.DEFAULT_A4_HZ * 2f.pow(offsetCents / 1200f), inTunePrecision = window.precision)

    /** The tuner for [take] at [window]; a window no setting has is put into its word line by hand. */
    private fun interpreter(take: Take, window: Window, countAttack: Boolean = true): TunerInterpreter {
        val interpreter = TunerInterpreter(take.hopSeconds, countAttack = countAttack)
        if (window.custom != null) {
            // Nothing in the app makes such a window, and the measurement must not add a way: the field is set from outside.
            TunerInterpreter::class.java.getDeclaredField("tuningCue").apply { isAccessible = true }.set(interpreter, TuningCue(window.custom.invoke()))
        }
        return interpreter
    }

    /** As the phone paces its readings (`PacedSpeech`), the wait for the pluck to settle included. */
    private fun settled() = SpokenReadingThrottle(
        readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS,
        noteSettleMillis = SpokenReadingThrottle.NOTE_SETTLE_MILLIS,
    )

    /** The tuner open and its waiting line said, as a pluck finds it. */
    private fun SpokenReadingThrottle.waiting() = apply { publish("Play a string", null, -10_000) }

    /**
     * How soon a word may be said, without the wait for the pluck to settle (2026-12-15): what Phase 94 and 97 measured,
     * and what still paces a word that changes while the string rings.
     */
    private fun phone() = SpokenReadingThrottle(readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS)

    /** As it paced them before Phase 94: 400 ms, a reading without its word too. */
    private fun before() = SpokenReadingThrottle(readingSettleMillis = 400, unsettledMillis = 400)

    private fun meanFirstWordMs(said: List<Said>): Double = said.mapNotNull { it.firstWordMs }.average()

    /** Every take at every detuning, each with a fresh throttle from [throttle]. */
    private fun sayAll(throttle: () -> SpokenReadingThrottle): List<Said> = sayAll(takes, throttle)

    /** The same for [takes]; [holds]: a reading that may not be said yet is held ([mayBeSaid]), as the app does since 2026-12-15; [countAttack] false to compare (`TunerInterpreter`'s). */
    private fun sayAll(takes: List<Take>, throttle: () -> SpokenReadingThrottle, countAttack: Boolean = true, window: Window = TWO_CENTS, holds: Boolean = false): List<Said> =
        takes.flatMap { take -> OFFSETS.map { say(take, it, throttle(), countAttack, window, holds) } }

    private fun say(take: Take, offsetCents: Int, throttle: SpokenReadingThrottle, countAttack: Boolean, window: Window, holds: Boolean): Said {
        val options = options(offsetCents, window)
        val interpreter = interpreter(take, window, countAttack)
        var held = TuneWord.PLAY
        val said = mutableListOf<Pair<Long, SpokenReadingKey>>()
        var firstReadingMs = -1L
        val frames = take.readings.mapIndexed { i, reading ->
            val atMs = (i * take.hopSeconds * 1_000).roundToInt().toLong()
            when (val state = interpreter.interpret(reading, options)) {
                is TunerUiState.Detected -> {
                    // As the word line holds it: a hint not settled yet keeps the word before.
                    val word = tuneWordFor(heard = true, hint = state.hint, chromatic = false, previous = held)
                    held = word
                    val readout = NoteReadout(state.noteName, state.octave, state.cents, state.inTune, state.hint, state.stayedInTune)
                    val key = spokenReadingKey(readout, word, tip = state.tip?.name)
                    Frame(atMs, "$key ${state.cents.roundToInt()}", key, state.cents, hold = holds && !mayBeSaid(readout, word))
                }
                is TunerUiState.Listening -> {
                    held = TuneWord.PLAY
                    Frame(atMs, state.tip?.name ?: "Play a string", null)
                }
                else -> error("unexpected $state")
            }
        }
        // Each frame's text stands until the next frame; the throttle's wait runs between them, as on the clock.
        var firstSaidCents: Float? = null
        var goneMs = 0L
        for ((i, frame) in frames.withIndex()) {
            if (frame.key != null && firstReadingMs < 0) firstReadingMs = frame.atMs
            val nextMs = frames.getOrNull(i + 1)?.atMs ?: Long.MAX_VALUE
            if (frame.key == null && i > 0 && frames[i - 1].key != null) goneMs = frame.atMs
            if (frame.hold) {
                throttle.hold(frame.key!!, frame.atMs)
                continue
            }
            val delay = throttle.delayFor(frame.text, frame.key, frame.atMs)
            if (frame.key == null && throttle.holdsUnsaid && nextMs - goneMs > SpokenReadingThrottle.NOTE_GAP_MILLIS) {
                // The note died away before it had settled (`PacedSpeech.offer`).
                throttle.takeUnsaid()?.let {
                    val atMs = goneMs + SpokenReadingThrottle.NOTE_GAP_MILLIS
                    throttle.publish(it.text, it.key, atMs)
                    if (firstSaidCents == null) firstSaidCents = frames.last { heard -> heard.key != null && heard.atMs <= goneMs }.cents
                    said += (atMs - firstReadingMs) to it.key
                }
                continue
            }
            val wait = delay ?: continue
            if (frame.atMs + wait < nextMs) {
                throttle.publish(frame.text, frame.key, frame.atMs + wait)
                if (frame.key != null && firstSaidCents == null) firstSaidCents = frame.cents
                if (frame.key != null) said += (frame.atMs + wait - firstReadingMs) to frame.key
            }
        }
        val settled = frames.lastOrNull { it.key != null && it.atMs <= firstReadingMs + SETTLED_MS }
        val ringing = frames.filter { it.key != null && it.atMs - firstReadingMs in SETTLED_STRETCH_MS }.map { it.cents }.sorted()
        val firstOff = firstSaidCents?.let { cents -> ringing.getOrNull(ringing.size / 2)?.let { abs(cents - it) } }
        return Said(take.name, offsetCents, said, firstReadingMs, settled?.key?.side, firstOff, ringing.getOrNull(ringing.size / 2))
    }

    private class Frame(val atMs: Long, val text: String, val key: SpokenReadingKey?, val cents: Float = 0f, val hold: Boolean = false)

    /**
     * An in-tune window to say the plucks at: a setting's ([precision]: 2 cents for everyone, 5 with Relaxed tuning),
     * or with [custom] one no setting has, put in place of the default's.
     */
    private class Window(val name: String, val precision: InTunePrecision, val custom: (() -> InTuneDetector)? = null)

    private companion object {
        val OFFSETS = -25..25
        const val FIRST_SECOND_MS = 1_000L

        /** A reading's word counts as settled this long after the first reading (the recordings' "2 s in"). */
        const val SETTLED_MS = 2_000L

        /** Where a pluck's settled cents are taken, after its first reading. */
        val SETTLED_STRETCH_MS = 1_500L..2_500L

        /**
         * Of the 1,530 plucks, those whose first word may differ from the settled one (measured: 116, before the calm
         * start 216; at Relaxed tuning's 5 cents 129, where the limit was 135 while that was the default).
         */
        const val WRONG_FIRST_WORDS = 120

        /** The same at 3 cents and at Relaxed tuning's 5 (measured: 129 at both), the limit as it was. */
        const val WRONG_FIRST_WORDS_WIDER = 135

        /**
         * Of the 1,530 plucks, those that may say two readings in their first second (measured: 87; 47 before the calm
         * start, see the test). The limit the window of 2 cents had before it was everyone's, when it measured 86.
         */
        const val TWO_READINGS = 90

        /** The same at 3 cents and at Relaxed tuning's 5 (measured: 85 and 81; the 5 cents' limit as it was). */
        const val TWO_READINGS_AT_THREE = 90
        const val TWO_READINGS_AT_FIVE = 85

        /** The detunings where the window's width matters most: the guitar this near its tuning. */
        const val NEAR_CENTS = 3

        /** Relaxed tuning, the default before Phase 97's *The in-tune window*. */
        val FIVE_CENTS = Window("5 cents", InTunePrecision.RELAXED)

        /** The window everyone has since then: in tune within 2 cents, left past 4. */
        val TWO_CENTS = Window("2 cents", InTunePrecision.DEFAULT)

        /**
         * The windows Phase 97 measured, as `:core:dsp`'s `InTuneWindow` has them: 2, 3 (left past 4.5, no setting;
         * the default's detector is swapped for it) and 5.
         */
        val WINDOWS = listOf(TWO_CENTS, Window("3 cents", InTunePrecision.DEFAULT) { InTuneDetector(3f, 4.5f) }, FIVE_CENTS)

        /** Per window: the frames with *in tune* on and the sum of each pluck's first such frame, `InTuneWindowTest.WORD_LINE_COUNTS` in `:core:dsp`. */
        val WORD_LINE_COUNTS = listOf(13_200 to 17_216, 18_459 to 21_321, 30_563 to 28_727)

        /** The fixtures of `:core:dsp` (Gradle runs unit tests in the module's folder; an input of this task). */
        val takes: List<Take> by lazy { takes(calmStart = true) }

        /** The same recordings through the tuner as it was before Phase 97's calm start, to compare. */
        val takesBefore: List<Take> by lazy { takes(calmStart = false) }

        private fun takes(calmStart: Boolean): List<Take> {
            val files = File("../../core/dsp/src/test/resources/fixtures").listFiles { file -> file.name.endsWith(".wav") }
            checkNotNull(files) { "no recordings in core/dsp/src/test/resources/fixtures" }
            return files.sorted().map { file -> take(file.name.removeSuffix(".wav"), WavFile.read(file.inputStream()), calmStart) }
        }

        /** The readings [PitchChain] makes of [wav] at its own rate, as `PitchPipeline` hands them on. */
        fun take(name: String, wav: WavFile, calmStart: Boolean): Take {
            val chain = PitchChain(wav.sampleRate, calmStart = calmStart)
            val readings = mutableListOf<PitchReading>()
            var at = 0
            while (at < wav.samples.size) {
                at += chain.push(wav.samples, at, wav.samples.size - at)
                if (chain.analyse()) {
                    val pitch = chain.pitch
                    readings += PitchReading(
                        pitch.frequencyHz, pitch.confidence, chain.levelDbfs, chain.gateOpen, chain.noiseFloorDbfs,
                        chain.snrDb, Clarity.of(pitch.confidence), chain.peakDbfs, chain.sustained, chain.isSettling,
                    )
                }
            }
            return Take(name, chain.hopSeconds, readings)
        }
    }
}

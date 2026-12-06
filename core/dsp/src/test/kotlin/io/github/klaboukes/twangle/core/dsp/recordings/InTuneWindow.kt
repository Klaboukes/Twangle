package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.pitch.SignalGate
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import io.github.klaboukes.twangle.core.dsp.smoothing.StringTracker
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * An in-tune window as [InTuneDetector] has it: in tune once the reading has stayed within
 * [enterCents] of the target for 0.3 s, out again once it is past [exitCents]; a string plucked
 * again while in tune is let go only past [pluckExitCents] for [InTuneDetector.DEFAULT_PLUCK_SECONDS]
 * after its attack ([exitCents] itself: no such edge).
 */
internal class InTuneWindow(
    val name: String,
    val enterCents: Float,
    val exitCents: Float,
    val pluckExitCents: Float = exitCents + InTuneDetector.PLUCK_EXTRA_CENTS,
) {
    fun detector() = InTuneDetector(enterCents, exitCents, pluckExitCents = pluckExitCents)

    override fun toString() = name

    companion object {
        /** What everyone has since Phase 97, the phone and the watch: 2 cents, let go past 4 (7 just after a new pluck). */
        val TWO = InTuneWindow("2 cents", InTuneDetector.DEFAULT_ENTER_CENTS, InTuneDetector.DEFAULT_EXIT_CENTS)

        /** No setting has it: 3 cents, let go half as far again. */
        val THREE = InTuneWindow("3 cents", 3f, 4.5f)

        /** The phone's *Relaxed tuning* (Relaxed), what everyone had before Phase 97. */
        val FIVE = InTuneWindow("5 cents", InTuneDetector.RELAXED_ENTER_CENTS, InTuneDetector.RELAXED_EXIT_CENTS)

        val ALL = listOf(TWO, THREE, FIVE)

        /** 2 cents as the Precise setting had it before Phase 97: let go past 3, a new pluck's sharp start not allowed for. */
        val TWO_OUT_AT_THREE = InTuneWindow("2, out at 3", 2f, 3f, pluckExitCents = 3f)

        /** [TWO] without the wider edge after a new pluck. */
        val TWO_NO_PLUCK_EDGE = InTuneWindow("2, no pluck edge", 2f, 4f, pluckExitCents = 4f)
    }
}

/** Whose *in tune* is counted. */
internal enum class ShownBy {
    /**
     * The phone: the word under the lens, with it the green, the tick, TalkBack's word and both
     * guides ([PhoneWord]). The rule's moment, or later where a direction word showed first.
     */
    PHONE,

    /** The rule itself, [InTuneDetector]'s hold met: what the watch shows, which has no word line to hold it back. */
    RULE,
}

/**
 * The phone's word line as `TunerInterpreter` runs it in `:feature:tuner`, copied here to measure
 * with, since this module can't see that one: `TuningCue` (in tune from the [InTuneDetector], else
 * the direction, which inside the window keeps the one before) through `SteadyHint` (a direction
 * shows once wanted for 0.2 s, *in tune* at once; whatever shows stays 0.5 s at least).
 *
 * A copy can drift from what it copies. `SpokenPluckTest` in `:feature:tuner` runs the real
 * `TunerInterpreter` over the same recordings and holds the same counts as `InTuneWindowTest` does
 * for this class ([DetunedPluck.Heard.framesOn], [DetunedPluck.Heard.firstFrame]): when the word
 * line changes, that test fails until this copy follows.
 */
internal class PhoneWord(private val window: InTuneWindow) {

    enum class Word(val settleSeconds: Float) {
        IN_TUNE(0f),
        TIGHTEN(DIRECTION_SETTLE_SECONDS),
        LOOSEN(DIRECTION_SETTLE_SECONDS),
        ;

        val isDirection: Boolean get() = this != IN_TUNE
    }

    private val detector = window.detector()
    private var direction: Word? = null

    /** The word on screen, or null for none. */
    var shown: Word? = null
        private set
    private var shownSeconds = 0f
    private var emptyAfterWord = false
    private var hasPending = false
    private var pending: Word? = null
    private var pendingSeconds = 0f

    /**
     * One frame's reading, [cents] from its string. [heardSeconds] is the attack already heard
     * before a pluck's first reading: the word's own wait counts it, the in-tune hold does not.
     * [settling]: the frame is in the attack of a string plucked again, the reading held.
     */
    fun update(cents: Float, frameSeconds: Float, heardSeconds: Float = 0f, settling: Boolean = false): Word? {
        // TuningCue: what the reading asks for.
        val wanted = when {
            detector.update(cents, frameSeconds, settling) -> Word.IN_TUNE
            abs(cents) <= window.enterCents -> direction
            cents.roundToInt() < 0 -> Word.TIGHTEN
            cents.roundToInt() > 0 -> Word.LOOSEN
            else -> direction
        }
        if (wanted?.isDirection == true) direction = wanted
        // SteadyHint: when it reaches the screen.
        val seconds = frameSeconds + heardSeconds
        shownSeconds = min(shownSeconds + seconds, MAX_COUNT_SECONDS)
        if (wanted == shown) {
            hasPending = false
            return shown
        }
        if (!hasPending || wanted != pending) {
            hasPending = true
            pending = wanted
            pendingSeconds = 0f
        }
        pendingSeconds = min(pendingSeconds + seconds, MAX_COUNT_SECONDS)
        val settled = pendingSeconds >= (wanted?.settleSeconds ?: 0f) - EPSILON_SECONDS
        val minShowSeconds = if (shown != null || emptyAfterWord) MIN_SHOW_SECONDS else 0f
        if (settled && shownSeconds >= minShowSeconds - EPSILON_SECONDS) {
            emptyAfterWord = wanted == null
            shown = wanted
            shownSeconds = 0f
            hasPending = false
        }
        return shown
    }

    /** Whether the rule itself has it in tune ([ShownBy.RULE]). */
    val ruleInTune: Boolean get() = detector.inTune

    /** Starts over: nothing is shown, or the string changed. */
    fun reset() {
        detector.reset()
        direction = null
        shown = null
        shownSeconds = 0f
        emptyAfterWord = false
        hasPending = false
        pending = null
    }

    private companion object {
        const val DIRECTION_SETTLE_SECONDS = 0.2f
        const val MIN_SHOW_SECONDS = 0.5f
        const val EPSILON_SECONDS = 1e-4f
        const val MAX_COUNT_SECONDS = 3_600f
    }
}

/**
 * What one pluck showed of *in tune*, counted from frames: [seconds] after the pluck and whether
 * *in tune* was on at each, the frames [hopSeconds] apart. Only the frames from the pluck (0 s) to
 * [toSeconds] count. The counting `InTuneWindowTest` checks on series made by hand.
 */
internal class InTuneShowing(seconds: FloatArray, inTune: BooleanArray, hopSeconds: Float, toSeconds: Float = WITHIN_SECONDS) {

    /** When *in tune* first showed, seconds after the pluck; NaN when it never did. */
    val firstSeconds: Float

    /** How often it went off again after showing. */
    val dropOuts: Int

    /** How often it came back on after a drop-out. */
    val returns: Int

    /** The time it was on, in all. */
    val secondsOn: Float

    /** Of the frames from its first showing to the last one counted, the part with it on; NaN when it never showed. */
    val shareOn: Float

    val shows: Boolean get() = !firstSeconds.isNaN()

    init {
        require(seconds.size == inTune.size) { "${seconds.size} moments for ${inTune.size} frames" }
        var first = Float.NaN
        var on = 0
        var since = 0
        var out = 0
        var back = 0
        var was = false
        for (i in seconds.indices) {
            if (seconds[i] < 0f || seconds[i] > toSeconds) continue
            val now = inTune[i]
            if (now && first.isNaN()) first = seconds[i]
            if (!first.isNaN()) {
                since++
                if (now) on++
                if (was && !now) out++
                if (!was && now && out > 0) back++
            }
            was = now
        }
        firstSeconds = first
        dropOuts = out
        returns = back
        secondsOn = on * hopSeconds
        shareOn = if (since == 0) Float.NaN else on / since.toFloat()
    }

    companion object {
        /** A pluck is watched this long: a player tuning plucks again within a few seconds. */
        const val WITHIN_SECONDS = 3f
    }
}

/**
 * One recorded pluck heard with the guitar detuned, for Phase 97's *The in-tune window*
 * (`InTuneWindowReport` prints it, `InTuneWindowTest` holds it).
 *
 * The chain's frames are the take's own ([RealPluck.frames], the tuner as it is). From them on it
 * is the tuner as `TunerInterpreter` and the watch's `WatchPitchPipeline` both run it, in guitar
 * mode with the standard tuning: [PitchSmoother] on the notes of an A4 moved by the detuning (which
 * moves every string's target, as `SpokenPluckTest` does), the string by [StringTracker], its
 * cents from that string, and *in tune* by an [InTuneDetector] that starts over when nothing is
 * shown or the string changes and is told of a new pluck's attack ([ShownBy.RULE], the watch's
 * moment), on the phone through its word line ([ShownBy.PHONE], [PhoneWord]).
 *
 * **The truth is the strobe's figure for the stretch, one per pluck** ([strobeCents]:
 * [SimulatedStrobe] from [FROM_SECONDS] after the pluck to [InTuneShowing.WITHIN_SECONDS] or the
 * take's end): the string as a player with a strobe would call it, while it rings. Not its figure
 * per moment: over the 0.3 s a moment needs, the strobe's own pattern swings by cents where a
 * fundamental beats (8 on a picked G), and *in tune* is a judgement that takes 0.3 s itself, so a
 * truth per moment would count the string's beat as the tuner's error. The price: a string is not
 * at one pitch while it rings ([glideCents]: the picked A falls 4 cents, the low E 2), so "within
 * 1 cent" is its middle, and it starts sharp of that. What the string itself did while *in tune*
 * showed is kept beside it ([Heard.nearestOfString]), to tell a string that passed through the
 * window from a reading that was wrong.
 */
internal class DetunedPluck(val pluck: RealPluck, private val frames: List<TunerChain.Frame> = pluck.frames()) {

    val hopSeconds: Float = if (frames.size < 2) 0f else (frames[1].endSample - frames[0].endSample) / pluck.sampleRate.toFloat()

    /** Each frame's moment, seconds after the pluck. */
    val seconds = FloatArray(frames.size) { pluck.secondsOf(frames[it]) }

    /** The last moment counted: [InTuneShowing.WITHIN_SECONDS], or sooner where the take ends. */
    val reachSeconds: Float = minOf(InTuneShowing.WITHIN_SECONDS, minOf(seconds.lastOrNull() ?: 0f, pluck.strobe.endSeconds))

    /** The string by the strobe while it rings, cents from its note at A4 = 440 Hz. */
    val strobeCents: Float = pluck.strobe.cents(FROM_SECONDS, reachSeconds)

    /** The strobe's figure over the [StrobeYardstick.STROBE_MOMENT_SECONDS] before each frame; NaN where it has none. */
    private val strobeAtMoment = FloatArray(frames.size) { pluck.strobe.cents(seconds[it] - StrobeYardstick.STROBE_MOMENT_SECONDS, seconds[it]) }

    /** How far the string itself moves while it rings: the strobe's figure for 0.5 to 1 s minus that for 2 s on (or the last second). */
    val glideCents: Float
        get() {
            val late = maxOf(1f, minOf(2f, reachSeconds - 1f))
            return pluck.strobe.cents(FROM_SECONDS, 1f) - pluck.strobe.cents(late, reachSeconds)
        }

    /** What this pluck showed with the guitar [offsetCents] flat (A4 that much higher), at each of [windows]. */
    fun heard(offsetCents: Float, windows: List<InTuneWindow> = InTuneWindow.ALL): Heard {
        val mapper = NoteMapper(NoteMapper.DEFAULT_A4_HZ * 2f.pow(offsetCents / 1200f))
        val tuning = Tunings.STANDARD
        val smoother = PitchSmoother().apply { strings = tuning }
        val tracker = StringTracker()
        val words = windows.map { PhoneWord(it) }
        val rule = windows.map { BooleanArray(frames.size) }
        val phone = windows.map { BooleanArray(frames.size) }
        val directionFirst = BooleanArray(windows.size)
        val inTuneSeen = BooleanArray(windows.size)
        val cents = FloatArray(frames.size) { Float.NaN }
        var target = NO_TARGET
        // How long the pluck whose reading has not started yet has been heard, as TunerInterpreter counts it.
        var attackSeconds = 0f
        for ((i, frame) in frames.withIndex()) {
            val pitched = frame.rawHz > 0f
            if (pitched) {
                smoother.update(mapper.midiOf(frame.rawHz), frame.confidence, frame.levelDbfs >= SignalGate.DEFAULT_THRESHOLD_DBFS, frame.levelDbfs, frame.settling)
            } else {
                smoother.noReading(frame.sustained, frame.levelDbfs)
            }
            if (!smoother.hasReading) {
                attackSeconds = if (pitched && frame.settling) attackSeconds + hopSeconds else 0f
                tracker.reset()
                target = NO_TARGET
                words.forEach { it.reset() }
                continue
            }
            val string = tracker.track(smoother.midi, tuning)
            val stringMidi = tuning.strings[string].midi
            // A new string has to earn "in tune" on its own.
            if (stringMidi != target) {
                target = stringMidi
                words.forEach { it.reset() }
            }
            cents[i] = tuning.centsFromString(StringTracker.onString(smoother.midi, stringMidi), string)
            val counted = seconds[i] >= 0f && seconds[i] <= reachSeconds
            for ((w, word) in words.withIndex()) {
                val shown = word.update(cents[i], hopSeconds, attackSeconds, frame.settling)
                rule[w][i] = word.ruleInTune
                phone[w][i] = shown == PhoneWord.Word.IN_TUNE
                if (counted && phone[w][i]) inTuneSeen[w] = true
                if (counted && shown?.isDirection == true && !inTuneSeen[w]) directionFirst[w] = true
            }
            attackSeconds = 0f
        }
        // The note's own end is no drop-out: the pluck is watched while a reading shows.
        val last = frames.indices.lastOrNull { !cents[it].isNaN() && seconds[it] <= reachSeconds }
        val shownTo = if (last == null) 0f else seconds[last]
        val nearest = windows.indices.map { w ->
            var least = Float.NaN
            for (i in frames.indices) {
                if (!phone[w][i] || seconds[i] < 0f || seconds[i] > reachSeconds || strobeAtMoment[i].isNaN()) continue
                val off = abs(strobeAtMoment[i] - offsetCents)
                if (least.isNaN() || off < least) least = off
            }
            least
        }
        return Heard(this, offsetCents, strobeCents - offsetCents, shownTo, cents, windows, phone, rule, directionFirst, nearest)
    }

    /** One pluck at one detuning. */
    class Heard(
        val take: DetunedPluck,
        val offsetCents: Float,
        /** The string's distance from its target by the strobe, cents; positive is sharp. */
        val trueCents: Float,
        /** The last reading shown within the time watched, seconds after the pluck (0 when none was): the showing is counted to here. */
        val shownToSeconds: Float,
        /** The reading per frame, cents from its string; NaN where nothing is shown. */
        val cents: FloatArray,
        private val windows: List<InTuneWindow>,
        private val phone: List<BooleanArray>,
        private val rule: List<BooleanArray>,
        private val directionFirst: BooleanArray,
        private val nearest: List<Float>,
    ) {
        /** Whether *in tune* was on at [window], per frame of the take. */
        fun on(window: InTuneWindow, by: ShownBy = ShownBy.PHONE): BooleanArray = (if (by == ShownBy.PHONE) phone else rule)[windows.indexOf(window)]

        fun showing(window: InTuneWindow, by: ShownBy = ShownBy.PHONE): InTuneShowing = InTuneShowing(take.seconds, on(window, by), take.hopSeconds, shownToSeconds)

        /** Whether the phone showed Tighten or Loosen for this pluck before it showed *in tune* (or without ever showing it). */
        fun directionFirst(window: InTuneWindow): Boolean = directionFirst[windows.indexOf(window)]

        /**
         * The nearest the string itself came to its target while the phone showed *in tune* at
         * [window], by the strobe's figure over the 0.3 s before each such frame; NaN when it never showed.
         */
        fun nearestOfString(window: InTuneWindow): Float = nearest[windows.indexOf(window)]

        /** Every frame of the whole take with *in tune* on: with [firstFrame], what `SpokenPluckTest` counts too. */
        fun framesOn(window: InTuneWindow, by: ShownBy = ShownBy.PHONE): Int = on(window, by).count { it }

        /** The first frame of the whole take with *in tune* on, or 0 when none has. */
        fun firstFrame(window: InTuneWindow, by: ShownBy = ShownBy.PHONE): Int = maxOf(0, on(window, by).indexOfFirst { it })
    }

    companion object {
        /** The strobe's stretch starts here: the attack is over and every take's reading is within 2 cents of the strobe. */
        const val FROM_SECONDS = StrobeYardstick.FROM_SECONDS

        private const val NO_TARGET = Int.MIN_VALUE

        /** The detunings heard: −10 to +10 cents, [stepCents] apart. */
        fun offsets(stepCents: Float): List<Float> {
            val steps = (2 * DETUNED_CENTS / stepCents).roundToInt()
            return (0..steps).map { -DETUNED_CENTS + it * stepCents }
        }

        const val DETUNED_CENTS = 10f
    }
}

/** How far off a string truly is, by the strobe: [from] ≤ |cents| < [to]. */
internal class TrueBand(val name: String, val from: Float, val to: Float) {
    operator fun contains(heard: DetunedPluck.Heard): Boolean = abs(heard.trueCents) >= from && abs(heard.trueCents) < to

    override fun toString() = name

    companion object {
        /** In tune by the strobe. */
        val IN_TUNE = TrueBand("within 1", 0f, 1f)
        val ONE_TO_TWO = TrueBand("1 to 2", 1f, 2f)
        val TWO_TO_THREE = TrueBand("2 to 3", 2f, 3f)

        /** Out of tune by the strobe, as the roadmap's item puts it. */
        val OFF = TrueBand("3 or more", 3f, Float.MAX_VALUE)

        /** [OFF] in parts, since a 5-cent window means to show 3 to 5 as in tune. */
        val PARTS_OF_OFF = listOf(TrueBand("3 to 4", 3f, 4f), TrueBand("4 to 5", 4f, 5f), TrueBand("5 to 7", 5f, 7f), TrueBand("7 or more", 7f, Float.MAX_VALUE))
    }
}

/** The figures of a group of plucks at one window. */
internal class InTuneFigures(plucks: List<DetunedPluck.Heard>, val window: InTuneWindow, by: ShownBy = ShownBy.PHONE) {
    private val showings = plucks.map { it.showing(window, by) }
    private val shown = showings.filter { it.shows }

    val plucks: Int = showings.size

    /** How many showed *in tune* at all. */
    val showing: Int = shown.size

    val showingShare: Float get() = if (plucks == 0) Float.NaN else showing / plucks.toFloat()

    /** Seconds from the pluck to *in tune*, of those that showed it: the median and the slowest. */
    val medianFirstSeconds: Float = StrobeYardstick.median(shown.map { it.firstSeconds })
    val slowestFirstSeconds: Float = shown.maxOfOrNull { it.firstSeconds } ?: Float.NaN

    /** Of the time from first showing to the last reading, the part with it on: the mean and the least. */
    val meanShareOn: Float = if (shown.isEmpty()) Float.NaN else shown.map { it.shareOn }.average().toFloat()
    val leastShareOn: Float = shown.minOfOrNull { it.shareOn } ?: Float.NaN

    /** Plucks on which it dropped out at least once, every drop-out, and how many of those came back. */
    val withDropOut: Int = shown.count { it.dropOuts > 0 }
    val dropOuts: Int = shown.sumOf { it.dropOuts }
    val returns: Int = shown.sumOf { it.returns }

    /** How long it was on, of those that showed it: the median and the longest, seconds. */
    val medianSecondsOn: Float = StrobeYardstick.median(shown.map { it.secondsOn })
    val longestSecondsOn: Float = shown.maxOfOrNull { it.secondsOn } ?: Float.NaN

    /** Plucks for which the phone showed Tighten or Loosen before *in tune*, or instead of it. */
    val directionFirst: Int = plucks.count { it.directionFirst(window) }

    /** Of those the phone showed *in tune* for, the plucks whose string itself came within the window at such a moment, by the strobe's figure for the moment. */
    val stringPassedThrough: Int = plucks.count { it.showing(window).shows && it.nearestOfString(window) <= window.enterCents }
}

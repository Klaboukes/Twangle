package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.centsBetween
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * One take measured against a strobe tuner ([SimulatedStrobe], through [RealPluck.strobe]): what
 * `StrobeYardstickTest` holds per string and `StrobeCompareReport` prints. Phase 97's two figures:
 *
 * - **Sharp of the strobe:** from half a second after the pluck, in the stretches [STRETCHES] (the
 *   last one ending with the take), the median reading shown minus where the strobe shows the
 *   string over that same stretch. The same stretch and not the strobe's settled figure, because a
 *   string glides (the low E's and A's fundamentals fall 2 to 3 cents in their first second) and a
 *   tuner that follows it agrees with a strobe at every moment.
 * - **The sweep:** the highest minus the lowest reading shown from the first one to half a second
 *   after the pluck, what a player who plucks again every second sees most of.
 *
 * And the needle's own unrest once the note rings, **the wobble**: from half a second to
 * [WOBBLE_TO_SECONDS] after the pluck, the rms of the reading about its own running median over
 * half a second (the string's slow glide taken out). The median looks a quarter of a second past
 * both ends, so the glide is taken out there too: until 2026-12-06 it stopped at 0.5 s, and a
 * reading still gliding down there, as every string's does, counted as wobble by half of what it
 * fell in the next quarter second (a picked B whose fundamental falls 12 cents a second read 0.31
 * of wobble, 0.08 with the glide out).
 *
 * And what `RealPluckTest` holds, **the drift**: from half a second to the settled reading (the one
 * at 2 s), how far the reading shown is from that one at most, and how much of that is **beyond the
 * string**: further than the strobe's own figure moved between that moment and 2 s, or the other
 * way. A reading that moves with the string, by all of its movement or by part of it, has none.
 */
internal class StrobeYardstick(val pluck: RealPluck, frames: List<TunerChain.Frame> = pluck.frames()) {

    /** A stretch of the take: its [strobe] figure and the [shown] readings' median, cents from the string's note. */
    class Stretch(val from: Float, val to: Float, val strobe: Float, val shown: Float) {
        /** The reading minus the strobe's: positive when the tuner reads sharper. */
        val sharp: Float get() = shown - strobe
    }

    /** The stretches the take reaches, in order. */
    val stretches: List<Stretch>

    /** The stretch where the reading is furthest from the strobe, sharp or flat. */
    val furthest: Stretch get() = stretches.maxBy { abs(it.sharp) }

    /** Highest minus lowest reading shown from the first one to [FROM_SECONDS] after the pluck. */
    val sweep: Float

    /** The rms of the readings shown from [FROM_SECONDS] to [WOBBLE_TO_SECONDS] about their running median over half a second. */
    val wobble: Float

    /** The furthest the reading shown is from the settled one ([RealPluck.settled]) from [FROM_SECONDS] on, signed; NaN without a settled reading. */
    val drift: Float

    /** How far the strobe's figure at the moment of [drift] is from its figure at the settled reading: the string's own movement. */
    val driftOfString: Float

    /** The furthest the reading's distance from the settled one goes beyond the string's own movement ([beyond]), signed; NaN without a settled reading. */
    val beyondString: Float

    /** Of the frames with a pitch from [FROM_SECONDS] on, the part whose reading was the fundamental's own. */
    val ledShare: Float

    init {
        val nominal = RealPlucks.nominalHz(pluck.string)
        val readings = frames.filter { it.isShown && pluck.secondsOf(it) >= 0f }.map { pluck.secondsOf(it) to NoteMapper.centsBetween(it.shownHz, nominal) }
        val early = readings.filter { it.first <= FROM_SECONDS }.map { it.second }
        sweep = if (early.isEmpty()) Float.NaN else early.max() - early.min()
        wobble = wobble(readings, FROM_SECONDS, WOBBLE_TO_SECONDS)
        val strobe = pluck.strobe
        val settled = pluck.settled(frames)
        var furthest = Float.NaN
        var ofString = Float.NaN
        var past = Float.NaN
        if (settled != null) {
            val settledAt = pluck.secondsOf(settled)
            val strobeSettled = strobe.cents(settledAt - STROBE_MOMENT_SECONDS, settledAt)
            for (frame in frames) {
                val t = pluck.secondsOf(frame)
                if (!frame.isShown || t < FROM_SECONDS || frame.endSample > settled.endSample) continue
                val moved = NoteMapper.centsBetween(frame.shownHz, settled.shownHz)
                val string = strobe.cents(t - STROBE_MOMENT_SECONDS, t) - strobeSettled
                val more = beyond(moved, string)
                if (furthest.isNaN() || abs(moved) > abs(furthest)) {
                    furthest = moved
                    ofString = string
                }
                if (past.isNaN() || abs(more) > abs(past)) past = more
            }
        }
        drift = furthest
        driftOfString = ofString
        beyondString = past
        val pitched = frames.filter { it.rawHz > 0f && pluck.secondsOf(it) >= FROM_SECONDS }
        ledShare = if (pitched.isEmpty()) Float.NaN else pitched.count { it.led } / pitched.size.toFloat()
        stretches = STRETCHES.mapNotNull { stretch ->
            val to = minOf(stretch.endInclusive, strobe.endSeconds)
            val shown = readings.filter { it.first >= stretch.start && it.first <= to }.map { it.second }
            if (to - stretch.start < SHORTEST_STRETCH_SECONDS || shown.size < FEWEST_READINGS) null
            else Stretch(stretch.start, to, strobe.cents(stretch.start, to), median(shown))
        }
    }

    companion object {
        /** From here on the reading is held against the strobe; before it, its sweep is. */
        const val FROM_SECONDS = 0.5f

        /** Seconds after the pluck. A take is 4 s and its pluck 0.5 to 2 s in, so most reach into the last. */
        val STRETCHES = listOf(0.5f..1f, 1f..2f, 2f..3f)

        /** A take that ends this soon into a stretch has no figure for it. */
        const val SHORTEST_STRETCH_SECONDS = 0.25f

        /** The wobble is measured up to here (or the take's last reading). */
        const val WOBBLE_TO_SECONDS = 3f

        /** The strobe's figure at a moment is its figure over this long before it: about what the needle's window and smoothing span. */
        const val STROBE_MOMENT_SECONDS = 0.3f

        private const val FEWEST_READINGS = 5

        /**
         * The rms, [from] to [to] seconds, of a series of (seconds, cents) about its running median over
         * half a second, which may reach a quarter of a second past both ends where the series does;
         * NaN under 8 readings.
         */
        fun wobble(series: List<Pair<Float, Float>>, from: Float, to: Float): Float {
            var sum = 0.0
            var count = 0
            for ((t, value) in series) {
                if (t < from || t > to) continue
                val around = median(series.filter { abs(it.first - t) <= 0.25f }.map { it.second })
                sum += (value - around) * (value - around)
                count++
            }
            return if (count < 8) Float.NaN else sqrt(sum / count).toFloat()
        }

        /**
         * How far a reading that [moved] (cents from where it settles) went beyond what the [string]
         * itself moved in that time: 0 while it lies between staying put and the string's whole
         * movement, else by how much it passed either, signed.
         */
        fun beyond(moved: Float, string: Float): Float {
            val low = minOf(0f, string)
            val high = maxOf(0f, string)
            return if (moved > high) moved - high else if (moved < low) moved - low else 0f
        }

        fun median(values: List<Float>): Float {
            if (values.isEmpty()) return Float.NaN
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
        }
    }
}

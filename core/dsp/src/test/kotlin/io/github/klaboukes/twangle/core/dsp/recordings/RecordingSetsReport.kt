package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.nearestNote
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import org.junit.Test
import kotlin.math.abs

/**
 * The tuner on every recording session, side by side: the first one (the guitar and phone its limits
 * were measured on) and each set recorded since on another guitar or phone
 * (`scripts/record-plucks.sh --set <name>`; docs/architecture/testing.md, *More guitars and phones*).
 * Per take, Phase 97's figures against the simulated strobe ([StrobeYardstick]), then a line per
 * session, and whether each set's files are whole. The sets are on this PC only, out of git, in the
 * folder the `benchmark` task names. Prints only, asserts nothing. Not part of `test`; run with
 * `./gradlew :core:dsp:benchmark --tests '*RecordingSetsReport*'`.
 */
internal class RecordingSetsReport {

    private val mapper = NoteMapper()

    @Test
    fun everySession() {
        println("=== Every recording session through the app's chain, against the simulated strobe. first: seconds from the pluck")
        println("    to the first reading. sharp: the reading minus the strobe's figure, cents, in the stretch (0.5–1, 1–2, 2–3 s")
        println("    after the pluck) where they differ most; the goal is within $GOAL_CENTS. sweep: highest minus lowest reading up to")
        println("    0.5 s. wobble: rms of the reading about its own running median, 0.5–3 s. settles: from when every reading")
        println("    stays within $SETTLE_WITHIN_CENTS cents of the settled one. led: the part of the frames from 0.5 s whose reading was the")
        println("    fundamental's own (low: the phone hears too little of it, and the detector's reading stands in). fund.: the")
        println("    fundamental's level 1 s after the pluck, under the take's peak. wrong: frames showing another note.")
        val sessions = listOf(RecordingSet("the first session", "guitar", RealPlucks.all)) + RecordingSets.all
        for (session in sessions) take(session)
        println()
        println("=== A line per session (quiet-room takes)")
        println("%-28s %-34s %5s %12s %10s %10s %9s %8s %6s".format("session", "phone", "takes", "within $GOAL_CENTS", "worst", "sweep", "first", "led", "wrong"))
        for (session in sessions) summary(session)
        println()
        val folder = System.getProperty(RecordingSets.LOCAL_SETS_PROPERTY)
        if (RecordingSets.all.isEmpty()) {
            println("No set beside the first session yet: scripts/record-plucks.sh --set <name> records one (looked in ${folder ?: "no folder: ${RecordingSets.LOCAL_SETS_PROPERTY} is not set"}).")
        } else {
            println("=== Whether each set's files are whole (as the recorder writes one session), from $folder")
            for (set in RecordingSets.all) {
                val problems = set.problems()
                println("${set.name}: " + if (problems.isEmpty()) "whole, ${set.plucks.size} takes" else problems.joinToString("; "))
            }
        }
    }

    /** Every set's quiet-room takes stretch by stretch: the strobe's own figure, and the reading now and as it was before Phase 97. */
    @Test
    fun everyStretch() {
        println("=== Per stretch (0.5–1, 1–2, 2–3 s after the pluck), cents: where the simulated strobe shows the string against")
        println("    its note (a string tuned by a real strobe reads 0 here when the simulated one is right), then how far the")
        println("    reading is from it now, and before Phase 97 (no fundamental's lead, no calm start). wrong: after the pluck.")
        for (session in RecordingSets.all) {
            println()
            println("--- ${session.name}")
            for (pluck in session.quietRoom.filter { it.hasPluck }) {
                val frames = pluck.frames()
                val now = StrobeYardstick(pluck, frames)
                val before = StrobeYardstick(pluck, pluck.frames(leadWithFundamental = false, calmStart = false))
                val wrong = frames.count { it.isShown && pluck.secondsOf(it) >= 0f && mapper.nearestNote(it.shownHz) != pluck.string }
                println(
                    "%-34s strobe %-22s now %-22s before %-22s pluck at %.1f s, wrong %d".format(
                        pluck.name, now.stretches.joinToString(" ") { number(it.strobe, 2, signed = true) },
                        now.stretches.joinToString(" ") { number(it.sharp, 2, signed = true) },
                        before.stretches.joinToString(" ") { number(it.sharp, 2, signed = true) }, pluck.onsetSeconds, wrong,
                    ),
                )
            }
        }
    }

    /**
     * Every take tuned by the Peterson clip-on just before it was played, against the clip's zero
     * (the note at 440 Hz): the reading as the tuner has it (the fundamental leads), led by other
     * partials instead (the lead's `partials`), and without the lead and calm start, per stretch. The
     * clip's zero is itself loose by a cent or so; the ukulele's dead G is left out.
     */
    @Test
    fun againstTheClip() {
        val variants = linkedMapOf<String, (RealPluck) -> List<TunerChain.Frame>>(
            "fundamental (now)" to { it.frames() },
            "partials 2-4" to { it.frames(leadPartials = 2..4) },
            "partials 2-3" to { it.frames(leadPartials = 2..3) },
            "partials 1-4" to { it.frames(leadPartials = 1..4) },
            "before Phase 97" to { it.frames(leadWithFundamental = false, calmStart = false) },
        )
        val takes = RecordingSets.all.filter { it.name in CLIP_TUNED }
            .flatMap { set -> set.quietRoom.filter { it.hasPluck && !(set.name.startsWith("ukulele") && noteOf(it) == "G4") }.map { set.name to it } }
        // variant -> stretch -> string -> readings, cents from the note
        val shown = variants.keys.associateWith { Array(StrobeYardstick.STRETCHES.size) { linkedMapOf<String, MutableList<Float>>() } }
        for ((set, pluck) in takes) {
            val group = (if (set.startsWith("electric")) "el " else if (set.startsWith("ukulele")) "uk " else "ac ") + noteOf(pluck)
            for ((name, frames) in variants) {
                for (stretch in StrobeYardstick(pluck, frames(pluck)).stretches) {
                    val index = StrobeYardstick.STRETCHES.indexOfFirst { it.start == stretch.from }
                    if (index >= 0) shown.getValue(name)[index].getOrPut(group) { mutableListOf() }.add(stretch.shown)
                }
            }
        }
        println("=== Against the Peterson clip-on's zero: ${takes.size} takes from ${CLIP_TUNED.joinToString()}.")
        println("    Per stretch and string (ac: the acoustics, el: the electric, uk: the ukulele): mean distance in cents, and takes within 2.")
        for ((index, range) in StrobeYardstick.STRETCHES.withIndex()) {
            println()
            println("--- ${range.start}-${range.endInclusive} s after the pluck")
            val groups = shown.values.flatMap { it[index].keys }.distinct().sorted()
            println("%-20s".format("") + groups.joinToString("") { "%14s".format(it) } + "%16s".format("all"))
            for ((name, byStretch) in shown) {
                val row = StringBuilder("%-20s".format(name))
                for (group in groups) {
                    val v = byStretch[index][group].orEmpty()
                    row.append(if (v.isEmpty()) "%14s".format("-") else "%7.2f %2d/%-3d".format(v.map { abs(it) }.average(), v.count { abs(it) <= 2f }, v.size))
                }
                val all = byStretch[index].values.flatten()
                row.append("%9.2f %3d/%-3d".format(all.map { abs(it) }.average(), all.count { abs(it) <= 2f }, all.size))
                println(row)
            }
        }
    }

    // The string's note as the file names it: "D3".
    private fun noteOf(pluck: RealPluck): String = Regex("-([A-G][0-9])-").find(pluck.name)?.groupValues?.get(1) ?: "?"

    private fun take(session: RecordingSet) {
        println()
        println("--- ${session.name} (${session.instrument}; ${session.phones.joinToString(" / ")}), ${session.plucks.size} takes")
        println("%-44s %6s %6s %7s %7s %7s %8s %6s %7s %6s".format("take", "peak", "first", "sharp", "sweep", "wobble", "settles", "led", "fund.", "wrong"))
        for (pluck in session.plucks) {
            if (!pluck.hasPluck) {
                println("%-44s no pluck found: record it again".format(pluck.name))
                continue
            }
            val frames = pluck.frames()
            val yardstick = StrobeYardstick(pluck, frames)
            val first = pluck.firstShown(frames)?.let { pluck.secondsOf(it) }
            val sharp = yardstick.stretches.maxByOrNull { abs(it.sharp) }?.sharp
            val wrong = frames.count { it.isShown && mapper.nearestNote(it.shownHz) != pluck.string }
            println(
                "%-44s %6.0f %6s %7s %7s %7s %8s %6s %7s %6d".format(
                    pluck.name, pluck.peakDbfs, number(first, 2), number(sharp, 2, signed = true), number(yardstick.sweep, 1), number(yardstick.wobble, 2),
                    number(pluck.settleSeconds(frames, SETTLE_WITHIN_CENTS), 2), percent(yardstick.ledShare),
                    number(pluck.strobe.levelDbfs(1f) - pluck.peakDbfs, 0, signed = true), wrong,
                ),
            )
        }
    }

    private fun summary(session: RecordingSet) {
        val measured = session.quietRoom.filter { it.hasPluck }.map { pluck ->
            val frames = pluck.frames()
            Measured(StrobeYardstick(pluck, frames), pluck.firstShown(frames)?.let { pluck.secondsOf(it) }, frames.count { it.isShown && mapper.nearestNote(it.shownHz) != pluck.string })
        }
        val sharps = measured.mapNotNull { m -> m.yardstick.stretches.maxOfOrNull { abs(it.sharp) } }
        println(
            "%-28s %-34s %5d %12s %10s %10s %9s %8s %6d".format(
                session.name, session.phones.joinToString(" / "), measured.size,
                "${sharps.count { it <= GOAL_CENTS }} of ${sharps.size}",
                number(sharps.maxOrNull(), 2), number(measured.map { it.yardstick.sweep }.filter { !it.isNaN() }.maxOrNull(), 1),
                number(measured.mapNotNull { it.first }.maxOrNull(), 2),
                percent(measured.map { it.yardstick.ledShare }.filter { !it.isNaN() }.minOrNull() ?: Float.NaN), measured.sumOf { it.wrong },
            ),
        )
    }

    private class Measured(val yardstick: StrobeYardstick, val first: Float?, val wrong: Int)

    private fun number(value: Float?, decimals: Int, signed: Boolean = false): String =
        if (value == null || value.isNaN()) "-" else (if (signed) "%+.${decimals}f" else "%.${decimals}f").format(value)

    private fun percent(share: Float): String = if (share.isNaN()) "-" else "%.0f%%".format(100 * share)

    private companion object {
        /** Phase 97's goal: the reading within this of the strobe from half a second after the pluck. */
        const val GOAL_CENTS = 2f

        const val SETTLE_WITHIN_CENTS = 2f

        /** The sets whose strings the owner tuned by the Peterson clip-on just before playing them (2026-12-10 to 12). */
        val CLIP_TUNED = listOf("steel-s26-peterson2", "nylon-xiaomi", "electric-xiaomi", "electric-cable-xiaomi", "steel-pickup-xiaomi", "ukulele-xiaomi")
    }
}

package io.github.klaboukes.twangle.core.dsp.recordings

import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.centsBetween
import io.github.klaboukes.twangle.core.dsp.music.nearestNote
import io.github.klaboukes.twangle.core.dsp.pitch.SignalGate
import io.github.klaboukes.twangle.core.dsp.pitch.TunerChain
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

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
        println("    Always three figures, one per stretch: - where a take has none (it ended, or too few readings were shown).")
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
                        pluck.name, byStretch(now) { it.strobe }, byStretch(now) { it.sharp }, byStretch(before) { it.sharp }, pluck.onsetSeconds, wrong,
                    ),
                )
            }
        }
    }

    /**
     * What the phone's screen keeps once a string isn't heard any more (`HeldReading`, Phase 102: the last reading, for
     * 2 s, when its note was shown for 0.3 s): at every place where the reading goes, its last value beside the median of
     * the second before, so a needle that swings as the string dies would show. *wrong*: another note than the string's.
     */
    @Test
    fun whatIsHeld() {
        println("=== The last reading before the needle would go blank, minus the median of the second before it, cents")
        for (session in listOf(RecordingSet("the first session", "guitar", RealPlucks.all)) + RecordingSets.all) {
            val swings = mutableListOf<Float>()
            var wrong = 0
            var short = 0
            for (pluck in session.plucks.filter { it.hasPluck }) {
                val stretch = mutableListOf<TunerChain.Frame>()
                for (frame in pluck.frames()) {
                    if (frame.isShown) {
                        if (stretch.isNotEmpty() && mapper.nearestNote(stretch.last().shownHz) != mapper.nearestNote(frame.shownHz)) stretch.clear()
                        stretch += frame
                        continue
                    }
                    if (stretch.isEmpty()) continue
                    if (stretch.size < HELD_FROM_FRAMES) {
                        short++
                    } else {
                        val before = stretch.dropLast(1).takeLast(FRAMES_PER_SECOND).map { it.shownHz }.sorted()
                        val swing = NoteMapper.centsBetween(stretch.last().shownHz, before[before.size / 2])
                        swings += swing
                        val isWrong = mapper.nearestNote(stretch.last().shownHz) != pluck.string
                        if (isWrong) wrong++
                        if (isWrong || abs(swing) > GOAL_CENTS) {
                            println("  %-34s %+6.2f c after %.1f s of %s".format(pluck.name, swing, stretch.size / FRAMES_PER_SECOND.toFloat(), mapper.nearestNote(stretch.last().shownHz)))
                        }
                    }
                    stretch.clear()
                }
            }
            val sizes = swings.map { abs(it) }.sorted()
            println("%-28s held %3d  too short %3d  wrong %2d  median %5.2f  worst %5.2f".format(session.name, swings.size, short, wrong, sizes.getOrElse(sizes.size / 2) { Float.NaN }, sizes.lastOrNull() ?: Float.NaN))
        }
    }

    /**
     * Which part of Phase 97's reading does what in a pluck's first second (0.5 to 1 s): every
     * quiet-room take as the tuner has it, without the calm start (the lead alone), and without either.
     * A take is printed where the reading is over the goal or further from the strobe than without
     * either part by more than half a cent, then a line per session over all its takes. The strobe is
     * the simulated one, which sits on the fundamental as the lead does, so *shown*, cents from the
     * note, stands beside it: on a clip-tuned set that is the distance from the clip's zero.
     */
    @Test
    fun partsSwitchedOff() {
        println("=== 0.5-1 s after the pluck, the parts of the reading switched off in turn. sharp: the reading minus the")
        println("    simulated strobe's figure; shown: cents from the note (on a clip-tuned set, marked *, from the clip's zero).")
        println("%-44s %16s %16s %16s".format("take (sharp / shown)", "now", "no calm start", "no lead either"))
        val lines = mutableListOf<String>()
        for (session in listOf(RecordingSet("the first session", "guitar", RealPlucks.all)) + RecordingSets.all) {
            val rows = session.quietRoom.filter { it.hasPluck }.mapNotNull { pluck ->
                val parts = listOf(pluck.frames(), pluck.frames(calmStart = false), pluck.frames(leadWithFundamental = false, calmStart = false))
                    .map { StrobeYardstick(pluck, it) }
                val stretches = parts.map { part -> part.stretches.firstOrNull { it.from == StrobeYardstick.STRETCHES.first().start } }
                if (stretches.any { it == null }) null else Triple(pluck, stretches.filterNotNull(), parts.map { it.sweep })
            }
            val clip = if (session.name in CLIP_TUNED) "*" else ""
            for ((pluck, parts) in rows) {
                val now = abs(parts[0].sharp)
                if (now <= GOAL_CENTS && now <= abs(parts[2].sharp) + 0.5f) continue
                println("%-44s".format(pluck.name + clip) + parts.joinToString("") { " %+8.2f / %+5.2f".format(it.sharp, it.shown) })
            }
            lines += "%-28s %5d".format(session.name + clip, rows.size) + (0..2).joinToString("") { i ->
                " %8.2f %5.2f %5.2f".format(rows.map { abs(it.second[i].sharp) }.average(), rows.map { abs(it.second[i].shown) }.average(), rows.map { it.third[i] }.filter { !it.isNaN() }.average())
            }
        }
        println()
        println("=== A line per session: mean |sharp|, mean |shown| and mean sweep up to 0.5 s; now, no calm start, no lead either")
        lines.forEach { println(it) }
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

    /**
     * Phase 97 against the tuner as it was before it (2.3.0's reading, frame for frame: no lead, no
     * calm start) on the clip-tuned takes, take by take against the clip's zero: per stretch, how far
     * each reads from it on average (|cents|), how many takes each reads nearer by more than a quarter
     * of a cent, and a sign test on those. The same take read both ways, so what the take itself
     * brings (the string a little off the clip, a body that pulls its fundamental) is in both and
     * drops out of the difference; it is not out of the distances themselves, which say more about
     * how well the clip tuned the string than about either reading (the same string plucked twice the
     * same way reads within about half a cent of itself, its takes' mean about 2 cents from the
     * clip's zero, 2026-12-12). Takes of one string are not independent, so read a group's p with care.
     */
    @Test
    fun pairedAgainstTheClip() {
        val rows = mutableListOf<Paired>()
        for (set in RecordingSets.all.filter { it.name in CLIP_TUNED }) {
            for (pluck in set.quietRoom.filter { it.hasPluck && !(set.name.startsWith("ukulele") && noteOf(it) == "G4") }) {
                val now = StrobeYardstick(pluck, pluck.frames()).stretches
                val before = StrobeYardstick(pluck, pluck.frames(leadWithFundamental = false, calmStart = false)).stretches
                for ((index, range) in StrobeYardstick.STRETCHES.withIndex()) {
                    val a = now.firstOrNull { it.from == range.start } ?: continue
                    val b = before.firstOrNull { it.from == range.start } ?: continue
                    rows += Paired(kindOf(set.name), noteOf(pluck), pluck.touch, index, a.shown, b.shown)
                }
            }
        }
        println("=== Phase 97 (now) against the tuner before it (2.3.0), take by take against the Peterson clip-on's zero")
        println("    (${CLIP_TUNED.joinToString()}; the ukulele's dead G left out). |now|, |before|: mean distance from the clip's")
        println("    zero, cents; diff: their mean difference (negative: now nearer); nearer: takes now reads nearer / further by")
        println("    more than $NEARER_CENTS cent; p: a two-sided sign test on those; signed: the mean reading, now / before.")
        val header = "%-22s %4s %7s %7s %7s %9s %7s %15s".format("", "n", "|now|", "|before|", "diff", "nearer", "p", "signed")
        for ((index, range) in StrobeYardstick.STRETCHES.withIndex()) {
            println()
            println("--- ${range.start}-${range.endInclusive} s after the pluck")
            println(header)
            val stretch = rows.filter { it.stretch == index }
            pairedLine("all", stretch)
            for (kind in KINDS) pairedLine(kind.value, stretch.filter { it.kind == kind.key })
            for (touch in listOf(Touch.PICK, Touch.FINGER)) pairedLine(touch.label, stretch.filter { it.touch == touch })
        }
        println()
        println("--- 0.5-2 s, where a player reads the needle (both stretches together), per string")
        println(header)
        val early = rows.filter { it.stretch <= 1 }
        pairedLine("all", early)
        for (note in early.map { it.kind + " " + it.note }.distinct().sortedBy { NOTE_ORDER.indexOf(it.substringAfter(' ')) + 10 * KINDS.keys.indexOf(it.substringBefore(' ')) }) {
            pairedLine(note, early.filter { it.kind + " " + it.note == note })
        }
    }

    /**
     * What the signal gate keeps from the tuner, and what a lower one would let in. A take played
     * louder ([RealPluck.louder], the room with it) is that take through a gate as much lower, since
     * the rest of the chain compares levels with each other only. First every take of the quietest set and the
     * low E's of the others: how much louder it must be before anything shows, and what the tuner would
     * then show with no gate at all, against the simulated strobe at each moment. Then per session what
     * a gate 4, 8 and 12 dB lower adds: how much longer the string shows, how far those readings are
     * from the strobe, and the frames that show another note or something before the pluck.
     */
    @Test
    fun underTheGate() {
        val sessions = listOf(RecordingSet("the first session", "guitar", RealPlucks.all)) + RecordingSets.all
        println("=== What the gate (opens at ${SignalGate.DEFAULT_THRESHOLD_DBFS} dBFS, closes ${SignalGate.DEFAULT_HYSTERESIS_DB} dB under that) keeps out. loudest: the loudest 85 ms frame after the pluck,")
        println("    and named: the loudest frame the detector finds the string in, dBFS. short: how many dB louder the take must be")
        println("    before a reading shows. Then with no gate ($NO_GATE_DB dB louder): shown, the part of the frames after the pluck, and")
        println("    until when; led by the fundamental; and for 0.5-1 and 1-2 s after the pluck the median of the reading minus the")
        println("    strobe's figure over the 0.3 s before it / of the reading from the note, cents (- under 3 readings).")
        println("%-42s %8s %7s %6s %7s %7s %6s %15s %15s".format("take", "loudest", "named", "short", "shown", "until", "led", "0.5-1", "1-2"))
        for (session in sessions) {
            for (pluck in session.quietRoom.filter { it.hasPluck && (session.name == QUIETEST || noteOf(it) == "E2") }) {
                val open = pluck.louder(NO_GATE_DB).frames().filter { pluck.secondsOf(it) >= 0f }
                val shown = open.filter { it.isShown }
                val named = open.filter { it.detectedHz > 0f && mapper.nearestNote(it.detectedHz) == pluck.string }
                val short = (0..NO_GATE_DB.toInt()).firstOrNull { db -> pluck.firstShown(pluck.louder(db.toFloat()).frames()) != null }
                val nominal = RealPlucks.nominalHz(pluck.string)
                fun medians(from: Float, to: Float): String {
                    val part = shown.filter { pluck.secondsOf(it) >= from && pluck.secondsOf(it) < to }
                    if (part.size < 3) return "-"
                    return "%+.1f / %+.1f".format(StrobeYardstick.median(part.map { fromStrobe(pluck, it) }), StrobeYardstick.median(part.map { NoteMapper.centsBetween(it.shownHz, nominal) }))
                }
                println(
                    "%-42s %8.1f %7s %6s %7s %7s %6s %15s %15s".format(
                        pluck.name, open.maxOf { it.levelDbfs } - NO_GATE_DB, number(named.maxOfOrNull { it.levelDbfs - NO_GATE_DB }, 1), short ?: "-",
                        percent(shown.size / open.size.toFloat()), number(shown.lastOrNull()?.let { pluck.secondsOf(it) }, 2), percent(shown.count { it.led } / shown.size.toFloat()),
                        medians(0.5f, 1f), medians(1f, 2f),
                    ),
                )
            }
        }
        println()
        println("=== A lower gate, per session (every take, the noisy room's too): the part of the frames after the pluck that show, then")
        println("    for the frames it adds from 0.5 s on: how many, how far from the strobe on average and how many over $GOAL_CENTS cents; frames")
        println("    shown before the pluck, and frames showing another note (in how many takes, and which).")
        println("%-28s %6s %7s %7s %8s %7s %7s  %s".format("session", "lower", "shown", "added", "off", "over $GOAL_CENTS", "before", "another note"))
        for (session in sessions) {
            val takes = session.plucks.filter { it.hasPluck }
            val asIs = takes.associateWith { it.frames() }
            for (lower in listOf(0f, 4f, 8f, 12f)) {
                var after = 0
                var shown = 0
                var before = 0
                val wrong = mutableListOf<Int>()
                val names = sortedSetOf<String>()
                val off = mutableListOf<Float>()
                for (pluck in takes) {
                    val frames = if (lower == 0f) asIs.getValue(pluck) else pluck.louder(lower).frames()
                    var others = 0
                    for ((index, frame) in frames.withIndex()) {
                        val t = pluck.secondsOf(frame)
                        if (t >= 0f) after++
                        if (!frame.isShown) continue
                        if (t < 0f) {
                            before++
                            continue
                        }
                        shown++
                        if (mapper.nearestNote(frame.shownHz) != pluck.string) {
                            others++
                            names += "${mapper.nearestNote(frame.shownHz)} for ${pluck.string}"
                        } else if (t >= StrobeYardstick.FROM_SECONDS && (lower == 0f || !asIs.getValue(pluck)[index].isShown)) {
                            off += abs(fromStrobe(pluck, frame))
                        }
                    }
                    wrong += others
                }
                println(
                    "%-28s %6.0f %7s %7d %8s %7s %7d  %s".format(
                        session.name, lower, percent(shown / after.toFloat()), off.size, number(off.average().toFloat(), 2), percent(off.count { it > GOAL_CENTS } / off.size.toFloat()),
                        before, "${wrong.sum()} (${wrong.count { it > 0 }}) ${names.joinToString()}",
                    ),
                )
            }
        }
    }

    // The reading shown minus the strobe's figure over the moment before it, cents.
    private fun fromStrobe(pluck: RealPluck, frame: TunerChain.Frame): Float {
        val t = pluck.secondsOf(frame)
        return NoteMapper.centsBetween(frame.shownHz, RealPlucks.nominalHz(pluck.string)) - pluck.strobe.cents(t - StrobeYardstick.STROBE_MOMENT_SECONDS, t)
    }

    private class Paired(val kind: String, val note: String, val touch: Touch, val stretch: Int, val now: Float, val before: Float)

    private fun pairedLine(label: String, rows: List<Paired>) {
        if (rows.isEmpty()) return
        val nearer = rows.count { abs(it.now) < abs(it.before) - NEARER_CENTS }
        val further = rows.count { abs(it.now) > abs(it.before) + NEARER_CENTS }
        println(
            "%-22s %4d %7.2f %7.2f %+7.2f %4d / %-3d %7.3f %+7.2f/%+.2f".format(
                label, rows.size, rows.map { abs(it.now) }.average(), rows.map { abs(it.before) }.average(),
                rows.map { abs(it.now) - abs(it.before) }.average(), nearer, further, signTest(nearer, further),
                rows.map { it.now }.average(), rows.map { it.before }.average(),
            ),
        )
    }

    // A two-sided sign test: the chance of a split at least this uneven if either were as likely.
    private fun signTest(a: Int, b: Int): Double {
        val n = a + b
        if (n == 0) return 1.0
        var tail = 0.0
        var term = 0.5.pow(n) // C(n, 0) / 2^n
        for (i in 0..minOf(a, b)) {
            tail += term
            term = term * (n - i) / (i + 1)
        }
        return minOf(1.0, 2 * tail)
    }

    private fun kindOf(set: String): String = if (set.startsWith("electric")) "el" else if (set.startsWith("ukulele")) "uk" else "ac"

    // A stretch's figure, or - where the take has none, so every line has one per stretch in order.
    private fun byStretch(yardstick: StrobeYardstick, figure: (StrobeYardstick.Stretch) -> Float): String =
        StrobeYardstick.STRETCHES.joinToString(" ") { range -> number(yardstick.stretches.firstOrNull { it.from == range.start }?.let(figure), 2, signed = true) }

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

        /** `HeldReading.STEADY_SECONDS` and a second, in frames (47 a second). */
        const val HELD_FROM_FRAMES = 14
        const val FRAMES_PER_SECOND = 47

        /** The set recorded quietest: the electric played unplugged. */
        const val QUIETEST = "electric-xiaomi"

        /** So much louder, every frame of every take opens the gate: the quietest room is about 20 dB under it. */
        const val NO_GATE_DB = 40f

        /** A take counts as read nearer the clip only by more than this, cents. */
        const val NEARER_CENTS = 0.25f

        val KINDS = linkedMapOf("ac" to "acoustics", "el" to "electric", "uk" to "ukulele")

        val NOTE_ORDER = listOf("E2", "A2", "D3", "G3", "B3", "E4", "C4", "A4")

        /**
         * The sets whose strings the owner tuned by the Peterson clip-on just before playing them (2026-12-10 to 12).
         * Not `steel-s26-peterson`: tuned once before that session, not string by string, so its strings had
         * minutes to drift (adding it changes no conclusion, 2026-12-12).
         */
        val CLIP_TUNED = listOf("steel-s26-peterson2", "nylon-xiaomi", "electric-xiaomi", "electric-cable-xiaomi", "steel-pickup-xiaomi", "ukulele-xiaomi")
    }
}

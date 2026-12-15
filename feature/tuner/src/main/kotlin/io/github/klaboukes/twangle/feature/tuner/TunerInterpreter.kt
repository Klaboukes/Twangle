package io.github.klaboukes.twangle.feature.tuner

import io.github.klaboukes.twangle.core.dsp.level.ReceptionTracker
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.pitch.SignalGate
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.dsp.smoothing.PitchSmoother
import io.github.klaboukes.twangle.core.dsp.smoothing.StayInTune
import io.github.klaboukes.twangle.core.dsp.smoothing.StringTracker
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.core.settings.TunerMode

/**
 * Turns raw [PitchReading]s (one per hop) into [TunerUiState]s: smooths the pitch with
 * [PitchSmoother], then picks the target, either the nearest note ([TunerMode.CHROMATIC]) or the
 * closest string of the tuning ([TunerMode.AUTO], picked by a [StringTracker], which the watch shares), or the string
 * the user locked.
 *
 * It also picks the hint line's tuning cue ([TuningCue]: "in tune" from an [InTuneDetector] with the
 * window of [TunerOptions.inTunePrecision], otherwise "Tune up" / "Tune down") and passes it through
 * a [SteadyHint], so the hint doesn't flicker. The shown hint also decides [TunerUiState.Detected.inTune],
 * so the in-tune colour and the hint agree. Both restart whenever the target changes. [frameSeconds]
 * is the time between readings (hop / sample rate).
 *
 * A pluck's reading starts only once its attack has passed ([PitchReading.settling], about 0.2 s). The
 * direction's wait counts the frames of the attack that had a pitch, so the word comes with the first
 * reading or a frame or two after it and not 0.2 s later still: the first reading is a calm one
 * already. "In tune" is not helped along: its 300 ms count from the first reading (Phase 97;
 * `SpokenPluckTest` holds what it does to TalkBack's first word). A string plucked again while it
 * shows in tune keeps it through the new pluck's sharp start: the cue is told of the attack
 * ([InTuneDetector], *A string plucked again*).
 *
 * How well the note is heard ([TunerUiState.Detected.reception]) comes from a [ReceptionTracker] fed
 * with every pitched frame's level, SNR and clarity; it starts afresh with each note. [reception]
 * gives the tracker itself, e.g. for which factor holds the figure down.
 *
 * Tips about the sound ("Play a bit louder", "Too noisy, move the phone closer", "Too loud, move the phone back") come
 * from a [TipCue] fed with every frame, through their own [SteadyHint] that is *not* restarted per
 * note: a tip stays through the gap between two plucks instead of going and coming back with each.
 *
 * The [TunerOptions] are passed with every reading, so switching mode or tuning takes effect on the
 * next frame without losing the smoothing history. A new A4 restarts the smoothing, because the
 * smoothed notes were measured against the old one. A new precision starts "in tune" over. Create
 * one per listening session; it keeps state and is not thread-safe. Apart from the returned state
 * nothing is allocated per frame.
 */
class TunerInterpreter(
    private val frameSeconds: Float,
    private val smoother: PitchSmoother = PitchSmoother(),
    /** False: the direction's wait starts at the first reading and counts none of the attack; tests turn it off to compare. */
    private val countAttack: Boolean = true,
) {
    private var noteMapper = NoteMapper()
    private var inTunePrecision = InTunePrecision.DEFAULT
    private var tuningCue = TuningCue(InTuneDetector.forPrecision(inTunePrecision))
    private val hintLine = SteadyHint<TunerHint>()
    private val tipCue = TipCue()
    private val tipLine = SteadyHint<ReceptionTip>(TIP_GAP_SECONDS)

    /** How well the current note is heard: volume, noise and clarity, smoothed. */
    val reception = ReceptionTracker(frameSeconds)
    private val strings = StringTracker()
    private var targetMidi = NO_TARGET

    // Whether the string stayed in tune; kept through silence, so short notes add up, and started over by another string.
    private val stay = StayInTune()
    private var stayMidi = NO_TARGET

    // How long the pluck whose reading has not started yet has been heard (its attack's frames with a pitch).
    private var attackSeconds = 0f

    fun interpret(reading: PitchReading, options: TunerOptions): TunerUiState {
        val mode = options.mode
        val tuning = options.tuning
        if (options.a4Hz != noteMapper.a4Hz) {
            noteMapper = NoteMapper(options.a4Hz)
            smoother.reset()
            stay.reset()
        }
        if (options.inTunePrecision != inTunePrecision) {
            inTunePrecision = options.inTunePrecision
            tuningCue = TuningCue(InTuneDetector.forPrecision(inTunePrecision))
            stay.reset()
        }
        // In guitar mode a jump onto another string of the tuning is a string change sooner; with a
        // string locked the player tunes that one, so a jump is more likely a slip.
        smoother.strings = if (mode == TunerMode.AUTO && lockedString(options) == null) tuning else null
        if (reading.isPitched) {
            val loudEnough = reading.levelDbfs >= SignalGate.DEFAULT_THRESHOLD_DBFS
            smoother.update(noteMapper.midiOf(reading.frequencyHz), reading.confidence, loudEnough, reading.levelDbfs, reading.settling)
            reception.update(reading.levelDbfs, reading.snrDb, reading.clarity)
        } else {
            // A tick that has passed can't start a note, nor end the one shown.
            smoother.noReading(reading.sustained, reading.levelDbfs)
        }
        val tip = tipLine.update(tipCue.update(reading, smoother.hasReading, frameSeconds), frameSeconds)
        if (!smoother.hasReading) {
            attackSeconds = if (countAttack && reading.isPitched && reading.settling) attackSeconds + frameSeconds else 0f
            strings.reset()
            targetMidi = NO_TARGET
            restartHint()
            reception.reset()
            return listening(options, tip)
        }

        val midi = smoother.midi
        val frequencyHz = noteMapper.frequencyOf(midi)
        return when (mode) {
            TunerMode.CHROMATIC -> detected(options, smoother.note, frequencyHz, smoother.cents, null, tip, reading.settling)
            TunerMode.AUTO -> {
                val locked = lockedString(options)
                val string = if (locked != null) {
                    // Tracking starts afresh once the lock is released.
                    strings.reset()
                    locked
                } else {
                    strings.track(midi, tuning)
                }
                // A string read an octave off, or a 12-string's octave string, reads on its string.
                val onString = StringTracker.onString(midi, tuning.strings[string].midi)
                detected(options, tuning.strings[string], noteMapper.frequencyOf(onString), tuning.centsFromString(onString, string), string, tip, reading.settling)
            }
        }
    }

    /** The tuner's own sound (the sound guide's) kept it from hearing the string for one frame ([StayInTune.unheard]). */
    fun unheardFrame() = stay.unheard(frameSeconds)

    /** The state while nothing usable is heard, with the sound's [tip] if there is one. */
    fun listening(options: TunerOptions, tip: ReceptionTip? = null): TunerUiState.Listening = TunerUiState.Listening(
        mode = options.mode,
        tuning = options.tuning,
        a4Hz = options.a4Hz,
        lockedString = lockedString(options),
        notation = options.notation,
        tip = tip,
    )

    /** The locked string in guitar mode, if it exists in the tuning; null means automatic. */
    private fun lockedString(options: TunerOptions): Int? =
        options.lockedString?.takeIf { options.mode == TunerMode.AUTO && it in 0 until options.tuning.stringCount }

    private fun detected(
        options: TunerOptions,
        target: Note,
        frequencyHz: Float,
        cents: Float,
        targetString: Int?,
        tip: ReceptionTip?,
        settling: Boolean,
    ): TunerUiState.Detected {
        // A new target has to earn "in tune" on its own, even if it starts right on pitch.
        if (target.midi != targetMidi) {
            targetMidi = target.midi
            restartHint()
        }
        if (target.midi != stayMidi) {
            stayMidi = target.midi
            stay.reset()
        }
        val stayed = stay.update(
            cents, frameSeconds, InTuneDetector.enterCentsFor(inTunePrecision), InTuneDetector.exitCentsFor(inTunePrecision), settling,
        )
        // A pluck's reading starts once its attack has passed: the direction has waited that long already.
        val heard = attackSeconds
        attackSeconds = 0f
        val hint = hintLine.update(tuningCue.update(cents, frameSeconds, settling), frameSeconds + heard)
        return TunerUiState.Detected(
            mode = options.mode,
            tuning = options.tuning,
            a4Hz = options.a4Hz,
            // A string keeps its tuning's spelling (E♭ in Half step down); chromatic follows the setting.
            noteName = if (targetString != null) {
                options.notation.nameIn(options.tuning, target.pitchClass)
            } else {
                options.notation.nameOf(target.pitchClass)
            },
            octave = target.octave,
            frequencyHz = frequencyHz,
            cents = cents,
            targetString = targetString,
            lockedString = lockedString(options),
            notation = options.notation,
            inTune = hint == TunerHint.IN_TUNE,
            hint = hint,
            reception = reception.reception,
            tip = tip,
            targetMidi = target.midi,
            stayedInTune = hint == TunerHint.IN_TUNE && stayed,
        )
    }

    private fun restartHint() {
        tuningCue.reset()
        hintLine.reset()
    }

    private companion object {
        const val NO_TARGET = Int.MIN_VALUE
    }
}

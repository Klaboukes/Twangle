package io.github.klaboukes.twangle.core.settings

import io.github.klaboukes.twangle.core.dsp.capo.Capo
import io.github.klaboukes.twangle.core.dsp.capo.SongKey
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.drone.DroneSound
import io.github.klaboukes.twangle.core.dsp.drone.DroneVoicing
import io.github.klaboukes.twangle.core.dsp.eartraining.ChordTypeQuestions
import io.github.klaboukes.twangle.core.dsp.eartraining.Exercise
import io.github.klaboukes.twangle.core.dsp.eartraining.Interval
import io.github.klaboukes.twangle.core.dsp.eartraining.IntervalDirection
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteChoice
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteMatch
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteQuestions
import io.github.klaboukes.twangle.core.dsp.metronome.ClickSound
import io.github.klaboukes.twangle.core.dsp.metronome.ClickTrack
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import io.github.klaboukes.twangle.core.dsp.metronome.SpeedTrainer
import io.github.klaboukes.twangle.core.dsp.metronome.Subdivision
import io.github.klaboukes.twangle.core.dsp.music.Instrument
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.scale.ScaleType
import kotlin.math.roundToInt

/**
 * What the tuner compares a note against. Saved in settings by [name], so don't rename the entries.
 */
enum class TunerMode {
    /** Guitar mode: the target is the closest string of the selected tuning. */
    AUTO,

    /** Any note: the target is the nearest equal-tempered note. */
    CHROMATIC,
}

/**
 * How close a note has to be to count as "in tune" (the in-tune window). Since Phase 97 everyone has
 * [PRECISE], which agrees with a strobe tuner, and [RELAXED] is a choice to turn on (Settings →
 * *Relaxed tuning*; the owner, 2026-12-06, with the measured figures). Saved in settings by [name],
 * so don't rename the entries.
 */
enum class InTunePrecision {
    /** Within 5 cents: easier to reach, for a quick tune-up or a noisy room. A choice. */
    RELAXED,

    /** Within 2 cents: what the tuner shows unless the player chose otherwise. */
    PRECISE,
    ;

    companion object {
        val DEFAULT = PRECISE
    }
}

/** Light or dark colours. Saved in settings by [name], so don't rename the entries. */
enum class ThemeMode {
    /** Follow the phone's dark-theme setting. */
    SYSTEM,
    LIGHT,
    DARK,
}

/**
 * What the tuner's meter draws (Phases 71, 72 and 78). Saved in settings by [name] under 1.1's `meter_look` key, so
 * don't rename the entries: 1.1's Classic and Light arc keep their names, and a 1.1 look that 2.0 doesn't have is read
 * by the meter look's rule (`DataStoreSettingsRepository`, docs/architecture/v2-plan.md, *Settings from 1.1*). 2.0's
 * `TRAIL` (the default from Phase 71 until the trail became a Practice tool in Phase 78) is no entry any more, so a
 * saved one reads as the default.
 */
enum class LensLook {
    /** A needle on a numbered half-circle dial (1.1's Classic meter look, the default again since Phase 78). */
    CLASSIC,

    /** A fan of little lights that opens from the centre toward the note (1.1's Light arc meter look). */
    LIGHT_ARC,

    /** Bands of stripes that drift the way the note is off and stand still in tune (1.1's strobe wave look). */
    STROBE,
    ;

    companion object {
        val DEFAULT = CLASSIC
    }
}

/**
 * What the tuner shows under its meter (2.0, Phase 78): the word that says which way to turn (Tighten · Loosen, the
 * cents small under it) or the signed cents big in its place. "In tune" and "Play a string" are words in both. Saved
 * by [name] under `under_meter`, so don't rename the entries.
 */
enum class UnderMeter {
    /** Tighten · Loosen (Too low · Too high in Any note), with the cents small under it: a beginner's help. */
    WORDS,

    /** The signed cents ("−12") big in the word's place, nothing under it. */
    CENTS,
    ;

    companion object {
        val DEFAULT = WORDS
    }
}

/**
 * How long the sound guide's in-tune chord sounds (Phase 94): the player's choice, as the blind reviewer of 2026-11-23
 * asked. One second by default, so it comes to rest (2026-12-15, with the beats; the bell before them was short, the
 * owner's pick of 2026-11-24). While it sounds the tuner can't hear the string, so a longer
 * one is a longer wait before it hears a string that slips. Saved by [name] under `in_tune_sound_length`, so don't
 * rename the entries.
 */
enum class InTuneSoundLength(val seconds: Float) {
    SHORT(0.3f),
    ONE_SECOND(1f),
    TWO_SECONDS(2f),
    ;

    companion object {
        val DEFAULT = ONE_SECOND
    }
}

/**
 * A tool of the Practice tab (Phase 32, with its switch on, [ToolSwitches.practiceTab]). Saved in
 * settings by [name], so don't rename the entries. The metronome was one until 2.0 gave it a tab of its
 * own (Phase 69): a saved `METRONOME` reads as nothing used yet.
 */
enum class PracticeTool {
    /** Chord charts for the picked instrument and tuning. */
    CHORDS,

    /**
     * A scale on the whole neck of the picked instrument and tuning, on the same root as [CHORDS]
     * (Phase 47; until then a second view of [CHORDS], picked with a Chords · Scales choice).
     */
    SCALES,

    /** The capo helper (Phase 33, with its own switch, [ToolSwitches.capoHelper]). */
    CAPO,

    /** Ear training (Phase 55, with its own switch, [ToolSwitches.earTraining]): Play it back, Intervals and Chord type. */
    EAR_TRAINING,

    /**
     * The pitch trail (2.0, Phase 78, with its switch, [ToolSwitches.pitchTrail]): a held note's last seconds as a
     * line, for singers and players without frets. The tuner's meter drew it from Phase 71 to 77.
     */
    PITCH_TRAIL,
}

/** Everything the user can change, with the defaults a fresh install starts from. */
data class AppSettings(
    /** Concert pitch in Hz, whole numbers from [NoteMapper.MIN_A4_HZ] to [NoteMapper.MAX_A4_HZ]. */
    val a4Hz: Float = NoteMapper.DEFAULT_A4_HZ,
    /** Guitar or chromatic, as last picked on the tuner, so the app reopens in it. */
    val mode: TunerMode = TunerMode.AUTO,
    /** The instrument picked in the tuning picker; [tuning] is always one of its presets or custom tunings. */
    val instrument: Instrument = Instruments.DEFAULT,
    /**
     * A preset of [instrument], or the [CustomTuning.tuning] of one of its [customTunings], lowered as
     * the player set it ([Tuning.loweredBy], 0 as written; see [tuningAsWritten]).
     */
    val tuning: Tuning = Tunings.DEFAULT,
    /** The tunings the player made, for every instrument, in the order they were made. */
    val customTunings: List<CustomTuning> = emptyList(),
    /**
     * The notation the player picked in Settings, or null (Automatic) to follow the app's language
     * ([Notation.forLanguage]). Read the one to show with [notationFor].
     */
    val notationChoice: Notation? = null,
    /** How close a note has to be to count as "in tune": 2 cents, or 5 with *Relaxed tuning* on. */
    val inTunePrecision: InTunePrecision = InTunePrecision.DEFAULT,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /**
     * Colours from the wallpaper (Android 12+) for the background, surfaces, text and accent; the in-tune green and the
     * far-off amber stay the app's own. Ignored on older phones. (1.1's styles, saved as `visual_style`, are no longer
     * read: every one shows as the one look, Ink.) Off unless switched on (the owner's review of 2026-11-03: on by
     * default, most players never saw Ink, and a green wallpaper took from the in-tune green); a 1.1 player who
     * switched it on keeps it, one who left it at 1.1's default gets Ink.
     */
    val dynamicColor: Boolean = false,
    /**
     * The high-contrast look (Phase 86): black and white (white on black in dark, black on white in light), every text
     * and meaningful line at 7:1 or more, thicker lines, no glow or tint; it sets [dynamicColor] aside. null while the
     * player has never set it: it then follows the phone, on while the phone's contrast is high or its high-contrast
     * text is on ([highContrastOn]); once they flip it, their choice holds.
     */
    val highContrast: Boolean? = null,
    /** Stop the screen from dimming while the tuner is open and hears playing (it lets go after a quiet spell). */
    val keepScreenOn: Boolean = true,
    /** One short vibration when the played note becomes in tune. */
    val vibrateInTune: Boolean = true,
    /**
     * The vibration guide (Phase 85): pulses while the tuner hears a string, one to tighten, two to loosen, quicker as
     * it nears pitch, one long buzz in tune (instead of [vibrateInTune]'s click). null while the player has never set
     * it: it then follows the screen reader, on while TalkBack (or another) is on ([vibrationGuideOn]); once they flip
     * it, their choice holds.
     */
    val vibrationGuide: Boolean? = null,
    /**
     * The sound guide (Phase 94): short sounds while the tuner hears a string, stepping up while it is too high, down
     * while too low, at the vibration guide's pace, and a soft bell in tune. Off until the player turns it on (a sound
     * from the speaker is what blind players disliked most in phone tuners), whatever TalkBack does; a switch of its
     * own beside [vibrationGuide], so either or both can be on.
     */
    val soundGuide: Boolean = false,
    /** How long the sound guide's in-tune chord sounds ([InTuneSoundLength]). */
    val inTuneSoundLength: InTuneSoundLength = InTuneSoundLength.DEFAULT,
    /**
     * The string tick-off (2.0, Phase 71), a beginner's help: each peg gets a check once its string is in tune, and
     * "All strings in tune. Play." shows once all have one; with it TalkBack's "In tune" says how many strings are done (Phase 98).
     * null while the player has never set it: it then follows the screen reader, as [vibrationGuide] does
     * ([stringTickOffOn]), since a player who can't see the pegs has no other way to know which strings are done;
     * off otherwise, so a 1.1 player (who had the ticks under "Show tuning help", `show_tune_hint`, which 2.0 no longer
     * reads) starts without them. Once they flip it, their choice holds.
     */
    val stringTickOff: Boolean? = null,
    /**
     * A string's reference tone, started by holding its peg, plays again every few seconds until a tap stops it
     * (Phase 98), so a player tuning by ear keeps both hands on the guitar. null while the player has never set it: it
     * then follows the screen reader ([repeatToneOn]), as [vibrationGuide] does; off otherwise, a single tone as before.
     */
    val repeatTone: Boolean? = null,
    /**
     * String by string (Phase 98): in guitar mode the tuner locks itself to the lowest string not yet ticked off since it
     * opened, reads every note against it and moves on to the next once it is in tune, so a slack new string that sounds
     * closest to another string is never read as that one. null while the player has never set it: it then follows the
     * screen reader ([stringByStringOn]), as [vibrationGuide] does; off otherwise, the tuner picks the string as before.
     */
    val stringByString: Boolean? = null,
    /**
     * The spoken guide (Phase 98): Twangle says the reading's words itself, through the phone's text-to-speech engine,
     * for players without TalkBack. Off until the player turns it on; quiet while a screen reader is on, which says them.
     */
    val spokenGuide: Boolean = false,
    /**
     * What goes under the meter (2.0, Phase 78): Words by default. While none was picked, 1.1's "Show tune up/down
     * hint" (`show_tune_hint`) decides: a player who had turned it off gets [UnderMeter.CENTS].
     */
    val underMeter: UnderMeter = UnderMeter.DEFAULT,
    /**
     * What the tuner's lens draws (read from Phase 71 on). 1.1's display, wave look and Calm or Bold glow are no
     * longer settings: the tuner has one meter and one glow.
     */
    val lensLook: LensLook = LensLook.DEFAULT,
    /**
     * The player has refused the microphone in Android's own dialog at least once on this install.
     * Android doesn't say whether it will show that dialog again, so the tuner uses this to tell a
     * dialog that was only dismissed (ask again) from one Android no longer shows (only Settings helps).
     */
    val micRefused: Boolean = false,
    /**
     * When Twangle was first opened on this install (or first opened in a version that noted it), in
     * ms since 1970; 0 until noted ([SettingsRepository.noteFirstUseOnce]). Google's rating window
     * never comes on the first day (Phase 50).
     */
    val firstUseMillis: Long = 0L,
    /** Google's rating window was asked for once (Phase 50), so it is never asked for again. */
    val ratingAsked: Boolean = false,
    /**
     * The tuner has said how its helpers work (Phase 99): the first time it opened with a screen reader on, it said what
     * the vibration guide's taps mean and where their switches are, once per install, so never again.
     */
    val howItWorksSaid: Boolean = false,
    /** The metronome's tempo, whole BPM from [ClickTrack.MIN_BPM] to [ClickTrack.MAX_BPM]. */
    val metronomeBpm: Int = ClickTrack.DEFAULT_BPM,
    /** The metronome's time signature. */
    val metronomeMeter: Meter = Meter.DEFAULT,
    /** One short vibration on every metronome beat (off until the player turns it on). */
    val metronomeVibrate: Boolean = false,
    /** The metronome's click (Phase 45): the wood block until another is picked. */
    val metronomeClickSound: ClickSound = ClickSound.DEFAULT,
    /**
     * The metronome's clicks between the beats (Phase 62): none until the player picks some. Kept as
     * picked in a meter that doesn't offer it (6/8 and 7/8 offer none and two), where it plays as none.
     */
    val metronomeSubdivision: Subdivision = Subdivision.DEFAULT,
    /**
     * The metronome's speed trainer (Phase 62): its start, goal, step and bars, or null until it is
     * first turned on (then it is filled in from the tempo shown, [SpeedTrainer.startingAt]).
     */
    val metronomeTrainer: SpeedTrainer? = null,
    /** Whether the speed trainer is on (only with its tool switch, [ToolSwitches.speedTrainer]). */
    val metronomeTrainerOn: Boolean = false,
    /** The Practice tab's tool used last (only with the Practice tab's switch on), or null while none was (a fresh install, or 1.1's metronome). */
    val practiceTool: PracticeTool? = null,
    /** The root picked last in the Practice tab's chord charts and scales, one for both (C on a fresh install). */
    val practiceRoot: PitchClass = PitchClass.C,
    /** The chord type picked last in the Practice tab's chord charts (major on a fresh install). */
    val practiceChordQuality: ChordQuality = ChordQuality.MAJOR,
    /** The scale picked last in the Scales tool, on [practiceRoot] (major on a fresh install). */
    val practiceScaleType: ScaleType = ScaleType.MAJOR,
    /** The shapes picked last in the Practice tab's Capo helper, by their key (C shapes on a fresh install). */
    val practiceCapoShapes: SongKey = SongKey(PitchClass.C),
    /** The capo's fret picked last in the Capo helper, 0 (no capo) to [Capo.HIGHEST_FRET] (0 on a fresh install). */
    val practiceCapoFret: Int = 0,
    /** The drone's sound under the Scales tool (Phase 48): the tanpura until another is picked. */
    val droneSound: DroneSound = DroneSound.TANPURA,
    /** The drone's notes: the root with its fifth until another is picked. */
    val droneVoicing: DroneVoicing = DroneVoicing.FIFTH,
    /** The whole drone an octave lower (off until the player turns it on). */
    val droneLower: Boolean = false,
    /** Ear training's exercise used last (Phase 55), which the tool opens on: Play it back on a fresh install. */
    val earExercise: Exercise = Exercise.DEFAULT,
    /** The notes Play it back asks for, as the player chose them: the open strings on a fresh install. */
    val earNoteChoice: NoteChoice = NoteChoice.OPEN_STRINGS,
    /** How many notes Play it back plays in a row, 1 to [NoteQuestions.MAX_LENGTH]: one on a fresh install. */
    val earNotesInRow: Int = 1,
    /** Whether Play it back takes the note asked in any octave ("Any octave counts", on a fresh install) or only the exact one. */
    val earNoteMatch: NoteMatch = NoteMatch.ANY_OCTAVE,
    /** The intervals Intervals asks, never none: [Interval.DEFAULT] (thirds, fourth, fifth, major sixth, octave) on a fresh install. */
    val earIntervals: Set<Interval> = Interval.DEFAULT,
    /** How Intervals plays them, up, down or together, never none: up on a fresh install. */
    val earDirections: Set<IntervalDirection> = IntervalDirection.DEFAULT,
    /** The chord types Chord type asks, never none: major, minor and 7 ([ChordTypeQuestions.DEFAULT]) on a fresh install. */
    val earChordTypes: Set<ChordQuality> = ChordTypeQuestions.DEFAULT,
    /**
     * Left-handed (Phase 57): the chord charts and the scale neck drawn mirrored, for a guitar held the other way
     * round (off until the player turns it on). The tuner's string row doesn't change.
     */
    val leftHanded: Boolean = false,
) {
    /** The notation to write notes in: the player's [notationChoice], else the one usual in [language] (e.g. "de"). */
    fun notationFor(language: String): Notation = notationChoice ?: Notation.forLanguage(language)

    /** Whether the vibration guide is on: the player's choice ([vibrationGuide]), else on while a [screenReaderOn]. */
    fun vibrationGuideOn(screenReaderOn: Boolean): Boolean = vibrationGuide ?: screenReaderOn

    /** Whether the string tick-off is on: the player's choice ([stringTickOff]), else on while a [screenReaderOn]. */
    fun stringTickOffOn(screenReaderOn: Boolean): Boolean = stringTickOff ?: screenReaderOn

    /** Whether a reference tone repeats: the player's choice ([repeatTone]), else on while a [screenReaderOn]. */
    fun repeatToneOn(screenReaderOn: Boolean): Boolean = repeatTone ?: screenReaderOn

    /** Whether the tuner goes string by string: the player's choice ([stringByString]), else on while a [screenReaderOn]. */
    fun stringByStringOn(screenReaderOn: Boolean): Boolean = stringByString ?: screenReaderOn

    /** Whether the high-contrast look is on: the player's choice ([highContrast]), else on while the [phoneHighContrast]. */
    fun highContrastOn(phoneHighContrast: Boolean): Boolean = highContrast ?: phoneHighContrast

    /** [tuning] as written, before the player lowered it. */
    val tuningAsWritten: Tuning
        get() = if (tuning.loweredBy == 0) {
            tuning
        } else {
            Instruments.tuningById(tuning.id) ?: pickedCustomTuning?.tuning ?: tuning
        }

    /** The custom tuning that is picked, or null when [tuning] is a preset. */
    val pickedCustomTuning: CustomTuning? get() = customTunings.firstOrNull { it.id == tuning.id }

    /** The player's own tunings for [instrument], in the order they were made. */
    fun customTuningsFor(instrument: Instrument): List<CustomTuning> =
        customTunings.filter { it.instrument == instrument }

    companion object {
        /** Rounds [hz] to whole Hz and keeps it in the range [NoteMapper] accepts. NaN gives the default. */
        fun normalizeA4(hz: Float): Float =
            if (hz.isNaN()) {
                NoteMapper.DEFAULT_A4_HZ
            } else {
                hz.coerceIn(NoteMapper.MIN_A4_HZ, NoteMapper.MAX_A4_HZ).roundToInt().toFloat()
            }
    }
}

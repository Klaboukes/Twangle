package io.github.klaboukes.twangle.feature.tuner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.MicPermissionRules
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.SpokenGuide
import io.github.klaboukes.twangle.core.audio.GuideSoundPlayer
import io.github.klaboukes.twangle.core.audio.TonePlayer
import io.github.klaboukes.twangle.core.audio.watching
import io.github.klaboukes.twangle.core.dsp.guide.GuideCue
import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import io.github.klaboukes.twangle.core.dsp.guide.GuideTiming
import io.github.klaboukes.twangle.core.dsp.guide.VibrationGuide
import io.github.klaboukes.twangle.core.dsp.intonation.IntonationInstruments
import io.github.klaboukes.twangle.core.dsp.music.Instrument
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.pitch.PitchRange
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneDetector
import io.github.klaboukes.twangle.core.dsp.strum.StrumInstruments
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.CustomTuning
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.core.settings.LensLook
import io.github.klaboukes.twangle.core.settings.SettingsRepository
import io.github.klaboukes.twangle.core.settings.ToolSwitches
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.settings.UnderMeter
import io.github.klaboukes.twangle.feature.tuner.components.GuideVibrator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow

/**
 * Owns the tuner's audio pipeline and exposes everything the screen shows as one [state].
 *
 * The microphone opens only when the permission is granted ([onPermissionChanged]) *and* the UI
 * collects [state]. It stays open 5 s after the UI stops collecting, so a rotation doesn't reopen
 * it (CLAUDE.md, hard rule 4); a failure (Android silences the microphone in the background) is tried again when the
 * screen is back in front ([setInFront], [listenAgainOnReturn]). Switching [mode] takes effect on the next frame without reopening
 * the mic, and is saved so the app reopens in it. Saved settings (tuning, A4, notation, in-tune precision) are
 * followed live, also while listening.
 * Smoothing runs on [dspDispatcher] together with the pitch detection. [saved] are the settings the
 * app already read at its start: every saved option here ([mode], [instrument], [stringTickOff] and the rest)
 * starts from them until this ViewModel's own reading arrives, so the first frames show the player's layout
 * instead of the defaults for a moment. [language] is the app's language (e.g. "de"): note names follow its habit
 * ([Notation.forLanguage]) until the player picks a notation; the screen passes a new one with [setLanguage].
 *
 * A long-press on a string plays its note through [tonePlayer] ([playString]). While that tone
 * sounds, and for [TONE_TAIL_SECONDS] after, the microphone stays open but its readings are set
 * aside, so the tuner shows the listening state instead of measuring its own tone.
 *
 * The same while a screen reader's voice plays ([screenReaderSpeech], Phase 81: TalkBack saying "12 cents flat" through
 * the speaker) and for [ScreenReaderSpeech.TAIL_SECONDS] after, so its speech is never read as a note and a spoken
 * reading can't set off the next one. Every tool beside the tuner hears nothing then either.
 *
 * With the spoken guide on (Phase 98, [AppSettings.spokenGuide]) and no screen reader, [spokenGuide] says what TalkBack
 * would ([say], from the word's live region) in the app's language ([setSpeechLocale]); it is open only while the
 * screen is [setShown], and its voice is set aside as TalkBack's is.
 *
 * With the vibration guide on (Phase 85, [AppSettings.vibrationGuideOn]: the player's choice, else on while a screen
 * reader is), [guideVibrator] taps while a note is heard, once to tighten and twice to loosen, quicker as it nears
 * pitch, and buzzes long on becoming in tune ([VibrationGuide]); [vibrateInTune]'s click is then off. It plays only
 * while the screen is [setShown] and the tuner listens.
 *
 * With the sound guide on (Phase 94, [AppSettings.soundGuide], a switch of its own: either or both can be on),
 * [guideSounds] plays the same rule's pulses as sounds, in the string's own note: a low beat while it is too low, a high one
 * while too high, slower the nearer it is ([GuideTiming.BEATS], for the taps too while the sounds are on), a soft chord in
 * tune, [AppSettings.inTuneSoundLength] long. The guide never reads itself: while its sound plays, and
 * for a reading's window and a short echo after ([GUIDE_ECHO_SECONDS]), the microphone's frames are set aside as a
 * reference tone's are, but the tuner holds what it showed and its smoothing carries on afterwards, as the string
 * still rings; the guide then waits until the tuner has heard the string for [GUIDE_LISTEN_SECONDS] before its next
 * sound, so it never repeats itself on a reading from before its own sound.
 *
 * [tools] says which music tools show (Phase 28): the tuner modes of Phases 29–31 come only
 * with their switches. Tests get every tool unless they say otherwise; the app passes its build's.
 *
 * [ratingDue] turns true, at most once ever, when Google's rating window may be asked for (Phase 50,
 * [RatingMoment]): every string of the tuning has been in tune in one go, the strings have fallen quiet
 * for [RatingMoment.QUIET_MILLIS], it is past the first day (by [clock]) and it was never asked before.
 * The screen then asks Google ([RatingWindow]) and calls [onRatingAsked].
 *
 * [tunedStrings] are the strings ticked off on their buttons (Phase 65): in tune since listening
 * started and not played clearly out of tune since, shown only with the string tick-off setting
 * on; the same [AllStringsInTune] keeps them.
 *
 * With [stringByString] on (Phase 98, [AppSettings.stringByStringOn]: the player's choice, else on while a screen reader
 * is) guitar mode goes one string at a time ([StringOrder]): the lock goes to the lowest string not yet ticked off, and
 * on to the next once it is in tune, the string just tuned set aside while it rings on ([RingingString]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TunerViewModel(
    recorder: AudioRecorder,
    private val settingsRepository: SettingsRepository,
    private val tonePlayer: TonePlayer,
    private val dspDispatcher: CoroutineDispatcher = Dispatchers.Default,
    saved: AppSettings = AppSettings(),
    language: String = "",
    val tools: ToolSwitches = ToolSwitches.ALL_ON,
    private val clock: () -> Long = System::currentTimeMillis,
    private val screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
    private val guideVibrator: GuideVibrator = GuideVibrator.NONE,
    private val listenLog: ListenLog = ListenLog.NONE,
    private val guideSounds: GuideSoundPlayer = GuideSoundPlayer.NONE,
    private val spokenGuide: SpokenGuide = SpokenGuide.NONE,
) : ViewModel() {

    /** The app's language, whose usual notation is used while the player hasn't picked one. */
    private val appLanguage = MutableStateFlow(language)

    private val pipeline = PitchPipeline(recorder, dspDispatcher)
    private val permissionGranted = MutableStateFlow(false)
    private val attempt = MutableStateFlow(0)

    /**
     * The saved settings, read once and shared by everything below (null until the first reading arrives): until Phase 91
     * each option collected the repository on its own, 17 collections of the same settings.
     */
    private val settings: StateFlow<AppSettings?> = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** [settings] once they are read. */
    private val loaded: Flow<AppSettings> = settings.filterNotNull()

    /**
     * The mode just picked on the switch, or null when none is waiting for its save. It wins over the saved mode, so
     * the switch and the readings follow a tap at once instead of after the save. Once none of the switch's saves is
     * still under way, it gives way to the saved mode when the saved mode has caught up with it, or when the saved mode
     * changed (from elsewhere: an instrument or tuning picked in Practice switches the tuner to guitar mode), which then
     * shows at once instead of after a restart. A save that failed (a full phone) leaves the saved mode as it was, so
     * the pick stays rather than flipping back at the next change of another setting (Phase 91).
     */
    private val pickedMode = MutableStateFlow<TunerMode?>(null)

    /** How many of the switch's saves ([setMode]) are under way; only touched on the main thread. */
    private var modeSavesUnderWay = 0

    /** The saved mode at the last reading of the settings, null before the first; only touched on the main thread. */
    private var lastSavedMode: TunerMode? = null

    /** Guitar or chromatic: the one last picked, which starts as the saved one. */
    val mode: StateFlow<TunerMode> =
        combine(loaded, pickedMode) { settings, picked -> picked ?: settings.mode }
            .stateIn(viewModelScope, SharingStarted.Eagerly, saved.mode)

    init {
        viewModelScope.launch {
            loaded.collect {
                val savedChanged = lastSavedMode != null && it.mode != lastSavedMode
                lastSavedMode = it.mode
                if (modeSavesUnderWay == 0 && (it.mode == pickedMode.value || savedChanged)) pickedMode.value = null
            }
        }
    }

    /** The instrument whose strings guitar mode tunes (a saved setting); the tuning is always one of its presets. */
    val instrument: StateFlow<Instrument> = loaded
        .map { it.instrument }
        .stateIn(viewModelScope, SharingStarted.Eagerly, saved.instrument)

    /** The player's own tunings, every instrument's (a saved setting); the button names a picked one by its name. */
    val customTunings: StateFlow<List<CustomTuning>> = loaded
        .map { it.customTunings }
        .stateIn(viewModelScope, SharingStarted.Eagerly, saved.customTunings)

    /** Whether the screen should stay on while the tuner is shown (a saved setting). */
    val keepScreenOn: StateFlow<Boolean> = loaded
        .map { it.keepScreenOn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.keepScreenOn)

    /**
     * Whether reaching "in tune" gives *Vibrate when in tune*'s haptic tick (a saved setting): never while the vibration
     * guide is on ([AppSettings.vibrationGuideOn]), whose long buzz says "in tune" instead, so the two never play together.
     */
    val vibrateInTune: StateFlow<Boolean> =
        combine(loaded, screenReaderSpeech.screenReaderOn) { settings, screenReader ->
            settings.vibrateInTune && !settings.vibrationGuideOn(screenReader)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.vibrateInTune && saved.vibrationGuide != true)

    /**
     * Whether the tuner's screen is shown ([setShown]): the vibration guide plays only then.
     */
    private val shown = MutableStateFlow(true)

    /** Set at once by [onHowItWorksSaid], so the words aren't asked for again while the save is under way. */
    private val howItWorksSaidNow = MutableStateFlow(false)

    /**
     * What the tuner says about its helpers before its first hint (Phase 99): with a screen reader on, until it has been
     * said once on this install ([AppSettings.howItWorksSaid]), what the vibration guide's taps mean when the guide is on
     * ([HowItWorks.TAPS]) and where the switches are; [HowItWorks.NONE] without a screen reader, so a player who sees
     * the screen never gets it. The screen says it and calls [onHowItWorksSaid].
     */
    val howItWorks: StateFlow<HowItWorks> =
        combine(loaded, screenReaderSpeech.screenReaderOn, howItWorksSaidNow) { settings, screenReader, saidNow ->
            when {
                !screenReader || settings.howItWorksSaid || saidNow -> HowItWorks.NONE
                settings.vibrationGuideOn(screenReader) -> HowItWorks.TAPS
                else -> HowItWorks.SWITCHES
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, HowItWorks.NONE)

    /** The language the spoken guide speaks ([setSpeechLocale]): the app's, with its region. */
    private val speechLocale = MutableStateFlow(Locale.getDefault())

    /**
     * Whether the spoken guide speaks (Phase 98): the player turned it on, no screen reader is on (TalkBack says the same
     * words already) and the tuner's screen is shown. Its engine is open only while this is true.
     */
    private val voiceOn: StateFlow<Boolean> =
        combine(loaded, screenReaderSpeech.screenReaderOn, shown) { settings, screenReader, shown ->
            settings.spokenGuide && !screenReader && shown
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch {
            combine(voiceOn, speechLocale) { on, locale -> locale.takeIf { on } }
                .distinctUntilChanged()
                .collect { locale -> if (locale != null) spokenGuide.open(locale) else spokenGuide.close() }
        }
    }

    /**
     * Whether the tuner's screen is in front ([setInFront]): a failure from while it was behind something (an assistant,
     * the other app of a split screen) or away gets a fresh try when it comes back ([listenAgainOnReturn]).
     */
    private val front = ScreenFront()

    /**
     * Whether guitar mode goes string by string ([AppSettings.stringByStringOn]: the player's choice, else on while a
     * screen reader is; Phase 98): read on the DSP thread every frame.
     */
    private val stringByStringOn: StateFlow<Boolean> =
        combine(loaded, screenReaderSpeech.screenReaderOn) { settings, screenReader -> settings.stringByStringOn(screenReader) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, saved.stringByString == true)

    /** Whether the sound guide is on: the voice leaves the direction to it. */
    val soundGuide: StateFlow<Boolean> =
        loaded.map { it.soundGuide }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /**
     * Whether guitar mode goes one string at a time (Phase 98, [StringOrder]): the lock moves on by itself, and while
     * nothing is heard the word says which string is next ("Next: A2").
     */
    val stringByString: StateFlow<Boolean> = stringByStringOn

    /**
     * The player let go of the lock by hand (a tap on the locked peg, "Pick strings automatically") while going string by
     * string: the order rests until the next tap on a peg, a new tuning or a new listening session. Written on the main
     * thread, read on the DSP thread.
     */
    @Volatile
    private var lockResting = false

    /**
     * The string tick-off's state: the player's choice, else on while a screen reader is ([AppSettings.stringTickOffOn]);
     * always on while going string by string, whose order follows the strings ticked off (Phase 98).
     */
    private val tickOffOn = combine(loaded, screenReaderSpeech.screenReaderOn) { settings, screenReader ->
        settings.stringTickOffOn(screenReader) || settings.stringByStringOn(screenReader)
    }.distinctUntilChanged()

    /**
     * Whether the pegs tick off the strings tuned, "All strings in tune. Play." shows once all are and TalkBack's "In tune" says how
     * many are done (the string tick-off, a saved setting; 2.0, Phase 71): never set, it follows the screen reader
     * (Phase 98, [AppSettings.stringTickOffOn]); on too while going string by string ([stringByString]).
     */
    val stringTickOff: StateFlow<Boolean> = tickOffOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.stringTickOff == true || saved.stringByString == true)

    /** What goes under the meter: the word with the cents small, or the cents big in its place (a saved setting; 2.0, Phase 78). */
    val underMeter: StateFlow<UnderMeter> = loaded
        .map { it.underMeter }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.underMeter)

    /** What the tuner's meter draws: the saved look (Classic, the Light arc or the strobe; Phase 78). */
    val lensLook: StateFlow<LensLook> = loaded
        .map { it.lensLook }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.lensLook)

    /** How close to the note counts as in tune: 2 cents, or 5 with *Relaxed tuning* on (a saved setting), for the meter's in-tune window. */
    val inTunePrecision: StateFlow<InTunePrecision> = loaded
        .map { it.inTunePrecision }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), saved.inTunePrecision)

    /** The string locked in guitar mode, or null for automatic. Cleared when the tuning changes. */
    private val lockedString = MutableStateFlow<Int?>(null)

    private val intonationOn = MutableStateFlow(false)

    /**
     * Whether the 12th-fret check is on (Phase 29): one string at a time, open then pressed at the
     * 12th fret, and whether its saddle moves. Only in guitar mode, on an instrument it is offered for
     * ([tunerTools]); kept in memory only, so the app always opens on the tuner.
     */
    val intonationCheck: StateFlow<Boolean> = intonationOn

    /** The string the 12th-fret check checks (null: none chosen), and a count that starts it afresh. */
    private val intonationChoice = MutableStateFlow(IntonationChoice(string = null, attempt = 0))

    /** The 12th-fret check's results per string, kept while the tuning stays (also across listening sessions). */
    private val intonationResults = IntonationResults()

    /**
     * The tools the tuner offers for the picked instrument ([tunerToolsFor]): the 12th-fret check, whose row the picker
     * sheet shows in guitar mode, and the strum check, whose button stands above the pegs. Picking an instrument without
     * one turns it off too.
     */
    val tunerTools: StateFlow<List<TunerTool>> = loaded
        .map { tunerToolsFor(tools, it.instrument) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, tunerToolsFor(tools, saved.instrument))

    private val strumOn = MutableStateFlow(false)

    /** Counted up each time the strum check's button is turned on. */
    private val strumAttempt = MutableStateFlow(0)

    /**
     * Whether the strum check's button is on (2.0, Phase 74, after the owner's guitar check of 2026-11-03: deciding by
     * itself what each sound was flickered): the next strum is read as a strum of the open strings, its verdicts shown
     * in the panel, and once it has rung out the button turns itself off, so the strings are tuned one by one with the
     * panel following them ([heardStrum]). Only in guitar mode, where [tunerTools] offers it; kept in memory only.
     */
    val strumCheck: StateFlow<Boolean> = strumOn

    /** The 12th-fret check, its string and the strum check's button in one flow, so the options combine stays small. */
    private val toolChoice = combine(intonationOn, intonationChoice, strumOn, strumAttempt) { intonation, choice, strum, attempt ->
        ToolChoice(intonation, choice, StrumChoice(strum, attempt))
    }

    /**
     * What readings are compared with; null until the saved settings have loaded. Rebuilt only
     * when an input changes, and read by the DSP loop on every frame.
     */
    private val options: StateFlow<TunerOptions?> =
        combine(loaded, pickedMode, lockedString, toolChoice, appLanguage) { settings, picked, locked, tool, language ->
            TunerOptions(
                mode = picked ?: settings.mode,
                tuning = settings.tuning,
                a4Hz = settings.a4Hz,
                lockedString = locked,
                notation = settings.notationFor(language),
                inTunePrecision = settings.inTunePrecision,
                intonationCheck = tool.intonation && tools.intonationCheck && IntonationInstruments.offers(settings.instrument),
                intonationString = tool.choice.string,
                intonationAttempt = tool.choice.attempt,
                intonationScaleMm = IntonationInstruments.scaleLengthMm(settings.instrument),
                voice = settings.instrument.voice,
                strumsHeard = tools.strumCheck && StrumInstruments.offers(settings.instrument),
                strumCheck = tool.strum.on,
                strumAttempt = tool.strum.attempt,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The selected tuning and the notation its notes are named in, for the instrument and tuning panel
     * while the tuner isn't listening (the microphone not allowed); null until the saved settings have loaded.
     */
    val panelTuning: StateFlow<PanelTuning?> = options
        .map { it?.let { options -> PanelTuning(options.tuning, options.notation) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Whether the microphone was ever refused in Android's dialog on this install (a saved setting, see [MicPermissionRules]). */
    val micRefused: StateFlow<Boolean> = loaded
        .map { it.micRefused }
        .stateIn(viewModelScope, SharingStarted.Eagerly, saved.micRefused)

    /** When the app was first used and whether the rating window was asked for (saved settings); null until loaded. */
    private val ratingRecord: StateFlow<RatingRecord?> = loaded
        .map { RatingRecord(it.firstUseMillis, it.ratingAsked) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Set at once by [onRatingAsked], so the window is never asked for twice while the save is under way. */
    @Volatile
    private var ratingAskedNow = false

    private val ratingDueNow = MutableStateFlow(false)

    /** Google's rating window may be asked for now (see the class comment); false again after [onRatingAsked]. */
    val ratingDue: StateFlow<Boolean> = ratingDueNow

    private val tunedNow = MutableStateFlow<TunedStrings?>(null)

    /**
     * The strings ticked off on their buttons (Phase 65): in tune since the tuner started listening,
     * and not played clearly out of tune since; null while none is, and always null while the string
     * tick-off ([AppSettings.stringTickOffOn]; 2.0, Phase 71) is off. Kept by
     * [AllStringsInTune] on the DSP thread, so it follows the tuner's own in-tune and out-of-tune
     * rules, in guitar mode only; a new tuning or A4 starts it afresh, and it goes when listening
     * stops (the tuner left for more than 5 s, the app in the background, the microphone lost). The
     * screen shows it only for the [TunedStrings.tuning] it shows.
     */
    val tunedStrings: StateFlow<TunedStrings?> =
        combine(tunedNow, tickOffOn) { tuned, shown ->
            tuned.takeIf { shown }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The wait for the strings to fall quiet after the last one came in tune; touched only on the DSP thread. */
    private var ratingWait: Job? = null

    private val heardNow = MutableStateFlow<HeardStrum>(HeardStrum.None)

    /**
     * The strum check's strum (2.0, Phase 74): after a tap on its button, the next strum of the open strings with each
     * string's verdict (its column in the lens's place, "4 of 6 in tune" in the word's place), heard by the analysis
     * beside the tuner ([PitchPipeline.listen], [StrumHearing]) and kept as [HeardShown] says: while it rings the
     * tuner's own note is set aside ([state] then waits), and the strings tuned one by one after it take the tuner's
     * verdicts. Its brake is [ToolSwitches.strumCheck]; only in guitar mode, and nothing while the 12th-fret check is
     * on or a reference tone sounds. Written on the DSP thread,
     * [HeardStrum.None] again when the tuning, the A4 or the mode changes and when listening stops.
     */
    val heardStrum: StateFlow<HeardStrum> = heardNow

    /** The string whose tone was played last, while its tone may still sound. */
    private val playedString = MutableStateFlow<Int?>(null)

    /** Whether a held string's tone repeats ([AppSettings.repeatToneOn]: the player's choice, else on with a screen reader). */
    private val repeatToneOn: StateFlow<Boolean> =
        combine(loaded, screenReaderSpeech.screenReaderOn) { settings, screenReader -> settings.repeatToneOn(screenReader) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, saved.repeatTone == true)

    /**
     * Whether [playedString]'s tone repeats now (Phase 98): from [playString] until a stop or the last repeat, the gaps
     * between the tones included, so the string stays the one sounding, a tap still only stops it, and the microphone
     * keeps setting its frames aside in the gaps (the tuner doesn't read, and TalkBack doesn't speak, between tones).
     */
    private val repeating = MutableStateFlow(false)

    /** The coroutine playing [playedString]'s tone again ([repeatTone]), while one does. */
    private var repeatJob: Job? = null

    /** Whether a reference tone sounds now, or repeats and sounds again in a moment. */
    private fun toneActive(): Boolean = tonePlayer.isPlaying.value || repeating.value

    /**
     * The string whose reference tone is sounding now (lowest = 0), or null. Set by [playString],
     * cleared when the tone has died away or is stopped; a repeating tone's string stays between its tones.
     */
    val soundingString: StateFlow<Int?> =
        combine(playedString, tonePlayer.isPlaying, repeating) { string, playing, again -> string.takeIf { playing || again } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // A lock belongs to one tuning: a string index means something else in another tuning.
        // A tone still sounding belonged to the old tuning too.
        viewModelScope.launch {
            loaded.map { it.tuning }.distinctUntilChanged().drop(1).collect {
                lockedString.value = null
                lockResting = false
                // The 12th-fret check starts again at "choose a string" (its results go with the tuning).
                intonationChoice.value = IntonationChoice(string = null, attempt = intonationChoice.value.attempt + 1)
                stopTone()
            }
        }
        // Going string by string turned off (Settings, or TalkBack off while never set): its lock goes with it, so the
        // tuner picks the string again. Turned on, the order locks the lowest string not yet in tune at the next frame.
        viewModelScope.launch {
            stringByStringOn.drop(1).collect { on ->
                lockResting = false
                if (!on) lockedString.value = null
            }
        }
        // An instrument without frets has no 12th-fret check: it turns off.
        viewModelScope.launch {
            tunerTools.collect {
                if (TunerTool.INTONATION_CHECK !in it) intonationOn.value = false
                if (TunerTool.STRUM_CHECK !in it) setStrumCheck(false)
            }
        }
    }

    /**
     * What the tuner shows. Once the microphone was let go of (5 s after the screen stopped watching), a note heard last
     * becomes listening ([shownWhileWatched]), so the screen coming back doesn't show the old note for a frame.
     */
    val state: StateFlow<TunerUiState> = combine(permissionGranted, attempt) { granted, _ -> granted }
        .flatMapLatest { granted -> if (granted) listenAgainOnReturn(front.returns, ::listen) else flowOf(TunerUiState.PermissionRequired) }
        .shownWhileWatched(viewModelScope, TunerUiState.PermissionRequired, stopTimeoutMillis = 5_000)

    /** The player refused the microphone in Android's dialog: saved, so [micRefused] knows it on later starts too. */
    fun onMicRefused() {
        if (!micRefused.value) viewModelScope.launch { settingsRepository.setMicRefused(true) }
    }

    /** Tells the ViewModel whether `RECORD_AUDIO` is granted. The mic stays closed until it is. */
    fun onPermissionChanged(granted: Boolean) {
        permissionGranted.value = granted
    }

    /** The app's language changed (e.g. to "fr"): note names follow its habit unless the player picked a notation. */
    fun setLanguage(language: String) {
        appLanguage.value = language
    }

    /** Switches to [mode] straight away and saves it, so the next start opens in it too. */
    fun setMode(mode: TunerMode) {
        // Chromatic mode has no strings to show which one sounds.
        if (mode != this.mode.value) stopTone()
        if (mode != TunerMode.AUTO) {
            intonationOn.value = false
            setStrumCheck(false)
        }
        pickedMode.value = mode
        modeSavesUnderWay++
        viewModelScope.launch {
            try {
                settingsRepository.setMode(mode)
            } finally {
                modeSavesUnderWay--
            }
        }
    }

    /**
     * Locks guitar mode to string [index] (lowest = 0), or back to automatic if it was already
     * locked. Kept while switching to chromatic and back. Going string by string ([stringByString]) the order goes on
     * from the string tapped, and back to automatic it rests until the next tap.
     *
     * While a reference tone sounds, a tap on any string only stops the tone ("tap again to stop"):
     * the lock stays as it was, so stopping the sound never changes what the tuner listens for.
     */
    fun toggleString(index: Int) {
        if (toneActive()) {
            stopTone()
            return
        }
        if (intonationOn.value) {
            // In the 12th-fret check a string is tapped to check it (again).
            checkIntonationOf(index)
        } else {
            val lock = if (lockedString.value == index) null else index
            lockedString.value = lock
            // String by string (Phase 98): "Pick strings automatically" rests the order; a tap on a peg goes on from it.
            lockResting = lock == null
        }
    }

    /**
     * Switches the 12th-fret check [on] or off (only where [tunerTools] offers it). It keeps the microphone open and
     * switches to guitar mode; it starts at "choose a string".
     */
    fun setIntonationCheck(on: Boolean) {
        if (on && TunerTool.INTONATION_CHECK !in tunerTools.value) return
        if (on) {
            if (mode.value != TunerMode.AUTO) setMode(TunerMode.AUTO)
            intonationChoice.value = IntonationChoice(string = null, attempt = intonationChoice.value.attempt + 1)
            setStrumCheck(false)
        }
        intonationOn.value = on
    }

    /**
     * Turns the strum check's button [on] (only where [tunerTools] offers it): the verdicts of the strum before go and the
     * next strum is read. Off by a tap again, or by itself once that strum has rung out (in [listen]).
     */
    fun setStrumCheck(on: Boolean) {
        if (on && TunerTool.STRUM_CHECK !in tunerTools.value) return
        if (on) strumAttempt.update { it + 1 }
        strumOn.value = on
    }

    /** The strum check's panel closed (its × or Back): the button off and the strum shown gone, the tuner's own lens back. */
    fun closeStrumCheck() {
        strumOn.value = false
        // The next listening step sees a new turn and clears what the strum showed.
        strumAttempt.update { it + 1 }
    }

    /** The last [closeToolsOnRequest] count acted on. */
    private var closedToolsRequest = 0

    /**
     * The navigation bar's Tuner tab was tapped: [request] goes up with every tap (0 before the first).
     * The 12th-fret check, if on, turns off, so the tab always leads to the plain tuner, also from another tab.
     * A count already acted on changes nothing, so the tuner shown again another way (back from the
     * tuning editor, the phone turned) keeps its tool.
     */
    fun closeToolsOnRequest(request: Int) {
        if (request == closedToolsRequest) return
        closedToolsRequest = request
        intonationOn.value = false
        setStrumCheck(false)
    }

    /** The 12th-fret check starts on string [index] (lowest = 0), from its open note. */
    fun checkIntonationOf(index: Int) {
        intonationChoice.value = IntonationChoice(string = index, attempt = intonationChoice.value.attempt + 1)
    }

    /** "Check again": the same string, from its open note. */
    fun checkIntonationAgain() {
        val choice = intonationChoice.value
        intonationChoice.value = choice.copy(attempt = choice.attempt + 1)
    }

    /** "Next string": the next string of the tuning; after the last, back to choosing, with every string's result shown. */
    fun checkNextString() {
        val count = options.value?.tuning?.stringCount ?: return
        val next = intonationChoice.value.string?.plus(1)?.takeIf { it < count }
        intonationChoice.value = IntonationChoice(string = next, attempt = intonationChoice.value.attempt + 1)
    }

    /**
     * Plays string [index]'s note of the current tuning at the current A4, in the picked
     * instrument's voice (a plucked guitar string, a bowed violin string), so it can be tuned by ear;
     * a 12-string's course with an octave string sounds as the pair. A tone already sounding gives way to it. Does nothing before the settings have loaded or for a
     * string the tuning doesn't have.
     */
    fun playString(index: Int) {
        if (!soundString(index)) return
        playedString.value = index
        repeatJob?.cancel()
        repeating.value = repeatToneOn.value
        repeatJob = if (repeating.value) viewModelScope.launch { repeatTone(index) } else null
    }

    /** Plays string [index]'s tone once; false before the settings have loaded or for a string the tuning doesn't have. */
    private fun soundString(index: Int): Boolean {
        val options = options.value ?: return false
        val note = options.tuning.strings.getOrNull(index) ?: return false
        tonePlayer.play(NoteMapper(options.a4Hz).frequencyOf(note), options.voice, octavePair = options.tuning.hasOctaveString(index))
        return true
    }

    /**
     * Plays string [index]'s tone again [TONE_REPEAT_GAP_MS] after each one dies away, up to [TONE_REPEATS] times (about a
     * minute, so a tone forgotten while the player turns away stops by itself), unless a tap, another string, a new
     * tuning or the tuner leaving the screen stops it first ([stopTone], which cancels this), or the phone cut the tone
     * short ([TonePlayer.cutShort]: another app's sound, a call, headphones unplugged). Phase 98: a player tuning
     * by ear keeps both hands on the guitar, where a held peg had to be pressed again for each tone.
     */
    private suspend fun repeatTone(index: Int) {
        val me = currentCoroutineContext()[Job]
        try {
            repeat(TONE_REPEATS + 1) { played ->
                // The tone starts (a refused one, during a call, never does: then nothing repeats), then dies away.
                withTimeoutOrNull(TONE_START_TIMEOUT_MS) { tonePlayer.isPlaying.first { it } } ?: return
                tonePlayer.isPlaying.first { !it }
                if (played == TONE_REPEATS || tonePlayer.cutShort) return
                delay(TONE_REPEAT_GAP_MS)
                // Asked again: a refused tone is told a moment after it has ended.
                if (tonePlayer.cutShort) return
                if (!soundString(index)) return
            }
        } finally {
            // Not when another string's tone took over: its own repeat is under way.
            if (repeatJob === me) repeating.value = false
        }
    }

    /** Stops a reference tone that is sounding (it fades out within a few tens of ms), and its repeats; also when the tuner leaves the screen. */
    fun stopTone() {
        playedString.value = null
        repeatJob?.cancel()
        repeatJob = null
        repeating.value = false
        if (tonePlayer.isPlaying.value) tonePlayer.stop()
    }

    /**
     * The tuner's screen is [shown] or not (the app in the background, another tab or Settings open). The microphone
     * stays open 5 s after the screen goes (hard rule 4), but the vibration guide stops at once: a player who left the
     * tuner shouldn't feel it.
     */
    fun setShown(shown: Boolean) {
        this.shown.value = shown
        if (!shown) {
            stopGuide()
            // Google's rating window comes only right after the tuning, never on coming back ([followRatingMoment]).
            ratingDueNow.value = false
        }
    }

    /**
     * The spoken guide says [text] (Phase 98): what the word's live region announces now, given by the screen as
     * TalkBack would hear it. Nothing unless the guide is on ([voiceOn]).
     */
    fun say(text: String) {
        if (voiceOn.value) spokenGuide.say(text)
    }

    /** The app's language, which the spoken guide speaks. */
    fun setSpeechLocale(locale: Locale) {
        speechLocale.value = locale
    }

    /** Stops whatever the vibration and sound guides play. */
    private fun stopGuide() {
        guideVibrator.stop()
        guideSounds.stop()
    }

    /**
     * The tuner's screen is in front or not ([ReportShown]: resumed with its window focused). A microphone that failed
     * while it wasn't (Android silences it in the background, under an assistant, beside the app of a split screen that
     * records) is tried again when it is back in front ([listenAgainOnReturn]).
     */
    fun setInFront(inFront: Boolean) {
        front.set(inFront)
    }

    override fun onCleared() {
        stopTone()
        stopGuide()
        spokenGuide.close()
    }

    /**
     * Saves [instrument] with its standard tuning; listening follows from the next frame, with the
     * longer window for low strings where needed. The instrument already picked keeps its tuning.
     */
    fun setInstrument(instrument: Instrument) {
        viewModelScope.launch { settingsRepository.setInstrument(instrument) }
    }

    /**
     * Saves [tuning] as the selected tuning, lowered as it is ([Tuning.loweredBy]); listening follows
     * it from the next frame.
     */
    fun setTuning(tuning: Tuning) {
        viewModelScope.launch { settingsRepository.setTuning(tuning) }
    }

    /**
     * Lowers the selected tuning [semitones] below the tuning as written (0: as written); listening
     * follows from the next frame, with the longer window for low strings where needed.
     */
    fun setLoweredBy(semitones: Int) {
        viewModelScope.launch { settingsRepository.setLoweredBy(semitones) }
    }

    /**
     * Deletes the player's own tuning [id] for good; when it was picked, the tuner goes back to its
     * instrument's standard tuning (see [SettingsRepository.deleteCustomTuning]).
     */
    fun deleteCustomTuning(id: String) {
        viewModelScope.launch { settingsRepository.deleteCustomTuning(id) }
    }

    /** The screen began to say how the helpers work ([howItWorks]): saved, so it is never said again on this install. */
    fun onHowItWorksSaid() {
        howItWorksSaidNow.value = true
        viewModelScope.launch { settingsRepository.setHowItWorksSaid(true) }
    }

    /** The screen asked Google for its rating window: saved, so it is never asked for again. */
    fun onRatingAsked() {
        ratingAskedNow = true
        ratingDueNow.value = false
        viewModelScope.launch { settingsRepository.setRatingAsked(true) }
    }

    private fun mayAskRating(): Boolean {
        val record = ratingRecord.value ?: return false
        return RatingMoment.mayAsk(record.firstUseMillis, record.asked || ratingAskedNow, clock())
    }

    /**
     * Follows every state of a listening session on the DSP thread, for Google's rating window: once
     * [AllStringsInTune] has [completed] the tuning while the window may be asked for ([armed] true, returned), the
     * first stretch of [RatingMoment.QUIET_MILLIS] without a note makes [ratingDue] true. A note heard
     * meanwhile starts the wait again, so the window never comes mid-tuning. With the tuner's screen gone (the
     * microphone outlives it by 5 s) the moment is over: nothing waits on for the player's return. Allocates nothing
     * per state.
     */
    private fun followRatingMoment(shown: TunerUiState, completed: Boolean, armed: Boolean): Boolean {
        if (!this.shown.value) {
            ratingWait?.cancel()
            ratingWait = null
            return false
        }
        val nowArmed = armed || (completed && mayAskRating())
        if (!nowArmed) return false
        if (shown is TunerUiState.Listening) {
            if (ratingWait?.isActive != true) {
                ratingWait = viewModelScope.launch {
                    delay(RatingMoment.QUIET_MILLIS)
                    untilScreenReaderQuiet()
                    if (this@TunerViewModel.shown.value && mayAskRating()) ratingDueNow.value = true
                }
            }
        } else {
            ratingWait?.cancel()
            ratingWait = null
        }
        return true
    }

    /**
     * With a screen reader on, returns once its voice has been quiet for [RatingMoment.SPEECH_QUIET_MILLIS] (Phase 99):
     * TalkBack saying "In tune, E 4. 6 of 6 tuned" is never talked over by Google's rating window, which
     * TalkBack would start to read at once. The tuner shows no note while the voice plays (its frames set aside), so
     * the quiet wait before it can end in the middle of the speech. Without a screen reader, returns at once.
     */
    private suspend fun untilScreenReaderQuiet() {
        if (!screenReaderSpeech.screenReaderOn.first()) return
        screenReaderSpeech.speaking
            .transformLatest { speaking ->
                if (!speaking) {
                    delay(RatingMoment.SPEECH_QUIET_MILLIS)
                    emit(Unit)
                }
            }
            .first()
    }

    /** The pitch of the string the sound guide last sounded for, whose beats the pipeline leaves out; NaN with it off. */
    @Volatile
    private var beatsFor = Float.NaN

    /**
     * Feeds the guide (the vibration guide, Phase 85, and the sound guide, Phase 94: one rule, [VibrationGuide]) one
     * state [shown] on the DSP thread and plays what it asks for on what [switches] has on: taps or sounds while a note
     * is heard and its direction settled (the word's own [TunerHint]), a beat a little longer the closer the string
     * is ([VibrationGuide.closeness]), the long buzz or the chord on becoming in tune.
     * Anything but a note (listening, the 12th-fret check, the strum check, a reference tone or TalkBack's voice set
     * aside) is a silence to it. Both off, it starts afresh. Allocates nothing.
     */
    private fun followGuide(guide: VibrationGuide, shown: TunerUiState, switches: GuideSwitches, precision: InTunePrecision) {
        if (!switches.sound) beatsFor = Float.NaN
        if (!switches.any) {
            guide.reset()
            return
        }
        guide.timing = if (switches.sound) GuideTiming.BEATS else GuideTiming.PHONE
        val edge = InTuneDetector.enterCentsFor(precision)
        val pulse = if (shown is TunerUiState.Detected) {
            guide.update(guideCueOf(shown.hint), shown.cents, shown.targetMidi, pipeline.frameSeconds, edge)
        } else {
            guide.update(GuideCue.NONE, Float.NaN, NO_GUIDE_TARGET, pipeline.frameSeconds)
        }
        if (pulse == GuidePulse.NONE) return
        if (switches.vibration) guideVibrator.play(pulse)
        // A pulse comes only with a note (Detected): the beat sounds in the note it should be.
        if (switches.sound && shown is TunerUiState.Detected) {
            val targetHz = shown.a4Hz * 2f.pow((shown.targetMidi - A4_MIDI) / 12f)
            beatsFor = targetHz
            guideSounds.play(pulse, targetHz, switches.inTuneSeconds, VibrationGuide.closeness(shown.cents, edge))
        }
    }

    /**
     * Going string by string (Phase 98): feeds [order] the state [shown] on the DSP thread and moves the lock as it says;
     * a lock moved on from a string sets that string aside while it rings on ([ringing]). Only in guitar mode, with
     * the setting on, and never in the 12th-fret check; the strum check pauses it ([StringOrder.pause]). Allocates nothing.
     */
    private fun followStringOrder(order: StringOrder, ringing: RingingString, shown: TunerUiState, allInTune: AllStringsInTune) {
        val current = options.value ?: return
        if (!stringByStringOn.value || current.mode != TunerMode.AUTO || current.intonationChecking) {
            if (ringing.holding && !stringByStringOn.value) ringing.stop()
            return
        }
        val locked = lockedString.value
        val wanted = if (strumOn.value || heardNow.value != HeardStrum.None) {
            order.pause(locked)
        } else {
            val tuned = if (allInTune.tuning == current.tuning) allInTune.tuned else 0L
            order.update(shown, current.tuning, locked, tuned, lockResting)
        }
        if (wanted == StringOrder.KEEP) return
        lockedString.value = if (wanted == StringOrder.NO_LOCK) null else wanted
        val from = order.movedFrom
        if (from != StringOrder.NO_STRING && from < current.stringHz.size) ringing.start(current.stringHz[from]) else ringing.stop()
    }

    /**
     * Whether the tuner goes on showing [inTune], the locked string's last reading in tune, in the pause before [order]
     * moves on: only while that string is still the locked one in guitar mode with *One string at a time* on.
     */
    private fun pausesOn(inTune: TunerUiState.Detected, order: StringOrder, current: TunerOptions): Boolean =
        order.pausing && stringByStringOn.value && current.mode == TunerMode.AUTO && !current.intonationChecking &&
            !strumOn.value && heardNow.value == HeardStrum.None && inTune.tuning == current.tuning &&
            inTune.a4Hz == current.a4Hz && inTune.targetString != null && inTune.targetString == lockedString.value

    /** Publishes [allInTune]'s strings in tune as [tunedStrings], only when they changed (a few times a session). */
    private fun publishTuned(allInTune: AllStringsInTune) {
        val mask = allInTune.tuned
        val shown = tunedNow.value
        val tuning = allInTune.tuning
        when {
            mask == 0L || tuning == null -> if (shown != null) tunedNow.value = null
            shown == null || shown.mask != mask || shown.tuning != tuning -> tunedNow.value = TunedStrings(tuning, mask)
        }
    }

    /** Publishes what the tuner shows of what it heard, only when it changed (at most ten times a second while a strum rings). */
    private fun publishHeard(shown: HeardStrum) {
        if (heardNow.value != shown) heardNow.value = shown
    }

    /** Opens the microphone again after an error. */
    fun retry() {
        attempt.value++
    }

    companion object {
        /**
         * After a reference tone has left the speaker the microphone is ignored this much longer, so
         * the room's echo of it isn't read as a note either.
         */
        const val TONE_TAIL_SECONDS = 0.3f

        /** A repeating tone ([AppSettings.repeatTone]) sounds again this long after the one before has died away. */
        const val TONE_REPEAT_GAP_MS = 1_000L

        /** How many times a tone repeats after the first: about a minute, a tone (4 s) and a gap each. */
        const val TONE_REPEATS = 11

        /** How long a tone may take to start before its repeats are given up (the audio server refused it). */
        private const val TONE_START_TIMEOUT_MS = 2_000L

        /**
         * After the sound guide's sound has left the speaker, its echo and the delay before the microphone's reading
         * shows it: set aside this much longer than a reading's window (~85 ms; [PitchPipeline.windowSeconds]). Shorter
         * than a reference tone's tail, as the guide's sounds are short and soft and die away by themselves. 0.05 s until
         * 2026-12-15, when the beats took the string's own note, which an echo would show as in tune.
         */
        const val GUIDE_ECHO_SECONDS = 0.1f

        /** The MIDI number of A4. */
        private const val A4_MIDI = 69

        /**
         * After the frames set aside for the sound guide's sound, the tuner hears the string this long before the guide
         * may play again, so the next sound says what the string does now, not what it did before. 0.1 s until
         * 2026-12-15, when near the note the tuner heard the string for a quarter of the time only (the owner: "no room
         * for the mic to listen"); now it is half.
         */
        const val GUIDE_LISTEN_SECONDS = 0.25f

        /** The guide's target while no note is heard (any number does: the cue says there is none). */
        private const val NO_GUIDE_TARGET = Int.MIN_VALUE
    }

    /**
     * The readings while the microphone is open. A screen reader's voice is watched for as long as it is ([watching]:
     * nothing is asked of the system once the tuner stops listening); the spoken guide's voice is set aside as it is.
     */
    private fun listen(): Flow<TunerUiState> = flow {
        screenReaderSpeech.watching { screenReaderSpeaking ->
            val speaking = combine(screenReaderSpeaking, spokenGuide.speaking) { screenReader, guide -> screenReader || guide }
                .stateIn(this)
            // Which guides are on, followed while listening: the vibration guide by the player's choice, else the screen
            // reader; the sound guide only by the player's choice.
            val guide = combine(loaded, screenReaderSpeech.screenReaderOn) { settings, screenReader ->
                GuideSwitches(
                    vibration = settings.vibrationGuideOn(screenReader),
                    sound = settings.soundGuide,
                    inTuneSeconds = settings.inTuneSoundLength.seconds,
                )
            }.stateIn(this)
            emitAll(readings(speaking, guide))
        }
    }
        // Leaving the tuner ends the wait: the window comes only right after the tuning, never on coming back.
        // The strings ticked off go too: they say what was tuned since the tuner opened. The guide stops at once.
        .onCompletion {
            ratingWait?.cancel()
            ratingWait = null
            ratingDueNow.value = false
            tunedNow.value = null
            heardNow.value = HeardStrum.None
            strumOn.value = false
            stopGuide()
        }
        // Most frames look the same on screen as the last state sent: an equal Listening state in
        // silence, or a note whose readout and needle moved less than the screen shows. Dropping
        // them here, on the DSP thread, keeps them from waking the main thread ~47 times a second.
        .distinctUntilChanged { old, new -> old.looksLike(new) }
        .showingMicFailures(listenLog)
        .flowOn(dspDispatcher)

    /**
     * What the tuner shows of each frame; [speaking] says whether a voice plays now (a screen reader's or the spoken
     * guide's), [guideSwitches]
     * which guides are on.
     */
    private fun readings(speaking: StateFlow<Boolean>, guideSwitches: StateFlow<GuideSwitches>): Flow<TunerUiState> = flow {
        var interpreter = TunerInterpreter(pipeline.frameSeconds)
        // The vibration guide (Phase 85) follows every state shown, so its taps, the word and the colour agree.
        val guide = VibrationGuide()
        val intonationInterpreter = IntonationInterpreter(pipeline.frameSeconds, intonationResults)
        val heardInterpreter = HeardStrumInterpreter()
        val heardShown = HeardShown(pipeline.frameSeconds)
        // This session's strings in tune: ticked off on their buttons, and Google's rating window (Phase 50) once the set is complete.
        val allInTune = AllStringsInTune(pipeline.frameSeconds)
        // String by string (Phase 98): the lock moves on by itself; the string just tuned is set aside while it rings on.
        val order = StringOrder(pipeline.frameSeconds)
        val ringing = RingingString(pipeline.frameSeconds)
        lockResting = false
        var ratingArmed = false
        val initial = options.filterNotNull().first()
        emit(if (initial.intonationChecking) intonationInterpreter.shown(initial) else interpreter.listening(initial))
        val tailFrames = ceil(TONE_TAIL_SECONDS / pipeline.frameSeconds).toInt()
        val speechTailFrames = ScreenReaderSpeech.tailFrames(pipeline.frameSeconds)
        // Frames still to set aside: the tone or a screen reader's voice sounds, or its echo may still be in the room.
        var ignoredFrames = 0
        // The sound guide's own sound (Phase 94): frames still to set aside while the tuner holds what it showed (the
        // sound, a reading's window and its echo), then frames the guide still waits while the tuner hears the string.
        val guideTailFrames = ceil((pipeline.windowSeconds(PitchRange.STANDARD) + GUIDE_ECHO_SECONDS) / pipeline.frameSeconds).toInt()
        val guideLowTailFrames = ceil((pipeline.windowSeconds(PitchRange.LOW) + GUIDE_ECHO_SECONDS) / pipeline.frameSeconds).toInt()
        val guideListenFrames = ceil(GUIDE_LISTEN_SECONDS / pipeline.frameSeconds).toInt()
        var guideSetAside = 0
        var guideWaits = 0
        // Whether this frame was set aside for the guide's sound, and what the tuner showed before it.
        var heldForGuide = false
        var lastShown: TunerUiState? = null
        // String by string: the last reading in tune, shown on in the pause before the next string ([StringOrder.pausing]),
        // and whether this frame shows it so.
        var inTuneShown: TunerUiState.Detected? = null
        var keptInTune = false
        // The last steady reading stays on the screen a little longer than the string is heard (Phase 102): the last step,
        // so everything before it follows what is really heard. Not while a tone or a voice is set aside ([setAside]).
        val heldReading = HeldReading(pipeline.frameSeconds)
        var setAside = false
        // Whether the last reading was the 12th-fret check's: the tuner's smoothing starts afresh after it.
        var elsewhere = false
        // The strum analysis beside the tuner hears what the tuner hears while the strum check's button is on, unless
        // the app's own tone or a screen reader's voice (or its echo) would be heard. Every sound is then a strum: the
        // player said one comes.
        val hearing = object : StrumHearing {
            override fun a4Hz(): Float {
                val current = options.value ?: initial
                val quiet = ignoredFrames == 0 && guideSetAside == 0 && !toneActive() &&
                    !speaking.value && !guideSounds.isSounding.value
                return if (current.strumChecking && quiet) current.a4Hz else Float.NaN
            }

            override fun openStrings(): FloatArray? = (options.value ?: initial).heardStrings

            override fun range(): PitchRange = (options.value ?: initial).pitchRange
        }
        // The button's turn whose strum is shown: a new one clears the verdicts of the strum before.
        var shownAttempt = initial.strumAttempt
        emitAll(
            pipeline.listen(
                // The window follows the tuning's lowest string (bass notes need the longer one).
                range = { (options.value ?: initial).pitchRange },
                hearing = hearing,
                // The app's own sound and a screen reader's voice are no part of the room's noise.
                ownSound = { ignoredFrames > 0 || guideSetAside > 0 || speaking.value || toneActive() || guideSounds.isSounding.value },
                beatsFor = { beatsFor },
            ).filter { reading ->
                // The analysis beside the tuner has a flow of its own; the tuner's state goes on.
                val current = options.value ?: initial
                if (current.strumAttempt != shownAttempt) {
                    shownAttempt = current.strumAttempt
                    heardInterpreter.reset(current)
                    publishHeard(heardShown.reset())
                }
                if (reading is HeardReading) {
                    val shown = heardShown.heard(heardInterpreter.interpret(reading, current))
                    publishHeard(shown)
                    // The strum the button waited for has rung out (or a new sound began over it): the button turns
                    // off, and the strings are tuned one by one with its verdicts. A sound too few strings rang in waits on.
                    val check = (heardInterpreter.shown as? HeardStrum.OpenStrings)?.check
                    if (current.strumCheck && check != null && check.strings.isNotEmpty() && check.phase != StrumPhase.RINGING) {
                        strumOn.value = false
                    }
                    return@filter false
                }
                if (!current.hearing && heardInterpreter.shown != HeardStrum.None) {
                    heardInterpreter.reset(current)
                    publishHeard(heardShown.reset())
                }
                true
            }.map { reading ->
                val current = options.value ?: initial
                reading as PitchReading
                if (elsewhere && !current.intonationChecking) {
                    elsewhere = false
                    interpreter = TunerInterpreter(pipeline.frameSeconds)
                }
                heldForGuide = false
                keptInTune = false
                setAside = false
                if (toneActive()) inTuneShown = null
                if (speaking.value) order.voiceSpeaks()
                val kept = inTuneShown?.takeIf { pausesOn(it, order, current) }
                if (toneActive()) ignoredFrames = maxOf(ignoredFrames, tailFrames + 1)
                if (speaking.value) ignoredFrames = maxOf(ignoredFrames, speechTailFrames + 1)
                if (ignoredFrames > 0) {
                    setAside = true
                    // The mic would hear the app's own tone or the screen reader's voice: show the listening state
                    // instead, and start the smoothing afresh afterwards so nothing of that sound carries over.
                    if (--ignoredFrames == 0) interpreter = TunerInterpreter(pipeline.frameSeconds)
                    guideSetAside = 0
                    // "In tune" stays while the voice says it, and for the pause after.
                    if (kept != null) {
                        keptInTune = true
                        return@map kept
                    }
                    return@map (if (current.intonationChecking) intonationInterpreter.shown(current) else interpreter.listening(current))
                        .also { lastShown = it }
                }
                if (guideSounds.isSounding.value) {
                    val tail = if (current.pitchRange == PitchRange.LOW) guideLowTailFrames else guideTailFrames
                    guideSetAside = maxOf(guideSetAside, tail + 1)
                    guideWaits = guideListenFrames
                }
                val held = lastShown
                if (guideSetAside > 0 && held != null) {
                    // The mic hears the guide's own sound: the tuner holds what it showed, and its smoothing carries on
                    // afterwards, as the string rings on under the sound (a reading skipped, not a new start).
                    guideSetAside--
                    heldForGuide = true
                    interpreter.unheardFrame()
                    return@map held
                }
                guideSetAside = 0
                if (current.intonationChecking) {
                    elsewhere = true
                    ringing.stop()
                    return@map intonationInterpreter.interpret(reading, current)
                }
                if (ringing.holding) {
                    // The string just tuned rings on after the lock moved on: the tuner waits for the next string.
                    if (ringing.holds(reading)) return@map interpreter.listening(current).also { lastShown = it }
                    // Something else is heard: read afresh, nothing of the ringing string carried over.
                    interpreter = TunerInterpreter(pipeline.frameSeconds)
                }
                if (kept != null && order.hearsAnother(reading, current.stringHz[kept.targetString!!])) {
                    // The player goes on already: "In tune" for the moment it takes to be sure, never read against this string.
                    keptInTune = true
                    return@map kept
                }
                val own = interpreter.interpret(reading, current)
                if (kept != null && !order.hearsOff(own, InTuneDetector.exitCentsFor(current.inTunePrecision))) {
                    // Ringing on or fallen quiet: "In tune" until the pause is over.
                    publishHeard(heardShown.tuner(own))
                    keptInTune = true
                    return@map kept
                }
                inTuneShown = (own as? TunerUiState.Detected)?.takeIf { it.stayedInTune }
                // What the tuner heard besides one string follows the tuner's own reading; while a strum rings, the
                // note read is one of the strum's, so the tuner waits instead (the lens and the ruler quiet).
                publishHeard(heardShown.tuner(own))
                (if (heardShown.setsAside && own is TunerUiState.Detected) interpreter.listening(current) else own)
                    .also { lastShown = it }
            }.onEach {
                if (heldForGuide) {
                    // The guide's own sound: its time runs on, nothing else changes (the strings ticked off and the
                    // rating's wait follow the string, not a held frame).
                    guide.hold(pipeline.frameSeconds)
                    return@onEach
                }
                if (keptInTune) {
                    // The pause before the next string: only its time runs on, and the guides have said their part.
                    guide.hold(pipeline.frameSeconds)
                    followStringOrder(order, ringing, it, allInTune)
                    return@onEach
                }
                val precision = (options.value ?: initial).inTunePrecision
                val completed = allInTune.update(it, InTuneDetector.exitCentsFor(precision))
                publishTuned(allInTune)
                followStringOrder(order, ringing, it, allInTune)
                ratingArmed = followRatingMoment(it, completed, ratingArmed)
                val switches = if (shown.value) guideSwitches.value else GuideSwitches.OFF
                if (guideWaits > 0 && switches.sound) {
                    // The readings right after it: the tuner hears the string again before the guide says more.
                    guideWaits--
                    guide.hold(pipeline.frameSeconds)
                } else {
                    guideWaits = 0
                    followGuide(guide, it, switches, precision)
                }
            }.map {
                heldReading.shown(it, mayHold = !setAside && !strumOn.value && heardNow.value == HeardStrum.None)
            },
        )
    }
}

/** The vibration guide's cue for the tuner's held-steady [hint]: the same direction as the word under the meter. */
internal fun guideCueOf(hint: TunerHint?): GuideCue = when (hint) {
    null -> GuideCue.WAIT
    TunerHint.TUNE_UP -> GuideCue.TIGHTEN
    TunerHint.TUNE_DOWN -> GuideCue.LOOSEN
    TunerHint.IN_TUNE -> GuideCue.IN_TUNE
}

/**
 * Which guides play (Phase 94): the vibration guide's taps, the sound guide's sounds and the in-tune bell's length.
 * Made only when the settings or the screen reader change.
 */
private data class GuideSwitches(val vibration: Boolean, val sound: Boolean, val inTuneSeconds: Float) {
    /** Whether the guide's rule runs at all. */
    val any: Boolean get() = vibration || sound

    companion object {
        val OFF = GuideSwitches(vibration = false, sound = false, inTuneSeconds = 0f)
    }
}

/** The string the 12th-fret check checks (null: none chosen), and a count that starts it afresh when it goes up. */
private data class IntonationChoice(val string: Int?, val attempt: Int)

/** Whether the strum check's button is on, and how often it was turned on (each time the verdicts before go). */
private data class StrumChoice(val on: Boolean, val attempt: Int)

/** Whether the 12th-fret check is on, its [choice], and the strum check's [strum]; one value, so the options combine stays small. */
private data class ToolChoice(val intonation: Boolean, val choice: IntonationChoice, val strum: StrumChoice)

/** When the app was first used and whether Google's rating window was asked for (saved settings). */
private data class RatingRecord(val firstUseMillis: Long, val asked: Boolean)

/** A tuning as the instrument and tuning panel shows it: its notes named in [notation]. */
data class PanelTuning(val tuning: Tuning, val notation: Notation)

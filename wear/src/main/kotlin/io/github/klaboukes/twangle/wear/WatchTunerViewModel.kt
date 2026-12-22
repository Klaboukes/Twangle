package io.github.klaboukes.twangle.wear

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the watch tuner's [state]. The microphone is open only while someone collects [state]
 * (the screen, through `collectAsStateWithLifecycle`), plus a 5 s grace so a quick trip away
 * doesn't restart it (CLAUDE.md, hard rule 4). When the watch's screen turns off or goes ambient
 * ([setScreenOn] false) the microphone is let go of at once, without that grace, and opened again
 * when the screen comes back on. A microphone failure shows as [WatchTunerState.Failed] until [retry]; anything else is
 * a bug, written to [listenLog] and thrown on as the phone's tuner does (Phase 91; until then it showed as an
 * unavailable microphone).
 * While [screenReaderSpeech] says TalkBack's voice plays, the reading holds still (Phase 81, [WatchPitchPipeline]).
 *
 * The vibration guide (Phase 85) is [guideOn]: the player's choice kept in [store], else on while a screen reader is.
 * While it is on, [guideVibrator] taps the wrist as the pipeline says, and only while the tuner is on screen ([setShown])
 * and listening; the screen's in-tune tap gives way to its long buzz. On a watch without a motor ([guideOffered] false) it
 * is never on and its switch isn't shown.
 *
 * What the player tunes (Phase 95) is [pickedTuning]: the preset picked from `:core:dsp`'s `Instruments` ([pickTuning]),
 * kept in [store] (the guitar's standard tuning until a pick), or null for Any note; the pipeline reads it every
 * frame ([tuning]). [tunedStrings] are the strings of it that have stayed in tune for a second since the tuner was last
 * opened ([shown]), the tuning picked or the pitch of A changed, so their letters stay green, with a tick.
 *
 * The pitch of A (Phase 95, the phone's reference pitch) is [a4Hz]: 440 Hz until the player steps it ([stepA4], 1 Hz a
 * step, 415–466 Hz), kept in [store]; the pipeline reads it every frame, so a step is heard on the next.
 */
class WatchTunerViewModel(
    recorder: AudioRecorder,
    dspDispatcher: CoroutineDispatcher = Dispatchers.Default,
    screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
    private val store: WatchTunerStore = WatchTunerStore.inMemory(),
    private val guideVibrator: WatchGuideVibrator = WatchGuideVibrator.NONE,
    private val listenLog: WatchListenLog = WatchListenLog.NONE,
) : ViewModel() {

    /** Whether the vibration guide's switch is shown: only on a watch that can vibrate. */
    val guideOffered: Boolean = guideVibrator.hasMotor

    /** Whether the vibration guide is on: the player's choice on the tuner's switch, else on while a screen reader is. */
    val guideOn: StateFlow<Boolean> = combine(store.vibrationGuide, screenReaderSpeech.screenReaderOn) { choice, reader -> guideOffered && watchVibrationGuideOn(choice, reader) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val picked = MutableStateFlow<PickedTuning?>(null)

    /**
     * What the player tunes, null until the kept tuning is read: until then the screen waits (a few frames under the
     * opening screen), so a watch that tunes a guitar never opens on Any note first. Whether it is known and what it is
     * come in one value, so the screen can't be let through a frame before the tuning (Phase 96). The kept one is read
     * once, then each pick ([pickTuning]) holds at once, written or not.
     */
    val pickedTuning: StateFlow<PickedTuning?> = picked.asStateFlow()

    /** The tuning picked, null for Any note (also for an id no preset has any more, and until the kept one is read). */
    val tuning: Tuning? get() = picked.value?.tuning

    private val tuned = MutableStateFlow(WatchTunedStrings())

    /** The strings of [tuning] (by index) that have stayed in tune since the tuner was opened, the tuning picked or the pitch of A changed. */
    val tunedStrings: StateFlow<Set<Int>> = combine(tuned, picked) { kept, now -> kept.of(now?.tuning) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val a4 = MutableStateFlow(NoteMapper.DEFAULT_A4_HZ)

    /** Whether the player has stepped the pitch of A yet this run: the kept one, read once, then gives way. */
    @Volatile
    private var a4Touched = false

    /** The pitch of A in whole Hz: the kept one, then each step at once (not waiting for the file). */
    val a4Hz: StateFlow<Float> = a4.asStateFlow()

    init {
        viewModelScope.launch {
            val kept = store.a4Hz.first()
            if (!a4Touched) a4.value = kept
        }
        viewModelScope.launch {
            val kept = store.tuning.first()?.let(Instruments::tuningById)
            // A pick before the kept tuning arrived is the player's: it stays.
            picked.compareAndSet(null, PickedTuning(kept))
        }
    }

    /** Whether the tuner's page is shown ([setShown]): the guide plays only then. */
    @Volatile
    private var shown = true

    private val pipeline = WatchPitchPipeline(
        recorder,
        dspDispatcher = dspDispatcher,
        screenReaderSpeech = screenReaderSpeech,
        guideVibrator = guideVibrator,
        guideOn = { guideOn.value && shown },
        tuning = { tuning },
        a4Hz = { a4.value },
    )
    private val attempt = MutableStateFlow(0)
    private val screenOn = MutableStateFlow(true)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<WatchTunerState> = combine(attempt, screenOn) { _, on -> on }
        .flatMapLatest { on ->
            if (on) {
                pipeline.states().showingMicFailures(listenLog)
            } else {
                // Nothing listens while the screen is off; it starts afresh when it comes back.
                flowOf(WatchTunerState.Listening)
            }
        }
        .onEach { reading -> tuned.update { it.after(reading, tuning) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), WatchTunerState.Listening)

    /** Whether the watch's screen is on and interactive (not off, not ambient). */
    fun setScreenOn(on: Boolean) {
        screenOn.value = on
    }

    /** Opens the microphone again after a failure. */
    fun retry() {
        attempt.value++
    }

    /**
     * The tuner is on screen again (from the watch face, the tile or the shortcut). A failure from
     * while it was away gets a fresh try: Android silences a recording the moment its app leaves the
     * screen, which reads as a busy mic, and within the 5 s grace that would greet the player on
     * their return.
     */
    fun shown() {
        if (state.value is WatchTunerState.Failed) retry()
        // A new visit tunes afresh: every string waits again.
        tuned.value = WatchTunedStrings()
    }

    /**
     * The player picks [tuning] to tune, or Any note (null): held at once, as a step of the pitch of A is, then kept on
     * the watch. A write that fails (the watch's storage full) loses it only for the next visit, never for this one.
     */
    fun pickTuning(tuning: Tuning?) {
        picked.value = PickedTuning(tuning)
        viewModelScope.launch { store.setTuning(tuning?.id) }
    }

    /**
     * The pitch of A [steps] whole Hz higher (lower if negative), held in the phone's range; kept on the watch. The strings
     * tuned to the old one wait again.
     */
    fun stepA4(steps: Int) {
        if (steps == 0) return
        a4Touched = true
        val next = watchA4(a4.value + steps)
        if (next == a4.value) return
        a4.value = next
        tuned.value = WatchTunedStrings()
        viewModelScope.launch { store.setA4Hz(next) }
    }

    /**
     * The tuner's page is [shown] or not (the app in the background, the metronome's page). The microphone stays open
     * 5 s after it goes (hard rule 4), but the guide stops at once: a player who left the tuner shouldn't feel it.
     */
    fun setShown(shown: Boolean) {
        this.shown = shown
        if (!shown) guideVibrator.stop()
    }

    /** The player turns the vibration guide [on] or off; from then on it no longer follows the screen reader. */
    fun setVibrationGuide(on: Boolean) {
        viewModelScope.launch { store.setVibrationGuide(on) }
    }

    override fun onCleared() {
        guideVibrator.stop()
    }

    companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** The tuning the watch tunes once it is known ([WatchTunerViewModel.pickedTuning]): a preset, or null for Any note. */
data class PickedTuning(val tuning: Tuning?)

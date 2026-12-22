package io.github.klaboukes.twangle.feature.metronome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.AudioRecorderException
import io.github.klaboukes.twangle.core.audio.MetronomeBeat
import io.github.klaboukes.twangle.core.audio.MetronomePlayer
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.watching
import io.github.klaboukes.twangle.core.dsp.metronome.ClickSound
import io.github.klaboukes.twangle.core.dsp.metronome.ClickTrack
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import io.github.klaboukes.twangle.core.dsp.metronome.OnsetTempoDetector
import io.github.klaboukes.twangle.core.dsp.metronome.SpeedTrainer
import io.github.klaboukes.twangle.core.dsp.metronome.Subdivision
import io.github.klaboukes.twangle.core.dsp.metronome.TapTempo
import io.github.klaboukes.twangle.core.dsp.metronome.TempoDetector
import io.github.klaboukes.twangle.core.dsp.metronome.TempoStatus
import io.github.klaboukes.twangle.core.settings.SettingsRepository
import io.github.klaboukes.twangle.core.settings.ToolSwitches
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil

/**
 * The metronome screen's state: tempo, meter, the click's sound, the clicks between the beats and the
 * vibration switch, saved in settings, and whether the clicks play ([MetronomePlayer]). It opens
 * stopped, at the tempo, meter, sound, subdivision and vibration last saved ([savedBpm], [savedMeter],
 * [savedSound], [savedSubdivision], [savedVibrate], from the settings already read, so the first beat
 * is right). Every change is saved at once, except a ruler
 * drag, which is saved when the finger lifts (or its flick stops) ([saveBpm]). A change while playing is heard from the
 * next beat. The clicks stop when the screen asks ([stop], when it leaves the screen) and when the
 * ViewModel goes.
 *
 * **The sound** (Phase 45): [previewSound] picks one; while stopped it also plays one bar of it,
 * once ([isPreviewing] meanwhile), which the next pick, Start, Listen or leaving the screen ends.
 *
 * **Between the beats** (Phase 62): [setSubdivision] picks the clicks between the beats the same way,
 * one bar of them while stopped. The choice is kept as picked; in a meter that doesn't offer it
 * (triplets or sixteenths in 6/8 and 7/8) the player plays none there ([Subdivision.within]), and it
 * comes back when the meter does. The beats ([beats]) and so the lights and the vibration stay on the
 * beats.
 *
 * **The speed trainer** (Phase 62, a tool with its own switch, [ToolSwitches.speedTrainer]): its plan
 * ([trainer]: start, goal, step, bars) and whether it is on ([trainerOn]) are saved ([savedTrainer],
 * [savedTrainerOn]). While it is on, Start plays from its start tempo and the player's click track
 * climbs ([MetronomePlayer.setTrainer]): each step lands on its bar's downbeat to the sample, decided on
 * the audio thread, not here, so a busy main thread can't move it. The ViewModel only follows: each beat
 * tells its tempo and the trainer's bar, and [bpm] takes it as the beat is heard, so the tempo shown moves
 * with the downbeat; [trainerBar] says which bar it is in. Stopped, by the player or by itself (a call,
 * headphones unplugged), the screen shows the start tempo again (Stop and Start begin again from it). A tempo set by hand ([setBpm], [stepBpm]), Tap tempo
 * ([tap]) or Listen ([listen]) ends it: the switch goes off and the tempo stays where it was. The
 * climbing tempos aren't saved as the metronome's tempo; the one it is left at when it ends is.
 *
 * **A call** keeps the clicks from starting and stops them ([MetronomePlayer.blockedByCall]): the line under the bars
 * says so for a while ([ListenPhase.IN_CALL]), so Start never seems to do nothing.
 *
 * **Listen** (Phase 27, docs/design/1.x/metronome-listen-preview.html): [listen] opens [recorder] (the
 * microphone; the screen has asked for the permission first) and feeds a [TempoDetector] on
 * [dspDispatcher], with the metronome's own clicks paused. It ends by itself once the tempo is
 * steady, after [LISTEN_MILLIS], when the player taps Stop or touches another control (the player
 * took over), or when the screen leaves; the microphone is released then. A found tempo is only
 * suggested ([ListenPhase.FOUND]): nothing changes until [use]. The clicks come back afterwards only
 * if they were playing before.
 *
 * While a screen reader's voice plays ([screenReaderSpeech], Phase 81: TalkBack saying the tempo through the speaker)
 * and for [ScreenReaderSpeech.TAIL_SECONDS] after, the detector hears silence in place of the microphone's chunks, so
 * the voice's syllables are never taken for beats; the time it keeps counts on, so the beats heard after line up.
 *
 * [tools] says which music tools show (Phase 28): Practice (Phase 32) and the capo helper
 * (Phase 33) come only with their switches. Tests get every tool unless they say otherwise; the app
 * passes its build's.
 */
class MetronomeViewModel(
    private val player: MetronomePlayer,
    private val settingsRepository: SettingsRepository,
    savedBpm: Int = ClickTrack.DEFAULT_BPM,
    savedMeter: Meter = Meter.DEFAULT,
    savedVibrate: Boolean = false,
    savedSound: ClickSound = ClickSound.DEFAULT,
    savedSubdivision: Subdivision = Subdivision.DEFAULT,
    private val recorder: AudioRecorder? = null,
    savedTrainer: SpeedTrainer? = null,
    savedTrainerOn: Boolean = false,
    savedMicRefused: Boolean = false,
    private val dspDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val nanoTime: () -> Long = System::nanoTime,
    private val detectorFor: (sampleRate: Int) -> TempoDetector = ::OnsetTempoDetector,
    val tools: ToolSwitches = ToolSwitches.ALL_ON,
    private val screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
) : ViewModel() {

    private val savedPlan = MutableStateFlow(savedTrainer)

    private val _trainerOn = MutableStateFlow(tools.speedTrainer && savedTrainerOn && savedTrainer != null)

    /** Whether the speed trainer is on (never without its switch). */
    val trainerOn: StateFlow<Boolean> = _trainerOn.asStateFlow()

    private val _bpm = MutableStateFlow(
        ClickTrack.clampBpm(if (_trainerOn.value && savedTrainer != null) savedTrainer.startBpm else savedBpm),
    )

    /** The tempo, whole BPM within 30–250. */
    val bpm: StateFlow<Int> = _bpm.asStateFlow()

    private val _meter = MutableStateFlow(savedMeter)
    val meter: StateFlow<Meter> = _meter.asStateFlow()

    private val _vibrate = MutableStateFlow(savedVibrate)

    /** Vibrate on every beat. */
    val vibrate: StateFlow<Boolean> = _vibrate.asStateFlow()

    private val _sound = MutableStateFlow(savedSound)

    /** The instrument the metronome clicks with. */
    val sound: StateFlow<ClickSound> = _sound.asStateFlow()

    private val _subdivision = MutableStateFlow(savedSubdivision)

    /** The clicks between the beats, as picked (in the meter it plays as [Subdivision.within]). */
    val subdivision: StateFlow<Subdivision> = _subdivision.asStateFlow()

    /** True while the clicks play. */
    val isPlaying: StateFlow<Boolean> = player.isPlaying

    private val _trainer = MutableStateFlow(plan())

    /**
     * The speed trainer's plan: the one saved, or, until one is ([trainerSaved] false), one filled in
     * from the tempo shown ([SpeedTrainer.startingAt]).
     */
    val trainer: StateFlow<SpeedTrainer> = _trainer.asStateFlow()

    private val _trainerSaved = MutableStateFlow(savedTrainer != null)

    /** Whether a plan was saved: turning the trainer on the first time goes straight to its settings. */
    val trainerSaved: StateFlow<Boolean> = _trainerSaved.asStateFlow()

    private val _trainerBar = MutableStateFlow(-1L)

    /** The trainer's bar the beat heard last plays in, from 0 at its first downbeat; −1 before it, stopped, or off. */
    val trainerBar: StateFlow<Long> = _trainerBar.asStateFlow()

    // After the trainer (re)starts, beats still on their way from the old climb are let pass until the
    // new one's first (bar −1 or 0).
    private var awaitingFirstBar = true

    /** True while a picked sound's bar plays with the metronome stopped ([previewSound]). */
    val isPreviewing: StateFlow<Boolean> = player.isPreviewing

    /** Every click as it is heard, for the beat lights and the vibration. */
    val beats: SharedFlow<MetronomeBeat> = player.beats

    private val tapTempo = TapTempo()

    private val _listen = MutableStateFlow(ListenUi())

    /** Where Listen stands: what the button, the status line and the balloon show. */
    val listen: StateFlow<ListenUi> = _listen.asStateFlow()

    private val _heard = MutableStateFlow<HeardBeats?>(null)

    /**
     * The beats the detector hears while listening, once it has a tempo, for the beat lights; null
     * otherwise. Moves a few times a second, so the screen reads it outside composition.
     */
    val heard: StateFlow<HeardBeats?> = _heard.asStateFlow()

    /** Whether the player refused the microphone before on this install (saved), as the tuner's prompt. */
    val micRefused: StateFlow<Boolean> = settingsRepository.settings
        .map { it.micRefused }
        .stateIn(viewModelScope, SharingStarted.Eagerly, savedMicRefused)

    private var listenJob: Job? = null
    private var lineJob: Job? = null
    private var resumeJob: Job? = null

    /**
     * The listening whose beats [heard] may show (its number, counted by [listenings]), or [NO_SESSION]; set with
     * [heard] under [heardLock]. A Stop's cancel reaches the DSP thread only after the chunk in hand, so a listening that
     * was stopped can still finish one chunk while the next has begun: its beat grid is dropped, never shown over the
     * new one.
     */
    private var heardSession = NO_SESSION
    private var listenings = 0
    private val heardLock = Any()

    init {
        viewModelScope.launch { player.beats.collect(::follow) }
        viewModelScope.launch {
            // Stopped by itself too (a call, headphones unplugged): the trainer's start tempo again, as Stop leaves it.
            player.isPlaying.collect { playing -> if (!playing) endClimb() }
        }
        viewModelScope.launch {
            player.blockedByCall.collect {
                val phase = _listen.value.phase
                if (phase != ListenPhase.LISTENING && phase != ListenPhase.FOUND) showLine(ListenPhase.IN_CALL)
            }
        }
    }

    private fun plan(): SpeedTrainer = savedPlan.value ?: SpeedTrainer.startingAt(_bpm.value)

    /** The clicks stopped: while the trainer is on the screen shows its start tempo, where the next Start begins. */
    private fun endClimb() {
        if (_trainerOn.value) _bpm.value = _trainer.value.startBpm
        _trainerBar.value = -1L
    }

    /** A beat heard while the trainer is on: the tempo shown and the bar follow its climb. */
    private fun follow(beat: MetronomeBeat) {
        if (!_trainerOn.value || !player.isPlaying.value) return
        if (awaitingFirstBar) {
            if (beat.trainerBar > 0L) return
            awaitingFirstBar = false
        }
        if (beat.trainerBar < 0L) return
        _trainerBar.value = beat.trainerBar
        if (beat.bpm > 0) _bpm.value = ClickTrack.clampBpm(beat.bpm)
    }

    /** The tempo shown changed: a plan not saved yet is filled in from it. */
    private fun showTempo(bpm: Int) {
        _bpm.value = bpm
        if (savedPlan.value == null) _trainer.value = plan()
    }

    /** Sets the tempo (clamped to 30–250 BPM); saved too unless [save] is false (a ruler drag still moving). */
    fun setBpm(bpm: Int, save: Boolean = true) {
        takeOver()
        endTrainer()
        applyBpm(bpm, save)
    }

    private fun applyBpm(bpm: Int, save: Boolean) {
        val clamped = ClickTrack.clampBpm(bpm)
        showTempo(clamped)
        player.setTempo(clamped)
        if (save) saveBpm()
    }

    /** Saves the tempo shown, at the end of a ruler drag. */
    fun saveBpm() {
        val value = _bpm.value
        viewModelScope.launch { settingsRepository.setMetronomeBpm(value) }
    }

    /** One BPM slower (−1) or faster (+1). */
    fun stepBpm(delta: Int) = setBpm(_bpm.value + delta)

    /** A tap on Tap tempo at [atMillis] (a steady clock): from the second tap on, the tempo follows the taps. */
    fun tap(atMillis: Long) {
        takeOver()
        endTrainer()
        tapTempo.tap(atMillis)?.let { applyBpm(it, save = true) }
    }

    fun setMeter(meter: Meter) {
        takeOver()
        _meter.value = meter
        player.setMeter(meter)
        viewModelScope.launch { settingsRepository.setMetronomeMeter(meter) }
    }

    fun setVibrate(enabled: Boolean) {
        takeOver()
        _vibrate.value = enabled
        viewModelScope.launch { settingsRepository.setMetronomeVibrate(enabled) }
    }

    /**
     * Picks [sound] (saved). While playing it is heard from the next beat; while stopped one bar of
     * it plays at the tempo and meter shown, once, ending any preview still sounding.
     */
    fun previewSound(sound: ClickSound) {
        takeOver()
        _sound.value = sound
        player.previewBar(_bpm.value, _meter.value, sound, _subdivision.value)
        viewModelScope.launch { settingsRepository.setMetronomeClickSound(sound) }
    }

    /**
     * Picks the clicks between the beats (saved). While playing they are heard from the next beat;
     * while stopped one bar plays with them at the tempo, meter and sound shown, once, as a sound's.
     */
    fun setSubdivision(subdivision: Subdivision) {
        takeOver()
        _subdivision.value = subdivision
        if (player.isPlaying.value) {
            player.setSubdivision(subdivision)
        } else {
            player.previewBar(_bpm.value, _meter.value, _sound.value, subdivision)
        }
        viewModelScope.launch { settingsRepository.setMetronomeSubdivision(subdivision) }
    }

    /** Start / Stop. It takes no taps while listening (the screen shows it resting). */
    fun toggle() {
        when (_listen.value.phase) {
            ListenPhase.LISTENING -> return
            // The balloon goes as Not now, but Start / Stop then does its own job from stopped.
            ListenPhase.FOUND -> closeOffer(resume = false)
            // The call may be over: the line goes, and comes back if it isn't.
            ListenPhase.IN_CALL -> {
                lineJob?.cancel()
                _listen.value = _listen.value.copy(phase = ListenPhase.IDLE)
            }
            else -> Unit
        }
        resumeJob?.cancel()
        if (player.isPlaying.value) {
            player.stop()
            endClimb()
        } else if (_trainerOn.value) {
            val plan = _trainer.value
            _bpm.value = plan.startBpm
            _trainerBar.value = -1L
            awaitingFirstBar = true
            player.start(plan.startBpm, _meter.value, _sound.value, _subdivision.value, plan)
        } else {
            player.start(_bpm.value, _meter.value, _sound.value, _subdivision.value)
        }
    }

    /**
     * Turns the speed trainer on or off (saved; only with its switch). On: the plan shown is saved (the
     * first time it is the one filled in from the tempo), and while playing the climb begins from its
     * start tempo at the next beat; stopped, the screen shows the start tempo. Off: the tempo stays where
     * it is.
     */
    fun setTrainerOn(on: Boolean) {
        if (!tools.speedTrainer) return
        takeOver()
        if (!on) {
            endTrainer()
            return
        }
        if (_trainerOn.value) return
        val plan = _trainer.value
        if (savedPlan.value == null) savePlan(plan)
        _trainerOn.value = true
        viewModelScope.launch { settingsRepository.setMetronomeTrainerOn(true) }
        beginClimb(plan)
    }

    /**
     * A new plan for the speed trainer (saved): its start, goal, step or bars changed. While it is on
     * the climb begins again from the new start tempo, from the next beat while playing.
     */
    fun setTrainer(plan: SpeedTrainer) {
        if (!tools.speedTrainer) return
        takeOver()
        savePlan(plan)
        if (_trainerOn.value) beginClimb(plan)
    }

    private fun savePlan(plan: SpeedTrainer) {
        savedPlan.value = plan
        _trainer.value = plan
        _trainerSaved.value = true
        viewModelScope.launch { settingsRepository.setMetronomeTrainer(plan) }
    }

    private fun beginClimb(plan: SpeedTrainer) {
        _bpm.value = plan.startBpm
        _trainerBar.value = -1L
        awaitingFirstBar = true
        if (player.isPlaying.value) player.setTrainer(plan)
    }

    /** The player took over the tempo: the trainer goes off (saved); the tempo stays where it climbed to, saved. */
    private fun endTrainer() {
        if (!_trainerOn.value) return
        _trainerOn.value = false
        _trainerBar.value = -1L
        viewModelScope.launch { settingsRepository.setMetronomeTrainerOn(false) }
        if (player.isPlaying.value) {
            player.setTrainer(null)
            // The tempo the screen shows, which the clicks may have just stepped past.
            player.setTempo(_bpm.value)
        }
        saveBpm()
    }

    /** Stops the clicks, a preview and any listening (the screen left); a suggestion still open goes. */
    fun stop() {
        endListening()
        resumeJob?.cancel()
        lineJob?.cancel()
        _listen.value = _listen.value.copy(phase = ListenPhase.IDLE)
        if (player.isPlaying.value && _trainerOn.value) _bpm.value = _trainer.value.startBpm
        _trainerBar.value = -1L
        if (player.isPlaying.value || player.isPreviewing.value) player.stop()
    }

    /**
     * Listen was tapped with the microphone allowed: listening starts, the clicks pause. While
     * listening a tap stops it ([stopListening]).
     */
    fun listen() {
        if (recorder == null) return
        val now = _listen.value
        if (now.phase == ListenPhase.LISTENING) {
            stopListening()
            return
        }
        resumeJob?.cancel()
        lineJob?.cancel()
        endTrainer()
        // Listening again from an open suggestion keeps what was playing before the first time.
        val wasPlaying = player.isPlaying.value || (now.phase == ListenPhase.FOUND && now.wasPlaying)
        // A preview isn't the metronome playing: it ends, and nothing comes back after listening.
        if (player.isPlaying.value || player.isPreviewing.value) player.stop()
        val started = nanoTime()
        _listen.value = ListenUi(phase = ListenPhase.LISTENING, wasPlaying = wasPlaying, startedAtNanos = started)
        val session = ++listenings
        showHeard(session, beats = null)
        listenJob = viewModelScope.launch { listenFor(recorder, session) }
    }

    /** Stop while listening: the tempo stays, the clicks come back if they were playing. */
    fun stopListening() {
        if (_listen.value.phase != ListenPhase.LISTENING) return
        endListening()
        val wasPlaying = _listen.value.wasPlaying
        _listen.value = _listen.value.copy(phase = ListenPhase.IDLE, endedAtNanos = nanoTime())
        if (wasPlaying) resume()
    }

    /**
     * Use the suggested tempo times [pick]: the tempo changes (and is saved). The clicks come back at
     * it [resumeAfterMillis] later (once the tempo has glided there) if they were playing before.
     */
    fun use(pick: TempoPick, resumeAfterMillis: Long = USE_GLIDE_MILLIS) {
        val offer = _listen.value
        if (offer.phase != ListenPhase.FOUND) return
        val tempo = offer.tempoFor(pick).takeIf { it > 0 } ?: offer.found
        _listen.value = offer.copy(phase = ListenPhase.IDLE)
        applyBpm(tempo, save = true)
        if (offer.wasPlaying) {
            resumeJob = viewModelScope.launch {
                delay(resumeAfterMillis)
                resume()
            }
        }
    }

    /** Not now (or Back): the suggestion goes, nothing changes; the clicks come back if they were playing. */
    fun notNow() = closeOffer(resume = true)

    /**
     * The microphone isn't allowed: the line says so for a while, with "Open settings" when only
     * Settings can allow it ([needsSettings]).
     */
    fun showMicOff(needsSettings: Boolean) {
        showLine(if (needsSettings) ListenPhase.MIC_OFF_SETTINGS else ListenPhase.MIC_OFF)
    }

    /** The player refused the microphone in Android's dialog: saved, as the tuner does. */
    fun onMicRefused() {
        if (!micRefused.value) viewModelScope.launch { settingsRepository.setMicRefused(true) }
    }

    override fun onCleared() {
        stop()
    }

    /** Touching another control: listening ends (the player took over) and a suggestion goes, as Not now. */
    private fun takeOver() {
        when (_listen.value.phase) {
            ListenPhase.LISTENING -> stopListening()
            ListenPhase.FOUND -> closeOffer(resume = true)
            else -> Unit
        }
    }

    private fun closeOffer(resume: Boolean) {
        val offer = _listen.value
        if (offer.phase != ListenPhase.FOUND) return
        _listen.value = offer.copy(phase = ListenPhase.IDLE)
        if (resume && offer.wasPlaying) resume()
    }

    private fun resume() {
        if (!player.isPlaying.value) player.start(_bpm.value, _meter.value, _sound.value, _subdivision.value)
    }

    private fun endListening() {
        listenJob?.cancel()
        listenJob = null
        showHeard(session = NO_SESSION, beats = null)
    }

    /** [beats] on the beat lights for the listening [session] (null: none); dropped if another one has begun since. */
    private fun showHeard(session: Int, beats: HeardBeats?) {
        synchronized(heardLock) {
            if (beats == null) {
                heardSession = session
                _heard.value = null
            } else if (heardSession == session) {
                _heard.value = beats
            }
        }
    }

    /** Shows [phase]'s line (no beat, microphone busy or off, a call) for [LINE_MILLIS], then nothing. */
    private fun showLine(phase: ListenPhase) {
        lineJob?.cancel()
        _listen.value = _listen.value.copy(phase = phase)
        lineJob = viewModelScope.launch {
            delay(LINE_MILLIS)
            if (_listen.value.phase == phase) _listen.value = _listen.value.copy(phase = ListenPhase.IDLE)
        }
    }

    /**
     * Listens until the tempo is steady or [LISTEN_MILLIS] are up, then suggests it, or says no beat
     * was heard. A microphone that fails says so instead: busy (a call, another app, or on Android
     * 8–9 the tuner not quite done with it), or off when the permission went missing.
     */
    private suspend fun listenFor(recorder: AudioRecorder, session: Int) {
        var failed: ListenPhase? = null
        val heard = try {
            withContext(dspDispatcher) { hear(recorder, session) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AudioRecorderException) {
            failed = if (e is AudioRecorderException.PermissionMissing) ListenPhase.MIC_OFF else ListenPhase.MIC_BUSY
            null
        }
        listenJob = null
        showHeard(session = NO_SESSION, beats = null)
        val ended = _listen.value.copy(phase = ListenPhase.IDLE, endedAtNanos = nanoTime(), estimate = 0)
        if (heard == null) {
            _listen.value = ended
            showLine(failed ?: ListenPhase.NO_BEAT)
            if (ended.wasPlaying) resume()
        } else {
            _listen.value = ended.copy(phase = ListenPhase.FOUND, found = heard.bpm, half = heard.half, double = heard.double)
        }
    }

    /**
     * Feeds the microphone to the detector until it is steady or time is up; the tempo found (steady,
     * or still settling when time ran out), or null for no beat. Runs on [dspDispatcher]. A screen reader's voice is
     * watched for as long as it listens ([watching]); while it plays, and its tail after, the detector is fed silence.
     * Each listening makes its own detector: a stopped one may still be finishing its last chunk on the DSP thread while
     * the next begins, and the two never share one.
     */
    private suspend fun hear(recorder: AudioRecorder, session: Int): Found? {
        var detector: TempoDetector? = null
        val started = _listen.value.startedAtNanos
        var firstSampleNanos = Long.MAX_VALUE
        var shownBpm = -1
        var shownBeat = Long.MIN_VALUE
        // Samples still to hear as silence: a screen reader's voice plays, or its echo may still be in the room.
        var ignoredSamples = 0L
        // What the detector hears meanwhile; made once, again only for a longer chunk.
        var silence = FloatArray(0)
        withTimeoutOrNull(LISTEN_MILLIS) {
            screenReaderSpeech.watching { speaking ->
                recorder.chunks().first { chunk ->
                    val rate = recorder.config.sampleRate
                    val d = detector?.takeIf { it.sampleRate == rate } ?: detectorFor(rate).also { detector = it }
                    if (speaking.value) ignoredSamples = maxOf(ignoredSamples, speechTailSamples(rate) + chunk.size)
                    if (ignoredSamples > 0L) {
                        // The microphone would hear the voice: silence in its place keeps the detector's time going.
                        if (silence.size < chunk.size) silence = FloatArray(chunk.size)
                        d.process(silence, 0, chunk.size)
                        ignoredSamples -= chunk.size
                    } else {
                        d.process(chunk, 0, chunk.size)
                    }
                    // When the first sample was heard: the earliest the chunks could have come, since a
                    // chunk never arrives before it is recorded.
                    val start = nanoTime() - samplesToNanos(d.samplesProcessed, rate)
                    if (start < firstSampleNanos) firstSampleNanos = start
                    val settled = d.status == TempoStatus.SETTLING || d.status == TempoStatus.STEADY
                    val estimate = if (settled) d.bpm else 0
                    if (estimate != shownBpm) {
                        shownBpm = estimate
                        // Only while this listening lasts: Stop on the main thread may have ended it meanwhile.
                        _listen.update { if (it.listening && it.startedAtNanos == started) it.copy(estimate = estimate) else it }
                    }
                    if (settled && d.lastBeatSample >= 0L && d.beatIntervalSamples > 0f && d.lastBeatSample != shownBeat) {
                        shownBeat = d.lastBeatSample
                        showHeard(
                            session,
                            HeardBeats(
                                lastBeatNanos = firstSampleNanos + samplesToNanos(d.lastBeatSample, rate),
                                intervalNanos = (d.beatIntervalSamples.toDouble() * NANOS_PER_SECOND / rate).toLong(),
                            ),
                        )
                    }
                    d.status == TempoStatus.STEADY
                }
            }
        }
        val d = detector ?: return null
        return when (d.status) {
            TempoStatus.STEADY, TempoStatus.SETTLING -> if (d.bpm > 0) Found(d.bpm, d.halfBpm, d.doubleBpm) else null
            TempoStatus.LISTENING, TempoStatus.NO_BEAT -> null
        }
    }

    private class Found(val bpm: Int, val half: Int, val double: Int)

    companion object {
        /** Listening ends after this long without a steady tempo. */
        const val LISTEN_MILLIS = 15_000L

        /** "No steady beat heard", "Microphone is busy", "Microphone is off" and "Can't play during a call" stay this long. */
        const val LINE_MILLIS = 8_000L

        /** The tempo glides to a used tempo over this long; the clicks come back after it. */
        const val USE_GLIDE_MILLIS = 700L

        private const val NANOS_PER_SECOND = 1_000_000_000.0

        /** [heardSession] while nothing listens. */
        private const val NO_SESSION = 0

        private fun samplesToNanos(samples: Long, rate: Int): Long = (samples * NANOS_PER_SECOND / rate).toLong()

        /** [ScreenReaderSpeech.TAIL_SECONDS] in samples at [rate], rounded up. */
        private fun speechTailSamples(rate: Int): Long = ceil(ScreenReaderSpeech.TAIL_SECONDS.toDouble() * rate).toLong()
    }
}

/** Where Listen stands. */
enum class ListenPhase {
    /** Not listening; nothing to show. */
    IDLE,

    /** The microphone is open and the detector listens. */
    LISTENING,

    /** A tempo was found and is suggested in the balloon; nothing changed yet. */
    FOUND,

    /** Listening ended without a steady beat: "No steady beat heard  Try again", for a while. */
    NO_BEAT,

    /** The microphone couldn't be opened or stopped working: "Microphone is busy  Try again", for a while. */
    MIC_BUSY,

    /** The microphone was refused: "Microphone is off", for a while. */
    MIC_OFF,

    /** The microphone can only be allowed in Settings: "Microphone is off  Open settings", for a while. */
    MIC_OFF_SETTINGS,

    /** Not Listen's: a call keeps the clicks from sounding (or stopped them): "Can't play during a call", for a while. */
    IN_CALL,
}

/** The suggestion's ½× 1× 2× choice. */
enum class TempoPick { HALF, AS_HEARD, DOUBLE }

/**
 * What Listen shows. [startedAtNanos] and [endedAtNanos] (0 while listening) time the trace round the
 * Listen button, on the `System.nanoTime()` clock; [estimate] is the tempo it is settling on (0 for
 * none yet); [found], [half] and [double] the suggestion (0 where out of range); [wasPlaying] whether
 * the clicks played before listening.
 */
data class ListenUi(
    val phase: ListenPhase = ListenPhase.IDLE,
    val wasPlaying: Boolean = false,
    val startedAtNanos: Long = 0L,
    val endedAtNanos: Long = 0L,
    val estimate: Int = 0,
    val found: Int = 0,
    val half: Int = 0,
    val double: Int = 0,
) {
    val listening: Boolean get() = phase == ListenPhase.LISTENING

    /** The tempo of [pick], or 0 where it is out of range. */
    fun tempoFor(pick: TempoPick): Int = when (pick) {
        TempoPick.HALF -> half
        TempoPick.AS_HEARD -> found
        TempoPick.DOUBLE -> double
    }
}

/** The beat grid the detector hears: its latest beat and the time from one beat to the next, on the `System.nanoTime()` clock. */
data class HeardBeats(val lastBeatNanos: Long, val intervalNanos: Long)

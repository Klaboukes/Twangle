package io.github.klaboukes.twangle.wear

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.klaboukes.twangle.core.audio.MetronomePlayer
import io.github.klaboukes.twangle.core.dsp.metronome.ClickTrack
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What the watch's metronome page shows: the tempo, whether it plays, whether the speaker clicks (off: the
 * taps alone), the beat of the bar whose light is lit ([NO_BEAT] while stopped, before the first beat and
 * from a change of meter until the next beat), and the beats per bar ([meter]).
 */
data class WatchMetronomeState(
    val bpm: Int,
    val playing: Boolean,
    val click: Boolean,
    val litBeat: Int = NO_BEAT,
    val meter: Meter = Meter.DEFAULT,
) {
    companion object {
        const val NO_BEAT = -1
    }
}

/**
 * The watch's metronome (Phase 80): the phone's [MetronomePlayer], the tempo turned by the bezel or
 * crown ([turn], 30–250 BPM, live while it plays), the beats per bar stepped through 2/4, 3/4, 4/4 and 6/8
 * ([nextMeter], Phase 95; live while it plays, as on the phone: the next beat starts a new bar), ▶ / ■
 * ([togglePlaying]) and the speaker ([toggleClick]; off, the player's clicks are silent,
 * [MetronomePlayer.setSilent], so the clock never changes hands). Every beat taps the wrist through [taps]
 * ([WatchBeatTaps], following the player's upcoming beats for as long as this lives, on [tapDispatcher]),
 * the downbeat longer. It never touches the microphone.
 *
 * The tempo, the meter and the click choice are kept in [store]: read once when this is made (a turn or tap
 * before they arrive keeps what the player chose; one started by ▶ before then moves to the kept tempo and meter, as
 * the page does), the click and the meter saved at once, the tempo
 * [SAVE_DELAY_MILLIS] after the bezel stops (one write per turn, not per step) and at once when the page is
 * left ([leave]).
 *
 * It stops by itself [PLAYING_LIMIT_MILLIS] (30 minutes) after the last touch (▶, a turn of the bezel, the
 * speaker button, the beat lights), so a metronome left playing doesn't keep the screen on until the battery is flat; the page
 * shows ▶ again and the watch's own screen timeout has the screen.
 */
class WatchMetronomeViewModel(
    private val player: MetronomePlayer,
    private val store: WatchMetronomeStore,
    taps: WatchBeatTaps?,
    tapDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val tempo = MutableStateFlow(WatchMetronomeChoices.DEFAULT.bpm)
    private val click = MutableStateFlow(WatchMetronomeChoices.DEFAULT.click)
    private val meter = MutableStateFlow(WatchMetronomeChoices.DEFAULT.meter)
    private val lit = MutableStateFlow(WatchMetronomeState.NO_BEAT)

    // Whether the player changed something before the kept choices were read: then theirs is kept.
    private var tempoTouched = false
    private var clickTouched = false
    private var meterTouched = false
    private var savedTempo: Int? = null
    private var tempoSave: Job? = null

    // Goes up with every touch, so the playing limit's wait starts afresh.
    private val touches = MutableStateFlow(0)

    val state: StateFlow<WatchMetronomeState> =
        combine(tempo, click, player.isPlaying, lit, meter) { bpm, click, playing, lit, meter ->
            val shown = if (playing && lit < meter.beatsPerBar) lit else WatchMetronomeState.NO_BEAT
            WatchMetronomeState(bpm, playing, click, shown, meter)
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            WatchMetronomeState(tempo.value, player.isPlaying.value, click.value, meter = meter.value),
        )

    init {
        player.setSilent(!click.value)
        viewModelScope.launch {
            val kept = store.choices.first()
            savedTempo = kept.bpm
            // ▶ tapped before they arrived: the kept tempo and meter go to the player as well, as a turn or a tap
            // on the lights would, so what plays is what the page shows.
            if (!tempoTouched && kept.bpm != tempo.value) {
                tempo.value = kept.bpm
                if (player.isPlaying.value) player.setTempo(kept.bpm)
            }
            if (!clickTouched) setClickNow(kept.click)
            if (!meterTouched && kept.meter != meter.value) {
                meter.value = kept.meter
                lit.value = WatchMetronomeState.NO_BEAT
                if (player.isPlaying.value) player.setMeter(kept.meter)
            }
        }
        viewModelScope.launch { player.beats.collect { lit.value = it.beatInBar } }
        viewModelScope.launch {
            // On the main clock (uptime): the screen is held on while it plays, so the watch never sleeps meanwhile.
            combine(player.isPlaying, touches) { playing, _ -> playing }.collectLatest { playing ->
                if (playing) {
                    delay(PLAYING_LIMIT_MILLIS)
                    player.stop()
                }
            }
        }
        if (taps != null) {
            // Collected from the start, so not even the first beat, told at once, can be missed.
            viewModelScope.launch(tapDispatcher, start = CoroutineStart.UNDISPATCHED) {
                taps.follow(player.upcomingBeats) { player.isPlaying.value }
            }
        }
    }

    /** The bezel or crown turned [steps] (clockwise up), 1 BPM a step. */
    fun turn(steps: Int) {
        if (steps != 0) setTempo(tempo.value + steps)
    }

    /** The tempo to [bpm], clamped to 30–250; while playing from the next beat. */
    fun setTempo(bpm: Int) {
        val clamped = ClickTrack.clampBpm(bpm)
        tempoTouched = true
        touches.value++
        if (clamped == tempo.value) return
        tempo.value = clamped
        if (player.isPlaying.value) player.setTempo(clamped)
        tempoSave?.cancel()
        tempoSave = viewModelScope.launch {
            delay(SAVE_DELAY_MILLIS)
            saveTempo()
        }
    }

    /**
     * A tap on the beat lights: the next meter of [WatchMetronomeChoices.METERS] (after 6/8, 2/4 again), kept at
     * once. While playing it changes as the phone's does: the next beat starts a bar of the new meter, on
     * time, and no light shows until then.
     */
    fun nextMeter() {
        meterTouched = true
        touches.value++
        val next = WatchMetronomeChoices.nextMeter(meter.value)
        meter.value = next
        lit.value = WatchMetronomeState.NO_BEAT
        if (player.isPlaying.value) player.setMeter(next)
        viewModelScope.launch { store.setMeter(next) }
    }

    /** ▶ / ■: starts at the tempo in the meter shown, or stops. */
    fun togglePlaying() {
        if (player.isPlaying.value) {
            player.stop()
        } else {
            lit.value = WatchMetronomeState.NO_BEAT
            touches.value++
            player.start(tempo.value, meter.value)
        }
    }

    /** The speaker button: the click on or off, from about one buffer later, playing or not. */
    fun toggleClick() {
        clickTouched = true
        touches.value++
        setClickNow(!click.value)
        viewModelScope.launch { store.setClick(click.value) }
    }

    /** The page was left (swiped away, the app in the background, the screen off): the clicks stop, the tempo is kept. */
    fun leave() {
        if (player.isPlaying.value) player.stop()
        if (tempoSave?.isActive == true) {
            tempoSave?.cancel()
            viewModelScope.launch { saveTempo() }
        }
    }

    private fun setClickNow(on: Boolean) {
        click.value = on
        player.setSilent(!on)
    }

    private suspend fun saveTempo() {
        val bpm = tempo.value
        if (bpm == savedTempo) return
        store.setTempo(bpm)
        savedTempo = bpm
    }

    override fun onCleared() {
        if (player.isPlaying.value) player.stop()
    }

    companion object {
        /** How long after the last step of a turn the tempo is written: one write per turn. */
        const val SAVE_DELAY_MILLIS = 600L

        /**
         * How long it plays after the last touch before it stops by itself (Phase 91; the owner may pick
         * another limit): long enough for a practice session, short enough that one forgotten doesn't drain the battery.
         */
        const val PLAYING_LIMIT_MILLIS = 30 * 60_000L
    }
}

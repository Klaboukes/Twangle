package io.github.klaboukes.twangle.wear

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.wear.tiles.TileService
import io.github.klaboukes.twangle.core.dsp.metronome.ClickTrack
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * What the watch's metronome keeps between visits: its tempo, whether the speaker clicks (off: taps only),
 * and the beats per bar ([meter], one of [METERS]; Phase 95).
 */
data class WatchMetronomeChoices(val bpm: Int, val click: Boolean, val meter: Meter = Meter.DEFAULT) {
    companion object {
        /** The phone's starting tempo and meter (4/4), and taps only: a metronome on the wrist is quiet unless asked. */
        val DEFAULT = WatchMetronomeChoices(bpm = ClickTrack.DEFAULT_BPM, click = false, meter = Meter.DEFAULT)

        /**
         * The meters a tap on the watch's beat lights steps through, in this order (Phase 95): the phone's
         * 2/4, 3/4, 4/4 and 6/8, played as the phone plays them. 5/4 and 7/8 stay on the phone.
         */
        val METERS: List<Meter> = listOf(Meter.TWO_FOUR, Meter.THREE_FOUR, Meter.FOUR_FOUR, Meter.SIX_EIGHT)

        /** The meter after [meter] in [METERS], back to the first after the last; one the watch doesn't offer goes to 4/4. */
        fun nextMeter(meter: Meter): Meter {
            val i = METERS.indexOf(meter)
            return if (i < 0) Meter.DEFAULT else METERS[(i + 1) % METERS.size]
        }
    }
}

/** Where the watch's metronome keeps its [WatchMetronomeChoices]; behind an interface so the view model's tests use a fake. */
interface WatchMetronomeStore {
    /** The kept choices, [WatchMetronomeChoices.DEFAULT] before anything was kept, then again on every change. */
    val choices: Flow<WatchMetronomeChoices>

    suspend fun setTempo(bpm: Int)

    suspend fun setClick(click: Boolean)

    suspend fun setMeter(meter: Meter)

    companion object {
        /**
         * The watch's own file (`files/datastore/watch_metronome.preferences_pb`), which Android's backup leaves out.
         * A new tempo asks the watch to fetch the tile again, so its Metronome button shows it.
         */
        fun of(context: Context): WatchMetronomeStore {
            val app = context.applicationContext
            return DataStoreWatchMetronomeStore(app.watchMetronomeData) {
                TileService.getUpdater(app).requestUpdate(WatchTileService::class.java)
            }
        }
    }
}

/**
 * [WatchMetronomeStore] in a small DataStore of its own, read and written off the main thread. A tempo
 * outside 30–250 BPM (written by a later version, say) reads clamped, a meter the watch doesn't offer
 * ([WatchMetronomeChoices.METERS]) as 4/4; a broken file reads as the defaults.
 * [onTempoChanged] runs after a tempo was written that differs from the one kept: the tile's refresh, cheap,
 * as the view model writes the tempo once per turn of the bezel.
 */
class DataStoreWatchMetronomeStore(
    private val data: DataStore<Preferences>,
    private val onTempoChanged: () -> Unit = {},
) : WatchMetronomeStore {

    override val choices: Flow<WatchMetronomeChoices> = data.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            WatchMetronomeChoices(
                bpm = ClickTrack.clampBpm(prefs[TEMPO] ?: WatchMetronomeChoices.DEFAULT.bpm),
                click = prefs[CLICK] ?: WatchMetronomeChoices.DEFAULT.click,
                meter = WatchMetronomeChoices.METERS.firstOrNull { it.name == prefs[METER] }
                    ?: WatchMetronomeChoices.DEFAULT.meter,
            )
        }

    override suspend fun setTempo(bpm: Int) {
        val tempo = ClickTrack.clampBpm(bpm)
        var changed = false
        save {
            changed = it[TEMPO] != tempo
            it[TEMPO] = tempo
        }
        if (changed) onTempoChanged()
    }

    override suspend fun setClick(click: Boolean) {
        save { it[CLICK] = click }
    }

    override suspend fun setMeter(meter: Meter) {
        save { it[METER] = meter.name }
    }

    /** A failed write (a full disk) is let go: the choice still holds until the app closes. */
    private suspend fun save(change: (MutablePreferences) -> Unit) {
        try {
            data.edit(change)
        } catch (_: IOException) {
        }
    }

    private companion object {
        val TEMPO = intPreferencesKey("tempo_bpm")
        val CLICK = booleanPreferencesKey("click")

        /** The meter by its name (`Meter`'s names are never renamed), under the phone's own key. */
        val METER = stringPreferencesKey("metronome_meter")
    }
}

/** The one DataStore for the file in this process: the app and its tile read the same. */
private val Context.watchMetronomeData: DataStore<Preferences> by preferencesDataStore(
    name = WATCH_METRONOME_FILE,
    // A file that can't be read any more is replaced: the choices are back at their defaults, and new ones are kept again.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The DataStore's name; on disk `files/datastore/watch_metronome.preferences_pb` (left out of backups). */
internal const val WATCH_METRONOME_FILE = "watch_metronome"

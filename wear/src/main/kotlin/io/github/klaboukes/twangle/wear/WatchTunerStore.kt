package io.github.klaboukes.twangle.wear

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import kotlin.math.roundToInt

/**
 * What the watch's tuner keeps between visits: whether the vibration guide is on (Phase 85), null until the player flips
 * its switch (the guide then follows the screen reader, [watchVibrationGuideOn]), and what they tune (Phase 95): the id
 * of the preset tuning picked from `:core:dsp`'s `Instruments`, null for Any note, the guitar's standard tuning until
 * the player picks ([DEFAULT_TUNING_ID]; owner, 2026-12-02: most players tune a guitar, Any note was the start until
 * then), and the pitch of A (Phase 95, the phone's reference pitch: whole Hz from 415 to 466, 440 until the player
 * changes it). Behind an interface so the view model's tests keep it in memory ([inMemory]).
 */
interface WatchTunerStore {
    /** The player's choice for the vibration guide, null before they made one, then again on every change. */
    val vibrationGuide: Flow<Boolean?>

    suspend fun setVibrationGuide(on: Boolean)

    /** The id of the tuning picked (`Instruments.tuningById`), null for Any note, [DEFAULT_TUNING_ID] before any pick, then again on every change. */
    val tuning: Flow<String?>

    /** Keeps [id] as the tuning picked, or Any note for null. */
    suspend fun setTuning(id: String?)

    /** The pitch of A in Hz ([watchA4]: whole Hz in the phone's range), 440 until the player changes it, then again on every change. */
    val a4Hz: Flow<Float>

    /** Keeps [hz] as the pitch of A, rounded and held in the phone's range ([watchA4]). */
    suspend fun setA4Hz(hz: Float)

    companion object {
        /** What the watch tunes before the player picks: the guitar's standard tuning. */
        val DEFAULT_TUNING_ID: String = Tunings.STANDARD.id

        /** The watch's own file (`files/datastore/watch_tuner.preferences_pb`), which Android's backup leaves out. */
        fun of(context: Context): WatchTunerStore = DataStoreWatchTunerStore(context.applicationContext.watchTunerData)

        /** Kept in memory only, starting with [choice] for the guide, [tuningId] (Any note unless given) and [a4Hz]: tests and previews. */
        fun inMemory(choice: Boolean? = null, tuningId: String? = null, a4Hz: Float = NoteMapper.DEFAULT_A4_HZ): WatchTunerStore = object : WatchTunerStore {
            private val kept = MutableStateFlow(choice)
            private val keptTuning = MutableStateFlow(tuningId)
            private val keptA4 = MutableStateFlow(watchA4(a4Hz))
            override val vibrationGuide: Flow<Boolean?> = kept
            override val tuning: Flow<String?> = keptTuning
            override val a4Hz: Flow<Float> = keptA4

            override suspend fun setA4Hz(hz: Float) {
                keptA4.value = watchA4(hz)
            }

            override suspend fun setVibrationGuide(on: Boolean) {
                kept.value = on
            }

            override suspend fun setTuning(id: String?) {
                keptTuning.value = id
            }
        }
    }
}

/** [WatchTunerStore] in a small DataStore of its own, read and written off the main thread; a broken file reads as no choice. */
class DataStoreWatchTunerStore(private val data: DataStore<Preferences>) : WatchTunerStore {

    private val preferences: Flow<Preferences> = data.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    override val vibrationGuide: Flow<Boolean?> = preferences.map { it[VIBRATION_GUIDE] }

    /** Nothing kept is the guitar; Any note is kept as [ANY_NOTE], since a missing key can't say which. */
    override val tuning: Flow<String?> = preferences.map { kept ->
        when (val id = kept[TUNING]) {
            null -> WatchTunerStore.DEFAULT_TUNING_ID
            ANY_NOTE -> null
            else -> id
        }
    }.distinctUntilChanged()

    /** A value from outside the range (a file written by hand) reads as the nearest the phone allows. */
    override val a4Hz: Flow<Float> = preferences.map { watchA4(it[A4_HZ] ?: NoteMapper.DEFAULT_A4_HZ) }.distinctUntilChanged()

    /** A failed write (a full disk) is let go: the switch still holds until the app closes. */
    override suspend fun setVibrationGuide(on: Boolean) {
        try {
            data.edit { it[VIBRATION_GUIDE] = on }
        } catch (_: IOException) {
        }
    }

    /** A failed write is let go as the guide's is. */
    override suspend fun setTuning(id: String?) {
        try {
            data.edit { it[TUNING] = id ?: ANY_NOTE }
        } catch (_: IOException) {
        }
    }

    /** A failed write is let go as the guide's is. */
    override suspend fun setA4Hz(hz: Float) {
        try {
            data.edit { it[A4_HZ] = watchA4(hz) }
        } catch (_: IOException) {
        }
    }

    private companion object {
        /** The phone's key for the same setting (`AppSettings.a4Hz`). */
        val A4_HZ = floatPreferencesKey("a4_hz")

        /** The phone's key for the same setting (`AppSettings.vibrationGuide`). */
        val VIBRATION_GUIDE = booleanPreferencesKey("vibration_guide")

        /** The tuning picked, by its preset id ("drop_d"), or [ANY_NOTE]; none before the player picks. */
        val TUNING = stringPreferencesKey("tuning")

        /** Kept for Any note; no preset has this id. */
        const val ANY_NOTE = "any_note"
    }
}

/**
 * [hz] as the watch keeps and uses the pitch of A: whole Hz from [NoteMapper.MIN_A4_HZ] to [NoteMapper.MAX_A4_HZ], as the
 * phone's `AppSettings.normalizeA4` (`:core:settings`, which the watch doesn't bring along); NaN gives 440.
 */
fun watchA4(hz: Float): Float =
    if (hz.isNaN()) NoteMapper.DEFAULT_A4_HZ else hz.coerceIn(NoteMapper.MIN_A4_HZ, NoteMapper.MAX_A4_HZ).roundToInt().toFloat()

/** The one DataStore for the file in this process. */
private val Context.watchTunerData: DataStore<Preferences> by preferencesDataStore(
    name = WATCH_TUNER_FILE,
    // A file that can't be read any more is replaced: the choices are back at their defaults, and new ones are kept again.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The DataStore's name; on disk `files/datastore/watch_tuner.preferences_pb` (left out of backups). */
internal const val WATCH_TUNER_FILE = "watch_tuner"

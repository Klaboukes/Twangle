package io.github.klaboukes.twangle.wear

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * What the watch's tuner keeps between visits: whether the vibration guide is on (Phase 85), null until the player flips
 * its switch (the guide then follows the screen reader, [watchVibrationGuideOn]), and what they tune (Phase 95): the id
 * of the preset tuning picked from `:core:dsp`'s `Instruments`, null for Any note. Behind an interface so the view
 * model's tests keep it in memory ([inMemory]).
 */
interface WatchTunerStore {
    /** The player's choice for the vibration guide, null before they made one, then again on every change. */
    val vibrationGuide: Flow<Boolean?>

    suspend fun setVibrationGuide(on: Boolean)

    /** The id of the tuning picked (`Instruments.tuningById`), null for Any note, then again on every change. */
    val tuning: Flow<String?>

    /** Keeps [id] as the tuning picked, or Any note for null. */
    suspend fun setTuning(id: String?)

    companion object {
        /** The watch's own file (`files/datastore/watch_tuner.preferences_pb`), which Android's backup leaves out. */
        fun of(context: Context): WatchTunerStore = DataStoreWatchTunerStore(context.applicationContext.watchTunerData)

        /** Kept in memory only, starting with [choice] for the guide and [tuningId]: tests and previews. */
        fun inMemory(choice: Boolean? = null, tuningId: String? = null): WatchTunerStore = object : WatchTunerStore {
            private val kept = MutableStateFlow(choice)
            private val keptTuning = MutableStateFlow(tuningId)
            override val vibrationGuide: Flow<Boolean?> = kept
            override val tuning: Flow<String?> = keptTuning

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

    override val tuning: Flow<String?> = preferences.map { it[TUNING] }.distinctUntilChanged()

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
            data.edit { if (id == null) it.remove(TUNING) else it[TUNING] = id }
        } catch (_: IOException) {
        }
    }

    private companion object {
        /** The phone's key for the same setting (`AppSettings.vibrationGuide`). */
        val VIBRATION_GUIDE = booleanPreferencesKey("vibration_guide")

        /** The tuning picked, by its preset id ("drop_d"); none for Any note. */
        val TUNING = stringPreferencesKey("tuning")
    }
}

/** The one DataStore for the file in this process. */
private val Context.watchTunerData: DataStore<Preferences> by preferencesDataStore(name = WATCH_TUNER_FILE)

/** The DataStore's name; on disk `files/datastore/watch_tuner.preferences_pb` (left out of backups). */
internal const val WATCH_TUNER_FILE = "watch_tuner"

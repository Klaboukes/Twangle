package io.github.klaboukes.twangle.wear

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.klaboukes.twangle.core.dsp.metronome.Meter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The watch metronome's kept choices, in a real DataStore file on the JVM. */
class WatchMetronomeStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // DataStore's Okio storage, as :core:settings' tests: the default file storage (the watch's) can't replace
    // an existing file when the tests run on Windows. The mapping under test is the same either way.
    private val data by lazy {
        val file = folder.root.resolve("$WATCH_METRONOME_FILE.preferences_pb")
        PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.absolutePath.toPath() },
            scope = scope,
        )
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `nothing kept reads as the phone's tempo with taps only`() = runBlocking {
        val store = DataStoreWatchMetronomeStore(data)
        assertEquals(WatchMetronomeChoices(bpm = 120, click = false), store.choices.first())
    }

    @Test
    fun `keeps the tempo and the click`() = runBlocking {
        val store = DataStoreWatchMetronomeStore(data)
        store.setTempo(96)
        store.setClick(true)
        assertEquals(WatchMetronomeChoices(bpm = 96, click = true), store.choices.first())
        store.setClick(false)
        assertEquals(WatchMetronomeChoices(bpm = 96, click = false), store.choices.first())
    }

    @Test
    fun `a tempo outside 30 to 250 is read clamped`() = runBlocking {
        val store = DataStoreWatchMetronomeStore(data)
        store.setTempo(400)
        assertEquals(250, store.choices.first().bpm)
        data.edit { it[intPreferencesKey("tempo_bpm")] = 5 }
        assertEquals(30, store.choices.first().bpm)
    }

    @Test
    fun `a new tempo asks for the tile again, the same tempo or the click doesn't`() = runBlocking {
        var asked = 0
        val store = DataStoreWatchMetronomeStore(data) { asked++ }
        store.setTempo(96)
        assertEquals(1, asked)
        store.setTempo(96)
        assertEquals("the tempo it already had", 1, asked)
        store.setClick(true)
        assertEquals("the click isn't on the tile", 1, asked)
        store.setTempo(97)
        assertEquals(2, asked)
        store.setMeter(Meter.THREE_FOUR)
        assertEquals("the meter isn't on the tile", 2, asked)
    }

    @Test
    fun `keeps the meter with the tempo, four four before anything was kept`() = runBlocking {
        val store = DataStoreWatchMetronomeStore(data)
        assertEquals(Meter.FOUR_FOUR, store.choices.first().meter)
        store.setTempo(96)
        store.setMeter(Meter.SIX_EIGHT)
        assertEquals(WatchMetronomeChoices(bpm = 96, click = false, meter = Meter.SIX_EIGHT), store.choices.first())
        store.setMeter(Meter.TWO_FOUR)
        assertEquals(Meter.TWO_FOUR, store.choices.first().meter)
        assertEquals("by name, under the phone's key", "TWO_FOUR", data.data.first()[stringPreferencesKey("metronome_meter")])
    }

    @Test
    fun `a meter the watch doesn't offer, or no meter at all, reads as four four`() = runBlocking {
        val store = DataStoreWatchMetronomeStore(data)
        for (kept in listOf("FIVE_FOUR", "SEVEN_EIGHT", "TWELVE_EIGHT", "")) {
            data.edit { it[stringPreferencesKey("metronome_meter")] = kept }
            assertEquals(kept, Meter.FOUR_FOUR, store.choices.first().meter)
        }
    }

    @Test
    fun `the meters step through two four, three four, four four and six eight, then round again`() {
        val seen = mutableListOf<Meter>()
        var meter = Meter.FOUR_FOUR
        repeat(5) {
            meter = WatchMetronomeChoices.nextMeter(meter)
            seen += meter
        }
        assertEquals(listOf(Meter.SIX_EIGHT, Meter.TWO_FOUR, Meter.THREE_FOUR, Meter.FOUR_FOUR, Meter.SIX_EIGHT), seen)
        assertEquals("one the watch doesn't offer", Meter.FOUR_FOUR, WatchMetronomeChoices.nextMeter(Meter.SEVEN_EIGHT))
    }
}

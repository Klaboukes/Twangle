package io.github.klaboukes.twangle.wear

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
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
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The watch tuner's kept choices, in a real DataStore file on the JVM (as `WatchMetronomeStoreTest`). */
class WatchTunerStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val data by lazy {
        val file = folder.root.resolve("$WATCH_TUNER_FILE.preferences_pb")
        PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.absolutePath.toPath() },
            scope = scope,
        )
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `nothing kept is the guitar's standard tuning and no guide choice`() = runBlocking {
        val store = DataStoreWatchTunerStore(data)
        assertEquals("standard", store.tuning.first())
        assertEquals(WatchTunerStore.DEFAULT_TUNING_ID, store.tuning.first())
        assertNull(store.vibrationGuide.first())
    }

    /** Any note is a pick like any other: kept, so it never falls back to the guitar. */
    @Test
    fun `Any note picked is kept as Any note`() = runBlocking {
        val store = DataStoreWatchTunerStore(data)
        store.setTuning(null)
        assertNull(store.tuning.first())
        assertNull(DataStoreWatchTunerStore(data).tuning.first())
        store.setTuning(WatchTunerStore.DEFAULT_TUNING_ID)
        assertEquals("standard", store.tuning.first())
    }

    @Test
    fun `keeps the tuning picked beside the guide, and Any note again`() = runBlocking {
        val store = DataStoreWatchTunerStore(data)
        store.setTuning("drop_d")
        store.setVibrationGuide(true)
        assertEquals("drop_d", store.tuning.first())
        assertEquals(true, store.vibrationGuide.first())
        store.setTuning(null)
        assertNull(store.tuning.first())
        assertEquals(true, store.vibrationGuide.first())
    }

    @Test
    fun `the pitch of A is 440 until changed, then kept in whole Hz in the phone's range`() = runBlocking {
        val store = DataStoreWatchTunerStore(data)
        assertEquals(440f, store.a4Hz.first())
        store.setA4Hz(442f)
        store.setTuning("drop_d")
        assertEquals(442f, store.a4Hz.first())
        assertEquals("drop_d", store.tuning.first())
        store.setA4Hz(431.6f)
        assertEquals(432f, store.a4Hz.first())
        store.setA4Hz(500f)
        assertEquals(466f, store.a4Hz.first())
        store.setA4Hz(100f)
        assertEquals(415f, store.a4Hz.first())
    }

    @Test
    fun `the pitch of A follows the phone's rounding and range`() {
        assertEquals(440f, watchA4(Float.NaN))
        assertEquals(441f, watchA4(440.5f))
        assertEquals(415f, watchA4(0f))
        assertEquals(466f, watchA4(Float.POSITIVE_INFINITY))
    }
}

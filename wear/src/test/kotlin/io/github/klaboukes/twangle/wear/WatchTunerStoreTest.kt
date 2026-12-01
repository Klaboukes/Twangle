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
    fun `nothing kept is Any note and no guide choice`() = runBlocking {
        val store = DataStoreWatchTunerStore(data)
        assertNull(store.tuning.first())
        assertNull(store.vibrationGuide.first())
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
}

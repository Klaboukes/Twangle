package io.github.klaboukes.twangle.wear

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Pictures of the watch tuner (the Classic face of Phase 95: the note, the needle over the scale, the word), for the PR and the owner (the emulator's
 * mic hears nothing). Only with `-e watchScreenshots true`; saved to the app's files folder on the watch:
 * `/sdcard/Android/data/io.github.klaboukes.twangle/files/`.
 */
@RunWith(AndroidJUnit4::class)
class WatchTunerScreenshots {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun onlyWhenAsked() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("watchScreenshots") == "true")
    }

    @Test
    fun listening() = capture("watch-listening", WatchTunerState.Listening)

    @Test
    fun farOff() = capture("watch-far-off", WatchTunerState.Detected(Note.of(PitchClass.D_SHARP, 3), -28))

    @Test
    fun flat() = capture("watch-flat", WatchTunerState.Detected(Note.of(PitchClass.E, 2), -12))

    @Test
    fun close() = capture("watch-close", WatchTunerState.Detected(Note.of(PitchClass.E, 2), 8))

    @Test
    fun inTune() = capture("watch-in-tune", WatchTunerState.Detected(Note.of(PitchClass.A, 2), 1, inTune = true))

    /** Phase 95: the guitar picked, its A string 18 cents flat, the low E already in tune. */
    @Test
    fun stringFlat() = capture("watch-string-flat", WatchTunerState.Detected(Note.of(PitchClass.A, 2), -18, string = 1), Tunings.STANDARD, setOf(0))

    /** Phase 95: Half step down picked, nothing heard yet. */
    @Test
    fun stringsListening() = capture("watch-strings-listening", WatchTunerState.Listening, Tunings.HALF_STEP_DOWN)

    /** Phase 95: the most strings and a long name, the 8-string guitar, its low F♯ string in tune. */
    @Test
    fun eightStrings() = capture("watch-eight-strings", WatchTunerState.Detected(Note.of(PitchClass.F_SHARP, 1), 2, inTune = true, string = 0), Instruments.GUITAR_8.defaultTuning, setOf(0, 1))

    private fun capture(name: String, state: WatchTunerState, tuning: Tuning? = null, tuned: Set<Int> = emptySet()) {
        compose.setContent {
            WatchTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) { WatchTuner(state, onRetry = {}, tuning = tuning, tunedStrings = tuned) }
            }
        }
        compose.mainClock.advanceTimeBy(2_000) // the green and the needle settle
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

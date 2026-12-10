package io.github.klaboukes.twangle.wear

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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

    /** Phase 95: the most strings, the 8-string guitar, its low F♯ string in tune. */
    @Test
    fun eightStrings() = capture("watch-eight-strings", WatchTunerState.Detected(Note.of(PitchClass.F_SHARP, 1), 2, inTune = true, string = 0), Instruments.GUITAR_8.defaultTuning, setOf(0, 1))

    /** Phase 95: the end of the tuning list, the settings part with the pitch of A and the vibration guide. */
    @Test
    fun listEnd() {
        show(WatchTunerState.Listening, Tunings.STANDARD)
        compose.onNodeWithTag(WatchDial.PICKER_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.GUIDE_TAG))
        // On to the very end, past the last row to its margin.
        compose.onNodeWithTag(WatchDial.LIST_TAG).performTouchInput { swipeUp() }
        screen("watch-list-end")
    }

    /** The start of the list: its title, then Any note. */
    @Test
    fun listTop() {
        show(WatchTunerState.Listening, Tunings.STANDARD)
        compose.onNodeWithTag(WatchDial.PICKER_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToIndex(0)
        screen("watch-list-top")
    }

    /** The first screen a new player sees once the microphone was refused, and the one after that. */
    @Test
    fun microphoneNeeded() = message("watch-mic-needed", R.string.wear_mic_needed, R.string.wear_allow_mic)

    @Test
    fun microphoneInSettings() = message("watch-mic-settings", R.string.wear_mic_needed, R.string.wear_open_settings)

    /** A failure's message, with its button. */
    @Test
    fun microphoneBusy() = message("watch-mic-busy", R.string.wear_mic_busy, R.string.wear_try_again)

    private fun message(name: String, text: Int, action: Int) {
        compose.setContent {
            WatchTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) { Message(stringResource(text), stringResource(action)) }
            }
        }
        screen(name)
    }

    /** Phase 95: the pitch of A's picker, at 442 Hz. */
    @Test
    fun a4Picker() {
        show(WatchTunerState.Listening, a4Hz = 442f)
        compose.onNodeWithTag(WatchDial.PICKER_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(WatchDial.LIST_TAG).performScrollToNode(hasTestTag(WatchDial.A4_TAG))
        compose.onNodeWithTag(WatchDial.A4_TAG).performClick()
        screen("watch-a4-picker")
    }

    private fun show(state: WatchTunerState, tuning: Tuning? = null, a4Hz: Float = 440f) {
        compose.setContent {
            WatchTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) { WatchTuner(state, onRetry = {}, tuning = tuning, a4Hz = a4Hz) }
            }
        }
    }

    /** The whole screen, dialogs and all (a list is a window of its own, which [capture]'s picture of the tuner leaves out). */
    private fun screen(name: String) {
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        Thread.sleep(1_000) // the dialog's own animation runs on the real clock
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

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

package io.github.klaboukes.twangle.app

import android.app.Application
import android.content.res.Configuration
import android.os.StrictMode
import android.util.Log
import io.github.klaboukes.twangle.app.widget.TuningWidget
import io.github.klaboukes.twangle.app.widget.WidgetLanguage
import io.github.klaboukes.twangle.app.widget.WidgetLook
import io.github.klaboukes.twangle.app.widget.WidgetRedraws
import io.github.klaboukes.twangle.app.widget.WidgetState
import io.github.klaboukes.twangle.core.designsystem.phoneHighContrastFlow
import io.github.klaboukes.twangle.core.designsystem.phoneWantsHighContrast
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TwangleApplication : Application() {

    /** App-wide dependency graph. See [AppContainer]. */
    lateinit var container: AppContainer
        private set

    /** Work that lasts as long as the app's process: keeping the home-screen widget up to date. */
    private val appScope = loggingScope("TwangleApp")

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) logStrictModeViolations()
        container = AppContainer(this)
        widgetRedraws = WidgetRedraws(WidgetLook.of(this))
        // The home-screen widget shows the tuning picked in the app, so it follows the settings, and the phone's contrast
        // (Phase 91), which the high-contrast look follows while the player hasn't set its switch.
        TuningWidget.follow(this, container.settingsRepository.settings, phoneHighContrastFlow(this), appScope)
    }

    /** Which configuration changes redraw the widget ([WidgetRedraws]). */
    private lateinit var widgetRedraws: WidgetRedraws

    /**
     * A new language, dark mode (the widget's own colours on phones before Android 12, or with the app's theme set) or
     * wallpaper: the widget's names and colours follow; a new text size (whether both lines and the mark fit). Nothing
     * else redraws it: not a turn of the phone.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        redrawWidgetsInNewLook()
    }

    /** Redraws the home-screen widgets if what they are drawn from has changed ([WidgetLook]). Main thread only. */
    fun redrawWidgetsInNewLook() {
        if (widgetRedraws.needed(WidgetLook.of(this))) appScope.launch { redrawWidgets() }
    }

    /**
     * Called while an activity of the app runs, as it starts and on a pick in Settings: before Android 13 the app's own
     * language is known only then, so it is noted for the widget ([WidgetLanguage]), which is redrawn when it is a new
     * one. Android 13+ redraws it by itself, on the new configuration.
     */
    fun appLanguageKnown() {
        if (WidgetLanguage.givenByAndroid) return
        val picked = WidgetLanguage.picked()
        appScope.launch { if (WidgetLanguage.note(this@TwangleApplication, picked)) redrawWidgets() }
    }

    /** Redraws the home-screen widgets with the current settings. */
    private suspend fun redrawWidgets() {
        val state = WidgetState.from(container.settingsRepository.settings.first(), phoneWantsHighContrast(this))
        TuningWidget.update(this, state)
    }

    /**
     * Debug builds only: StrictMode writes to logcat (tag `StrictMode`) whatever reads or writes files
     * on the main thread, or leaks a closeable, so such slips show while building. Only a log line:
     * nothing is stopped, and release builds never run this.
     */
    private fun logStrictModeViolations() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
    }
}

/**
 * A scope for work that outlives every screen (the widget's redraws, the settings writes), on [dispatcher]. An
 * exception that escapes a coroutine in it is logged under [tag] instead of closing the app: a
 * widget that can't be redrawn once must not take the tuner down with it.
 */
internal fun loggingScope(tag: String, dispatcher: CoroutineDispatcher = Dispatchers.Default): CoroutineScope = CoroutineScope(
    SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> Log.e(tag, "Background work failed", e) },
)

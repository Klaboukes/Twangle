package io.github.klaboukes.twangle.app.widget

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

/**
 * The language picked in the app's Settings, for the home-screen widget on Android 8–12. There AppCompat keeps it and
 * tells it only once an activity of the app has started; the widget is also drawn before that (after a restart of the
 * phone, or as the app's process starts), so the app notes it here each time it is known.
 */
internal object WidgetLanguage {
    /** Whether Android gives the app its language itself (13+), so nothing is noted here. */
    val givenByAndroid: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** The language picked, as language tags, empty for the phone's own; only right once an activity has started. */
    fun picked(): String = AppCompatDelegate.getApplicationLocales().toLanguageTags()

    /** Notes [picked]; whether that is another language than the one noted before. Reads and writes a small file. */
    fun note(context: Context, picked: String): Boolean {
        if (picked == of(context)) return false
        file(context).edit { putString(LANGUAGE, picked) }
        return true
    }

    /** The language noted last, empty for the phone's own (or none noted yet). */
    fun of(context: Context): String = file(context).getString(LANGUAGE, null).orEmpty()

    private fun file(context: Context) = context.getSharedPreferences("widget", Context.MODE_PRIVATE)

    private const val LANGUAGE = "language"
}

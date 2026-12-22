package io.github.klaboukes.twangle.app.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/**
 * What of the phone's configuration the widget's drawing depends on: its [languages] (the names are in the app's
 * language), whether [dark] mode is on (its colours, before Android 12 or with a theme of its own) and the text size,
 * [fontScale] (Phase 91: which tiles have room for the tuning under the instrument and for the mark, [TuningWidget.room]);
 * and the [wallpaper]'s colours, a few of those Android makes from it (Android 12+, else none), for a widget in them.
 */
internal data class WidgetLook(
    val languages: String,
    val dark: Boolean,
    val fontScale: Float = 1f,
    val wallpaper: List<Int> = emptyList(),
) {
    companion object {
        /** As [context] (the app's) is now. */
        fun of(context: Context): WidgetLook {
            val configuration = context.resources.configuration
            return WidgetLook(
                languages = configuration.locales.toLanguageTags(),
                dark = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
                fontScale = configuration.fontScale,
                wallpaper = wallpaperColours(context),
            )
        }

        private fun wallpaperColours(context: Context): List<Int> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
            return listOf(
                android.R.color.system_accent1_500,
                android.R.color.system_accent2_500,
                android.R.color.system_neutral1_500,
            ).map(context::getColor)
        }
    }
}

/**
 * Says which changes of the phone redraw the widget: only a new [WidgetLook], not every turn of the phone or a
 * keyboard (Phase 89). Starts from [first], the look it was drawn in. Not thread-safe: fed on the main thread.
 */
internal class WidgetRedraws(first: WidgetLook) {
    private var last = first

    /** The configuration now looks like [look]: whether the widget must be drawn again. */
    fun needed(look: WidgetLook): Boolean {
        if (look == last) return false
        last = look
        return true
    }
}

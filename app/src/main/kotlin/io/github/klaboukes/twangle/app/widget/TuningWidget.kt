package io.github.klaboukes.twangle.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.util.Log
import android.util.SizeF
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.toArgb
import io.github.klaboukes.twangle.app.MainActivity
import io.github.klaboukes.twangle.app.R
import io.github.klaboukes.twangle.core.designsystem.colorSchemeFor
import io.github.klaboukes.twangle.core.designsystem.useDarkTheme
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.ThemeMode
import io.github.klaboukes.twangle.feature.tuner.R as TunerR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * The home-screen widget (Phase 20; 2.0's look in Phase 75): the instrument and tuning the tuner is set to
 * ("Guitar · Standard", or "Any note") in a chip like the tuner's picker chip, "Open the tuner" under it in the quiet
 * face of the tuner's word, in the app's colours, and one tap opens the tuner. It is plain
 * [RemoteViews] (no Glance): one small layout, no extra library. It never touches the microphone;
 * the tuner it opens does that, as when opened from the launcher.
 *
 * The app redraws it whenever what it shows changes ([follow], from [io.github.klaboukes.twangle.app.TwangleApplication]);
 * Android asks for a drawing when one is placed ([TuningWidgetReceiver]). While Twangle's process isn't running, Android
 * tells it of no change of the phone's contrast (nor of dark mode before Android 12): the widget catches up the next
 * time the process starts (docs/architecture/lifecycle.md, *The widget while Twangle isn't running*).
 */
object TuningWidget {
    /** The intent action of a tap on the widget: [MainActivity] then shows the tuner, whatever screen was open. */
    const val ACTION_OPEN_TUNER = "io.github.klaboukes.twangle.action.OPEN_TUNER"

    /** The ids of the Twangle widgets on the home screen; none on a phone without widgets. */
    fun ids(context: Context): IntArray =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, TuningWidgetReceiver::class.java))
            ?: IntArray(0)

    /** Redraws the widgets [ids] (by default every one on the home screen) with [state]. */
    internal fun update(context: Context, state: WidgetState, ids: IntArray = ids(context)) {
        if (ids.isEmpty()) return
        AppWidgetManager.getInstance(context)?.updateAppWidget(ids, views(context, state))
    }

    /**
     * Keeps the widgets in step with [settings] and the phone's contrast ([phoneHighContrast], Phase 91) for as long as
     * [scope] lives: a redraw at once and then on every change of what they show (not on A4, the meter's look and so
     * on; not on the phone's contrast while the player has set the high-contrast switch). A redraw that fails ([draw]
     * throws: the launcher gone, a drawing too big to send) is logged through [logError] and the widget follows on
     * from the next change; it never closes the app.
     */
    fun follow(context: Context, settings: Flow<AppSettings>, phoneHighContrast: Flow<Boolean>, scope: CoroutineScope): Job =
        follow(settings, phoneHighContrast, scope, draw = { update(context, it) }, logError = { Log.w(TAG, "Widget not redrawn", it) })

    /** [follow] with the drawing and the log passed in, for tests. */
    internal fun follow(
        settings: Flow<AppSettings>,
        phoneHighContrast: Flow<Boolean>,
        scope: CoroutineScope,
        draw: (WidgetState) -> Unit,
        logError: (RuntimeException) -> Unit,
    ): Job = scope.launch {
        // The phone's contrast unreadable: drawn as if it asks for none, as the app then shows itself.
        val phone = phoneHighContrast.catch { emit(false) }
        combine(settings, phone) { it, phoneHigh -> WidgetState.from(it, phoneHigh) }
            .distinctUntilChanged()
            .catch { /* Settings that can't be read leave the widget as it is. */ }
            .collect {
                try {
                    draw(it)
                } catch (e: RuntimeException) {
                    logError(e)
                }
            }
    }

    private const val TAG = "TuningWidget"

    /**
     * The widget's views for [state], with their texts in the app's language. On Android 12+ in two heights, the
     * launcher picking the one for the tile's size (Phase 91): with "Open the tuner" under the chip when the tile is
     * at least [roomForBothLines] high, otherwise the chip alone, so the line is never cut off. A one-row tile is
     * about 50 to 100 dp high, and at 2× text the two lines need about 80. Before Android 12 (text at most 1.3×
     * there, so the line fits all but the shortest tiles) always both.
     */
    internal fun views(context: Context, state: WidgetState): RemoteViews {
        val withHint = drawing(context, state, withHint = true)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return withHint
        val room = try {
            roomForBothLines(context, state)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Widget's lines not measured", e)
            return withHint
        }
        return RemoteViews(
            mapOf(
                SizeF(0f, 0f) to drawing(context, state, withHint = false),
                SizeF(0f, room) to withHint,
            ),
        )
    }

    /** The widget's views for [state], with "Open the tuner" under the chip or, without [withHint], the chip alone. */
    internal fun drawing(context: Context, state: WidgetState, withHint: Boolean): RemoteViews {
        val texts = inAppLanguage(context)
        return RemoteViews(context.packageName, R.layout.widget_tuning).apply {
            setTextViewText(R.id.widget_title, state.title(texts.string))
            val open = texts.getString(R.string.widget_open_tuner)
            // Without the line under it TalkBack still says what a tap does (Phase 99): "Guitar, Standard, Open the tuner".
            val names = state.spoken(texts.string)
            setContentDescription(R.id.widget_title, if (withHint) names else names + texts.getString(TunerR.string.tuner_spoken_separator) + open)
            // Set here, not only in the layout, which the launcher would read in the phone's language.
            setTextViewText(R.id.widget_subtitle, open)
            // Both ways, said outright: a launcher reuses the views of one drawing for the other (the same layout).
            setViewVisibility(R.id.widget_subtitle, if (withHint) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(android.R.id.background, openTuner(context))
            paint(context, state)
        }
    }

    /**
     * How high, in dp, a tile must be for both lines at the phone's text size: the layout itself measured with the
     * real texts (a script with taller letters takes more), plus a little room so they don't touch the tile's edge.
     * The launcher uses the same fonts and text size, so its drawing is as tall. A new text size redraws the widget
     * ([WidgetLook]).
     */
    internal fun roomForBothLines(context: Context, state: WidgetState): Float {
        val texts = inAppLanguage(context)
        val layout = LayoutInflater.from(texts).inflate(R.layout.widget_tuning, FrameLayout(texts), false)
        layout.findViewById<TextView>(R.id.widget_title).text = state.title(texts.string)
        layout.findViewById<TextView>(R.id.widget_subtitle).text = texts.getString(R.string.widget_open_tuner)
        val lines = layout.findViewById<View>(R.id.widget_content)
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        lines.measure(any, any)
        return ceil(lines.measuredHeight / texts.resources.displayMetrics.density) + EDGE_ROOM_DP
    }

    /** The room kept between the lines and the tile's top and bottom edges together, in dp. */
    private const val EDGE_ROOM_DP = 4f

    /** A string resource with its format arguments, if any. */
    private val Context.string: (Int, Array<out Any>) -> String
        get() = { id, args -> if (args.isEmpty()) getString(id) else getString(id, *args) }

    /**
     * [context] in the language picked in the app's Settings. Android 13+ gives the app that language
     * itself; before, AppCompat sets it only on the app's activities, so the widget asks AppCompat.
     * (In a process started for the widget alone, before the app has been opened, AppCompat hasn't
     * read the saved language yet; the widget then shows the phone's language until the app opens.)
     */
    private fun inAppLanguage(context: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return context
        val picked = AppCompatDelegate.getApplicationLocales()
        if (picked.isEmpty) return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(picked.toLanguageTags()))
        return context.createConfigurationContext(configuration)
    }

    /**
     * The app's colours (Ink, or the wallpaper's), as the tuner's top: its background on the tile, the chip as the
     * picker chip (the surface, a fine line in the outline colour, the tuning in ink) and the muted colour under it.
     * With the theme set to follow the phone (Android 12+), the launcher picks the light or dark set itself, so a
     * switch of the phone's dark mode needs no redraw. In the high-contrast look (Phase 86, [WidgetState.highContrast])
     * black and white, as the app.
     */
    private fun RemoteViews.paint(context: Context, state: WidgetState) {
        fun colors(dark: Boolean) = colorSchemeFor(context, dark, state.dynamicColor, state.highContrast).let {
            intArrayOf(
                it.background.toArgb(),
                it.outlineVariant.toArgb(),
                it.surface.toArgb(),
                it.onSurface.toArgb(),
                it.onSurfaceVariant.toArgb(),
            )
        }
        val targets = listOf(
            R.id.widget_backdrop to "setColorFilter",
            R.id.widget_chip_line to "setColorFilter",
            R.id.widget_chip to "setColorFilter",
            R.id.widget_title to "setTextColor",
            R.id.widget_subtitle to "setTextColor",
        )
        if (state.theme == ThemeMode.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val light = colors(dark = false)
            val dark = colors(dark = true)
            targets.forEachIndexed { i, (id, method) -> setColorInt(id, method, light[i], dark[i]) }
        } else {
            val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            val set = colors(state.theme.useDarkTheme(systemDark))
            targets.forEachIndexed { i, (id, method) -> setInt(id, method, set[i]) }
        }
    }

    /** Opens the tuner: starts Twangle, or brings it forward and switches it to the tuner. */
    internal fun openTuner(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_TUNER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

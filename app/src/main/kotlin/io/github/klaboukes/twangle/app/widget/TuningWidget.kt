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
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import io.github.klaboukes.twangle.app.MainActivity
import io.github.klaboukes.twangle.app.R
import io.github.klaboukes.twangle.core.designsystem.colorSchemeFor
import io.github.klaboukes.twangle.core.designsystem.softEdgeColour
import io.github.klaboukes.twangle.core.designsystem.softFill
import io.github.klaboukes.twangle.core.designsystem.stageCentre
import io.github.klaboukes.twangle.core.designsystem.stageEdge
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
import kotlin.math.min

/**
 * The home-screen widget (Phase 20; the owner's choice of 2026-12-22 since Phase 101): Twangle's mark, the instrument
 * and tuning the tuner is set to ("Guitar", "Standard" under it; or "Any note") and a round button with the metronome,
 * on the app's stage in small. One tap opens the tuner, one on the button the metronome. It is plain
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

    /** The intent action of a tap on the widget's metronome button: [MainActivity] then shows the metronome. */
    const val ACTION_OPEN_METRONOME = "io.github.klaboukes.twangle.action.OPEN_METRONOME"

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
     * The widget's views for [state], with their texts in the app's language. On Android 12+ one drawing for each
     * [WidgetParts] the tile may have room for, the launcher picking the fullest that fits the tile's size (also on a
     * turn of the phone), so nothing is ever cut off: the tuning under the instrument from [Room.bothLinesDp] high, else
     * both in one line; the metronome button from [BUTTON_FROM_DP] wide; the mark from [Room.markFromDp] wide (in one
     * line [Room.markFromOneLineDp]), the first to go, as it says the least. Before Android 12 always everything: there the widget can't be made
     * narrower than three cells, and text is at most 1.3x as large.
     */
    internal fun views(context: Context, state: WidgetState): RemoteViews {
        val everything = drawing(context, state, WidgetParts())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return everything
        val room = try {
            room(context, state)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Widget's lines not measured", e)
            return everything
        }
        // The launcher takes the size nearest to the tile's of those that fit in it. So the two-line drawings come in
        // every width the one-line ones do: else a wide tile would be nearer to one line than to two.
        fun widths(markFrom: Float) = listOf(1f to WidgetParts(mark = false, button = false), BUTTON_FROM_DP to WidgetParts(mark = false), markFrom to WidgetParts())
        val oneLine = widths(room.markFromOneLineDp).map { (width, parts) -> SizeF(width, 1f) to parts.copy(bothLines = false) }
        val bothLines = (widths(room.markFromDp) + (room.markFromOneLineDp to WidgetParts())).map { (width, parts) -> SizeF(width, room.bothLinesDp) to parts }
        return RemoteViews((oneLine + bothLines).associate { (size, parts) -> size to drawing(context, state, parts) })
    }

    /** What one drawing of the widget shows beside the instrument: see [views]. */
    internal data class WidgetParts(val bothLines: Boolean = true, val mark: Boolean = true, val button: Boolean = true)

    /** The widget's views for [state] with [parts] of it shown. */
    internal fun drawing(context: Context, state: WidgetState, parts: WidgetParts): RemoteViews {
        val texts = inAppLanguage(context)
        return RemoteViews(context.packageName, R.layout.widget_tuning).apply {
            val tuning = state.tuningName(texts.string)
            setTextViewText(R.id.widget_title, if (parts.bothLines) state.name(texts.string) else state.title(texts.string))
            setTextViewText(R.id.widget_subtitle, tuning.orEmpty())
            // TalkBack says what a tap does too (Phase 99): "Guitar, Standard, Open the tuner".
            setContentDescription(
                R.id.widget_title,
                state.spoken(texts.string) + texts.getString(TunerR.string.tuner_spoken_separator) + texts.getString(R.string.widget_open_tuner),
            )
            // Set here, not only in the layout, which the launcher would read in the phone's language.
            setContentDescription(R.id.widget_metronome, texts.getString(R.string.nav_metronome))
            // Both ways, said outright: a launcher reuses the views of one drawing for the other (the same layout).
            fun show(id: Int, shown: Boolean) = setViewVisibility(id, if (shown) View.VISIBLE else View.GONE)
            show(R.id.widget_subtitle, parts.bothLines && tuning != null)
            show(R.id.widget_mark, parts.mark)
            show(R.id.widget_button, parts.button)
            setOnClickPendingIntent(android.R.id.background, openTuner(context))
            setOnClickPendingIntent(R.id.widget_metronome, openMetronome(context))
            paint(context, state)
        }
    }

    /**
     * What a tile must have room for, in dp: [bothLinesDp] high for the tuning under the instrument, [markFromDp] wide
     * for the mark beside the names and the button, [markFromOneLineDp] where the names are one line.
     */
    internal data class Room(val bothLinesDp: Float, val markFromDp: Float, val markFromOneLineDp: Float)

    /**
     * The [Room] at the phone's text size: the names measured in the layout itself with the real texts (a script
     * with taller letters takes more), plus a little so they don't touch the tile's edge. The mark stays while a
     * long name has [NAMES_BESIDE_MARK_DP] (more with large text) and ends in "…" there, so another tuning doesn't make
     * it come and go; beside one line only while that line is whole, since with large text the mark would leave the
     * instrument alone. The launcher uses the same fonts and text size. A new text size redraws the widget ([WidgetLook]).
     */
    internal fun room(context: Context, state: WidgetState): Room {
        val texts = inAppLanguage(context)
        val layout = LayoutInflater.from(texts).inflate(R.layout.widget_tuning, FrameLayout(texts), false)
        val title = layout.findViewById<TextView>(R.id.widget_title)
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        title.text = state.title(texts.string)
        title.measure(any, any)
        val oneLine = title.measuredWidth
        title.text = state.name(texts.string)
        layout.findViewById<TextView>(R.id.widget_subtitle).text = state.tuningName(texts.string).orEmpty()
        val names = layout.findViewById<View>(R.id.widget_names)
        names.measure(any, any)
        val density = texts.resources.displayMetrics.density
        val besideMark = NAMES_BESIDE_MARK_DP * texts.resources.configuration.fontScale.coerceAtLeast(1f)
        return Room(
            bothLinesDp = ceil(names.measuredHeight / density) + EDGE_ROOM_DP,
            markFromDp = ALL_BUT_NAMES_DP + min(ceil(names.measuredWidth / density), besideMark),
            markFromOneLineDp = ALL_BUT_NAMES_DP + ceil(oneLine / density),
        )
    }

    /** The room kept between the lines and the tile's top and bottom edges together, in dp. */
    private const val EDGE_ROOM_DP = 4f

    /** How wide a tile must be for the metronome button beside the names, in dp: two cells on most phones. */
    private const val BUTTON_FROM_DP = 140f

    /** What the layout takes beside the names, in dp: its paddings (16 and 6), the mark (48 and 12) and the button (60). */
    private const val ALL_BUT_NAMES_DP = 142f

    /** How much of a long name the mark leaves room for at 1x text, in dp: with it the mark shows in any three cells. */
    private const val NAMES_BESIDE_MARK_DP = 80f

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
     * The app's colours (Ink, or the wallpaper's): the tile as the stage behind the screens, its light in the middle
     * ([stageCentre]) falling off to the edge's colour ([stageEdge]), the button as the app's soft faces, the instrument
     * and the metronome in ink and the tuning in the muted colour. The mark keeps the launcher icon's own.
     * With the theme set to follow the phone (Android 12+), the launcher picks the light or dark set itself, so a
     * switch of the phone's dark mode needs no redraw. In the high-contrast look (Phase 86, [WidgetState.highContrast])
     * black and white, as the app.
     */
    private fun RemoteViews.paint(context: Context, state: WidgetState) {
        fun colors(dark: Boolean) = widgetColours(colorSchemeFor(context, dark, state.dynamicColor, state.highContrast))
        if (state.theme == ThemeMode.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dark = colors(dark = true)
            for ((id, colour) in colors(dark = false)) setColorInt(id, colourMethod(id), colour, dark.getValue(id))
        } else {
            val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            for ((id, colour) in colors(state.theme.useDarkTheme(systemDark))) setInt(id, colourMethod(id), colour)
        }
    }

    /** The colour of each view of the widget in [scheme]. */
    internal fun widgetColours(scheme: ColorScheme): Map<Int, Int> = mapOf(
        R.id.widget_backdrop to stageEdge(scheme),
        R.id.widget_light to stageCentre(scheme),
        R.id.widget_button_line to softEdgeColour(scheme),
        R.id.widget_button_fill to softFill(scheme),
        R.id.widget_metronome to scheme.onSurface,
        R.id.widget_title to scheme.onSurface,
        R.id.widget_subtitle to scheme.onSurfaceVariant,
    ).mapValues { (_, colour) -> colour.toArgb() }

    /** What sets the colour of view [id]: a text's own, an image's as a filter over its shape. */
    private fun colourMethod(id: Int) =
        if (id == R.id.widget_title || id == R.id.widget_subtitle) "setTextColor" else "setColorFilter"

    /** Opens the tuner: starts Twangle, or brings it forward and switches it to the tuner. */
    internal fun openTuner(context: Context): PendingIntent = open(context, ACTION_OPEN_TUNER)

    /** Opens the metronome, as [openTuner] the tuner. */
    internal fun openMetronome(context: Context): PendingIntent = open(context, ACTION_OPEN_METRONOME)

    private fun open(context: Context, action: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

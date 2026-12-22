package io.github.klaboukes.twangle.app.widget

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.klaboukes.twangle.app.FocusModeOffRule
import io.github.klaboukes.twangle.app.MainActivity
import io.github.klaboukes.twangle.app.R
import io.github.klaboukes.twangle.app.navigation.Destination
import io.github.klaboukes.twangle.app.navigation.NavigationTestTags
import io.github.klaboukes.twangle.core.designsystem.softEdgeColour
import io.github.klaboukes.twangle.core.designsystem.softFill
import io.github.klaboukes.twangle.core.designsystem.stageCentre
import io.github.klaboukes.twangle.core.designsystem.stageEdge
import io.github.klaboukes.twangle.core.designsystem.tokensFor
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.ThemeMode
import io.github.klaboukes.twangle.core.settings.TunerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import io.github.klaboukes.twangle.feature.tuner.R as TunerR

/**
 * The home-screen widget (the owner's choice of 2026-12-22, Phase 101): drawn as the launcher draws it, it shows
 * Twangle's mark, the instrument with its tuning under it and the metronome button, in the app's colours, light or
 * dark (the picker's preview too), leaves out what a small tile has no room for, and opens nothing by itself (the
 * microphone stays off); its tap brings the open app back to the tuner, its button to the metronome.
 *
 * The app runs as itself here (`ActivityScenario`, no Compose test rule): its opening screen waits
 * for the first real frame, which a Compose rule's test clock would hold back.
 */
@RunWith(AndroidJUnit4::class)
class TuningWidgetTest {

    @get:Rule
    val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    /** Focus mode's full-screen tuner hides the tabs a test opens Settings from. */
    @get:Rule
    val focusModeOff = FocusModeOffRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    /** [context] on a phone whose text is [fontScale] times as big. */
    private fun phone(fontScale: Float): Context =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { this.fontScale = fontScale })

    /**
     * The widget for [settings] as a launcher shows it, in a tile [heightDp] high (one row) and [widthDp] wide, on a
     * phone whose text is [fontScale] times as big: drawn by the app there and applied in an [AppWidgetHostView], which
     * picks the drawing for the tile's size as a launcher does (Android 12+). The phone asks for high contrast when
     * [phoneHighContrast] says so, whatever the test phone's own setting.
     */
    private fun drawn(
        settings: AppSettings,
        fontScale: Float = 1f,
        heightDp: Int = TILE_HEIGHT_DP,
        widthDp: Int = TILE_WIDTH_DP,
        phoneHighContrast: Boolean = false,
    ): View {
        val phone = phone(fontScale)
        val views = TuningWidget.views(phone, WidgetState.from(settings, phoneHighContrast))
        val density = phone.resources.displayMetrics.density
        val width = (widthDp * density).toInt()
        val height = (heightDp * density).toInt()
        lateinit var tile: AppWidgetHostView
        instrumentation.runOnMainSync {
            // No provider info given (a launcher's would make a context of its own, at the phone's real text size), so
            // it applies the views in [phone]; Android 13 logs "Error trying to create the remote context" for that.
            tile = AppWidgetHostView(phone).apply { setPadding(0, 0, 0, 0) }
            // Twice, as a launcher: the first layout picks the drawing for the size, the second redraw reuses its views.
            repeat(2) {
                tile.updateAppWidget(views)
                tile.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                tile.layout(0, 0, width, height)
            }
        }
        return tile
    }

    /** Where [view] starts below the top of [tile], in pixels. */
    private fun topIn(tile: View, view: View): Int {
        var top = 0
        var at = view
        while (at !== tile) {
            top += at.top
            at = at.parent as View
        }
        return top
    }

    /** The colour an image of the widget is drawn in (its shape tinted by its colour filter), drawn alone. */
    private fun View.tint(id: Int): Int = columnOf(id).maxBy { Color.alpha(it) }

    /** The pixels of an image of the widget, drawn alone, from its middle up to its top edge. */
    private fun View.columnOf(id: Int): List<Int> {
        val image = findViewById<ImageView>(id)
        val bitmap = Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888)
        instrumentation.runOnMainSync {
            image.measure(
                View.MeasureSpec.makeMeasureSpec(SAMPLE_WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(SAMPLE_HEIGHT, View.MeasureSpec.EXACTLY),
            )
            image.layout(0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
            image.draw(Canvas(bitmap))
        }
        return (SAMPLE_HEIGHT / 2 downTo 0).map { bitmap.getPixel(SAMPLE_WIDTH / 2, it) }
    }

    /** Checks that [view] is in the colours of [scheme], for [case]: the tile and its light, the texts and the button. */
    private fun assertColours(case: String, scheme: ColorScheme, view: View) {
        assertEquals("$case: instrument", scheme.onSurface.toArgb(), view.findViewById<TextView>(R.id.widget_title).currentTextColor)
        assertEquals("$case: tuning", scheme.onSurfaceVariant.toArgb(), view.findViewById<TextView>(R.id.widget_subtitle).currentTextColor)
        assertEquals("$case: the button", softFill(scheme).toArgb(), view.tint(R.id.widget_button_fill))
        assertEquals("$case: the button's edge is a ring", 0, Color.alpha(view.columnOf(R.id.widget_button_line).first()))
        // One unit thin, so on some screens (the Lenovo tablet's 240 dpi) its edge falls between two pixels, none quite full.
        val edge = view.tint(R.id.widget_button_line)
        assertTrue("$case: the button's edge is solid, ${Color.alpha(edge)} of 255", Color.alpha(edge) >= SOLID_ALPHA)
        assertEquals("$case: the button's edge", softEdgeColour(scheme).toArgb(), ColorUtils.setAlphaComponent(edge, 255))
        assertEquals("$case: the tile", stageEdge(scheme).toArgb(), view.tint(R.id.widget_backdrop))
        // Brightest in the middle, where the picture's own strength is a shade under full.
        val light = view.tint(R.id.widget_light)
        assertTrue("$case: the light on it is there", Color.alpha(light) > 0xF0)
        assertEquals("$case: the light on it", stageCentre(scheme).toArgb() and 0xFFFFFF, light and 0xFFFFFF)
    }

    private fun View.shows(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Test
    fun showsTheMarkTheInstrumentWithItsTuningAndTheMetronome() {
        // Ink's own colours, said outright: the wallpaper's (when picked) differ from phone to phone.
        val view = drawn(AppSettings(tuning = Tunings.DROP_D, theme = ThemeMode.DARK, dynamicColor = false))
        val title = view.findViewById<TextView>(R.id.widget_title)
        val guitar = context.getString(TunerR.string.instrument_guitar)
        val dropD = context.getString(TunerR.string.tuning_drop_d)
        assertEquals(guitar, title.text.toString())
        assertEquals(dropD, view.findViewById<TextView>(R.id.widget_subtitle).text.toString())
        for (id in listOf(R.id.widget_mark, R.id.widget_subtitle, R.id.widget_button)) {
            assertTrue("${context.resources.getResourceEntryName(id)} shows", view.shows(id))
        }
        // TalkBack: one name for the tile, with what a tap does, and one for the button.
        val names = context.getString(TunerR.string.tuner_spoken_picker, guitar, dropD)
        assertEquals(names + context.getString(TunerR.string.tuner_spoken_separator) + context.getString(R.string.widget_open_tuner), title.contentDescription)
        val metronome = view.findViewById<View>(R.id.widget_metronome)
        assertEquals(context.getString(R.string.nav_metronome), metronome.contentDescription)
        assertEquals("said as a button", "android.widget.ImageButton", metronome.accessibilityClassName)
        assertColours("dark", tokensFor(dark = true).scheme, view)
        assertTrue("the whole tile can be tapped", view.findViewById<View>(android.R.id.background).hasOnClickListeners())
        assertTrue("so can the metronome", metronome.hasOnClickListeners())
        val density = context.resources.displayMetrics.density
        assertTrue("a finger wide: ${metronome.width} x ${metronome.height} px", minOf(metronome.width, metronome.height) >= 48 * density)
    }

    @Test
    fun inTheLightThemeItIsInkLight() {
        assertColours("light", tokensFor(dark = false).scheme, drawn(AppSettings(theme = ThemeMode.LIGHT, dynamicColor = false)))
    }

    /**
     * The high-contrast look (Phase 86), dark and light: when the phone asks for it and the player hasn't set the switch
     * (drawn from the phone's contrast as the app reads it, Phase 91), and when the player has switched it on. Switched
     * off, the phone's high contrast leaves it in Ink.
     */
    @Test
    fun inHighContrastItIsBlackAndWhite() {
        for (dark in listOf(true, false)) {
            val theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT
            val high = tokensFor(dark, highContrast = true).scheme
            val ink = tokensFor(dark).scheme
            val cases = listOf(
                Triple("the phone's", AppSettings(theme = theme, dynamicColor = false), high),
                Triple("the player's", AppSettings(theme = theme, dynamicColor = false, highContrast = true), high),
                Triple("switched off", AppSettings(theme = theme, dynamicColor = false, highContrast = false), ink),
            )
            for ((name, settings, scheme) in cases) {
                assertColours("$name, ${if (dark) "dark" else "light"}", scheme, drawn(settings, phoneHighContrast = true))
            }
        }
    }

    /** The widget's state on a phone that doesn't ask for high contrast. */
    private fun widgetState(settings: AppSettings) = WidgetState.from(settings, phoneHighContrast = false)

    /** The widget picker shows the layout's own colours before the app draws it: Ink's too, light and dark. */
    @Test
    fun thePickersPreviewIsInInk() {
        for (dark in listOf(false, true)) {
            val configuration = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val preview = context.createConfigurationContext(configuration)
            val scheme = tokensFor(dark).scheme
            val case = if (dark) "dark" else "light"
            assertEquals("$case tile", stageEdge(scheme).toArgb(), preview.getColor(R.color.widget_edge))
            val light = stageCentre(scheme).toArgb()
            assertEquals("$case light", light, preview.getColor(R.color.widget_light))
            for (fading in listOf(R.color.widget_light_middle, R.color.widget_light_end)) {
                assertEquals("$case light, fading", light and 0xFFFFFF, preview.getColor(fading) and 0xFFFFFF)
            }
            assertEquals("$case button", softFill(scheme).toArgb(), preview.getColor(R.color.widget_fill))
            assertEquals("$case button's edge", softEdgeColour(scheme).toArgb(), preview.getColor(R.color.widget_line))
            assertEquals("$case ink", scheme.onSurface.toArgb(), preview.getColor(R.color.widget_ink))
            assertEquals("$case muted", scheme.onSurfaceVariant.toArgb(), preview.getColor(R.color.widget_muted))
        }
    }

    // Phase 91: at 2x text a one-row tile has no room for both lines. They are then one ("Guitar · Standard"), and never
    // cut off at the top or bottom. (Android 14's large text grows less than 2x: the layout itself is measured.)
    @Test
    fun theNamesAreWhollyInsideAOneRowTileInTwoLinesOrInOne() {
        assumeTrue("one drawing per size from Android 12", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        val inTwo = mutableListOf<String>()
        for (scale in listOf(1f, 1.3f, 2f)) {
            for (heightDp in ONE_ROW_HEIGHTS_DP) {
                val case = "${scale}× text in a tile $heightDp dp high"
                val tile = drawn(AppSettings(), fontScale = scale, heightDp = heightDp)
                val title = tile.findViewById<TextView>(R.id.widget_title)
                val both = context.getString(
                    R.string.widget_title,
                    context.getString(TunerR.string.instrument_guitar),
                    context.getString(TunerR.string.tuning_standard),
                )
                if (tile.shows(R.id.widget_subtitle)) inTwo += case else assertEquals("$case: one line", both, title.text.toString())
                for (id in listOf(R.id.widget_title, R.id.widget_subtitle).filter { tile.shows(it) }) {
                    val line = tile.findViewById<TextView>(id)
                    val top = topIn(tile, line)
                    assertTrue("$case: \"${line.text}\" from $top to ${top + line.height} px in ${tile.height}", top >= 0 && top + line.height <= tile.height)
                    val words = line.paint.fontMetricsInt.let { it.descent - it.ascent }
                    assertTrue("$case: \"${line.text}\" is $words px high in ${line.height}", line.height >= words)
                }
            }
        }
        assertTrue("two lines at 1× in a tile 70 dp high: $inTwo", "1.0× text in a tile 70 dp high" in inTwo)
        assertTrue("one at 2× in the shortest tile: $inTwo", "2.0× text in a tile ${ONE_ROW_HEIGHTS_DP.min()} dp high" !in inTwo)
    }

    /** A narrower tile loses the mark first, then the button; the instrument always shows, and three cells show it all. */
    @Test
    fun aNarrowTileKeepsTheNamesThenTheButton() {
        assumeTrue("one drawing per size from Android 12", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        fun parts(widthDp: Int, settings: AppSettings = AppSettings()): List<Boolean> {
            val tile = drawn(settings, widthDp = widthDp)
            val title = tile.findViewById<TextView>(R.id.widget_title)
            assertTrue("$widthDp dp wide: the instrument has room (${title.width} px)", title.width >= title.textSize * 2)
            return listOf(tile.shows(R.id.widget_mark), tile.shows(R.id.widget_button))
        }
        assertEquals("three cells", listOf(true, true), parts(TILE_WIDTH_DP))
        assertEquals("two cells", listOf(false, true), parts(160))
        assertEquals("the narrowest", listOf(false, false), parts(110))
        for (widthDp in listOf(TILE_WIDTH_DP, 270, 300, 370)) {
            assertTrue("$widthDp dp wide: in two lines", drawn(AppSettings(), widthDp = widthDp).shows(R.id.widget_subtitle))
        }
        // Both names in one line (large text in one row): the mark makes room for them.
        assertFalse("three cells at 2×", drawn(AppSettings(), fontScale = 2f).let { it.shows(R.id.widget_mark) && !it.shows(R.id.widget_subtitle) })
        // A long tuning ends in "…" beside the mark, which doesn't come and go with it.
        assertEquals("three cells, a long tuning", listOf(true, true), parts(TILE_WIDTH_DP, AppSettings(tuning = Tunings.OPEN_G.lowered(1))))
    }

    @Test
    fun chromaticModeSaysAnyNote() {
        val view = drawn(AppSettings(mode = TunerMode.CHROMATIC))
        assertEquals(context.getString(TunerR.string.tuner_any_note), view.findViewById<TextView>(R.id.widget_title).text.toString())
        assertFalse("no empty line under it", view.shows(R.id.widget_subtitle))
    }

    @Test
    fun drawingTheWidgetLeavesTheMicrophoneAlone() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        assertTrue("released before the check", waitFor(8_000) { audio.activeRecordingConfigurations.isEmpty() })
        repeat(3) { drawn(AppSettings()) }
        TuningWidget.update(context, widgetState(AppSettings()))
        SystemClock.sleep(500)
        assertTrue("no recording after drawing the widget", audio.activeRecordingConfigurations.isEmpty())
    }

    @Test
    fun aTapOpensTheTunerFromAnotherScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // The gear opens Settings (Phase 69), which has no bar.
            val gear = NavigationTestTags.SETTINGS
            val tuner = NavigationTestTags.tab(Destination.TUNER)
            assertTrue("the app opens", waitFor(5_000) { tab(gear) != null })
            tab(gear)!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            assertTrue("Settings opens", waitFor(3_000) { tab(tuner) == null })

            TuningWidget.openTuner(context).send()
            assertTrue("the widget's tap shows the tuner", waitFor(5_000) { tab(tuner)?.isSelected == true })
        }
    }

    @Test
    fun theMetronomeButtonOpensTheMetronome() {
        val tuner = NavigationTestTags.tab(Destination.TUNER)
        val metronome = NavigationTestTags.tab(Destination.METRONOME)
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue("the app opens on the tuner", waitFor(5_000) { tab(tuner)?.isSelected == true })
            TuningWidget.openMetronome(context).send()
            assertTrue("the button shows the metronome", waitFor(5_000) { tab(metronome)?.isSelected == true })
            TuningWidget.openTuner(context).send()
            assertTrue("the rest of the widget the tuner", waitFor(5_000) { tab(tuner)?.isSelected == true })
        }
    }

    /** With Twangle closed the button opens it on the metronome at once: the tuner never shows, so the microphone stays off. */
    @Test
    fun theMetronomeButtonStartsTwangleOnTheMetronome() {
        val start = Intent(context, MainActivity::class.java).setAction(TuningWidget.ACTION_OPEN_METRONOME)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        assertTrue("released before the check", waitFor(8_000) { audio.activeRecordingConfigurations.isEmpty() })
        ActivityScenario.launch<MainActivity>(start).use {
            assertTrue("the metronome shows", waitFor(5_000) { tab(NavigationTestTags.tab(Destination.METRONOME))?.isSelected == true })
            SystemClock.sleep(500)
            assertTrue("no recording", audio.activeRecordingConfigurations.isEmpty())
        }
        // Opened again from the recent apps, Android hands it that same tap: the tuner then.
        ActivityScenario.launch<MainActivity>(start.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)).use {
            assertTrue("the tuner shows", waitFor(5_000) { tab(NavigationTestTags.tab(Destination.TUNER))?.isSelected == true })
        }
    }

    /** The navigation bar's tab with test tag [tag] (a resource id, see `MainActivity`), if shown. */
    private fun tab(tag: String): AccessibilityNodeInfo? {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
        return automation.rootInActiveWindow?.find { it.viewIdResourceName == tag }
    }

    /** The first node at or under [this] that matches [predicate], depth first. */
    private fun AccessibilityNodeInfo.find(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (predicate(this)) return this
        for (i in 0 until childCount) getChild(i)?.find(predicate)?.let { return it }
        return null
    }

    /** Waits up to [timeoutMs] for [condition]; returns whether it came true. */
    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    private companion object {
        /** The size each image is drawn at to read its colour: a small pill. */
        const val SOLID_ALPHA = 240
        const val SAMPLE_WIDTH = 480
        const val SAMPLE_HEIGHT = 160

        /** A tile of three cells across, as a launcher gives the widget on a phone. */
        const val TILE_WIDTH_DP = 250

        /** A tile one row high: from the 40 dp the widget asks for at least to a 70 dp cell. */
        val ONE_ROW_HEIGHTS_DP = listOf(40, 55, 70)
        const val TILE_HEIGHT_DP = 70
    }
}

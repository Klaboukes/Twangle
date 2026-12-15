package io.github.klaboukes.twangle.feature.settings

import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.klaboukes.twangle.core.designsystem.BackButton
import io.github.klaboukes.twangle.core.designsystem.LocalPanelCover
import io.github.klaboukes.twangle.core.designsystem.hiddenUnderPanels
import io.github.klaboukes.twangle.core.designsystem.panelAnchor
import io.github.klaboukes.twangle.core.designsystem.rememberPanelCover
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.screenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.LocalTopScale
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_MARGIN
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_TOP
import io.github.klaboukes.twangle.core.designsystem.TabletTop
import io.github.klaboukes.twangle.core.designsystem.TopBar
import io.github.klaboukes.twangle.core.designsystem.TopBarTitle
import io.github.klaboukes.twangle.core.designsystem.appLanguage
import io.github.klaboukes.twangle.core.designsystem.topScaleFor
import io.github.klaboukes.twangle.core.designsystem.isMusicSign
import io.github.klaboukes.twangle.core.designsystem.musicText
import io.github.klaboukes.twangle.core.designsystem.rememberNoteNameSpeech
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.core.settings.InTuneSoundLength
import io.github.klaboukes.twangle.core.settings.LensLook
import io.github.klaboukes.twangle.core.settings.SettingsRepository
import io.github.klaboukes.twangle.core.settings.ThemeMode
import io.github.klaboukes.twangle.core.settings.UnderMeter
import io.github.klaboukes.twangle.feature.settings.components.A4Calibration
import io.github.klaboukes.twangle.feature.settings.components.ChoiceDialogSetting
import io.github.klaboukes.twangle.feature.settings.components.LanguageSetting
import io.github.klaboukes.twangle.feature.settings.components.LinkSetting
import io.github.klaboukes.twangle.feature.settings.components.LocalSettingsWindow
import io.github.klaboukes.twangle.feature.settings.components.MeterPicker
import io.github.klaboukes.twangle.feature.settings.components.RadioGroupSetting
import io.github.klaboukes.twangle.feature.settings.components.SwitchSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Settings entry point, opened from the gear in the top corner of every tab (2.0, Phase 69; a tab of
 * its own until then): with [onBack] a back arrow at the top leads back to that tab, as Back does. Every change is saved straight away; [onOpenAbout] opens the About page. [appVersion] is the app's version name, shown on the About link.
 *
 * With [languages] (`twangle.languages`, as resource qualifiers), a Language row sets the app's
 * language through AppCompat: on Android 13+ that is the per-app language of phone Settings, on
 * Android 8–12 AppCompat keeps it. The app's screens are then recreated in it; [onLanguageChange]
 * follows, for what lives outside them (the home-screen widget).
 *
 * [screenReaderOn] says whether TalkBack (or another screen reader) is on: the vibration guide's switch shows on while
 * it is, until the player sets the guide themselves (Phase 85), as do the tick-off, one string at a time and the repeating
 * note (Phase 98); each of them then says "On while TalkBack is on", and the spoken guide that TalkBack says the reading
 * already (Phase 99). [phoneHighContrast] says whether the phone asks for high
 * contrast: the high-contrast switch shows on while it does, until the player sets it (Phase 86). [speechEngine] says
 * whether the phone has a text-to-speech engine: without one the spoken guide's switch says so and stays off (Phase 98).
 * [onOpenWebsite] opens a page of the website in the browser ([openWebsite]): *Without looking*'s first row, "How this
 * works", opens a short panel ([HowItWorksPanel], 2026-12-14) whose button gives it the Accessibility page in the app's
 * language (Phase 99; until 2026-12-14 the row itself did).
 */
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    appVersion: String,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    languages: List<String> = emptyList(),
    onLanguageChange: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    screenReaderOn: Flow<Boolean> = flowOf(false),
    phoneHighContrast: Boolean = false,
    speechEngine: Boolean = true,
    onOpenWebsite: (link: String) -> Unit = {},
) {
    val viewModel: SettingsViewModel = viewModel { SettingsViewModel(settingsRepository, screenReaderOn) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val screenReader by viewModel.screenReaderOn.collectAsStateWithLifecycle()
    val languageTags = remember(languages) { AppLanguages.tagsOf(languages) }
    var appLanguage by remember(languageTags) {
        mutableStateOf(AppLanguages.selectedOf(AppCompatDelegate.getApplicationLocales()[0], languageTags))
    }
    SettingsContent(
        settings = settings,
        appVersion = appVersion,
        onOpenAbout = onOpenAbout,
        onA4Change = viewModel::setA4,
        onNotationChange = viewModel::setNotation,
        onInTunePrecisionChange = viewModel::setInTunePrecision,
        onThemeChange = viewModel::setTheme,
        onDynamicColorChange = viewModel::setDynamicColor,
        onKeepScreenOnChange = viewModel::setKeepScreenOn,
        onVibrateInTuneChange = viewModel::setVibrateInTune,
        onStringTickOffChange = viewModel::setStringTickOff,
        onUnderMeterChange = viewModel::setUnderMeter,
        onLensLookChange = viewModel::setLensLook,
        onLeftHandedChange = viewModel::setLeftHanded,
        modifier = modifier,
        screenReaderOn = screenReader,
        onVibrationGuideChange = viewModel::setVibrationGuide,
        onSoundGuideChange = viewModel::setSoundGuide,
        onInTuneSoundLengthChange = viewModel::setInTuneSoundLength,
        onRepeatToneChange = viewModel::setRepeatTone,
        onStringByStringChange = viewModel::setStringByString,
        speechEngine = speechEngine,
        onSpokenGuideChange = viewModel::setSpokenGuide,
        phoneHighContrast = phoneHighContrast,
        onHighContrastChange = viewModel::setHighContrast,
        onBack = onBack,
        onOpenWebsite = onOpenWebsite,
        languages = languageTags,
        appLanguage = appLanguage,
        onAppLanguageChange = { tag ->
            appLanguage = tag
            AppCompatDelegate.setApplicationLocales(
                if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
            )
            onLanguageChange()
        },
    )
}

/**
 * The settings screen body. Stateless, so previews and UI tests can drive it. Empty while [settings]
 * load. The settings come in five headed groups, the last ending in a link to the About page (see [SettingsGroups]);
 * the wallpaper-colours switch only shows when [dynamicColorAvailable] (Android 12+). The Language row shows when there are [languages]
 * (language tags, in the order shown); [appLanguage] is the picked one, null for the phone's. With
 * [onBack] the top bar has a back arrow, as About's. Meter's
 * cards (2.0 Phases 72 and 78) are Classic, the Light arc and the strobe.
 */
@Composable
fun SettingsContent(
    settings: AppSettings?,
    appVersion: String,
    onOpenAbout: () -> Unit,
    onA4Change: (Float) -> Unit,
    onNotationChange: (Notation?) -> Unit,
    onInTunePrecisionChange: (InTunePrecision) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onVibrateInTuneChange: (Boolean) -> Unit,
    onStringTickOffChange: (Boolean) -> Unit,
    onUnderMeterChange: (UnderMeter) -> Unit,
    onLensLookChange: (LensLook) -> Unit,
    onLeftHandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    dynamicColorAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    languages: List<String> = emptyList(),
    appLanguage: String? = null,
    onAppLanguageChange: (String?) -> Unit = {},
    screenReaderOn: Boolean = false,
    onVibrationGuideChange: (Boolean) -> Unit = {},
    onSoundGuideChange: (Boolean) -> Unit = {},
    onInTuneSoundLengthChange: (InTuneSoundLength) -> Unit = {},
    onRepeatToneChange: (Boolean) -> Unit = {},
    onStringByStringChange: (Boolean) -> Unit = {},
    speechEngine: Boolean = true,
    onSpokenGuideChange: (Boolean) -> Unit = {},
    phoneHighContrast: Boolean = false,
    onHighContrastChange: (Boolean) -> Unit = {},
    onBack: (() -> Unit)? = null,
    onOpenWebsite: (link: String) -> Unit = {},
) {
    // *Without looking*'s "How this works" opens a short panel over the page (2026-12-14): while it is open the page
    // behind it is hidden from TalkBack, and once closed TalkBack's focus is back on its row.
    val cover = rememberPanelCover()
    var howItWorksOpen by rememberSaveable { mutableStateOf(false) }
    var howItWorksRow by remember { mutableStateOf<Rect?>(null) }
    val howItWorksFocus = rememberScreenReaderFocus()
    val language = LocalConfiguration.current.locales[0].language
    CompositionLocalProvider(LocalPanelCover provides cover) {
        Box(modifier.fillMaxSize()) {
            SettingsPage(title = stringResource(R.string.settings_title), onBack = onBack, modifier = Modifier.hiddenUnderPanels(cover)) {
                if (settings != null) {
                    SettingsGroups(
                        settings = settings,
                        appVersion = appVersion,
                        onOpenAbout = onOpenAbout,
                        languages = languages,
                        appLanguage = appLanguage,
                        onAppLanguageChange = onAppLanguageChange,
                        onA4Change = onA4Change,
                        onNotationChange = onNotationChange,
                        onInTunePrecisionChange = onInTunePrecisionChange,
                        onThemeChange = onThemeChange,
                        onDynamicColorChange = onDynamicColorChange,
                        onKeepScreenOnChange = onKeepScreenOnChange,
                        onVibrateInTuneChange = onVibrateInTuneChange,
                        onStringTickOffChange = onStringTickOffChange,
                        onUnderMeterChange = onUnderMeterChange,
                        onLensLookChange = onLensLookChange,
                        onLeftHandedChange = onLeftHandedChange,
                        dynamicColorAvailable = dynamicColorAvailable,
                        screenReaderOn = screenReaderOn,
                        onVibrationGuideChange = onVibrationGuideChange,
                        onSoundGuideChange = onSoundGuideChange,
                        onInTuneSoundLengthChange = onInTuneSoundLengthChange,
                        onRepeatToneChange = onRepeatToneChange,
                        onStringByStringChange = onStringByStringChange,
                        speechEngine = speechEngine,
                        onSpokenGuideChange = onSpokenGuideChange,
                        phoneHighContrast = phoneHighContrast,
                        onHighContrastChange = onHighContrastChange,
                        onOpenHowItWorks = { howItWorksOpen = true },
                        howItWorksModifier = Modifier
                            .screenReaderFocus(howItWorksFocus)
                            .panelAnchor { howItWorksRow = it },
                    )
                }
            }
            HowItWorksPanel(
                open = howItWorksOpen && settings != null,
                anchor = howItWorksRow,
                onDismiss = { howItWorksOpen = false },
                // The website's Accessibility page in the app's language (English where the site lacks it).
                onOpenWebsite = { onOpenWebsite(websiteLink(language, ACCESSIBILITY_PAGE)) },
                opener = howItWorksFocus,
            )
        }
    }
}

/**
 * A page of the settings: a top bar with [title] and, with [onBack], a back arrow, then [content] in a
 * scrolling column. The page is see-through, so the app's background shows behind it.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // The page's size, for the look card grids' rule (three to a row on a large window at any font size).
        // Upright on a tablet the top row is drawn as the tuner's, that much bigger (TabletTop).
        CompositionLocalProvider(LocalSettingsWindow provides DpSize(maxWidth, maxHeight), LocalTopScale provides topScaleFor(maxWidth.value, maxHeight.value)) {
            SettingsScaffold(title, onBack, content)
        }
    }
}

@Composable
private fun SettingsScaffold(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        // TalkBack reads the top row first (Phase 98): the Scaffold puts the rows before it in the tree, so a swipe
        // through Settings or About started at the first row and reached the title and the back arrow only at the end.
        modifier = Modifier.fillMaxSize().semantics { isTraversalGroup = true },
        containerColor = Color.Transparent,
        // A see-through container gives no content colour of its own.
        contentColor = MaterialTheme.colorScheme.onBackground,
        // safeDrawing also keeps clear of the camera cutout, which is at the side when the phone is turned.
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            // Every tab's top row (TopBar): the back arrow in the gear's place, the title in the middle, 8 dp down
            // and the arrow's outline 16 dp in, as the rows (Material's top bar until 2026-11-04, its title at the
            // start beside a bare arrow). It stands in the same centred column as the rows, so the arrow lines up
            // with them where the window is wider than the column (Phase 52: a tablet's title sat at the window's
            // edge, 100 to 300 dp from the rows); upright on a tablet it is drawn as the tuner's (TabletTop), so the arrow
            // stands where the tabs have the gear. The bar is see-through.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                    .semantics { traversalIndex = -1f },
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.widthIn(max = CONTENT_MAX_WIDTH).fillMaxWidth().padding(start = TOP_BAR_MARGIN, end = TOP_BAR_MARGIN, top = TOP_BAR_TOP)) {
                    TabletTop {
                        TopBar(
                            // TalkBack says the page's name as it opens and starts from it (Phase 99).
                            middle = { TopBarTitle(title, focusOnShow = true) },
                            modifier = Modifier.fillMaxWidth(),
                            start = onBack?.let { back -> { BackButton(back, stringResource(R.string.settings_back), faceModifier = Modifier.testTag(SETTINGS_BACK_TAG)) } },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        // The whole width scrolls, but the content stays in a centred column no wider than
        // CONTENT_MAX_WIDTH, so rows don't stretch across a tablet or a phone on its side.
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .fadeUnderTitle(scroll)
                .verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = CONTENT_MAX_WIDTH)
                    .fillMaxWidth()
                    // 24 dp at the bottom, so the last row ends above the frames some styles draw.
                    .padding(top = 8.dp, bottom = 24.dp),
                content = content,
            )
        }
    }
}

/**
 * The rows fade out as they pass under the page's fixed title (Phase 65): without it a row scrolled
 * half under the title was cut off in a hard line. The fade comes in over the first [TITLE_FADE] of
 * scrolling, so a page at its top shows every row whole, as before. Read while drawing, so scrolling
 * redraws only this; the page is drawn in a layer of its own for it.
 */
private fun Modifier.fadeUnderTitle(scroll: ScrollState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val reach = TITLE_FADE.toPx()
            val amount = (scroll.value / reach).coerceIn(0f, 1f)
            if (amount > 0f) {
                drawRect(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 1f - amount), 1f to Color.Black, endY = reach),
                    size = Size(size.width, reach),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/**
 * Every setting, in five short headed groups (2.0, Phase 75 made four, as the first 2.0 mock-up draws them; Look first
 * since 2026-11-05): Look (the lens's look, what goes under the meter, light or dark with the wallpaper colours, and
 * left-handed charts), While tuning (what the tuner does while it listens), Without looking (the guides and the helpers
 * for tuning without the screen, 2026-12-13), Tuning (which note it is, what counts as
 * in tune and the reference pitch) and Twangle (the app's language and one
 * row that opens the About page: version, promise, privacy and licences, so those long texts don't crowd the
 * settings). No lines inside or between the groups (the owner, 2026-11-05: they fell where a rule put them and looked
 * random; the headings and the room above them mark the groups, each setting's title the rest). Rows, including the
 * card grids, keep 16 dp from the column's edges. Four kinds of control and no more: the Meter cards, choice rows,
 * switches, and rows that open a list.
 */
@Composable
private fun SettingsGroups(
    settings: AppSettings,
    appVersion: String,
    onOpenAbout: () -> Unit,
    languages: List<String>,
    appLanguage: String?,
    onAppLanguageChange: (String?) -> Unit,
    onA4Change: (Float) -> Unit,
    onNotationChange: (Notation?) -> Unit,
    onInTunePrecisionChange: (InTunePrecision) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onVibrateInTuneChange: (Boolean) -> Unit,
    onStringTickOffChange: (Boolean) -> Unit,
    onUnderMeterChange: (UnderMeter) -> Unit,
    onLensLookChange: (LensLook) -> Unit,
    onLeftHandedChange: (Boolean) -> Unit,
    dynamicColorAvailable: Boolean,
    screenReaderOn: Boolean,
    onVibrationGuideChange: (Boolean) -> Unit,
    onSoundGuideChange: (Boolean) -> Unit,
    onInTuneSoundLengthChange: (InTuneSoundLength) -> Unit,
    onRepeatToneChange: (Boolean) -> Unit,
    onStringByStringChange: (Boolean) -> Unit,
    speechEngine: Boolean,
    onSpokenGuideChange: (Boolean) -> Unit,
    phoneHighContrast: Boolean,
    onHighContrastChange: (Boolean) -> Unit,
    onOpenHowItWorks: () -> Unit,
    howItWorksModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        // What the player sees first (the owner, 2026-11-05: the settings most players change come first, Tuning's big
        // slider last): the lens's cards, the one look a player picks (the owner's review, 2026-11-03), what goes under
        // the meter, then light or dark, then how the charts are drawn.
        SettingsGroup(title = stringResource(R.string.settings_group_look)) {
            Rows {
                // The lens's look (2.0, Phase 72), in place of 1.1's meter look, Calm or Bold glow, display and wave look.
                MeterPicker(
                    looks = LensLook.entries,
                    selected = settings.lensLook,
                    onSelect = onLensLookChange,
                    precision = settings.inTunePrecision,
                )
                // What the tuner shows under its meter (2.0, Phase 78): the word, or the cents big in its place.
                RadioGroupSetting(
                    title = stringResource(R.string.settings_under_meter_title),
                    options = UnderMeter.entries,
                    selected = settings.underMeter,
                    onSelect = onUnderMeterChange,
                ) { stringResource(underMeterLabel(it)) }
                // One row that opens the list, as Note names and Language: most players set it once, if ever (three
                // full rows until 2026-11-05).
                ChoiceDialogSetting(
                    title = stringResource(R.string.settings_theme_title),
                    options = ThemeMode.entries,
                    selected = settings.theme,
                    label = { AnnotatedString(stringResource(themeLabel(it))) },
                    onSelect = onThemeChange,
                    rowTag = THEME_SETTING_TAG,
                    optionTag = ::themeOptionTag,
                )
                // The high-contrast look (Phase 86), a switch beside light or dark (the owner's pick, 2026-11-08), so it
                // follows light or dark: white on black or black on white. On by itself while the phone asks for high
                // contrast, until the player sets it. Here, not in an Accessibility group: it helps in daylight too.
                val highContrast = settings.highContrastOn(phoneHighContrast)
                SwitchSetting(
                    title = stringResource(R.string.settings_high_contrast_title),
                    summary = stringResource(R.string.settings_high_contrast_summary),
                    checked = highContrast,
                    onCheckedChange = onHighContrastChange,
                    modifier = Modifier.testTag(HIGH_CONTRAST_SETTING_TAG),
                )
                // Android 12 and later only: older phones have no wallpaper colours to take. Not while high contrast is
                // on, which sets them aside (they can't promise 7:1).
                if (dynamicColorAvailable && !highContrast) {
                    SwitchSetting(
                        title = stringResource(R.string.settings_dynamic_color_title),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = settings.dynamicColor,
                        onCheckedChange = onDynamicColorChange,
                    )
                }
                // Mirrors the chord charts and the scale neck.
                SwitchSetting(
                    title = stringResource(R.string.settings_left_handed_title),
                    summary = stringResource(R.string.settings_left_handed_summary),
                    checked = settings.leftHanded,
                    onCheckedChange = onLeftHandedChange,
                )
            }
        }
        SettingsGroup(title = stringResource(R.string.settings_group_while_tuning)) {
            Rows {
                SwitchSetting(
                    title = stringResource(R.string.settings_keep_screen_on_title),
                    summary = stringResource(R.string.settings_keep_screen_on_summary),
                    checked = settings.keepScreenOn,
                    onCheckedChange = onKeepScreenOnChange,
                )
                SwitchSetting(
                    title = stringResource(R.string.settings_vibrate_in_tune_title),
                    summary = stringResource(R.string.settings_vibrate_in_tune_summary),
                    checked = settings.vibrateInTune,
                    onCheckedChange = onVibrateInTuneChange,
                )
            }
        }
        // The helpers for tuning without looking at the screen (2026-12-13, when While tuning had grown to eight
        // switches): named by what they do, not "Accessibility", since they help anyone who can't see the screen (a
        // dark stage, a pocket, eyes on the guitar), and as a heading of their own TalkBack reaches them in one swipe.
        SettingsGroup(title = stringResource(R.string.settings_group_without_looking)) {
            Rows {
                // Phase 99, *Settings says what a screen reader changes*: under a screen reader each row TalkBack turns
                // on says so on a line of its own, while the player hasn't set it themselves (then TalkBack isn't why).
                val byTalkBack = stringResource(R.string.settings_on_with_talkback)
                val onByItself = { choice: Boolean? -> if (screenReaderOn && choice == null) byTalkBack else null }
                // Phase 99: how the helpers work, first in the group so a TalkBack user who jumps to its heading finds
                // it. Since 2026-12-14 a short panel in the app ([HowItWorksPanel], with a button to the website's
                // Accessibility page), not straight to the website: no internet needed to hear it again.
                LinkSetting(
                    title = stringResource(R.string.settings_how_it_works_title),
                    summary = stringResource(R.string.settings_how_it_works_summary),
                    onClick = onOpenHowItWorks,
                    modifier = howItWorksModifier.testTag(HOW_IT_WORKS_TAG),
                )
                // The vibration guide (Phase 85): taps while tuning. On by itself while a screen reader is, until the
                // player sets it.
                SwitchSetting(
                    title = stringResource(R.string.settings_vibration_guide_title),
                    summary = stringResource(R.string.settings_vibration_guide_summary),
                    checked = settings.vibrationGuideOn(screenReaderOn),
                    onCheckedChange = onVibrationGuideChange,
                    note = onByItself(settings.vibrationGuide),
                )
                // The sound guide (Phase 94): the same pace and rule in sound, a switch of its own so either or both can
                // be on. Off until the player turns it on, TalkBack or not: a sound from the speaker is what blind
                // players disliked most in phone tuners. The chord's length shows only while it is on.
                SwitchSetting(
                    title = stringResource(R.string.settings_sound_guide_title),
                    summary = stringResource(R.string.settings_sound_guide_summary),
                    note = if (screenReaderOn && settings.soundGuide) stringResource(R.string.settings_sound_guide_talkback) else null,
                    checked = settings.soundGuide,
                    onCheckedChange = onSoundGuideChange,
                    modifier = Modifier.testTag(SOUND_GUIDE_SETTING_TAG),
                )
                if (settings.soundGuide) {
                    RadioGroupSetting(
                        title = stringResource(R.string.settings_in_tune_sound_title),
                        options = InTuneSoundLength.entries,
                        selected = settings.inTuneSoundLength,
                        onSelect = onInTuneSoundLengthChange,
                    ) { stringResource(inTuneSoundLengthLabel(it)) }
                }
                // Phase 98: Twangle says the reading's words itself, through the phone's text-to-speech, for players
                // without TalkBack (quiet while a screen reader is on, which says them, and its row says so: Phase 99).
                // Off until turned on; without a speech engine it says so and stays off.
                SwitchSetting(
                    title = stringResource(R.string.settings_spoken_guide_title),
                    summary = stringResource(
                        if (speechEngine) R.string.settings_spoken_guide_summary else R.string.settings_spoken_guide_no_engine,
                    ),
                    checked = settings.spokenGuide && speechEngine,
                    onCheckedChange = onSpokenGuideChange,
                    enabled = speechEngine,
                    note = if (screenReaderOn && speechEngine) stringResource(R.string.settings_spoken_guide_talkback) else null,
                )
                // The beginner's help (2.0, Phase 71), off by default: 1.1's "Show tuning help" went, as the word always
                // shows. On by itself while a screen reader is (Phase 98), when TalkBack's "In tune" counts the strings
                // done, which its line then says (Phase 99). Here, not in While tuning, since Phase 99: with the other
                // rows TalkBack turns on, and before One string at a time, which goes by its ticks.
                SwitchSetting(
                    title = stringResource(R.string.settings_string_tick_off_title),
                    summary = stringResource(
                        if (screenReaderOn) R.string.settings_string_tick_off_summary_spoken else R.string.settings_string_tick_off_summary,
                    ),
                    checked = settings.stringTickOffOn(screenReaderOn),
                    onCheckedChange = onStringTickOffChange,
                    note = onByItself(settings.stringTickOff),
                )
                // Phase 98: the tuner locks itself to the lowest string not yet ticked off and moves on once it is in
                // tune, so a slack string is never read as its neighbour; on by itself while a screen reader is.
                SwitchSetting(
                    title = stringResource(R.string.settings_string_by_string_title),
                    summary = stringResource(R.string.settings_string_by_string_summary),
                    checked = settings.stringByStringOn(screenReaderOn),
                    onCheckedChange = onStringByStringChange,
                    note = onByItself(settings.stringByString),
                )
                // Phase 98: a held string's tone again every few seconds, for tuning by ear with both hands on the
                // guitar; on by itself while a screen reader is.
                SwitchSetting(
                    title = stringResource(R.string.settings_repeat_tone_title),
                    summary = stringResource(R.string.settings_repeat_tone_summary),
                    checked = settings.repeatToneOn(screenReaderOn),
                    onCheckedChange = onRepeatToneChange,
                    note = onByItself(settings.repeatTone),
                )
            }
        }
        // Which note it is and what counts as in tune ("Pitch and notes" until Phase 75); the reference pitch last,
        // the setting most players never change.
        SettingsGroup(title = stringResource(R.string.settings_group_tuning)) {
            Rows {
                // Automatic (null) follows the app's language and shows what that gives. One row that opens the list
                // (five rows until 2026-11-05: hardly anyone changes it). Labels such as "Sharps: C, C♯, D …" set
                // their signs like the rest of the app, and TalkBack says their note names in words ("C sharp").
                val languageNotation = Notation.forLanguage(appLanguage())
                val speech = rememberNoteNameSpeech()
                val notationText: @Composable (Notation?) -> String = {
                    if (it == null) {
                        stringResource(R.string.settings_notation_automatic, notationSample(languageNotation))
                    } else {
                        stringResource(notationLabel(it))
                    }
                }
                ChoiceDialogSetting(
                    title = stringResource(R.string.settings_notation_title),
                    options = listOf(null) + Notation.entries,
                    selected = settings.notationChoice,
                    label = { musicText(notationText(it)) },
                    spoken = { notationText(it).let { text -> if (text.any(::isMusicSign)) speech.text(text) else null } },
                    onSelect = onNotationChange,
                    rowTag = NOTATION_SETTING_TAG,
                    optionTag = ::notationOptionTag,
                )
                // Precise or Relaxed is a yes or no, so a switch like the others (two choice rows, then a segmented
                // switch, until 2026-11-05). Since Phase 97 everyone has Precise (2 cents) and on means Relaxed (5);
                // until then it was the other way round, "Precise tuning".
                SwitchSetting(
                    title = stringResource(R.string.settings_relaxed_title),
                    summary = stringResource(R.string.settings_relaxed_summary),
                    checked = settings.inTunePrecision == InTunePrecision.RELAXED,
                    onCheckedChange = { onInTunePrecisionChange(if (it) InTunePrecision.RELAXED else InTunePrecision.PRECISE) },
                )
                A4Calibration(a4Hz = settings.a4Hz, onA4Change = onA4Change)
            }
        }
        // The app itself: its language and About ("App" until Phase 75).
        SettingsGroup(title = stringResource(R.string.settings_group_twangle)) {
            Rows {
                if (languages.isNotEmpty()) {
                    val names = remember(languages) { languages.associateWith(AppLanguages::nameOf) }
                    LanguageSetting(
                        languages = languages,
                        selected = appLanguage,
                        nameOf = { names.getValue(it) },
                        onSelect = onAppLanguageChange,
                    )
                }
                LinkSetting(
                    title = stringResource(R.string.about_title),
                    summary = stringResource(R.string.settings_about_link_summary, appVersion),
                    onClick = onOpenAbout,
                    modifier = Modifier.testTag(ABOUT_LINK_TAG),
                )
            }
        }
    }
}

/**
 * One group: its heading in the style's title face and main accent colour, marked as a heading so
 * TalkBack users can jump from group to group, then [content].
 */
@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = headingStyle(MaterialTheme.typography.titleLarge),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(horizontal = ROW_INSET)
                .semantics { heading() },
        )
        content()
    }
}

/** Setting rows, 16 dp apart and 16 dp in from the column's edges. */
@Composable
private fun Rows(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ROW_INSET),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

/** Space between two groups, so each heading clearly starts a new one. */
private val GROUP_GAP = 32.dp

/** Test tag of *Without looking*'s "How this works" row (Phase 99), which opens [HowItWorksPanel]. */
const val HOW_IT_WORKS_TAG = "settings_how_it_works"

/** Test tag of the sound guide's switch row. */
const val SOUND_GUIDE_SETTING_TAG = "settings_sound_guide"

private fun inTuneSoundLengthLabel(length: InTuneSoundLength): Int = when (length) {
    InTuneSoundLength.SHORT -> R.string.settings_in_tune_sound_short
    InTuneSoundLength.ONE_SECOND -> R.string.settings_in_tune_sound_one_second
    InTuneSoundLength.TWO_SECONDS -> R.string.settings_in_tune_sound_two_seconds
}

/** Test tag of the row that opens the About page (the Baseline Profile generator opens it). */
const val ABOUT_LINK_TAG = "settings_about"

/** Rows and headings keep this far from the column's edges. */
private val ROW_INSET = 16.dp

/** Wide enough for comfortable rows; on wider screens the settings stay centred at this width. */
private val CONTENT_MAX_WIDTH = 600.dp

/** How far under the fixed title the rows fade out while the page is scrolled. */
private val TITLE_FADE = 24.dp

/** The back arrow's face at the start of Settings' and About's top row, for UI tests (a resource id in the app). */
const val SETTINGS_BACK_TAG = "settingsBack"

private fun notationLabel(notation: Notation): Int = when (notation) {
    Notation.SHARPS -> R.string.settings_notation_sharps
    Notation.FLATS -> R.string.settings_notation_flats
    Notation.SOLFEGE -> R.string.settings_notation_solfege
    Notation.GERMAN -> R.string.settings_notation_german
}

/** A few names in [notation] to tell it apart, B's last: "C, C♯, D … B", "Do, Do♯, Re … Si", "C, C♯, D … H". */
@Composable
private fun notationSample(notation: Notation): String = stringResource(
    R.string.settings_notation_sample,
    notation.nameOf(PitchClass.C),
    notation.nameOf(PitchClass.C_SHARP),
    notation.nameOf(PitchClass.D),
    notation.nameOf(PitchClass.B),
)

/** Test tag of the Note names row in Settings. */
const val NOTATION_SETTING_TAG = "settings_notation"

/** Test tag of a choice in the Note names list: its notation's name, or "automatic". */
fun notationOptionTag(notation: Notation?): String = "notation:${notation?.name ?: "automatic"}"

/** Test tag of the Light or dark row in Settings. */
const val THEME_SETTING_TAG = "settings_theme"

/** Test tag of the High contrast switch in Settings. */
const val HIGH_CONTRAST_SETTING_TAG = "settings_high_contrast"

/** Test tag of a choice in the Light or dark list: its mode's name. */
fun themeOptionTag(theme: ThemeMode): String = "theme:${theme.name}"

private fun underMeterLabel(choice: UnderMeter): Int = when (choice) {
    UnderMeter.WORDS -> R.string.settings_under_meter_words
    UnderMeter.CENTS -> R.string.settings_under_meter_cents
}

private fun themeLabel(theme: ThemeMode): Int = when (theme) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun SettingsContentPreview() {
    MaterialTheme {
        SettingsContent(
            AppSettings(a4Hz = 442f),
            appVersion = "0.9.0-beta",
            onOpenAbout = {},
            onA4Change = {},
            onNotationChange = {},
            onInTunePrecisionChange = {},
            onThemeChange = {},
            onDynamicColorChange = {},
            onKeepScreenOnChange = {},
            onVibrateInTuneChange = {},
            onStringTickOffChange = {},
            onUnderMeterChange = {},
            onLensLookChange = {},
            onLeftHandedChange = {},
        )
    }
}

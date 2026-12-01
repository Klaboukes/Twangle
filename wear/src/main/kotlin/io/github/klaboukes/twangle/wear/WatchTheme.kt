package io.github.klaboukes.twangle.wear

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography

/**
 * The watch's colours: the phone's one look, Ink, dark (`StylePalettes.kt` in `:core:designsystem`;
 * Contemporary's until Phase 67) on the black stage watches use, so the watch looks made by the same hand.
 * Copied rather than shared, because the design system brings the phone's settings, fonts and
 * Material 3 along; `WatchDialTest` keeps the copies equal to the phone's.
 */
object WatchColors {
    val background = Color.Black
    val ink = Color(0xFFEEF1F5)
    val muted = Color(0xFFA8B0BC)
    val track = Color(0xFF262C35)
    val accent = Color(0xFF5FC4FF)
    val onAccent = Color(0xFF0E1116)
    val inTune = Color(0xFF3DDC84)

    /** The amber of a note far off, which the needle and the word ease from toward [inTune] ([WatchTone]). */
    val farOff = Color(0xFFFFB648)

    /** The watch's own: the metronome's speaker button while off, a step up from black (the mock-up's surface). */
    val surface = Color(0xFF1B2029)

    /** The watch's own: the page dot of the page not shown, between the track and the muted text. */
    val dotOff = Color(0xFF4A515C)

    /** The watch's own: the row picked in the tuning list, the accent faint on black (as the guide's button was while on). */
    val picked = Color(0xFF173A4E)

    /** The watch's own: a string's bead while it waits its turn, a shade off black (the mock-up's). */
    val beadWaiting = Color(0xFF151A21)

    /** The watch's own: a string's letter on its green bead once it has been in tune, nearly black (the mock-up's). */
    val onInTune = Color(0xFF06130B)
}

/**
 * Wear Material 3 in [WatchColors]: buttons in the accent, text in ink and muted, on black; every text in the phone's
 * Nunito ([WatchFont], Phase 95), so the tuning list, its settings and the metronome match the face and the phone.
 */
@Composable
fun WatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme(
            primary = WatchColors.accent,
            onPrimary = WatchColors.onAccent,
            // The tuning list's rows (Phase 95): the one picked tinted in the accent, the rest the chip's surface.
            primaryContainer = WatchColors.picked,
            onPrimaryContainer = WatchColors.ink,
            surfaceContainerLow = WatchColors.surface,
            surfaceContainer = WatchColors.surface,
            surfaceContainerHigh = WatchColors.surface,
            background = WatchColors.background,
            onBackground = WatchColors.ink,
            onSurface = WatchColors.ink,
            onSurfaceVariant = WatchColors.muted,
        ),
        typography = WatchTypography,
        content = content,
    )
}

/**
 * The phone's face, Nunito (`TwangleFont` in `:core:designsystem`'s `StyleTypography.kt`), for the tuner's note, word,
 * cents and scale (Phase 95, the Classic face), and since the settings list every other text ([WatchTheme]'s
 * typography): the same variable file, copied into `:wear` as [WatchColors] copy the colours, with its licence in the
 * assets (`WatchFontsTest` keeps the copy equal to the phone's). One [Font] for each weight the face and Wear's type
 * scale ask for. Letters it lacks come from the watch's own font, as on the phone.
 */
@OptIn(ExperimentalTextApi::class)
val WatchFont: FontFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map { weight ->
        Font(R.font.nunito, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    },
)

/** The phone's cut of Noto Sans Symbols: ♭ ♮ ♯ and the notes. */
val WatchMusicSigns: FontFamily = FontFamily(Font(R.font.music_signs))

/**
 * Wear Material 3's type scale, every style in [WatchFont]. Each of Wear's styles names the system font itself, which
 * `Typography(defaultFontFamily)` leaves alone, so each is set here. Kept after [WatchFont]: a file's top-level values
 * are made in order.
 */
internal val WatchTypography: Typography = Typography().run {
    fun TextStyle.nunito() = copy(fontFamily = WatchFont)
    fun CurvedTextStyle.nunito() = copy(fontFamily = WatchFont)
    copy(
        arcLarge = arcLarge.nunito(),
        arcMedium = arcMedium.nunito(),
        arcSmall = arcSmall.nunito(),
        displayLarge = displayLarge.nunito(),
        displayMedium = displayMedium.nunito(),
        displaySmall = displaySmall.nunito(),
        titleLarge = titleLarge.nunito(),
        titleMedium = titleMedium.nunito(),
        titleSmall = titleSmall.nunito(),
        labelLarge = labelLarge.nunito(),
        labelMedium = labelMedium.nunito(),
        labelSmall = labelSmall.nunito(),
        bodyLarge = bodyLarge.nunito(),
        bodyMedium = bodyMedium.nunito(),
        bodySmall = bodySmall.nunito(),
        bodyExtraSmall = bodyExtraSmall.nunito(),
        numeralExtraLarge = numeralExtraLarge.nunito(),
        numeralLarge = numeralLarge.nunito(),
        numeralMedium = numeralMedium.nunito(),
        numeralSmall = numeralSmall.nunito(),
        numeralExtraSmall = numeralExtraSmall.nunito(),
    )
}

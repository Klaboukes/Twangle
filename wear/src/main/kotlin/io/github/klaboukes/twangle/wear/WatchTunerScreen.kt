package io.github.klaboukes.twangle.wear

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Note
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

/**
 * The watch app: the tuner, and with [tools]' metronome on (Phase 80) the metronome a swipe left of it, two
 * pages with dots ([WatchPages]), the one shown first [opening], a later [request] moving there; with it off,
 * the tuner alone. [metronome] is only asked for once its page shows.
 */
@Composable
fun WatchApp(
    tools: WatchToolSwitches,
    tuner: @Composable () -> WatchTunerViewModel,
    metronome: @Composable () -> WatchMetronomeViewModel,
    opening: WatchPage = WatchPage.TUNER,
    request: WatchPage? = null,
    onRequestDone: () -> Unit = {},
) {
    WatchTheme {
        AppScaffold {
            WatchAppPages(
                tools = tools,
                opening = opening,
                request = request,
                onRequestDone = onRequestDone,
                tunerPage = { WatchTunerPage(tuner) },
                metronomePage = { WatchMetronomePage(metronome) },
            )
        }
    }
}

/** The pages [tools] allow: the tuner and the metronome side by side ([WatchPages]), or with the metronome off the tuner alone. */
@Composable
internal fun WatchAppPages(
    tools: WatchToolSwitches,
    opening: WatchPage,
    request: WatchPage?,
    onRequestDone: () -> Unit,
    tunerPage: @Composable () -> Unit,
    metronomePage: @Composable () -> Unit,
) {
    if (tools.metronome) {
        WatchPages(opening, request, onRequestDone, tuner = tunerPage, metronome = metronomePage)
    } else {
        tunerPage()
        // A request for the metronome has nowhere to go: the tuner it is.
        LaunchedEffect(request) { if (request != null) onRequestDone() }
    }
}

/**
 * The tuner's page: the microphone permission first, then the tuner. [tuner] is only asked for (and so
 * the microphone only opened) once the permission is granted, and its state is only collected while this
 * page shows. While the tuner is shown, the watch's screen state goes to the view model, which lets go of
 * the mic when the screen goes off, the screen is held on while the tuner hears playing, and the wrist
 * feels a tap as a note comes in tune.
 */
@Composable
fun WatchTunerPage(tuner: @Composable () -> WatchTunerViewModel) {
    val permission = rememberWatchMicPermission()
    if (permission.granted) {
        val viewModel = tuner()
        val awake = rememberWatchScreenAwake(viewModel.state)
        ScreenOnEffect { on ->
            viewModel.setScreenOn(on)
            if (on) awake.touched()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.shown() }
        // The vibration guide plays only while this page shows (the microphone outlives it by 5 s).
        ReportShown(viewModel::setShown)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val guideOn by viewModel.guideOn.collectAsStateWithLifecycle()
        // One soft tap on the wrist as the note comes in tune, as the face turns green; with the vibration
        // guide on, its long buzz says so instead (never both).
        WatchInTuneTapEffect(state, guideOn = guideOn)
        // The scale runs along the edge, where the time would be, so the tuner leaves it out.
        ScreenScaffold(timeText = {}) {
            WatchTuner(state, onRetry = viewModel::retry, guideOn = guideOn, onGuide = viewModel::setVibrationGuide)
        }
    } else {
        ScreenScaffold {
            Message(
                text = stringResource(R.string.wear_mic_needed),
                action = stringResource(if (permission.needsSettings) R.string.wear_open_settings else R.string.wear_allow_mic),
                onAction = permission.onAction,
            )
        }
    }
}

/**
 * The tuner (2.0, Phase 75; since Phase 95 the Classic face of docs/design/watch-classic-preview.html, face A): the top
 * half of the phone's tuner and nothing else. The phone's Classic meter wrapped round the bezel ([ClassicFace]): a
 * scale from −50 to +50 cents over ±125° either side of 12 o'clock, stretched so the cents near the note take more
 * room, numbered every 10, ♭ and ♯ beyond its ends, the in-tune bar and the note's mark at the top, and a slim needle
 * sweeping over it, its hub hidden behind the note. The note large in the middle (the octave small beside it) and
 * under it the phone's word, "Tighten", "Loosen" or "In tune" ([WatchWord]), with the cents small under it
 * ([WatchCents]), all in the phone's Nunito ([WatchFont]). The needle and the word take the phone's tone
 * ([WatchTone]): amber far off, easing toward green as the note nears, green in tune; in tune the bar and mark turn
 * green and the whole screen takes a soft green wash with a glow at the top, easing in and out (and the wrist feels a
 * tap, [WatchInTuneTapEffect]). While nothing is heard "Play a note" stands in the word's place, in the muted colour,
 * and the note and needle fade out. A failure shows a message instead, which TalkBack says as it comes (a polite live
 * region). Stateless but for the pacing of what TalkBack says and the word held near the note.
 *
 * For TalkBack the dial is one polite live region under the rest that says the reading in words, what to do first,
 * "Tighten, A sharp 2, 12 cents flat", "In tune, E 2" or "Play a note" ([spokenWatchReading]), paced as on the phone by [speech]
 * ([WatchPacedSpeech]); the texts on screen are hidden from it.
 *
 * The tuner's one setting sits small at the bottom, in the scale's opening: the vibration guide's switch (Phase 85,
 * [guideOn], flipped through [onGuide]), a round button with a vibrating watch in it, lit in the accent while on, as the
 * metronome's speaker. TalkBack hears it as the switch "Vibration guide", on or off.
 */
@Composable
fun WatchTuner(
    state: WatchTunerState,
    onRetry: () -> Unit,
    speech: WatchPacedSpeech = rememberWatchPacedSpeech(),
    guideOn: Boolean = false,
    onGuide: (Boolean) -> Unit = {},
) {
    if (state is WatchTunerState.Failed) {
        Message(
            text = stringResource(
                when (state.error) {
                    WatchTunerError.PERMISSION_MISSING -> R.string.wear_mic_needed
                    WatchTunerError.MICROPHONE_BUSY -> R.string.wear_mic_busy
                    WatchTunerError.MICROPHONE_UNAVAILABLE -> R.string.wear_mic_unavailable
                },
            ),
            action = stringResource(R.string.wear_try_again),
            onAction = onRetry,
            live = true,
        )
        return
    }
    val detected = state as? WatchTunerState.Detected
    val held = remember { HeldWatchWord() }
    // Once per reading: the word near the note keeps the direction it had.
    val word = remember(detected) { held.next(detected) }
    val playNote = stringResource(R.string.wear_play_note)
    val spoken = watchPacedSpeech(
        text = if (detected != null) spokenWatchReading(detected, word) else playNote,
        key = detected?.let { watchReadingKey(it, word) },
        speech = speech,
    )
    val glow by animateFloatAsState(
        targetValue = if (detected?.inTune == true) 1f else 0f,
        animationSpec = tween(WatchDial.GLOW_MILLIS, easing = FastOutSlowInEasing),
        label = "inTuneGlow",
    )
    val presence by animateFloatAsState(
        targetValue = if (detected != null) 1f else 0f,
        animationSpec = tween(WatchDial.FADE_MILLIS),
        label = "presence",
    )
    // Without a note the needle stays where it was while it fades, and the tone with it.
    val lastCents = remember { LastCents() }
    val needleCents by animateFloatAsState(
        targetValue = lastCents.of(detected),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "needleCents",
    )
    // Read while drawing, so the needle gliding redraws without recomposing.
    val share = { WatchTone.share(needleCents, glow) }
    val tone = ColorProducer { WatchTone.colour(share()) }
    val locale = LocalConfiguration.current.locales[0]

    BoxWithConstraints(Modifier.fillMaxSize().testTag(WatchDial.TAG), contentAlignment = Alignment.Center) {
        val dial = min(maxWidth, maxHeight)
        val density = LocalDensity.current
        // Sized to the screen, not the font setting: the note is already as large as the dial allows.
        fun Dp.fixedSp() = with(density) { toSp() }
        // TalkBack hears the reading from this layer only. It lies under the dial, not around it, so
        // nothing changing inside can make TalkBack read it again early (as on the phone).
        Box(
            Modifier
                .fillMaxSize()
                .testTag(WatchDial.SPOKEN_TAG)
                .semantics {
                    contentDescription = spoken
                    // Not for "Play a note" said again after a pluck dies away (WatchPacedSpeech.announced).
                    if (speech.announced) liveRegion = LiveRegionMode.Polite
                },
        )
        ClassicFace(
            cents = { needleCents },
            presence = { presence },
            glow = { glow },
            share = share,
            tone = tone,
            locale = locale,
        )
        AnimatedContent(
            targetState = detected,
            contentKey = { it != null },
            transitionSpec = { fadeIn(tween(WatchDial.FADE_MILLIS)) togetherWith fadeOut(tween(WatchDial.FADE_MILLIS)) },
            modifier = Modifier.absoluteOffset(y = dial * WatchDial.NOTE_Y),
            label = "note",
        ) { shown ->
            if (shown != null) NoteName(shown.note, dial) else Box(Modifier)
        }
        val wordText = when {
            detected == null -> playNote
            word == WatchWord.TIGHTEN -> stringResource(R.string.wear_word_tighten)
            word == WatchWord.LOOSEN -> stringResource(R.string.wear_word_loosen)
            word == WatchWord.IN_TUNE -> inTuneWord()
            else -> ""
        }
        val quiet = detected == null
        BasicText(
            text = wordText,
            style = TextStyle(
                fontFamily = WatchFont,
                fontSize = (dial * if (quiet) WatchDial.QUIET_SIZE else WatchDial.WORD_SIZE).fixedSp(),
                fontWeight = if (quiet) FontWeight.Bold else FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
            color = if (quiet) ColorProducer { WatchColors.muted } else tone,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(
                minFontSize = (dial * WatchDial.WORD_MIN_SIZE).fixedSp(),
                maxFontSize = (dial * if (quiet) WatchDial.QUIET_SIZE else WatchDial.WORD_SIZE).fixedSp(),
                stepSize = 1.sp,
            ),
            modifier = Modifier
                .absoluteOffset(y = dial * WatchDial.WORD_Y)
                .width(dial * WatchDial.WORD_WIDTH)
                .testTag(WatchDial.WORD_TAG)
                .semantics { hideFromAccessibility() },
        )
        if (detected != null) {
            WatchCents(
                detected,
                style = TextStyle(
                    color = WatchColors.muted,
                    fontFamily = WatchFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (dial * WatchDial.CENTS_SIZE).fixedSp(),
                ),
                modifier = Modifier
                    .absoluteOffset(y = dial * WatchDial.CENTS_Y)
                    .semantics { hideFromAccessibility() },
            )
        }
        GuideSwitch(guideOn, onGuide, dial)
    }
}

/**
 * The vibration guide's switch, small in the scale's opening under the cents: its touch area wider and taller than the
 * circle drawn, reaching down to the screen's edge, clear of the cents above it.
 */
@Composable
private fun GuideSwitch(on: Boolean, onGuide: (Boolean) -> Unit, dial: Dp) {
    val label = stringResource(R.string.wear_vibration_guide)
    Box(
        Modifier
            .absoluteOffset(y = dial * WatchDial.GUIDE_Y)
            .size(width = dial * WatchDial.GUIDE_TOUCH_WIDTH, height = dial * WatchDial.GUIDE_TOUCH_HEIGHT)
            .testTag(WatchDial.GUIDE_TAG)
            .toggleable(value = on, role = Role.Switch, onValueChange = onGuide)
            .semantics { contentDescription = label },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawGuideSwitch(on, dial.toPx()) }
    }
}

/**
 * The guide switch's circle and sign, centred in this box at the top of its touch area, sized to the [dial]: a small
 * watch (a rounded body with a strap stub above and below), with two short lines either side while on, as it buzzes;
 * off, the watch alone in the muted colour on a plain circle (the metronome speaker's way).
 */
private fun DrawScope.drawGuideSwitch(on: Boolean, dial: Float) {
    val r = dial * WatchDial.GUIDE_RADIUS
    val c = Offset(center.x, r + dial * WatchDial.GUIDE_TOP)
    if (on) {
        drawCircle(WatchColors.accent.copy(alpha = WatchDial.GUIDE_ON_FILL), r, c)
        drawCircle(WatchColors.accent, r, c, style = Stroke(dial * WatchDial.GUIDE_RING))
    } else {
        drawCircle(WatchColors.surface, r, c)
    }
    val colour = if (on) WatchColors.accent else WatchColors.muted
    val u = dial * WatchDial.GUIDE_ICON
    // The strap, then the body over it.
    drawRoundRect(colour, topLeft = Offset(c.x - u * 0.3f, c.y - u), size = Size(u * 0.6f, u * 2f), cornerRadius = CornerRadius(u * 0.15f))
    drawRoundRect(colour, topLeft = Offset(c.x - u * 0.5f, c.y - u * 0.6f), size = Size(u, u * 1.2f), cornerRadius = CornerRadius(u * 0.3f))
    if (on) {
        val line = u * 0.16f
        for (side in floatArrayOf(-1f, 1f)) {
            for (step in floatArrayOf(0.8f, 1.15f)) {
                val x = c.x + side * u * step
                drawLine(colour, Offset(x, c.y - u * 0.35f), Offset(x, c.y + u * 0.35f), line, StrokeCap.Round)
            }
        }
    }
}

/** Tells [setShown] whether the tuner's page shows: true once started, false when stopped or gone from the composition. */
@Composable
private fun ReportShown(setShown: (Boolean) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentSetShown by rememberUpdatedState(setShown)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> currentSetShown(true)
                Lifecycle.Event.ON_STOP -> currentSetShown(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            currentSetShown(false)
        }
    }
}

/** The cents of the last note heard, so the needle stays where it was while it fades. Not state: nothing redraws for it. */
private class LastCents {
    private var cents = 0f

    fun of(reading: WatchTunerState.Detected?): Float {
        if (reading != null) cents = reading.cents.toFloat()
        return cents
    }
}

/** "In tune" as the word: TalkBack's words for it (`wear_in_tune`, "in tune", "zuiver"), with a capital since it stands alone, as on the phone. */
@Composable
internal fun inTuneWord(): String {
    val word = stringResource(R.string.wear_in_tune)
    val locale = LocalConfiguration.current.locales[0]
    return remember(word, locale) { capitalised(word, locale) }
}

/** [text] with its first letter as a capital in [locale] ("akortlu" → "Akortlu"); scripts without capitals stay as they are. */
internal fun capitalised(text: String, locale: Locale): String = text.replaceFirstChar { it.titlecase(locale) }

/** The note (letter large, octave small beside it), sized to the [dial]. Hidden from TalkBack, which hears the spoken layer. */
@Composable
private fun NoteName(note: Note, dial: Dp) {
    val density = LocalDensity.current
    fun Dp.fixedSp() = with(density) { toSp() }
    val locale = LocalConfiguration.current.locales[0]
    // Written as players of the watch's language usually write notes (Do Re Mi in French, H in
    // German); the watch has no notation setting.
    val name = WatchNoteName.letter(note, Notation.forLanguage(locale.language))
    // A note name reads "A4" in every language, so the octave stays right of the letter in
    // right-to-left languages too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.semantics(mergeDescendants = true) { hideFromAccessibility() }) {
            Text(
                noteNameText(name),
                modifier = Modifier.alignByBaseline(),
                color = WatchColors.ink,
                style = TextStyle(
                    fontFamily = WatchFont,
                    fontSize = (dial * WatchDial.NOTE_SIZE * WatchNoteName.sizeFor(name)).fixedSp(),
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = WatchDial.NOTE_TRACKING.em,
                ),
            )
            Text(
                WatchNoteName.octave(note),
                modifier = Modifier.alignByBaseline(),
                color = WatchColors.muted,
                style = TextStyle(fontFamily = WatchFont, fontSize = (dial * WatchDial.OCTAVE_SIZE).fixedSp(), fontWeight = FontWeight.Bold),
            )
        }
    }
}

/**
 * A note name with its ♯ set as on the phone (`musicText` in `:core:designsystem`): from the same
 * cut of Noto Sans Symbols, smaller than the letter and raised, so "C♯" reads as one name.
 */
private fun noteNameText(name: String): AnnotatedString = buildAnnotatedString {
    for (c in name) {
        if (c == '♯') {
            withStyle(RaisedSharp) { append(c) }
        } else {
            append(c)
        }
    }
}

private val RaisedSharp = SpanStyle(
    fontFamily = WatchMusicSigns,
    fontSize = 0.7f.em,
    baselineShift = BaselineShift(0.5f),
    letterSpacing = 0.sp,
)

/** The dial's proportions (as fractions of the screen's smaller side; places from its middle) and timings. */
object WatchDial {
    const val TAG = "watchDial"

    /** The layer that speaks the reading to TalkBack (a polite live region). */
    const val SPOKEN_TAG = "watchSpoken"

    /** The word under the note, or "Play a note" in its place. */
    const val WORD_TAG = "watchWord"

    /**
     * The scale runs ±50 cents over ±[SPAN]° either side of 12 o'clock, open at the bottom (face A of
     * docs/design/watch-classic-preview.html), stretched as the mock-up's so the cents near the note take more room.
     */
    const val MAX_CENTS = 50f
    const val SPAN = 125f

    /** How the scale is stretched: [needleDegrees] goes as (cents / 50) to this power. */
    const val STRETCH_POWER = 0.8f

    /** The rim: 93 % of the way out from the middle (a radius of 46.5 % of the screen), a thin line, the phone's arc colour. */
    const val RIM = 0.465f
    const val RIM_WIDTH = 0.005f
    const val RIM_TOWARDS_MUTED = 0.3f

    /**
     * The ticks, starting just inside the rim, as the phone's Classic draws them: the tens long and in ink, the fives
     * shorter and fainter, the fine ones every 2 cents near the note shortest and faintest.
     */
    const val TICK_IN = 0.003f
    const val TEN_TICK = 0.05f
    const val TEN_TICK_WIDTH = 0.009f
    const val FIVE_TICK = 0.03f
    const val FIVE_TICK_WIDTH = 0.0065f
    const val FIVE_TICK_INK = 0.72f
    const val FINE_TICK = 0.0175f
    const val FINE_TICK_WIDTH = 0.0045f
    const val FINE_TICK_INK = 0.5f

    /** Fine ticks every 2 cents up to this far from the note, then every 5. */
    const val FINE_TICKS_CENTS = 10

    /**
     * The numbers 10 to 50, extra bold, centred 35.5 % out from the middle (the mock-up's 0.71 R); 5.6 % of the
     * screen, larger than the mock-up's 4.2 %, so they read on a small watch (about 11 dp on the Galaxy Watch 5).
     */
    const val NUMBER_RADIUS = 0.355f
    const val NUMBER_SIZE = 0.056f
    const val NUMBER_INK = 0.92f

    /** The in-tune bar over the rim at the top, as wide as the in-tune window: muted until in tune, then green. */
    const val BAR_WIDTH = 0.018f
    const val BAR_OUT = 0.004f
    const val BAR_ALPHA = 0.55f

    /** The note's mark through the bar, longer than the tens, in the bar's colour. */
    const val MARK_OUT = 0.012f
    const val MARK_IN = 0.065f
    const val MARK_WIDTH = 0.012f

    /** ♭ and ♯ beyond the scale's ends, 137° either side of 12 o'clock, 43 % out from the middle (the music font's ♭ is slight). */
    const val SIGN_SIZE = 0.07f
    const val SIGN_RADIUS = 0.43f
    const val SIGN_DEGREES = 137f

    /**
     * The needle, as fractions of the screen's radius: from 54 % out (its hub, hidden behind the note's edge) nearly
     * to the edge, slim and round-ended, with a faint line on from the middle; a soft light where it crosses the rim.
     */
    const val NEEDLE_FROM = 0.54f
    const val NEEDLE_TO = 0.985f
    const val NEEDLE_WIDTH = 0.014f
    const val NEEDLE_FAINT_TO = 0.52f
    const val NEEDLE_FAINT_WIDTH = 0.008f
    const val NEEDLE_FAINT_ALPHA = 0.16f
    const val NEEDLE_GLOW = 0.10f
    const val NEEDLE_GLOW_ALPHA = 0.25f

    /** The needle's hub, a ring at its inner end (its outer and hole radii). */
    const val HUB = 0.016f
    const val HUB_HOLE = 0.006f

    /** In tune, the whole screen washed green, and a glow at the top, at the phone's in-tune glow in the dark. */
    const val WASH_ALPHA = 0.10f
    const val TOP_GLOW = 0.45f
    const val TOP_GLOW_Y = 0.12f
    const val TOP_GLOW_ALPHA = 0.32f

    /**
     * The note: 30 % of the screen in Nunito, extra bold and set close, its letters about the middle, inside the
     * scale's numbers (the mock-up's 27 %, a little larger to read at arm's length); the octave beside it, bold.
     */
    const val NOTE_SIZE = 0.30f
    const val NOTE_TRACKING = -0.03f
    const val OCTAVE_SIZE = 0.12f
    const val NOTE_Y = 0f

    /** The word (extra bold, 7.8 % of the screen; "Play a note" smaller and bold), set smaller where it doesn't fit its width inside the numbers. */
    const val WORD_SIZE = 0.078f
    const val QUIET_SIZE = 0.062f
    const val WORD_MIN_SIZE = 0.04f
    const val WORD_WIDTH = 0.5f
    const val WORD_Y = 0.20f

    /** The cents under the word, semi-bold. */
    const val CENTS_SIZE = 0.052f
    const val CENTS_Y = 0.29f

    /** The vibration guide's switch (Phase 85), in the scale's opening under the cents. */
    const val GUIDE_TAG = "watchGuide"

    /** Its touch area: from 34.5 % below the middle nearly to the screen's edge, 26 % wide. */
    const val GUIDE_Y = 0.42f
    const val GUIDE_TOUCH_WIDTH = 0.26f
    const val GUIDE_TOUCH_HEIGHT = 0.15f

    /** The circle drawn at the top of it (smaller than the metronome's speaker), its ring while on, and the sign's size. */
    const val GUIDE_RADIUS = 0.045f
    const val GUIDE_TOP = 0f
    const val GUIDE_RING = 0.008f
    const val GUIDE_ON_FILL = 0.18f
    const val GUIDE_ICON = 0.025f

    /** The in-tune green eases in and out over this long: calm, never a flash. */
    const val GLOW_MILLIS = 700
    const val FADE_MILLIS = 400

    /**
     * Where [cents] sits on the scale, in degrees clockwise from 12 o'clock: sign(c) · [SPAN] · (|c| / 50) ^ 0.8,
     * the mock-up's stretch (the phone's Classic is plain; its other looks stretch the middle too), so a cent near
     * the note turns the needle further than one near the ends, where only the direction matters. Held at the ends
     * past ±50 cents.
     */
    fun needleDegrees(cents: Float): Float {
        if (cents.isNaN()) return 0f
        val share = (abs(cents) / MAX_CENTS).coerceAtMost(1f)
        return sign(cents) * SPAN * share.pow(STRETCH_POWER)
    }

    /**
     * The scale's mark at a whole [cents], or null: none at 0 (the note's mark is there) or past ±50; every 2 cents
     * within [FINE_TICKS_CENTS] of the note, every 5 beyond, the tens numbered.
     */
    fun tickAt(cents: Int): WatchTick? = when {
        cents == 0 || abs(cents) > MAX_CENTS -> null
        cents % 10 == 0 -> WatchTick.TEN
        cents % 5 == 0 -> WatchTick.FIVE
        abs(cents) < FINE_TICKS_CENTS && cents % 2 == 0 -> WatchTick.FINE
        else -> null
    }
}

/**
 * A short text centred on the round screen, with an optional button under it. A [live] text is a
 * polite live region, so TalkBack says it as it comes (the microphone lost while tuning).
 */
@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}, live: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text,
                modifier = if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (action != null) {
                Button(onClick = onAction) { Text(action) }
            }
        }
    }
}

/** How the watch writes a note: its name in a notation (A♯, La♯, H), the octave apart. */
object WatchNoteName {
    fun letter(note: Note, notation: Notation = Notation.DEFAULT): String = notation.nameOf(note.pitchClass)

    /**
     * How large [name] is drawn, as a share of the full note size: a one-letter name in full, a
     * solfège syllable smaller, so "Sol♯4" fits inside the numbers as well as "G♯4" does.
     */
    fun sizeFor(name: String): Float = when (name.count { it != '♯' && it != '♭' }) {
        1 -> 1f
        2 -> 0.8f
        else -> 0.65f
    }

    fun octave(note: Note): String = note.octave.toString()
}

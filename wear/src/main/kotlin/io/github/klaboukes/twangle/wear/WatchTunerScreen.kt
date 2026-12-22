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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import java.util.Locale
import kotlin.math.abs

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
        val picked by viewModel.pickedTuning.collectAsStateWithLifecycle()
        val tuned by viewModel.tunedStrings.collectAsStateWithLifecycle()
        val a4Hz by viewModel.a4Hz.collectAsStateWithLifecycle()
        // One soft tap on the wrist as the note comes in tune, as the face turns green; with the vibration
        // guide on, its long buzz says so instead (never both).
        WatchInTuneTapEffect(state, guideOn = guideOn)
        // The scale runs along the edge, where the time would be, so the tuner leaves it out.
        ScreenScaffold(timeText = {}) {
            // Black for the few frames until the kept tuning is read, so the bar never shows Any note first.
            val known = picked
            if (known != null) WatchTuner(
                state,
                onRetry = viewModel::retry,
                guideOn = guideOn,
                onGuide = viewModel::setVibrationGuide,
                tuning = known.tuning,
                tunedStrings = tuned,
                onPickTuning = viewModel::pickTuning,
                a4Hz = a4Hz,
                onStepA4 = viewModel::stepA4,
                guideOffered = viewModel.guideOffered,
            )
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
 * scale from −50 to +50 cents over ±125° either side of 12 o'clock, even, numbered every 10 up to 40 with ♭ and ♯ at
 * its ends where the 50s would be, the in-tune bar and the note's mark at the top, and a slim needle sweeping over it,
 * its hub hidden behind the note. The note large in the middle (the octave small beside it) and under it the phone's
 * word, "Tighten", "Loosen" or "In tune" ([WatchWord]), in the phone's Nunito ([WatchFont]); no cents line since
 * 2026-12-02: the needle on the numbered scale says how far, and TalkBack still hears them. The needle and the word
 * take the phone's tone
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
 * What the watch tunes (Phase 95) is one bar under the word, in the scale's opening ([TuningBar], since 2026-12-02; a
 * small chip and a row of beads at the edge until then): with a [tuning] picked it holds the strings' letters, the one
 * being played lit and each of [tunedStrings] green with a small tick under it, else "Any note"; a tap on it opens the list of the phone's
 * instruments and tunings ([TuningList]), [onPickTuning] taking the pick. With a tuning the note and the word belong
 * to the string played, written in the tuning's spelling (E♭ in Half step down), and "Play a string" stands in for
 * "Play a note", as on the phone. TalkBack hears the bar as a button ("Guitar, Drop D") whose state is the strings in
 * one line, "Strings: E 2 tuned, A 2, …". The list ends with a small settings part: the pitch of A ([a4Hz], stepped
 * through [onStepA4]) and the vibration guide's switch (Phase 85, [guideOn], flipped through [onGuide]; only while
 * [guideOffered], on a watch that can vibrate).
 */
@Composable
fun WatchTuner(
    state: WatchTunerState,
    onRetry: () -> Unit,
    speech: WatchPacedSpeech = rememberWatchPacedSpeech(),
    guideOn: Boolean = false,
    onGuide: (Boolean) -> Unit = {},
    tuning: Tuning? = null,
    tunedStrings: Set<Int> = emptySet(),
    onPickTuning: (Tuning?) -> Unit = {},
    a4Hz: Float = NoteMapper.DEFAULT_A4_HZ,
    onStepA4: (Int) -> Unit = {},
    guideOffered: Boolean = true,
) {
    // With a tuning picked the reading is of a string, as on the phone: "Play a string" while none is heard.
    val playNote = stringResource(if (tuning != null) R.string.wear_play_string else R.string.wear_play_note)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { speech.restate(playNote) }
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
    // A string is written as its tuning writes it (E♭ in Half step down); any other note in sharps.
    val spelling = tuning.takeIf { detected?.string != null }
    val spoken = watchPacedSpeech(
        text = if (detected != null) spokenWatchReading(detected, word, spelling) else playNote,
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
                    // Not for the first text, which TalkBack's focus says as the page appears (WatchPacedSpeech.announced).
                    if (speech.announced) liveRegion = LiveRegionMode.Polite
                },
        )
        ClassicFace(
            cents = { needleCents },
            presence = { presence },
            glow = { glow },
            depth = { edge -> WatchTone.depth(needleCents, edge) },
            share = share,
            tone = tone,
            locale = locale,
        )
        AnimatedContent(
            targetState = detected,
            contentKey = { it != null },
            // No size animation: with one, another note's box grew to its width with a spring, clipping the letters and
            // sliding them sideways (the owner's check, 2026-12-02). Centred, so the note's fade in and out stays put.
            transitionSpec = { fadeIn(tween(WatchDial.FADE_MILLIS)) togetherWith fadeOut(tween(WatchDial.FADE_MILLIS)) using null },
            contentAlignment = Alignment.Center,
            modifier = Modifier.absoluteOffset(y = dial * WatchDial.NOTE_Y),
            label = "note",
        ) { shown ->
            if (shown != null) NoteName(shown.note, dial, tuning.takeIf { shown.string != null }) else Box(Modifier)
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
        val notation = Notation.forLanguage(locale.language)
        val labels = remember(tuning, notation) { tuning?.let { WatchTunings.stringNames(it, notation).map(::noteNameText) }.orEmpty() }
        var listOpen by rememberSaveable { mutableStateOf(false) }
        TuningBar(
            tuning = tuning,
            labels = labels,
            playing = detected?.string,
            tuned = tunedStrings,
            spokenStrings = tuning?.let { spokenStrings(it, notation, tunedStrings) },
            dial = dial,
            onOpen = { listOpen = true },
        )
        TuningList(
            open = listOpen,
            tuning = tuning,
            guideOn = guideOn,
            onPick = { picked ->
                onPickTuning(picked)
                listOpen = false
            },
            onGuide = onGuide,
            onClose = { listOpen = false },
            a4Hz = a4Hz,
            onStepA4 = onStepA4,
            guideOffered = guideOffered,
        )
    }
}

/**
 * The strings' words for TalkBack, which can't see the bar's letters: one line, "Strings: E 2 tuned, A 2, D 3, G 3, B 3,
 * E 4", each string as the phone says it, the ones in [tuned] marked.
 */
@Composable
private fun spokenStrings(tuning: Tuning, notation: Notation, tuned: Set<Int>): String {
    val names = rememberWatchNoteNameSpeech()
    val tunedPattern = stringResource(R.string.wear_spoken_string_tuned)
    val line = tuning.strings.withIndex().joinToString(", ") { (i, note) ->
        val said = "${names.name(notation.nameIn(tuning, note.pitchClass))} ${note.octave}"
        if (i in tuned) tunedPattern.format(said) else said
    }
    return stringResource(R.string.wear_spoken_strings, line)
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

/**
 * The note (letter large, octave small beside it), sized to the [dial]; a string of [tuning] in its spelling. Hidden
 * from TalkBack, which hears the spoken layer.
 */
@Composable
private fun NoteName(note: Note, dial: Dp, tuning: Tuning?) {
    val density = LocalDensity.current
    fun Dp.fixedSp() = with(density) { toSp() }
    val locale = LocalConfiguration.current.locales[0]
    // Written as players of the watch's language usually write notes (Do Re Mi in French, H in
    // German); the watch has no notation setting.
    val name = WatchNoteName.letter(note, Notation.forLanguage(locale.language), tuning)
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
 * A note name with its ♯ or ♭ set as on the phone (`musicText` in `:core:designsystem`): from the same
 * cut of Noto Sans Symbols, smaller than the letter and raised, so "C♯" reads as one name; the ♭, a shorter
 * glyph, a little larger and lifted less, as the phone sets it.
 */
internal fun noteNameText(name: String): AnnotatedString = buildAnnotatedString {
    for (c in name) {
        when (c) {
            '♯' -> withStyle(RaisedSharp) { append(c) }
            '♭' -> withStyle(RaisedFlat) { append(c) }
            else -> append(c)
        }
    }
}

private val RaisedSharp = SpanStyle(
    fontFamily = WatchMusicSigns,
    fontSize = 0.7f.em,
    baselineShift = BaselineShift(0.5f),
    letterSpacing = 0.sp,
)

/** The phone's ♭ is 1.28 times its ♯ (`RAISED_FLAT_SIZE` against `RAISED_SIGN_SIZE`) and lifted about half as much. */
private val RaisedFlat = SpanStyle(
    fontFamily = WatchMusicSigns,
    fontSize = 0.9f.em,
    baselineShift = BaselineShift(0.27f),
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
     * docs/design/watch-classic-preview.html), evenly: 2.5° a cent, as the phone's Classic.
     */
    const val MAX_CENTS = 50f
    const val SPAN = 125f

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
     * The numbers 10 to 40, extra bold, centred 35.5 % out from the middle (the mock-up's 0.71 R); 5.6 % of the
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

    /**
     * ♭ and ♯ at the scale's ends, in the 50s' places (since 2026-12-02; until then beyond the ends at ±137°, beside
     * the chip): 36 % out from the middle, larger than the numbers, the ♭ [SIGN_FLAT_SCALE] times the ♯ since the
     * music font's ♭ is slight (the phone sets its ♭ 1.28 times its ♯).
     */
    const val SIGN_SIZE = 0.085f
    const val SIGN_FLAT_SCALE = 1.25f
    const val SIGN_RADIUS = 0.36f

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

    /**
     * The word (extra bold, 8.5 % of the screen; "Play a note" smaller and bold), set smaller where it doesn't fit its
     * width inside the numbers. Until 2026-12-02 7.8 % and a little higher, with the cents small under it.
     */
    const val WORD_SIZE = 0.085f
    const val QUIET_SIZE = 0.062f
    const val WORD_MIN_SIZE = 0.04f
    const val WORD_WIDTH = 0.5f
    const val WORD_Y = 0.215f

    /**
     * A message's text and button: between these margins, so a round screen of any size holds them whole (at 17 % from
     * the top, under the time, it is 75 % wide; the button's round ends clear its bottom).
     */
    const val MESSAGE_TAG = "watchMessage"
    const val MESSAGE_ACTION_TAG = "watchMessageAction"
    const val MESSAGE_SIDE = 0.15f
    const val MESSAGE_TOP = 0.17f
    const val MESSAGE_BOTTOM = 0.13f
    const val MESSAGE_GAP = 0.04f

    /** The smallest its words may be set, as a share of their size at the watch's usual font setting. */
    const val MESSAGE_SMALLEST = 0.55f

    /** The in-tune green eases in and out over this long: calm, never a flash. */
    const val GLOW_MILLIS = 700
    const val FADE_MILLIS = 400

    /**
     * Where [cents] sits on the scale, in degrees clockwise from 12 o'clock: [SPAN] · c / 50, even as the phone's
     * Classic, held at the ends past ±50 cents. Until 2026-12-02 the mock-up's stretch, (|c| / 50)^0.8, turned the
     * needle 5 to 10° for a cent near the note, so a string's usual wobble of a cent or two showed large; evenly a cent
     * is 2.5°, a little less than the dot's 2.7° before Phase 95.
     */
    fun needleDegrees(cents: Float): Float {
        if (cents.isNaN()) return 0f
        return cents.coerceIn(-MAX_CENTS, MAX_CENTS) / MAX_CENTS * SPAN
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

    /** Whether the scale's ten at a whole [cents] is numbered: 10 to 40 either way; the 50s are ♭ and ♯. */
    fun numbered(cents: Int): Boolean = tickAt(cents) == WatchTick.TEN && abs(cents) < MAX_CENTS

    /** The bar that says what the watch tunes and opens the list (2026-12-02; the chip of Phase 95 until then). */
    const val PICKER_TAG = "watchTuningPicker"

    /**
     * The bar drawn: its middle [PICKER_Y] below the screen's middle, [PICKER_WIDTH] wide and [PICKER_HEIGHT] tall with
     * round ends, under the word and clear of the page dots, the same whatever it holds. Its touch area is larger: its
     * middle [PICKER_TOUCH_Y] down, from just above the bar nearly to the screen's edge, and never under [MIN_TOUCH]
     * tall: on a small watch it reaches up behind the word instead.
     */
    const val PICKER_Y = 0.345f
    const val PICKER_WIDTH = 0.54f
    const val PICKER_HEIGHT = 0.105f
    const val PICKER_TOUCH_Y = 0.375f
    const val PICKER_TOUCH_WIDTH = 0.58f
    const val PICKER_TOUCH_HEIGHT = 0.19f

    /**
     * Inside the bar: the letters start [PICKER_PADDING] in from its left end; the ▾ ([PICKER_ARROW] wide) has its
     * middle [PICKER_ARROW_IN] from the right end, [PICKER_ARROW_GAP] clear of the letters. Each string has a slot of
     * [pickerSlot]; the letters are extra bold, [PICKER_TEXT] of the screen (about 13 dp on the Galaxy Watch 5, twice
     * the beads' letters), all set smaller together when the widest needs more than [PICKER_FILL] of its slot (the
     * 8-string, Do Re Mi), each slot then as wide as its own name asks and the names [PICKER_FILL_NAMES] of the room
     * together, so "Sol" doesn't make "Si" small ([letterRow]). The string played stands on a lit patch [PICKER_LIT] of the bar's height, tinted
     * green ([PICKER_LIT_GREEN]) once it is tuned. A tuned string also has a small tick under its letter, so it isn't told
     * by green alone: [PICKER_TICK] wide, its middle [PICKER_TICK_Y] under the bar's.
     */
    const val PICKER_PADDING = 0.035f
    const val PICKER_ARROW = 0.032f
    const val PICKER_ARROW_IN = 0.05f
    const val PICKER_ARROW_GAP = 0.02f
    const val PICKER_TEXT = 0.066f
    const val PICKER_FILL = 0.92f
    const val PICKER_SLOT_MAX = 0.085f
    const val PICKER_LIT = 0.8f
    const val PICKER_LIT_GREEN = 0.22f
    const val PICKER_FILL_NAMES = 0.86f
    const val PICKER_TICK = 0.024f
    const val PICKER_TICK_HEIGHT = 0.015f
    const val PICKER_TICK_LINE = 0.0075f
    const val PICKER_TICK_Y = 0.0335f

    /** The room the letters have between the bar's left padding and the ▾. */
    const val PICKER_LETTERS = PICKER_WIDTH - PICKER_PADDING - PICKER_ARROW_IN - PICKER_ARROW / 2f - PICKER_ARROW_GAP

    /**
     * The width each of [count] strings' letters has in the bar: an even share of [PICKER_LETTERS], at most
     * [PICKER_SLOT_MAX], so four strings sit together in the middle of it.
     */
    fun pickerSlot(count: Int): Float = if (count <= 0) PICKER_LETTERS else minOf(PICKER_SLOT_MAX, PICKER_LETTERS / count)

    /** The list the bar opens, each row's tag ([LIST_ROW_TAG] + the tuning's id, or [ANY_NOTE_ID]). */
    const val LIST_TAG = "watchTuningList"
    const val LIST_ROW_TAG = "watchTuning:"
    const val ANY_NOTE_ID = "any_note"

    /** The vibration guide's switch (Phase 85), at the end of the list since Phase 95. */
    const val GUIDE_TAG = "watchGuide"

    /** The pitch of A's row at the end of the list (Phase 95), its picker, and the picker's value. */
    const val A4_TAG = "watchA4"
    const val A4_PICKER_TAG = "watchA4Picker"
    const val A4_VALUE_TAG = "watchA4Value"
}

/**
 * A short text centred on the round screen, with an optional button under it, both whole on any round watch, in any
 * language and font size (the room [WatchDial.MESSAGE_SIDE] and its like leave, the words smaller where they need
 * more). A [live] text is a
 * polite live region, so TalkBack says it as it comes (the microphone lost while tuning).
 */
@Composable
internal fun Message(text: String, action: String? = null, onAction: () -> Unit = {}, live: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val dial = min(maxWidth, maxHeight)
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = dial * WatchDial.MESSAGE_SIDE,
                    top = dial * WatchDial.MESSAGE_TOP,
                    end = dial * WatchDial.MESSAGE_SIDE,
                    bottom = dial * WatchDial.MESSAGE_BOTTOM,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dial * WatchDial.MESSAGE_GAP, Alignment.CenterVertically),
        ) {
            MessageText(
                text,
                MaterialTheme.typography.bodyLarge,
                // The room the button leaves, at most.
                Modifier
                    .weight(1f, fill = false)
                    .testTag(WatchDial.MESSAGE_TAG)
                    .then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
            )
            if (action != null) {
                Button(onClick = onAction, modifier = Modifier.testTag(WatchDial.MESSAGE_ACTION_TAG)) {
                    MessageText(action, MaterialTheme.typography.labelMedium, maxLines = 2)
                }
            }
        }
    }
}

/** A [Message]'s words, centred, in the colour round them; set smaller where a language's, or a large font's, don't fit. */
@Composable
private fun MessageText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val colour = LocalContentColor.current
    // The smallest the same at every font setting, so a larger one never pushes words off the screen.
    val smallest = style.fontSize * (WatchDial.MESSAGE_SMALLEST / LocalDensity.current.fontScale)
    BasicText(
        text,
        modifier = modifier,
        // Its line height in proportion, so smaller words bring their lines closer too.
        style = style.copy(textAlign = TextAlign.Center, lineHeight = (style.lineHeight.value / style.fontSize.value).em),
        color = ColorProducer { colour },
        maxLines = maxLines,
        autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

/** How the watch writes a note: its name in a notation (A♯, La♯, H), the octave apart. */
object WatchNoteName {
    /** [note]'s name in [notation]; a string of [tuning] in the tuning's own spelling (E♭ in Half step down), as on the phone. */
    fun letter(note: Note, notation: Notation = Notation.DEFAULT, tuning: Tuning? = null): String =
        if (tuning != null) notation.nameIn(tuning, note.pitchClass) else notation.nameOf(note.pitchClass)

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

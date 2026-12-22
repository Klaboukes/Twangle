package io.github.klaboukes.twangle.feature.tuner.trail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.klaboukes.twangle.core.audio.AudioRecorder
import io.github.klaboukes.twangle.core.audio.MicPermissionStatus
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.designsystem.KeepScreenOn
import io.github.klaboukes.twangle.core.designsystem.LocalTopScale
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_MARGIN
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_TOP
import io.github.klaboukes.twangle.core.designsystem.appLanguage
import io.github.klaboukes.twangle.core.designsystem.lens.LensReading
import io.github.klaboukes.twangle.core.designsystem.lens.TrailLook
import io.github.klaboukes.twangle.core.designsystem.lens.TrailReading
import io.github.klaboukes.twangle.core.designsystem.rememberAnimationsOff
import io.github.klaboukes.twangle.core.designsystem.rememberTouchExploration
import io.github.klaboukes.twangle.core.designsystem.topScaleFor
import io.github.klaboukes.twangle.core.dsp.awake.ScreenAwakePhase
import io.github.klaboukes.twangle.core.dsp.trail.PitchHistory
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.InTunePrecision
import io.github.klaboukes.twangle.core.settings.LensLook
import io.github.klaboukes.twangle.core.settings.SettingsRepository
import io.github.klaboukes.twangle.feature.tuner.CHIP_LINE_MIN_HEIGHT
import io.github.klaboukes.twangle.feature.tuner.LastHeardNote
import io.github.klaboukes.twangle.feature.tuner.ListenLog
import io.github.klaboukes.twangle.feature.tuner.R
import io.github.klaboukes.twangle.feature.tuner.ReportShown
import io.github.klaboukes.twangle.feature.tuner.ScreenOffWarningOver
import io.github.klaboukes.twangle.feature.tuner.TunerErrorMessage
import io.github.klaboukes.twangle.feature.tuner.TunerUiState
import io.github.klaboukes.twangle.feature.tuner.WIDE_RULER_MAX
import io.github.klaboukes.twangle.feature.tuner.asShown
import io.github.klaboukes.twangle.feature.tuner.components.Lens
import io.github.klaboukes.twangle.feature.tuner.components.LiveFloat
import io.github.klaboukes.twangle.feature.tuner.components.NoteReadout
import io.github.klaboukes.twangle.feature.tuner.components.PermissionPrompt
import io.github.klaboukes.twangle.feature.tuner.components.Ruler
import io.github.klaboukes.twangle.feature.tuner.components.ScreenTintFrom
import io.github.klaboukes.twangle.feature.tuner.components.TuneWordLine
import io.github.klaboukes.twangle.feature.tuner.components.rememberInTuneGlow
import io.github.klaboukes.twangle.feature.tuner.components.rememberLiveTone
import io.github.klaboukes.twangle.feature.tuner.components.rulerPosition
import io.github.klaboukes.twangle.feature.tuner.components.trailMotionWords
import io.github.klaboukes.twangle.feature.tuner.rememberMicPermissionState
import io.github.klaboukes.twangle.feature.tuner.rememberScreenAwake
import io.github.klaboukes.twangle.feature.tuner.rulerFor
import io.github.klaboukes.twangle.feature.tuner.touchesKeepAwake

/**
 * The pitch trail, a Practice tool (2.0, Phase 78; docs/architecture/ui-tuner.md, *The pitch trail*): sing or play a
 * note and hold it, and see its last seconds fall down the screen as a line, so how steady it is, how far a bend goes
 * and how wide a vibrato is. The tuner's meter drew the trail from Phase 71 to 77; after using v2 the owner found it
 * didn't belong there as the main meter, but useful for singers and players without frets.
 *
 * Its [header] is the Practice tools' top row, which `:app` builds (the back arrow, "Pitch trail"; no instrument: it
 * listens for any note). Under it the tuner's ruler names the note, the trail fills the height left, and the word
 * under it says what to do (Too low · Too high · In tune), with the trail's motion after it for TalkBack ("wavering",
 * "bending up"). The microphone is asked for as on the tuner, in words of its own, and open only while this is shown;
 * the screen stays on while it hears playing, as the tuner's does ([rememberScreenAwake], the same setting). While
 * [screenReaderSpeech] says TalkBack's voice plays, its speech is set aside as the tuner sets it aside (Phase 81).
 */
@Composable
fun PitchTrailScreen(
    audioRecorder: AudioRecorder,
    settingsRepository: SettingsRepository,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    saved: AppSettings = AppSettings(),
    screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
) {
    val language = appLanguage()
    val viewModel: PitchTrailViewModel = viewModel {
        PitchTrailViewModel(audioRecorder, settingsRepository, saved = saved, language = language, screenReaderSpeech = screenReaderSpeech, listenLog = ListenLog.ANDROID)
    }
    LaunchedEffect(language) { viewModel.setLanguage(language) }
    val micRefused by viewModel.micRefused.collectAsStateWithLifecycle()
    val mic = rememberMicPermissionState(refusedBefore = micRefused, onRefused = viewModel::onMicRefused)
    val granted = mic.status == MicPermissionStatus.GRANTED
    LaunchedEffect(granted) { viewModel.onPermissionChanged(granted) }
    val readings = viewModel.state.collectAsStateWithLifecycle()
    // As on the tuner (TunerScreen): recomposed only when the text changes; the trail and the ruler follow the exact
    // reading while drawing.
    val state by remember(readings) { derivedStateOf(structuralEqualityPolicy()) { readings.value.asShown() } }
    val cents = remember(readings) { LiveFloat { centsOf(readings.value) } }
    val pitch = remember(readings) { LiveFloat { pitchOf(readings.value) } }
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val awake = rememberScreenAwake(readings, enabled = granted && keepScreenOn, screenReader = rememberTouchExploration())
    if (granted && keepScreenOn && awake.phase != ScreenAwakePhase.OFF) KeepScreenOn()
    // Back in front after a microphone failure, the trail listens again by itself.
    ReportShown(setShown = {}, setInFront = viewModel::setInFront)
    val precision by viewModel.inTunePrecision.collectAsStateWithLifecycle()
    // Clear of the status bar and a cutout, as every Practice tool (the bar under it is the app's).
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).touchesKeepAwake(awake).testTag(PitchTrailTestTags.SCREEN)) {
        // Upright on a tablet the top row is drawn as the tuner's, that much bigger (TabletTop).
        val topScale = topScaleFor(maxWidth.value, maxHeight.value)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The top row where every Practice tool has it: 8 dp down, 16 dp in from the sides.
            Box(Modifier.fillMaxWidth().padding(top = TOP_BAR_TOP).padding(horizontal = TOP_BAR_MARGIN)) {
                CompositionLocalProvider(LocalTopScale provides topScale) { header() }
            }
            if (!granted) {
                PermissionPrompt(status = mic.status, onRequest = mic::request, onOpenSettings = mic::openSettings, pitchTrail = true)
            } else {
                PitchTrailContent(state, viewModel.history, precision, onRetry = viewModel::retry, cents = cents, pitch = pitch)
            }
        }
        ScreenOffWarningOver(awake, enabled = granted && keepScreenOn, animationsOff = rememberAnimationsOff())
    }
}

/**
 * The trail under the top row (stateless, for the screen, previews and UI tests): the ruler, the trail in the meter's
 * box made tall ([TRAIL_TALLEST], the height left), the word under it; on its side in a short window (a phone, under
 * [CHIP_LINE_MIN_HEIGHT]) the ruler over the trail and the word beside them, as the tuner there, while a tablet on its
 * side keeps the upright arrangement, at most [TRAIL_MAX_WIDTH] wide. A [TunerUiState.Error] shows the tuner's message
 * with Try again ([onRetry]). [cents] and [pitch] (the ruler's place) are the exact reading, read while drawing, so a
 * [state] that only says the text needn't change with every reading.
 */
@Composable
fun PitchTrailContent(
    state: TunerUiState,
    history: PitchHistory,
    precision: InTunePrecision = InTunePrecision.DEFAULT,
    onRetry: () -> Unit = {},
    cents: LiveFloat = LiveFloat { centsOf(state) },
    pitch: LiveFloat = LiveFloat { pitchOf(state) },
) {
    val animationsOff = rememberAnimationsOff()
    if (state is TunerUiState.Error) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) { TunerErrorMessage(state.reason, onRetry) }
        return
    }
    val detected = state as? TunerUiState.Detected
    val inTune = detected?.inTune == true
    val tone = rememberLiveTone(cents, inTune, precision, animationsOff)
    ScreenTintFrom(tone)
    val glow = rememberInTuneGlow(inTune, target = detected?.targetMidi)
    val lastHeard = remember { LastHeardNote() }
    val shown = state.asShown()
    val ruler = @Composable { modifier: Modifier ->
        rulerFor(shown, lastHeard)?.let { ruler ->
            Ruler(
                pitch = pitch,
                names = ruler.names,
                rest = ruler.rest,
                heard = ruler.heard,
                modifier = modifier,
                cents = cents,
                inTune = inTune,
                precision = precision,
                animationsOff = animationsOff,
            )
        }
    }
    val trail = @Composable { wide: Boolean ->
        Lens(
            // The look is the trail's own art; the box's look only picks the marker's spring.
            look = LensLook.LIGHT_ARC,
            cents = cents,
            inTune = inTune,
            glow = glow,
            precision = precision,
            animationsOff = animationsOff,
            tone = tone,
            tallest = TRAIL_TALLEST,
            wide = wide,
            modifier = Modifier.testTag(PitchTrailTestTags.TRAIL),
            art = { reading -> TrailLook(remember(reading, history) { HistoryReading(reading, history) }) },
        )
    }
    val word = @Composable {
        TuneWordLine(
            readout = (shown as? TunerUiState.Detected)?.let { NoteReadout(it.noteName, it.octave, it.cents, it.inTune, it.hint) },
            hint = (shown as? TunerUiState.Detected)?.hint,
            chromatic = true,
            quiet = stringResource(R.string.tuner_hint_play_note),
            motion = trailMotionWords(history),
            tone = tone,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // Only a short window on its side, by the tuner's own rule (chipInRow: under 500 dp high): a tablet on its side
        // has the height for the upright arrangement, and beside the word the trail was a strip at its top (Phase 96).
        if (maxWidth > maxHeight && maxHeight < CHIP_LINE_MIN_HEIGHT) {
            // On its side (a phone held sideways), as the tuner there: the ruler over the trail at the start, the ruler as
            // wide as upright (across the window it showed 13 notes), and the word beside them. Under the ruler across
            // the window the trail was a strip, and spilled over the title (2026-12-03).
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ruler(Modifier.widthIn(max = WIDE_RULER_MAX))
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.weight(1f).widthIn(max = WIDE_RULER_MAX).fillMaxWidth(), contentAlignment = Alignment.TopCenter) { trail(true) }
                }
                Spacer(Modifier.width(16.dp))
                Box(Modifier.width(SIDE_WORD_WIDTH).fillMaxHeight(), contentAlignment = Alignment.Center) { word() }
            }
        } else {
            // The width capped before the fill: after it the cap had no effect, and on a tablet the trail and the ruler
            // ran across the whole window (Phase 96).
            Column(
                Modifier.widthIn(max = TRAIL_MAX_WIDTH).fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ruler(Modifier)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) { trail(false) }
                Spacer(Modifier.height(16.dp))
                word()
            }
        }
    }
}

/** The cents of [state]'s note, NaN without one. */
private fun centsOf(state: TunerUiState): Float = if (state is TunerUiState.Detected) state.cents else Float.NaN

/** Where [state]'s note sits on the ruler's scale, NaN without one. */
private fun pitchOf(state: TunerUiState): Float =
    if (state is TunerUiState.Detected) rulerPosition(state.targetMidi, state.cents) else Float.NaN

/** The meter's live reading with the trail's [history] beside it, for the trail's look. */
@Stable
private class HistoryReading(reading: LensReading, override val history: PitchHistory) : TrailReading, LensReading by reading

/** Test tags of the pitch trail. */
object PitchTrailTestTags {
    const val SCREEN = "pitch_trail"
    const val TRAIL = "pitch_trail_box"
}

/** The trail's box may be this many times as high as wide: it takes the height the ruler and the word leave. */
private const val TRAIL_TALLEST = 3f

/** On its side the word's room beside the trail, as the tuner's controls there. */
private val SIDE_WORD_WIDTH = 264.dp

/** On a tablet the trail stops growing this wide, so its lines don't spread thin. */
private val TRAIL_MAX_WIDTH = 560.dp

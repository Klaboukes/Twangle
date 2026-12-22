package io.github.klaboukes.twangle.feature.eartraining

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.klaboukes.twangle.core.audio.MicPermissionStatus
import io.github.klaboukes.twangle.core.audio.ScreenReaderSpeech
import io.github.klaboukes.twangle.core.audio.TonePlayer
import io.github.klaboukes.twangle.core.designsystem.CHOICE_ROW_GAP
import io.github.klaboukes.twangle.core.designsystem.ChoiceRow
import io.github.klaboukes.twangle.core.designsystem.FLOATING_PANEL_WIDTH
import io.github.klaboukes.twangle.core.designsystem.FloatingPanel
import io.github.klaboukes.twangle.core.designsystem.KeepScreenOnWhilePlayed
import io.github.klaboukes.twangle.core.designsystem.LocalPanelCover
import io.github.klaboukes.twangle.core.designsystem.LocalTopScale
import io.github.klaboukes.twangle.core.designsystem.MoreButton
import io.github.klaboukes.twangle.core.designsystem.NAME_PICKER_MAX_WIDTH
import io.github.klaboukes.twangle.core.designsystem.NamePickerButton
import io.github.klaboukes.twangle.core.designsystem.PanelEdge
import io.github.klaboukes.twangle.core.designsystem.StyleButton
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_MARGIN
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_TOP
import io.github.klaboukes.twangle.core.designsystem.TwangleTextButton
import io.github.klaboukes.twangle.core.designsystem.topScaleFor
import io.github.klaboukes.twangle.core.designsystem.meter.meterGlowSpec
import io.github.klaboukes.twangle.core.designsystem.panelAnchor
import io.github.klaboukes.twangle.core.designsystem.musicText
import io.github.klaboukes.twangle.core.designsystem.rememberNoteNameSpeech
import io.github.klaboukes.twangle.core.designsystem.styleTokens
import io.github.klaboukes.twangle.core.designsystem.R as DesignR
import io.github.klaboukes.twangle.core.designsystem.ScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.hiddenUnderPanels
import io.github.klaboukes.twangle.core.designsystem.rememberPanelCover
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.screenReaderFocus
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.eartraining.Exercise
import io.github.klaboukes.twangle.core.dsp.eartraining.Interval
import io.github.klaboukes.twangle.core.dsp.eartraining.IntervalDirection
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteChoice
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteMatch
import io.github.klaboukes.twangle.core.dsp.eartraining.NoteQuestion
import io.github.klaboukes.twangle.core.dsp.eartraining.Tally
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.SettingsRepository

/**
 * Ear training (Phase 55), a Practice tool, as the owner picked from docs/design/1.x/ear-training-preview.html
 * (all option A, 2026-10-28): the three exercises as three icons in a row, the questions starting at
 * once, the "What is asked" button opening the choices any time, and Play it back showing the note
 * the tuner hears as the player plays. Intervals is answered with buttons and never asks for the
 * microphone; nor does Chord type, a chord strummed and named with buttons.
 *
 * The question sounds through [tonePlayer] in the voice of the instrument picked ([savedSettings], then
 * the saved settings from [settingsRepository]); Play it back hears the instrument through [listener]
 * (the tuner's pipeline), asking for the microphone the first time it is shown, as the tuner does. The
 * microphone is held only while this screen is shown. The question stops sounding when the screen is
 * hidden, and no next question comes until it shows again, when a microphone that stopped meanwhile
 * listens again too; leaving the tool ends the visit (its tally and questions are dropped, never saved), while a
 * turned phone keeps it. [header] is the top row (the back arrow and the picker chip), which `:app` builds, putting
 * the end it is given (the "What is asked" ⋯) at the row's end; note names follow [notation]. While
 * [screenReaderSpeech] says TalkBack's voice plays, Play it back sets what it hears aside (Phase 81). While Play it back
 * listens the screen stays on, as the Keep screen on setting says and as long as something is played ([KeepScreenOnWhilePlayed]).
 */
@Composable
fun EarTrainingScreen(
    listener: PitchListener,
    tonePlayer: TonePlayer,
    settingsRepository: SettingsRepository,
    notation: Notation,
    header: @Composable (end: @Composable () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    savedSettings: AppSettings = AppSettings(),
    screenReaderSpeech: ScreenReaderSpeech = ScreenReaderSpeech.NONE,
) {
    val viewModel: EarTrainingViewModel = viewModel {
        EarTrainingViewModel(listener, tonePlayer, settingsRepository, savedSettings, screenReaderSpeech = screenReaderSpeech)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val heard by viewModel.heard.collectAsStateWithLifecycle()
    val micRefused by viewModel.micRefused.collectAsStateWithLifecycle()
    val permission = rememberEarMicPermission(
        needed = state.exercise.listens,
        refusedBefore = micRefused,
        onRefused = viewModel::onMicRefused,
    )
    val allowed = permission.status == MicPermissionStatus.GRANTED
    LaunchedEffect(allowed) { viewModel.setMicAllowed(allowed) }
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    // A question comes by itself only after an answer, so a phone forgotten here goes dark too.
    KeepScreenOnWhilePlayed(
        enabled = keepScreenOn && state.exercise.listens && allowed && !state.micStopped,
        played = listOf(heard, state.notes, state.found, state.tally),
    )
    LaunchedEffect(viewModel) { viewModel.show() }
    EndVisitWhenLeft(onShown = viewModel::shownAgain, onHidden = viewModel::stopSound, onLeft = viewModel::endVisit)

    EarTrainingContent(
        state = state,
        heard = heard,
        notation = notation,
        mic = permission.status,
        onPickExercise = viewModel::pickExercise,
        onReplay = viewModel::replay,
        onNext = viewModel::next,
        onNoteChoice = viewModel::setNoteChoice,
        onNotesInRow = viewModel::setNotesInRow,
        onNoteMatch = viewModel::setNoteMatch,
        onPickInterval = viewModel::pickInterval,
        onToggleInterval = viewModel::toggleInterval,
        onToggleDirection = viewModel::toggleDirection,
        onPickChordType = viewModel::pickChordType,
        onToggleChordType = viewModel::toggleChordType,
        onAllowMic = permission::request,
        onOpenSettings = permission::openSettings,
        header = header,
        modifier = modifier,
    )
}

/**
 * The Ear training screen as it is drawn, from [state] alone (stateless, for the tests): the top row
 * ([header], given the "What is asked" ⋯ for its end), the exercise's name pill under it ("Intervals ⌄", [ExercisePill],
 * opening the three exercises in the floating panel, [ExercisePanel]; the joined switch of their short words until
 * Phase 77), the ▶ that sounds the question again with this visit's tally beside it, and the exercise's own part under it. Play
 * it back's part is the note [heard] (in [notation]), or in its place what to do; with the microphone not allowed ([mic]),
 * "Microphone is off" with a button that asks again ([onAllowMic]) or, refused for good, opens
 * Settings ([onOpenSettings]). Intervals' part is the question and its answer buttons ([onPickInterval],
 * [IntervalsPart]), Chord type's the same with a button per chord type ([onPickChordType],
 * [ChordTypePart]), or on the banjo the Chords tool's quiet line in its place. The ⋯ opens the choices in the app's
 * floating panel under it ([ChoicesPanel], as the metronome's options; a sheet from the bottom until Phase 77), which
 * keeps open across a turned phone. With a screen reader on ([EarTrainingState.screenReaderOn], Phase 99) the ▶'s row
 * has the Next button under it ([NextRow], [onNext]), since the next question then waits for the player.
 *
 * One column, at most [COLUMN_MAX_WIDTH] wide in the middle; on its side (at least [HALVES_MIN_WIDTH]
 * wide and wider than tall) the top row stands at the top of the start half with the pill in the middle of the height
 * it leaves (as Chords' name), and the question in the middle of the end half. Each scrolls only where the window is too short (large text); Chord type's answers
 * instead scroll in their own box, which takes the room under its question. Nothing moves when the tally appears or the heard note
 * changes: the tally stands beside the ▶ in room its row keeps, the note in a box of steady height.
 */
@Composable
fun EarTrainingContent(
    state: EarTrainingState,
    heard: Note?,
    notation: Notation,
    mic: MicPermissionStatus,
    onPickExercise: (Exercise) -> Unit,
    onReplay: () -> Unit,
    onNext: () -> Unit,
    onNoteChoice: (NoteChoice) -> Unit,
    onNotesInRow: (Int) -> Unit,
    onNoteMatch: (NoteMatch) -> Unit,
    onPickInterval: (Interval) -> Unit,
    onToggleInterval: (Interval) -> Unit,
    onToggleDirection: (IntervalDirection) -> Unit,
    onPickChordType: (ChordQuality) -> Unit,
    onToggleChordType: (ChordQuality) -> Unit,
    onAllowMic: () -> Unit,
    onOpenSettings: () -> Unit,
    header: @Composable (end: @Composable () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Kept when the phone turns: the panel opens again under the ⋯ in its new place.
    var choicesOpen by rememberSaveable { mutableStateOf(false) }
    var choicesBounds by remember { mutableStateOf<Rect?>(null) }
    // The top row's width, which the panel takes (CHOICES_PANEL_MAX_WIDTH at most), its end under the ⋯'s.
    var topRowWidth by remember { mutableIntStateOf(0) }
    // TalkBack (Phase 99): an open panel hides the screen behind it, and its button takes the focus back as it closes.
    val cover = rememberPanelCover()
    val choicesFocus = rememberScreenReaderFocus()
    val exerciseFocus = rememberScreenReaderFocus()
    val more = @Composable {
        // TalkBack hears "What is asked" as a drop-down list, as the metronome's ⋯.
        MoreButton(
            open = choicesOpen,
            onClick = { choicesOpen = true },
            label = stringResource(R.string.ear_choices),
            role = Role.DropdownList,
            modifier = Modifier.screenReaderFocus(choicesFocus),
            // The panel's end in line with the button's outline, not its touch area.
            faceModifier = Modifier.testTag(EarTrainingTestTags.CHOICES).panelAnchor { choicesBounds = it },
        )
    }
    val topRow = @Composable {
        Spacer(Modifier.height(TOP_BAR_TOP))
        Box(Modifier.fillMaxWidth().onSizeChanged { topRowWidth = it.width }) { header(more) }
    }
    // The exercise's pill and its panel, as Chords' name; open across a turned phone, as the choices.
    var exercisesOpen by rememberSaveable { mutableStateOf(false) }
    var pillBounds by remember { mutableStateOf<Rect?>(null) }
    var startHalf by remember { mutableStateOf<Rect?>(null) }
    val pill = @Composable { ExercisePill(state.exercise, onClick = { exercisesOpen = true }, onPlaced = { pillBounds = it }, focus = exerciseFocus) }
    // Chord type's answers scroll in their own box, which takes the room left under the question, so
    // the ▶ and the question stay put; its column doesn't scroll then.
    val answersFillRoom = state.exercise == Exercise.CHORD_TYPE && state.chord != null && state.chordsUnavailable == null
    // The ▶'s row and, with a screen reader on, the Next button's under it (kept while it waits, if the screen reader went).
    val replayRows = @Composable {
        ReplayRow(onReplay, state.tally, state.inCall)
        if (state.screenReaderOn || state.waitingForNext) NextRow(state.waitingForNext, onNext)
        Spacer(Modifier.height(8.dp))
    }
    val question: @Composable ColumnScope.() -> Unit = {
        when (state.exercise) {
            Exercise.PLAY_IT_BACK -> if (state.notes != null) {
                replayRows()
                PlayItBackPart(state, state.notes, heard, notation, mic, onAllowMic, onOpenSettings)
            }
            Exercise.INTERVALS -> if (state.interval != null) {
                replayRows()
                IntervalsPart(state, state.interval, onPickInterval)
            }
            Exercise.CHORD_TYPE -> when {
                // The banjo, or a tuning with no shape for the types chosen: the Chords tool's quiet line, no ▶.
                state.chordsUnavailable != null -> ChordsUnavailableLine(state.chordsUnavailable)
                state.chord != null -> {
                    replayRows()
                    ChordTypePart(state, state.chord, notation, onPickChordType)
                }
            }
        }
    }
    CompositionLocalProvider(LocalPanelCover provides cover) {
        BoxWithConstraints(
            modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag(EarTrainingTestTags.SCREEN),
            contentAlignment = Alignment.TopCenter,
        ) {
            val questionScroll = rememberScrollState()
            val scrolls = if (answersFillRoom) Modifier else Modifier.verticalScroll(questionScroll)
            val height = maxHeight
            val sideways = maxWidth > maxHeight && maxWidth >= HALVES_MIN_WIDTH
            // Hidden from TalkBack while a panel is open over it.
            Box(Modifier.fillMaxSize().hiddenUnderPanels(cover), contentAlignment = Alignment.TopCenter) {
                if (sideways) {
                    // On its side, as Chords: the top row at the top of the start half, the pill in the middle of the height it
                    // leaves; the question in the middle of the end half.
                    Row(Modifier.fillMaxSize().padding(horizontal = TOP_BAR_MARGIN)) {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                // The exercises' panel opens from the top of this half, as Chords' does, over the top row and the pill.
                                .panelAnchor { startHalf = Rect(it.left, it.top, it.right, it.top) }
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = height),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            topRow()
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.height(12.dp))
                            pill()
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(
                            Modifier.weight(1f).fillMaxHeight().then(scrolls),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Spacer(Modifier.height(8.dp))
                            question()
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                } else {
                    Column(
                        Modifier
                            // The scroll across the window, the column in its middle: a scroll clips its sides, and upright on a
                            // tablet the top row reaches past the column (TabletTop).
                            .fillMaxWidth()
                            .then(if (answersFillRoom) Modifier.fillMaxHeight() else scrolls)
                            .wrapContentWidth()
                            .widthIn(max = COLUMN_MAX_WIDTH)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Upright on a tablet the top row is drawn as the tuner's, that much bigger (TabletTop).
                        CompositionLocalProvider(LocalTopScale provides topScaleFor(this@BoxWithConstraints.maxWidth.value, height.value)) { topRow() }
                        Spacer(Modifier.height(8.dp))
                        pill()
                        Spacer(Modifier.height(QUESTION_TOP))
                        question()
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
            // Last, on its own layer over the screen: under the ⋯, as wide as the top row.
            val panelWidth = with(LocalDensity.current) { topRowWidth.toDp() }.coerceIn(FLOATING_PANEL_WIDTH, CHOICES_PANEL_MAX_WIDTH)
            ChoicesPanel(
                open = choicesOpen,
                anchor = choicesBounds,
                width = panelWidth,
                state = state,
                onNoteChoice = onNoteChoice,
                onNotesInRow = onNotesInRow,
                onNoteMatch = onNoteMatch,
                onToggleInterval = onToggleInterval,
                onToggleDirection = onToggleDirection,
                onToggleChordType = onToggleChordType,
                onDismiss = { choicesOpen = false },
                opener = choicesFocus,
            )
            // Under the pill from its start and as wide as it; on its side from the top of the start half (as Chords').
            val pillAt = pillBounds
            val exercisesAnchor = if (sideways) startHalf?.let { half -> pillAt?.let { Rect(it.left, half.top, it.right, half.top) } } else pillAt
            ExercisePanel(
                open = exercisesOpen,
                anchor = exercisesAnchor,
                width = with(LocalDensity.current) { (pillAt?.width ?: 0f).toDp() },
                picked = state.exercise,
                onPick = {
                    exercisesOpen = false
                    if (it != state.exercise) onPickExercise(it)
                },
                onDismiss = { exercisesOpen = false },
                opener = exerciseFocus,
            )
        }
    }
}

/** Test tags for UI tests (as resource ids in the app). */
object EarTrainingTestTags {
    /** The Ear training tool's screen. */
    const val SCREEN = "ear_training"

    /** The exercise's name pill under the top row ("Intervals ⌄", its face), and the panel it opens. */
    const val EXERCISE = "ear_exercise_picker"
    const val EXERCISE_PANEL = "ear_exercise_panel"

    /** An exercise's row in that panel, e.g. "ear_exercise_play_it_back". */
    fun exercise(exercise: Exercise): String = "ear_exercise_" + exercise.name.lowercase()

    /** This visit's tally ("7 of 9"), at the end of the ▶'s row. */
    const val TALLY = "ear_tally"

    /** The "What is asked" button (the ⋯ at the end of the top row, its face), and the panel it opens. */
    const val CHOICES = "ear_choices"
    const val CHOICES_PANEL = "ear_choices_panel"

    /** A choice of notes in that panel, e.g. "ear_notes_open_strings". */
    fun noteChoice(choice: NoteChoice): String = "ear_notes_" + choice.name.lowercase()

    /** A choice of notes in a row in that panel, 1 to 4, e.g. "ear_in_row_2"; and the "Any octave counts" switch. */
    fun notesInRow(count: Int): String = "ear_in_row_$count"
    const val ANY_OCTAVE = "ear_any_octave"

    /** The round ▶ that sounds the question again. */
    const val REPLAY = "ear_replay"

    /** With a screen reader on: the Next button under the ▶'s row, which asks the next question once one is answered. */
    const val NEXT = "ear_next"

    /** Play it back: the note the tuner hears; while none, in its place what to do ("Play it on your instrument"). */
    const val HEARD = "ear_heard"
    const val WAITING = "ear_waiting"

    /** Play it back: the small line under it ("Hold the note you heard", "Note 2 of 3", "Right", "Not that one", "Microphone stopped"; empty while waiting). */
    const val HEARD_LINE = "ear_heard_line"

    /** Play it back with notes in a row: a dot for each, the ones found filled in the in-tune colour. */
    const val DOTS = "ear_dots"

    /** Intervals: up, down or together over the question; the question line ("Which interval?", "Right", "Not that one"). */
    const val DIRECTION = "ear_direction"
    const val INTERVAL_LINE = "ear_interval_line"

    /** Intervals: an interval's answer button, e.g. "ear_answer_perfect_fifth". */
    fun answer(interval: Interval): String = "ear_answer_" + interval.name.lowercase()

    /** In the What is asked panel, Intervals: an interval's chip, e.g. "ear_ask_perfect_fifth", and a direction's, e.g. "ear_played_together". */
    fun askInterval(interval: Interval): String = "ear_ask_" + interval.name.lowercase()
    fun direction(direction: IntervalDirection): String = "ear_played_" + direction.name.lowercase()

    /** Chord type: the question line, a type's answer button (e.g. "ear_answer_chord_minor_seventh") and the box they scroll in. */
    const val CHORD_LINE = "ear_chord_line"
    fun chordAnswer(type: ChordQuality): String = "ear_answer_chord_" + type.name.lowercase()
    const val CHORD_ANSWERS = "ear_chord_answers"

    /** In the What is asked panel, Chord type: a type's chip, e.g. "ear_ask_chord_sus4". */
    fun askChordType(type: ChordQuality): String = "ear_ask_chord_" + type.name.lowercase()

    /** Chord type where it can't ask (no shape within reach): the quiet line in the question's place. */
    const val CHORDS_UNAVAILABLE = "ear_chords_unavailable"

    /** Play it back without the microphone: "Microphone is off" and its button. */
    const val MIC_OFF = "ear_mic_off"
    const val MIC_BUTTON = "ear_mic_button"
}

/**
 * The exercise picked as a name pill, as Chords' name (Phase 77: until then the three exercises' short words in the app's
 * joined switch, `SegmentedSwitch`, across the row): its full name on Twangle's one picker face ([NamePickerButton],
 * "Intervals ⌄"), as wide as the row up to [NAME_PICKER_MAX_WIDTH] and centred, so switching between the Practice
 * tools moves nothing. A tap calls [onClick] to open the [ExercisePanel]; [onPlaced] says where the pill is. TalkBack
 * hears a drop-down list "Exercise: Intervals", a heading as Chords' name (it names what the screen asks), and a new
 * pick as its focus comes back to the pill ([focus], Phase 99; a polite live region until then, which said it twice).
 */
@Composable
private fun ExercisePill(exercise: Exercise, onClick: () -> Unit, onPlaced: (Rect) -> Unit, focus: ScreenReaderFocus) {
    val name = stringResource(exercise.label)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        NamePickerButton(
            name = name,
            spoken = stringResource(R.string.ear_exercise_spoken, name),
            onClick = onClick,
            heading = true,
            faceModifier = Modifier.testTag(EarTrainingTestTags.EXERCISE).panelAnchor(onPlaced).screenReaderFocus(focus),
            modifier = Modifier.width(minOf(maxWidth, NAME_PICKER_MAX_WIDTH)),
        )
    }
}

/**
 * The three exercises while [open], on the app's floating panel ([FloatingPanel]) from [anchor] (under the pill, from
 * its start), [width] wide: one row each by its full name on the shared choice rows ([ChoiceRow]: [picked] tinted with
 * the accent outline and a ✓), radio buttons in the group "Exercise". A pick calls [onPick], which closes it; Back or a
 * tap beside it calls [onDismiss].
 */
@Composable
private fun ExercisePanel(
    open: Boolean,
    anchor: Rect?,
    width: Dp,
    picked: Exercise,
    onPick: (Exercise) -> Unit,
    onDismiss: () -> Unit,
    opener: ScreenReaderFocus,
) {
    val group = stringResource(R.string.ear_exercises)
    FloatingPanel(
        open = open,
        anchor = anchor,
        onDismiss = onDismiss,
        title = group,
        width = width,
        edge = PanelEdge.START,
        tag = EarTrainingTestTags.EXERCISE_PANEL,
        opener = opener,
    ) {
        Column(
            Modifier.selectableGroup().semantics { contentDescription = group },
            verticalArrangement = Arrangement.spacedBy(CHOICE_ROW_GAP),
        ) {
            for (exercise in Exercise.entries) {
                ChoiceRow(
                    stringResource(exercise.label),
                    selected = exercise == picked,
                    onClick = { onPick(exercise) },
                    modifier = Modifier.testTag(EarTrainingTestTags.exercise(exercise)),
                )
            }
        }
    }
}

/** Each exercise's name, on its pill and its row in the panel. A new exercise needs its name here (the `when` says so). */
internal val Exercise.label: Int
    get() = when (this) {
        Exercise.PLAY_IT_BACK -> R.string.ear_exercise_play_back
        Exercise.INTERVALS -> R.string.ear_exercise_intervals
        Exercise.CHORD_TYPE -> R.string.ear_exercise_chord_type
    }

/**
 * The ▶ ([ReplayButton]) in the middle of its row, and this visit's [tally] once a question was answered, quiet, at
 * the row's end (Phase 65: until then between the switch and that button, which
 * kept the switch short). The ▶ never moves when the tally appears; a long tally is set smaller to fit its room.
 * While a call keeps the question from sounding ([inCall]) the ▶ says so ([InCallBalloon]).
 */
@Composable
private fun ReplayRow(onReplay: () -> Unit, tally: Tally, inCall: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        InCallBalloon(inCall) { ReplayButton(onReplay, inCall) }
        if (tally.asked > 0) {
            val spoken = pluralStringResource(R.plurals.ear_tally_spoken, tally.right, tally.right, tally.asked)
            val style = MaterialTheme.typography.bodyMedium
            Text(
                stringResource(R.string.ear_tally, tally.right, tally.asked),
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                // Set smaller where its room beside the ▶ is short (2× text on a narrow phone); never wrapped, so the
                // auto-size sees it too wide (IntervalsPart's AnswerButton says why).
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { TALLY_MIN_SIZE.toSp() }, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .widthIn(max = ((maxWidth - REPLAY_SIZE) / 2 - TALLY_GAP).coerceAtLeast(0.dp))
                    .padding(end = 4.dp)
                    .testTag(EarTrainingTestTags.TALLY)
                    // No live region (Phase 99): the verdict says the new tally after itself ([withTally]), since two
                    // regions changing at once were said in the screen's order, the tally first.
                    .semantics { contentDescription = spoken },
            )
        }
    }
}

/**
 * [button] with "Can't play during a call" in a balloon under it while [inCall], as Chords' Listen says the microphone
 * is busy: over the screen, so nothing moves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InCallBalloon(inCall: Boolean, button: @Composable () -> Unit) {
    val balloon = rememberTooltipState(isPersistent = true)
    LaunchedEffect(balloon, inCall) { if (inCall) balloon.show() else balloon.dismiss() }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(stringResource(R.string.ear_in_call)) } },
        state = balloon,
        // Only this balloon: no long-press tooltip, and taps go on to the screen under it.
        focusable = false,
        enableUserInput = false,
        content = button,
    )
}

/**
 * [verdict] with this visit's [tally] after it, as TalkBack says an answered question (Phase 99): "Not that one. The
 * answer: 6th. 0 right of 1". The tally beside the ▶ is no live region of its own: changed in the same moment as the
 * verdict, TalkBack said the two in the screen's order, the tally first.
 */
@Composable
internal fun withTally(verdict: String, tally: Tally): String {
    if (tally.asked == 0) return verdict
    val said = pluralStringResource(R.plurals.ear_tally_spoken, tally.right, tally.right, tally.asked)
    return stringResource(R.string.ear_spoken_two, verdict, said)
}

/**
 * The ▶, [REPLAY_SIZE] across, that sounds the question again: the style's button ([StyleButton]), filled in
 * the accent as the screen's main action (`main`, as the metronome's Start; until Phase 63 a plain outline). [inCall] is
 * its TalkBack state too, said as it comes.
 */
@Composable
private fun ReplayButton(onReplay: () -> Unit, inCall: Boolean) {
    StyleButton(
        onClick = onReplay,
        label = stringResource(R.string.ear_replay),
        modifier = Modifier.testTag(EarTrainingTestTags.REPLAY).semantics { if (inCall) liveRegion = LiveRegionMode.Polite },
        state = if (inCall) stringResource(R.string.ear_in_call) else null,
        face = REPLAY_SIZE,
        main = true,
    ) {
        // Nudged right, so the triangle looks centred in the face.
        Icon(painterResource(DesignR.drawable.ic_play), contentDescription = null, modifier = Modifier.padding(start = 3.dp).size(REPLAY_ICON_SIZE))
    }
}

/**
 * With a screen reader on (Phase 99), under the ▶'s row: "Next question", which asks the next question ([onNext]) once
 * the one shown was answered ([waiting]); the next question never comes by itself then, so the question's sound doesn't
 * play under TalkBack saying the answer and the tally. Before that it stays in its place, not enabled, so nothing moves
 * and TalkBack's focus stays on it once it is used (a button that went away would leave TalkBack nowhere). The words
 * never change, so the button keeps its size; they wrap rather than shrink where they are long at large text.
 */
@Composable
private fun NextRow(waiting: Boolean, onNext: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        TwangleTextButton(onClick = onNext, enabled = waiting, modifier = Modifier.testTag(EarTrainingTestTags.NEXT)) {
            Text(stringResource(R.string.ear_next), textAlign = TextAlign.Center)
        }
    }
}

/**
 * Play it back under the ▶ (for notes in a row, a dot for each first, those found filled in the in-tune colour):
 * in the note's place, while nothing is heard, what to do, "Play it on your instrument" ("Play them…"), in the
 * tuner's waiting form ([WaitingHint], as its "Play a string"); then the note the tuner hears as the player plays,
 * large ("F♯" with its octave small), and a small line under it ([HeardLine]). Phase 65: until then the prompt
 * stood above a dimmed dash and "Listening…", three lines saying little over an empty screen. Once every note is
 * found, a soft glow in the in-tune colour eases in behind the note as the tuner's glow does (0.4 s in, 0.6 s
 * out). All in a box of steady height, so nothing moves; with the microphone not allowed, "Microphone is off"
 * and its button in that box.
 */
@Composable
private fun PlayItBackPart(
    state: EarTrainingState,
    question: NoteQuestion,
    heard: Note?,
    notation: Notation,
    mic: MicPermissionStatus,
    onAllowMic: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val many = question.notes.size > 1
    if (many) {
        Spacer(Modifier.height(8.dp))
        NoteDots(question.notes.size, state.found)
    }
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.fillMaxWidth().heightIn(min = HEARD_HEIGHT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (mic != MicPermissionStatus.GRANTED) {
            Text(
                stringResource(R.string.ear_mic_off),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(EarTrainingTestTags.MIC_OFF),
            )
            val forGood = mic == MicPermissionStatus.PERMANENTLY_DENIED
            TwangleTextButton(onClick = if (forGood) onOpenSettings else onAllowMic, modifier = Modifier.testTag(EarTrainingTestTags.MIC_BUTTON)) {
                Text(stringResource(if (forGood) R.string.ear_open_settings else R.string.ear_mic_allow), textAlign = TextAlign.Center)
            }
        } else {
            Box(Modifier.fillMaxWidth().heightIn(min = WAITING_SLOT), contentAlignment = Alignment.Center) {
                NoteSlot()
                if (heard == null) {
                    WaitingHint(stringResource(if (many) R.string.ear_play_prompt_many else R.string.ear_play_prompt), Modifier.matchParentSize())
                } else {
                    HeardNote(heard, notation, glowing = state.allFound, live = !state.screenReaderOn)
                }
            }
            Spacer(Modifier.height(4.dp))
            if (state.screenReaderOn) SaidHeardLine(state, question, notation) else HeardLine(state, question, heard)
        }
    }
}

/**
 * Unseen, a note with its octave, so the note's place is as tall whether a note is heard or not: nothing moves,
 * and the waiting hint has that room.
 */
@Composable
private fun NoteSlot() {
    val unseen = SpanStyle(fontSize = OCTAVE_SIZE, baselineShift = BaselineShift.Subscript)
    Text(
        buildAnnotatedString {
            append("A")
            withStyle(unseen) { append("0") }
        },
        style = MaterialTheme.typography.displayMedium.copy(textDirection = TextDirection.Ltr),
        color = Color.Transparent,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

/**
 * What to do while nothing is heard, in the note's place, as the tuner's waiting line: the display face at the
 * tuner's hint size, muted, on at most two lines, set smaller where it doesn't fit its place ([modifier]: the
 * note's slot).
 */
@Composable
private fun WaitingHint(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.displayLarge.copy(fontSize = HINT_SIZE, lineHeight = HINT_LINE_HEIGHT)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = HINT_MAX_LINES,
            autoSize = TextAutoSize.StepBased(
                minFontSize = with(LocalDensity.current) { HINT_MIN_SIZE.toSp() },
                maxFontSize = HINT_SIZE,
                stepSize = 1.sp,
            ),
            modifier = Modifier.testTag(EarTrainingTestTags.WAITING),
        )
    }
}

/**
 * The note heard, large, with a soft in-tune glow behind it while [glowing]. TalkBack hears it as it changes ([live])
 * only with no screen reader on; with one, it is said once its hold is over ([SaidHeardLine]).
 */
@Composable
private fun HeardNote(heard: Note, notation: Notation, glowing: Boolean, live: Boolean) {
    val glow by animateFloatAsState(if (glowing) 1f else 0f, meterGlowSpec(glowing), label = "ear_right_glow")
    val inTune = MaterialTheme.styleTokens.inTune
    val style = MaterialTheme.typography.displayMedium.copy(textDirection = TextDirection.Ltr)
    val glowModifier = Modifier.drawBehind {
        // Read here, in the draw phase, so the glow easing in redraws without recomposing.
        val alpha = glow
        if (alpha > 0f) {
            val radius = size.maxDimension * GLOW_REACH
            drawCircle(
                Brush.radialGradient(listOf(inTune.copy(alpha = GLOW_ALPHA * alpha), Color.Transparent), center, radius),
                radius,
                center,
            )
        }
    }
    val name = notation.nameOf(heard.pitchClass)
    val spoken = spokenHeard(heard, notation)
    Text(
        buildAnnotatedString {
            append(musicText(name))
            withStyle(SpanStyle(fontSize = OCTAVE_SIZE, baselineShift = BaselineShift.Subscript)) { append(heard.octave.toString()) }
        },
        style = style,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        // Its text stays in the tree for the tests' checks; TalkBack says the description.
        modifier = Modifier.testTag(EarTrainingTestTags.HEARD).then(glowModifier).semantics {
            contentDescription = spoken
            if (live) liveRegion = LiveRegionMode.Polite
        },
    )
}

/** "Heard: F sharp 3", [note] in [notation], as TalkBack says it. */
@Composable
private fun spokenHeard(note: Note, notation: Notation): String {
    val speech = rememberNoteNameSpeech()
    return stringResource(R.string.ear_spoken_heard, speech.name(notation.nameOf(note.pitchClass)) + " " + note.octave)
}

/**
 * The small line under the note heard, one at a time: "Microphone stopped" while it has (the waiting hint
 * above it; it listens again when the screen comes back); "Right" in the in-tune colour once every note
 * is found; "Not that one" after a wrong note held, until a right one (never red); for notes in a row
 * "Note 2 of 3"; else "Hold the note you heard" while a note is heard, and nothing while none (the hint above
 * says what to do; it keeps its line, so nothing moves). TalkBack hears each change politely, except a new question's
 * "Note 1 of 3", which comes as its notes sound.
 */
@Composable
private fun HeardLine(state: EarTrainingState, question: NoteQuestion, heard: Note?) {
    val size = question.notes.size
    val text = when {
        state.micStopped -> stringResource(R.string.ear_mic_stopped)
        state.allFound -> stringResource(R.string.ear_right)
        state.wrongHeld -> stringResource(R.string.ear_not_that_one)
        size > 1 -> stringResource(R.string.ear_note_of, (state.found + 1).coerceAtMost(size), size)
        heard != null -> stringResource(R.string.ear_hold)
        else -> ""
    }
    val right = state.allFound && !state.micStopped
    // A new question's "Note 1 of 3" comes as its notes sound: not said over them (Phase 99), only what follows it.
    val opening = size > 1 && state.found == 0 && !state.wrongHeld && !state.answered && !state.micStopped
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (right) FontWeight.Medium else FontWeight.Normal),
        color = if (right) MaterialTheme.styleTokens.inTune else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        // Across the column, so an empty line (while waiting) keeps its place and height too.
        modifier = Modifier.fillMaxWidth().testTag(EarTrainingTestTags.HEARD_LINE).semantics {
            if (!opening) liveRegion = LiveRegionMode.Polite
            // Empty, it is no stop for TalkBack: a stop with nothing to say is "Unlabeled" (Phase 94).
            if (text.isEmpty()) hideFromAccessibility()
        },
    )
}

/**
 * The line under the note heard with a screen reader on (Phase 99): it changes only once a hold is over
 * ([EarTrainingState.holdEnd]), never while the player holds a note, since TalkBack's voice from the speaker sets the
 * microphone aside and would start that hold afresh. Shown as [HeardLine] shows it, but no "Hold the note you heard"
 * while a note is held; said with the note the hold was on: "Right. Heard: G 3", "Not that one. Heard: G 3", for notes
 * in a row "Heard: G 3. Note 2 of 3", and a wrong note let go before its second "Heard: G 3. Hold the note you heard".
 * A question that sounds (new, or again with ▶) has no hold's end yet: its line is stated, not said over the sound.
 * Its text and words come only from the state that changes as a hold ends, so nothing on the line changes while one
 * goes on and TalkBack, which says a live region again at any change of it, says nothing then.
 */
@Composable
private fun SaidHeardLine(state: EarTrainingState, question: NoteQuestion, notation: Notation) {
    val size = question.notes.size
    val end = state.holdEnd
    val inRow = if (size > 1) stringResource(R.string.ear_note_of, (state.found + 1).coerceAtMost(size), size) else ""
    val text = when {
        state.micStopped -> stringResource(R.string.ear_mic_stopped)
        state.allFound -> stringResource(R.string.ear_right)
        end?.kind == HoldEnd.Kind.WRONG && state.wrongHeld -> stringResource(R.string.ear_not_that_one)
        end?.kind == HoldEnd.Kind.LET_GO && size == 1 -> stringResource(R.string.ear_hold)
        else -> inRow
    }
    val heard = end?.let { spokenHeard(it.note, notation) }
    val spoken = when {
        state.micStopped || heard == null -> text
        // The verdict first, then the note it was on; the note first where what follows is what to do next. Answered,
        // the tally after them.
        state.allFound -> withTally(stringResource(R.string.ear_spoken_two, text, heard), state.tally)
        end.kind == HoldEnd.Kind.WRONG && state.wrongHeld -> stringResource(R.string.ear_spoken_two, text, heard)
        end.kind == HoldEnd.Kind.LET_GO -> stringResource(R.string.ear_spoken_two, heard, stringResource(R.string.ear_hold))
        else -> stringResource(R.string.ear_spoken_two, heard, text)
    }
    val right = state.allFound && !state.micStopped
    // Said once a hold is over, or the microphone stops; a question just sounded says nothing over its sound.
    val live = state.micStopped || end != null
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (right) FontWeight.Medium else FontWeight.Normal),
        color = if (right) MaterialTheme.styleTokens.inTune else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag(EarTrainingTestTags.HEARD_LINE).semantics {
            if (spoken.isEmpty()) {
                hideFromAccessibility()
            } else {
                contentDescription = spoken
                if (live) liveRegion = LiveRegionMode.Polite
            }
        },
    )
}

/**
 * A dot for each of [count] notes in a row: the [found] ones filled in the in-tune colour, the one looked
 * for a ring with a dot in it (◉, in the muted colour), the rest open rings. The one looked for differs
 * from the found ones by its shape, not by colour alone (Phase 65: both were filled discs). TalkBack hears
 * the same from the line under the note ("Note 2 of 3").
 */
@Composable
private fun NoteDots(count: Int, found: Int) {
    val inTune = MaterialTheme.styleTokens.inTune
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.testTag(EarTrainingTestTags.DOTS).size(DOT_SIZE * count + DOT_GAP * (count - 1), DOT_SIZE)) {
        val dot = DOT_SIZE.toPx()
        val step = dot + DOT_GAP.toPx()
        val stroke = 1.dp.toPx()
        val ring = LOOKED_FOR_RING.toPx()
        for (i in 0 until count) {
            // Left to right in every language, as the notes are played.
            val centre = Offset(dot / 2 + i * step, dot / 2)
            when {
                i < found -> drawCircle(inTune, dot / 2, centre)
                i == found -> {
                    drawCircle(muted, dot / 2 - ring / 2, centre, style = Stroke(ring))
                    drawCircle(muted, LOOKED_FOR_CORE.toPx(), centre)
                }
                else -> drawCircle(muted, dot / 2 - stroke / 2, centre, style = Stroke(stroke))
            }
        }
    }
}

/**
 * The question stops sounding when the screen is hidden ([onHidden], `ON_STOP`: the app goes to the
 * background, the phone locks) and goes on when it shows again ([onShown], `ON_START`, also as the tool
 * opens); the visit ends when the tool is left ([onLeft]: another tool or tab takes its place), but
 * not when the activity is only recreated (the phone turns, dark mode switches): then the visit goes on.
 */
@Composable
private fun EndVisitWhenLeft(onShown: () -> Unit, onHidden: () -> Unit, onLeft: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val activity = LocalContext.current.findActivity()
    val currentOnShown by rememberUpdatedState(onShown)
    val currentOnHidden by rememberUpdatedState(onHidden)
    val currentOnLeft by rememberUpdatedState(onLeft)
    DisposableEffect(lifecycle, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> currentOnShown()
                Lifecycle.Event.ON_STOP -> currentOnHidden()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (activity?.isChangingConfigurations != true) currentOnLeft()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Under the exercise's pill (56 dp): the ▶ where it was under the 48 dp switch (24 dp from Phase 77's second step to its
 * third, 20 dp before, while the options button's 52 dp face made that row 4 dp taller).
 */
private val QUESTION_TOP = 16.dp

/** The What is asked panel as wide as the top row (a phone's whole column), up to this on a tablet: its twenty chord types three to a row. */
private val CHOICES_PANEL_MAX_WIDTH = 400.dp

/** The column at most this wide, in the middle of a tablet. */
private val COLUMN_MAX_WIDTH = 480.dp

/** From this wide, a window wider than tall is laid out in two halves (as the Practice tools on their side). */
private val HALVES_MIN_WIDTH = 600.dp


/** Between the tally and the ▶ at least. */
private val TALLY_GAP = 8.dp

/** The ▶: as the mock-up's, a round button this big, its triangle this big. */
private val REPLAY_SIZE = 72.dp
private val REPLAY_ICON_SIZE = 32.dp

/** The heard note's box: tall enough for the big note and its line, so nothing moves when they change. */
private val HEARD_HEIGHT = 96.dp

/** The note's place at least this tall, so the waiting hint fits two lines at its size. */
private val WAITING_SLOT = 72.dp

/** The waiting hint, as the tuner's (NoteDisplay's WaitingLine): its size, line height, smallest size and lines. */
private val HINT_SIZE = 28.sp
private val HINT_LINE_HEIGHT = 1.2.em
private val HINT_MIN_SIZE = 10.dp
private const val HINT_MAX_LINES = 2

/** The right note's glow: the in-tune colour this opaque at its middle, fading out this far beyond the note's box (as the mock-up's). */
private const val GLOW_ALPHA = 0.34f
private const val GLOW_REACH = 0.9f

/** Notes in a row: each dot this big, this far apart. */
private val DOT_SIZE = 10.dp
private val DOT_GAP = 8.dp

/** The note looked for: a ring this thick around a dot this wide (its radius), a clear gap between them. */
private val LOOKED_FOR_RING = 1.5.dp
private val LOOKED_FOR_CORE = 2.dp

/** The tally set no smaller than this to fit; in dp, so it holds at any font size. */
private val TALLY_MIN_SIZE = 8.dp

/** The octave after the note's name, relative to it. */
private val OCTAVE_SIZE = 0.45.em

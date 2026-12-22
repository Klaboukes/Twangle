package io.github.klaboukes.twangle.feature.practice

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.klaboukes.twangle.core.audio.DronePlayer
import io.github.klaboukes.twangle.core.designsystem.KeepScreenOn
import io.github.klaboukes.twangle.core.designsystem.LocalPanelCover
import io.github.klaboukes.twangle.core.designsystem.NAME_PICKER_HEIGHT
import io.github.klaboukes.twangle.core.designsystem.StyleButton
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_MARGIN
import io.github.klaboukes.twangle.core.designsystem.LocalTopScale
import io.github.klaboukes.twangle.core.designsystem.TOP_BAR_TOP
import io.github.klaboukes.twangle.core.designsystem.hiddenUnderPanels
import io.github.klaboukes.twangle.core.designsystem.topScaleFor
import io.github.klaboukes.twangle.core.designsystem.panelAnchor
import io.github.klaboukes.twangle.core.designsystem.rememberAnimationsOff
import io.github.klaboukes.twangle.core.designsystem.rememberNoteNameSpeech
import io.github.klaboukes.twangle.core.designsystem.rememberPanelCover
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.dsp.chord.Chord
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.chord.ChordShape
import io.github.klaboukes.twangle.core.dsp.chord.ChordShapeFinder
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.pitch.PitchRange
import io.github.klaboukes.twangle.core.dsp.scale.Scale
import io.github.klaboukes.twangle.core.dsp.scale.ScaleFinder
import io.github.klaboukes.twangle.core.dsp.scale.ScaleType
import io.github.klaboukes.twangle.core.settings.PracticeTool
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Practice tab's Chords tool (Phase 32, the owner's picks D, G and I in
 * docs/design/1.x/practice-preview.html): pick a root and a chord type, see its finger shapes on the
 * instrument and [tuning] picked with the instrument button (the player's own tunings too), one big
 * chart at a time, easiest first, with ‹ "2 of 3" › under it and a swipe across the chart for the
 * others. With [scales] it is the Scales tool (a tool of its own since Phase 47, before that a second view
 * picked with a Chords · Scales choice): pick a root and a scale and see it on the whole neck, frets 0
 * to 12, every note named and the root in the accent ([ScaleNeck]). The two are one screen, so they
 * share their saved UI state: the root picked in one is the other's root too.
 *
 * Upright, one column: the back arrow to the Practice cards ([onBack]) 8 dp from the top at the start, the tool's name in
 * the row's middle and the instrument and tuning on their own line under it ([BackAndTuningRow]; [tuningName], heard as [spokenTuningName]; with [onPickInstrument] the picker chip, which opens the instrument and tuning sheet),
 * the chord's or the scale's full name on the one picker face as wide as the row ("C minor seventh ⌄",
 * "D Dorian ⌄", [ChordNameButton]): it opens one panel with the roots and the chord types or scales ([ChordPanel], the owner's pick B in
 * docs/design/1.x/chords-pickers-labels-preview.html), then the chart or the neck in all the height left
 * (scrolling only where even the smallest wouldn't fit, at large text sizes) and, for chords, the
 * pager. On its side (≥ 600 dp wide and wider than tall) the top row is at the top of the start
 * half and the name button in the middle of the rest of it, and the panel opens over that half; the chart takes the
 * end half, and Scales' neck the whole width under one row holding the top row and the name (2026-12-03). On a large
 * window ([practiceLayoutFor], a tablet) the chart or the neck takes the whole width: upright under the
 * phone's column of rows, on its side under one row holding the top row and the name button, whose
 * panels then drop under it as upright.
 *
 * Names follow the player's [notation] with the usual spelling (B♭, F♯m; a scale with its key's
 * sign). The tool opens on [savedRoot], [savedQuality] and [savedScaleType], and each
 * pick is passed to [onRootChange], [onQualityChange] or [onScaleTypeChange] to be
 * saved. The shapes are worked out off the main thread ([ChordShapeFinder.shapesOf], a few
 * milliseconds); the last ones stay shown meanwhile. A scale's notes take microseconds.
 *
 * TalkBack hears the name button as a heading and a list, and the chart or the neck in words, in pieces it stops at one
 * by one (Phase 99, [chartPieces], [scalePieces]): the name (with the shape's number, or the scale's notes), a chart's
 * barre, then a stop per string from the thickest. The chart's name is a polite live region, so a new chord or shape
 * says its name and number only ("C major, shape 2 of 6"), never the whole chart; a new scale says its name through the
 * name button. A chord Listen heard says its name alone ("G major"), until a shape or a chord is picked by hand
 * ([FoundShapes.heard]): TalkBack's voice sets the microphone aside, so the shorter it is, the sooner Listen hears again.
 *
 * A [tuning] with a short string ([Tuning.shortStrings], the 5-string banjo's fifth, which starts at
 * the fifth fret) is charted with that string from its own small nut (Phase 59, [ChordChart]) and drawn
 * on the neck the whole length, faded below its start with no notes there ([ScaleNeck]); TalkBack calls
 * it the "short fifth string, G 4" ([spokenChart], [spokenScale]).
 *
 * With [leftHanded] (Phase 57, a setting) the chart and the neck are drawn mirrored ([ChordChart], [ScaleNeck]) for a
 * guitar held the other way round; nothing else moves and TalkBack hears the same words.
 *
 * On Chords with a [chordListener] (2.0, Phase 74: the chord name, moved here from the tuner) the name shares its row
 * with Listen ([ChordsListenButton]): a tap listens through the microphone (asked for as the metronome's Listen asks,
 * [micRefused] and [onMicRefused] as the tuner's), each chord strummed becomes the chord picked, named and charted (and
 * saved as a pick is), heard in [listenRange] at [a4Hz]; a tap again stops it, and so does leaving Chords. The screen
 * stays on meanwhile as [keepScreenOn] (the setting) says.
 *
 * On Scales with a [drone] player (Phase 48) the name shares its row with the drone button ([DroneButton]): play
 * sounds the scale's root ([droneRootHz], following [a4Hz]) as [savedDrone] says, stop stops it; the drone follows a
 * new root at once (a crossfade) and stops when Scales goes (another tool, another tab, the app or the screen off),
 * starting again only on a tap. During a call it can't sound, and a balloon under the button says so. While it sounds the roots on the neck breathe softly and the screen stays on. Its
 * panel's picks are passed to [onDroneChange] to be saved; upright the panel drops under the button, on its side it
 * opens over the start half, as the name's.
 */
@Composable
fun ChordsScreen(
    tuning: Tuning,
    tuningName: String,
    spokenTuningName: String,
    notation: Notation,
    savedRoot: PitchClass,
    savedQuality: ChordQuality,
    onRootChange: (PitchClass) -> Unit,
    onQualityChange: (ChordQuality) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scales: Boolean = false,
    savedScaleType: ScaleType = ScaleType.MAJOR,
    onScaleTypeChange: (ScaleType) -> Unit = {},
    onPickInstrument: (() -> Unit)? = null,
    drone: DronePlayer? = null,
    a4Hz: Float = NoteMapper.DEFAULT_A4_HZ,
    savedDrone: DroneChoice = DroneChoice(),
    onDroneChange: (DroneChoice) -> Unit = {},
    leftHanded: Boolean = false,
    chordListener: ChordListener? = null,
    listenRange: PitchRange = PitchRange.STANDARD,
    micRefused: Boolean = false,
    onMicRefused: () -> Unit = {},
    keepScreenOn: Boolean = true,
) {
    var root by rememberSaveable { mutableStateOf(savedRoot) }
    var quality by rememberSaveable { mutableStateOf(savedQuality) }
    var scaleType by rememberSaveable { mutableStateOf(savedScaleType) }
    val scale = Scale(root, scaleType)
    val chord = Chord.of(root, quality)
    // The chart at its smallest, 1 dp a unit: the banjo's is taller (a fret row more), so its smallest room is too.
    val chartSmallest = remember(tuning) { ChartGeometry.of(tuning).height }.dp
    // The chord shown is the one Listen heard, not one picked by hand (Phase 99): its chart says only its name when it shows.
    var heard by rememberSaveable(tuning) { mutableStateOf(false) }
    val found = rememberShapes(chord, tuning, heard)
    var index by rememberSaveable(chord, tuning) { mutableIntStateOf(0) }
    // A shape stepped to by hand is said with its number again, even of a chord Listen heard.
    var stepped by remember(found) { mutableStateOf(false) }
    val count = found?.shapes?.size ?: 0
    val shown = index.coerceIn(0, (count - 1).coerceAtLeast(0))
    val step: (Int) -> Unit = { by ->
        index = (shown + by).coerceIn(0, (count - 1).coerceAtLeast(0))
        stepped = true
        heard = false
    }

    // The drone: only on Scales, and only while it shows.
    val droning = scales && drone != null
    // Listen: only on Chords, where the build and the instrument have the chord name.
    val listens = !scales && chordListener != null
    var droneChoice by rememberSaveable(stateSaver = DroneChoice.Saver) { mutableStateOf(savedDrone) }
    // The panels are kept when the phone turns: each opens again in its place for the new layout, as the metronome's.
    var dronePanelOpen by rememberSaveable { mutableStateOf(false) }
    // TalkBack (Phase 99): an open panel hides the screen behind it, and its button takes the focus back as it closes.
    val cover = rememberPanelCover()
    val nameFocus = rememberScreenReaderFocus()
    val droneFocus = rememberScreenReaderFocus()
    // A call keeps the drone from sounding: ▶ says so instead of seeming to do nothing.
    val droneNotice = rememberNotice()
    val dronePlaying = if (drone != null) drone.isPlaying.collectAsStateWithLifecycle().value else false
    if (droning && drone != null) {
        StopDroneWhenHidden(drone)
        // A new root (or choice) while it sounds crossfades to it; while it is still, nothing starts.
        LaunchedEffect(drone, root, droneChoice, a4Hz) {
            if (drone.isPlaying.value) drone.play(droneRootHz(root, a4Hz), droneChoice.sound, droneChoice.voicing, droneChoice.lower)
        }
        if (dronePlaying) KeepScreenOn()
        LaunchedEffect(drone) { drone.blockedByCall.collect { droneNotice.show() } }
    }
    val dronePanel = @Composable { anchor: Rect?, wide: Boolean, width: Dp ->
        DronePanel(
            expanded = dronePanelOpen,
            onDismiss = { dronePanelOpen = false },
            anchor = anchor,
            wide = wide,
            width = width,
            choice = droneChoice,
            opener = droneFocus,
            onChoiceChange = { picked ->
                if (picked != droneChoice) {
                    droneChoice = picked
                    onDroneChange(picked)
                }
            },
        )
    }

    val topRow = @Composable { BackAndTuningRow(if (scales) PracticeTool.SCALES else PracticeTool.CHORDS, onBack, tuningName, spokenTuningName, onPickInstrument) }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    // Where the panels open from: the name's row (upright, and on a tablet on its side) or the top of the start half
    // (a phone on its side), in the root's coordinates.
    var nameRow by remember { mutableStateOf<Rect?>(null) }
    var startHalf by remember { mutableStateOf<Rect?>(null) }
    val panel = @Composable { anchor: Rect?, width: Dp ->
        ChordPanel(
            expanded = panelOpen,
            onDismiss = { panelOpen = false },
            anchor = anchor,
            width = width,
            scales = scales,
            root = root,
            quality = quality,
            scaleType = scaleType,
            notation = notation,
            opener = nameFocus,
            // Any pick closes the panel, so the chart or the neck shows it at once (the owner's report of 2026-10-26).
            onRootChange = { picked ->
                panelOpen = false
                heard = false
                if (picked != root) {
                    root = picked
                    onRootChange(picked)
                }
            },
            onQualityChange = { picked ->
                panelOpen = false
                heard = false
                if (picked != quality) {
                    quality = picked
                    onQualityChange(picked)
                }
            },
            onScaleTypeChange = { picked ->
                panelOpen = false
                if (picked != scaleType) {
                    scaleType = picked
                    onScaleTypeChange(picked)
                }
            },
        )
    }
    // Upright the panel opens right under the name; on its side over the start half, so it hides neither the name nor the chart.
    val name = @Composable {
        ChordNameButton(
            scales = scales,
            root = root,
            quality = quality,
            scaleType = scaleType,
            notation = notation,
            onClick = { panelOpen = true },
            focus = nameFocus,
            // Upright both panels drop under the whole row, as wide as it, so nothing of the neck shows beside them
            // (the owner's report of 2026-10-26); on its side they open over the start half.
            onRowPlaced = { nameRow = it },
            endWidth = if (listens) NAME_PICKER_HEIGHT else DRONE_BUTTON_WIDTH,
            end = if (listens && chordListener != null) {
                { height, _ ->
                    ChordsListenButton(
                        listener = chordListener,
                        a4Hz = a4Hz,
                        range = listenRange,
                        micRefused = micRefused,
                        onMicRefused = onMicRefused,
                        // The chord heard is the one picked: its name and chart show, and it is saved as a pick is.
                        onChord = { chordHeard ->
                            heard = true
                            if (chordHeard.root != root) {
                                root = chordHeard.root
                                onRootChange(chordHeard.root)
                            }
                            if (chordHeard.quality != quality) {
                                quality = chordHeard.quality
                                onQualityChange(chordHeard.quality)
                            }
                        },
                        height = height,
                        keepScreenOn = keepScreenOn,
                    )
                }
            } else if (droning && drone != null) {
                { height, _ ->
                    val inCall = stringResource(R.string.practice_drone_in_call)
                    NoticeBalloon(droneNotice, inCall) {
                        DroneButton(
                            playing = dronePlaying,
                            sound = droneChoice.sound,
                            height = height,
                            onPlayStop = {
                                if (dronePlaying) {
                                    drone.stop()
                                } else {
                                    if (droneNotice.showing) droneNotice.dismiss()
                                    drone.play(droneRootHz(root, a4Hz), droneChoice.sound, droneChoice.voicing, droneChoice.lower)
                                }
                            },
                            onOpenPanel = { dronePanelOpen = true },
                            soundFocus = droneFocus,
                            notice = if (droneNotice.showing) inCall else null,
                        )
                    }
                }
            } else {
                null
            },
        )
    }
    val fill = @Composable {
        if (scales) {
            NeckArea(scale, tuning, notation, Modifier.fillMaxSize(), breathing = droning && dronePlaying, leftHanded = leftHanded)
        } else {
            ChartArea(found, shown, notation, step, Modifier.fillMaxSize(), leftHanded = leftHanded, nameOnly = found?.heard == true && !stepped)
        }
    }
    val bottom: (gap: Float) -> @Composable ColumnScope.() -> Unit = { gap ->
        {
            // Where the gaps close up, the pager is no taller than its buttons.
            if (!scales) ShapePager(shown, count, step, height = if (gap < 1f) PAGER_BUTTON_SIZE else PAGER_HEIGHT)
            Spacer(Modifier.height(8.dp * gap))
        }
    }

    CompositionLocalProvider(LocalPanelCover provides cover) {
        BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag(if (scales) PracticeTestTags.SCALES else PracticeTestTags.CHORDS)) {
            val layout = practiceLayoutFor(maxWidth.value, maxHeight.value)
            val height = maxHeight
            // Upright on a tablet the top row is drawn as the tuner's, that much bigger (TabletTop).
            val topScale = topScaleFor(maxWidth.value, maxHeight.value)
            // Hidden from TalkBack while a panel is open over it.
            Box(Modifier.fillMaxSize().hiddenUnderPanels(cover)) {
                if (layout == PracticeLayout.LARGE_SIDE) {
                    // A tablet on its side: the top row and the name share one row (the panels drop under the
                    // name, as upright), and the chart or the neck runs the whole width under it.
                    FillColumn(
                        viewport = height,
                        minFill = if (scales) NECK_MIN_HEIGHT else maxOf(CHART_MIN_HEIGHT_WIDE, chartSmallest),
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = TOP_BAR_MARGIN),
                        top = {
                            Spacer(Modifier.height(TOP_BAR_TOP))
                            Row(Modifier.fillMaxWidth()) {
                                Box(Modifier.weight(1f)) { topRow() }
                                Spacer(Modifier.width(16.dp))
                                Box(Modifier.weight(1f)) { name() }
                            }
                            Spacer(Modifier.height(8.dp))
                        },
                        fill = fill,
                        bottom = bottom(1f),
                    )
                } else if (layout == PracticeLayout.HALVES && scales) {
                    // A phone on its side, Scales: the neck is long and low, so it runs the whole width under one row holding the
                    // top row and the name, as on a tablet (in the end half its notes were about 20 dp, 2026-12-03). The panels
                    // still open from the top of the start half, over the top row and the name, with all the height for their choices.
                    FillColumn(
                        viewport = height,
                        minFill = NECK_MIN_HEIGHT,
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = TOP_BAR_MARGIN),
                        top = {
                            Spacer(Modifier.height(TOP_BAR_TOP))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).panelAnchor { startHalf = Rect(it.left, it.top, it.right, it.top) }) { topRow() }
                                Spacer(Modifier.width(16.dp))
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { name() }
                            }
                            Spacer(Modifier.height(8.dp))
                        },
                        fill = fill,
                        bottom = bottom(1f),
                    )
                } else if (layout == PracticeLayout.HALVES) {
                    // A phone on its side, both halves used as the metronome and Capo use them (Phase 63's review; until then
                    // the start half held only the top row): the top row at the top of the start half and the name (with
                    // Scales' drone button) in the middle of the height it leaves, the chart or the neck in the end half.
                    Row(Modifier.fillMaxSize().padding(horizontal = TOP_BAR_MARGIN)) {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                // The panels' place: from the top of the start half down, over the top row and the name, with
                                // all the height for their choices; the chart beside them shows each pick.
                                .panelAnchor { startHalf = Rect(it.left, it.top, it.right, it.top) }
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = height),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(TOP_BAR_TOP))
                            topRow()
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.height(12.dp))
                            name()
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        FillColumn(
                            viewport = height,
                            minFill = if (scales) NECK_MIN_HEIGHT else maxOf(CHART_MIN_HEIGHT_WIDE, chartSmallest),
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            top = { Spacer(Modifier.height(TOP_BAR_TOP)) },
                            fill = fill,
                            bottom = bottom(1f),
                        )
                    }
                } else {
                    // A short screen (a narrow phone with navigation buttons) gets the gaps closer, so the chart keeps more room.
                    val gap = if (height < ROOMY_HEIGHT) TIGHT_GAPS else 1f
                    // On a large window (a tablet held upright) the rows keep the phone's column, the chart or the neck the whole width.
                    val large = layout == PracticeLayout.LARGE_COLUMN
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        FillColumn(
                            viewport = height,
                            minFill = if (scales) NECK_MIN_HEIGHT else maxOf(CHART_MIN_HEIGHT, chartSmallest),
                            modifier = Modifier
                                .widthIn(max = if (large) Dp.Unspecified else COLUMN_MAX_WIDTH)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            rowsMaxWidth = if (large) COLUMN_MAX_WIDTH - 32.dp else null,
                            top = {
                                Spacer(Modifier.height(TOP_BAR_TOP))
                                CompositionLocalProvider(LocalTopScale provides topScale) { topRow() }
                                Spacer(Modifier.height(8.dp * gap))
                                name()
                                Spacer(Modifier.height(4.dp * gap))
                            },
                            fill = fill,
                            bottom = bottom(gap),
                        )
                    }
                }
            }
            // The panels float on their own layer over the screen (the shared FloatingPanel).
            val sideways = layout == PracticeLayout.HALVES
            val anchor = if (sideways) startHalf else nameRow
            val anchorWidth = with(LocalDensity.current) { (anchor?.width ?: 0f).toDp() }
            panel(anchor, anchorWidth)
            if (droning) dronePanel(anchor, sideways, anchorWidth)
        }
    }
}

/**
 * [scale] on the whole neck of [tuning] in all of its room ([ScaleNeck]); for TalkBack in words ([scalePieces]), the
 * name with the notes, then a stop per string. None of it is a live region: the name button says a new scale.
 */
@Composable
private fun NeckArea(scale: Scale, tuning: Tuning, notation: Notation, modifier: Modifier = Modifier, breathing: Boolean = false, leftHanded: Boolean = false) {
    val speech = rememberNoteNameSpeech()
    val words = rememberScaleWords()
    val notes = remember(scale, tuning) { ScaleFinder.notesOf(scale, tuning) }
    val name = scaleWords(scale, notation, speech)
    val spoken = remember(scale, tuning, notes, notation, name, words, speech) { scalePieces(scale, notes, tuning, notation, name, words, speech::name) }
    Box(modifier.testTag(PracticeTestTags.NECK), contentAlignment = Alignment.Center) {
        ScaleNeck(scale, tuning, notes, notation, Modifier.fillMaxSize(), halo = if (breathing) rememberBreath() else null, leftHanded = leftHanded, spoken = spoken)
    }
}

/**
 * How opaque the roots' ring is while the drone sounds: slowly in and out, once every [BREATH_MILLIS] (calm, as the
 * mock-up's); held halfway with Android's animations off.
 */
@Composable
private fun rememberBreath(): () -> Float {
    if (rememberAnimationsOff()) return { BREATH_STILL }
    val breath = rememberInfiniteTransition(label = "droneBreath").animateFloat(
        initialValue = BREATH_LOW,
        targetValue = BREATH_HIGH,
        animationSpec = infiniteRepeatable(tween(BREATH_MILLIS / 2, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "droneBreath",
    )
    return { breath.value }
}

private const val BREATH_MILLIS = 3_000
private const val BREATH_LOW = 0.2f
private const val BREATH_HIGH = 0.75f
private const val BREATH_STILL = 0.5f

/**
 * Shapes of [chord] on [tuning], found off the main thread; [shapes] easiest first. [heard]: the chord was Listen's,
 * so its chart says only its name as it shows (Phase 99). Kept with the shapes, so while the next chord's are worked
 * out the chart's words stay as they were and nothing is said of the chord going.
 */
internal class FoundShapes(val chord: Chord, val tuning: Tuning, val shapes: List<ChordShape>, val heard: Boolean = false)

/**
 * The shapes of [chord] on [tuning], or the last ones found while the new ones are worked out (null at
 * first); [heard]: [chord] is the one Listen heard.
 */
@Composable
private fun rememberShapes(chord: Chord, tuning: Tuning, heard: Boolean): FoundShapes? {
    var found by remember { mutableStateOf<FoundShapes?>(null) }
    val currentHeard by rememberUpdatedState(heard)
    LaunchedEffect(chord, tuning) {
        if (found?.chord == chord && found?.tuning == tuning) return@LaunchedEffect
        val shapes = withContext(Dispatchers.Default) { ChordShapeFinder.shapesOf(chord, tuning) }
        found = FoundShapes(chord, tuning, shapes, heard = currentHeard)
    }
    return found
}

/**
 * The chart of shape [index] of [found] in all of its room, or a quiet line when the chord has no
 * shape within reach. A swipe across it steps to the next or previous shape ([step], +1 or −1; the
 * next lies to the left as a page does, to the right in right-to-left languages). For TalkBack in
 * words, in stops ([chartPieces], [ChordChart]): the name with the shape's number, a polite live region, then a
 * barre and a stop per string; with [nameOnly] (a chord Listen heard) the name is the chord's alone ("G major").
 * The quiet line is a polite live region too. While the shapes are still worked out ([found] null, a moment
 * longer on a freshly installed app) it has no words yet and is no stop at all, rather than one with
 * nothing to say.
 */
@Composable
internal fun ChartArea(
    found: FoundShapes?,
    index: Int,
    notation: Notation,
    step: (Int) -> Unit,
    modifier: Modifier = Modifier,
    leftHanded: Boolean = false,
    nameOnly: Boolean = false,
) {
    val speech = rememberNoteNameSpeech()
    val words = rememberChartWords()
    val shape = found?.shapes?.getOrNull(index)
    val none = stringResource(R.string.practice_chord_none)
    val chordName = found?.let { chordWords(it.chord, notation, speech) }
    val spoken = if (found == null || shape == null || chordName == null) {
        null
    } else {
        remember(shape, index, found, notation, chordName, words, speech, nameOnly) {
            val pieces = chartPieces(shape, index, found.shapes.size, found.tuning, notation, chordName, words, speech::name)
            if (nameOnly) SpokenChart(chordName, pieces.barre, pieces.strings) else pieces
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val threshold = with(LocalDensity.current) { SWIPE_DISTANCE.toPx() }
    val currentStep by rememberUpdatedState(step)
    Box(
        modifier
            .testTag(PracticeTestTags.CHART)
            .pointerInput(rtl, threshold) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = {
                        if (abs(dragged) > threshold) currentStep(if ((dragged < 0f) != rtl) 1 else -1)
                    },
                ) { change, dx ->
                    dragged += dx
                    change.consume()
                }
            }
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.Center,
    ) {
        when {
            found == null -> Unit
            shape == null -> Text(
                none,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag(PracticeTestTags.SPOKEN_NAME)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            else -> ChordChart(shape, found.tuning, notation, Modifier.fillMaxSize(), leftHanded = leftHanded, spoken = spoken)
        }
    }
}

/**
 * ‹ "2 of 3" › under the chart: the style's buttons ([StyleButton]) of one steady size, also for TalkBack ("Previous
 * shape", "Next shape"), resting at the first and the last shape. Kept in place, empty, while the
 * chord has no shape, so nothing moves.
 */
@Composable
private fun ShapePager(index: Int, count: Int, step: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = PAGER_HEIGHT) {
    Row(
        modifier
            .height(height)
            .alpha(if (count == 0) 0f else 1f)
            .then(if (count == 0) Modifier.clearAndSetSemantics {} else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PagerButton(next = false, enabled = index > 0, onClick = { step(-1) })
        Text(
            if (count == 0) "" else stringResource(R.string.practice_shape_count, index + 1, count),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 72.dp).testTag(PracticeTestTags.COUNT),
        )
        PagerButton(next = true, enabled = index < count - 1, onClick = { step(1) })
    }
}

@Composable
private fun PagerButton(next: Boolean, enabled: Boolean, onClick: () -> Unit) {
    StyleButton(
        onClick = onClick,
        label = stringResource(if (next) R.string.practice_shape_next else R.string.practice_shape_previous),
        modifier = Modifier.testTag(if (next) PracticeTestTags.NEXT else PracticeTestTags.PREVIOUS),
        face = PAGER_BUTTON_SIZE,
        enabled = enabled,
    ) {
        Icon(painterResource(if (next) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left), contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

/**
 * [top], then [fill] as tall as is left of [viewport] (at least [minFill]), then [bottom], each as
 * wide as the column, [top] and [bottom] centred (and with [rowsMaxWidth] at most that wide, in the middle,
 * while [fill] keeps the whole width). In a scrolling column it scrolls only when [minFill] doesn't fit.
 */
@Composable
private fun FillColumn(
    viewport: Dp,
    minFill: Dp,
    modifier: Modifier,
    top: @Composable ColumnScope.() -> Unit,
    fill: @Composable () -> Unit,
    bottom: @Composable ColumnScope.() -> Unit,
    rowsMaxWidth: Dp? = null,
) {
    Layout(
        contents = listOf(
            { Column(horizontalAlignment = Alignment.CenterHorizontally, content = top) },
            fill,
            { Column(horizontalAlignment = Alignment.CenterHorizontally, content = bottom) },
        ),
        modifier = modifier,
    ) { (tops, fills, bottoms), constraints ->
        val width = constraints.maxWidth
        val rowsWidth = if (rowsMaxWidth == null) width else minOf(width, rowsMaxWidth.roundToPx())
        val rowsX = (width - rowsWidth) / 2
        val across = Constraints(minWidth = rowsWidth, maxWidth = rowsWidth)
        val topPlaced = tops.map { it.measure(across) }
        val bottomPlaced = bottoms.map { it.measure(across) }
        val used = topPlaced.sumOf { it.height } + bottomPlaced.sumOf { it.height }
        val fillHeight = maxOf(viewport.roundToPx() - used, minFill.roundToPx())
        val fillPlaced = fills.map { it.measure(Constraints.fixed(width, fillHeight)) }
        layout(width, used + fillHeight) {
            var y = 0
            topPlaced.forEach { it.place(rowsX, y); y += it.height }
            fillPlaced.forEach { it.place(0, y) }
            y += fillHeight
            bottomPlaced.forEach { it.place(rowsX, y); y += it.height }
        }
    }
}


/** Upright, as the metronome's column. */
private val COLUMN_MAX_WIDTH = 480.dp

/** Upright, a screen shorter than this gets the gaps between the pickers a quarter as wide ([TIGHT_GAPS]). */
private val ROOMY_HEIGHT = 610.dp
private const val TIGHT_GAPS = 0.25f

/**
 * The smallest chart's height (a 6-string chart 1 dp a unit, the smallest it is drawn at, which a
 * narrow phone with navigation buttons needs); below it the column scrolls. A banjo's chart, a fret row
 * taller and its strings running on past it, takes its own height at 1 dp a unit (`chartSmallest`, 194 dp).
 */
private val CHART_MIN_HEIGHT = 156.dp
private val CHART_MIN_HEIGHT_WIDE = 170.dp

/** The smallest neck's room (a 6-string neck sideways about 1 dp a unit); below it the column scrolls. */
private val NECK_MIN_HEIGHT = 140.dp

private val PAGER_HEIGHT = 56.dp
private val PAGER_BUTTON_SIZE = 48.dp

/** A swipe this far across the chart steps to the next shape. */
private val SWIPE_DISTANCE = 48.dp


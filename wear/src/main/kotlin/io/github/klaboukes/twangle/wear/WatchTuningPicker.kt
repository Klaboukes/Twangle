package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Stepper
import androidx.wear.compose.material3.StepperDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import kotlin.math.roundToInt

/**
 * The bar under the word (2026-12-02; Phase 95's small chip and the beads at the edge until then): what the watch tunes,
 * and the way to change it. With a [tuning] picked it holds the strings' letters ([labels], in the tuning's spelling),
 * the thickest string on the left as the player holds the instrument, in every language: the one [playing] in ink on a
 * lit patch, each in [tuned] green, the rest muted. With Any note it says so. A ▾ at its right end, and a tap anywhere
 * on it ([onOpen]) opens the list; its touch area is larger than the bar drawn, reaching down nearly to the screen's
 * edge. The bar has the same place and size whatever it holds.
 *
 * Drawn: the letters are measured once per size and labels, and a new string played or tuned redraws only this bar.
 * TalkBack hears it as a button named as the phone's picker chip, "Guitar, Drop D" or "Any note", with the strings as
 * its state ([spokenStrings], "Strings: E 2 tuned, A 2, …").
 */
@Composable
internal fun TuningBar(
    tuning: Tuning?,
    labels: List<AnnotatedString>,
    playing: Int?,
    tuned: Set<Int>,
    spokenStrings: String?,
    dial: Dp,
    onOpen: () -> Unit,
) {
    val anyNote = stringResource(R.string.wear_any_note)
    val spoken = spokenTuningName(tuning)
    val measurer = rememberTextMeasurer()
    Box(
        Modifier
            .absoluteOffset(y = dial * WatchDial.PICKER_TOUCH_Y)
            .size(width = dial * WatchDial.PICKER_TOUCH_WIDTH, height = dial * WatchDial.PICKER_TOUCH_HEIGHT)
            .testTag(WatchDial.PICKER_TAG)
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = spoken
                if (spokenStrings != null) stateDescription = spokenStrings
                role = Role.Button
                onClick { onOpen(); true }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Spacer(
            Modifier
                .padding(top = dial * (WatchDial.PICKER_Y - WatchDial.PICKER_HEIGHT / 2f - (WatchDial.PICKER_TOUCH_Y - WatchDial.PICKER_TOUCH_HEIGHT / 2f)))
                .size(width = dial * WatchDial.PICKER_WIDTH, height = dial * WatchDial.PICKER_HEIGHT)
                .drawWithCache {
                    // The screen's smaller side, which the bar's parts are fractions of.
                    val d = size.width / WatchDial.PICKER_WIDTH
                    val round = CornerRadius(size.height / 2f)
                    val middle = size.height / 2f
                    // ▾ drawn, since Nunito has no such sign.
                    val arrowHalf = d * WatchDial.PICKER_ARROW / 2f
                    val arrowX = size.width - d * WatchDial.PICKER_ARROW_IN
                    val arrow = Path().apply {
                        moveTo(arrowX - arrowHalf, middle - arrowHalf * 0.5f)
                        lineTo(arrowX + arrowHalf, middle - arrowHalf * 0.5f)
                        lineTo(arrowX, middle + arrowHalf * 0.6f)
                        close()
                    }
                    val from = d * WatchDial.PICKER_PADDING
                    val room = d * WatchDial.PICKER_LETTERS
                    val style = TextStyle(fontFamily = WatchFont, fontWeight = FontWeight.ExtraBold, fontSize = (d * WatchDial.PICKER_TEXT).toSp())
                    // Any note: its words in the letters' place, set smaller where a language's are long.
                    val words = if (labels.isEmpty()) listOf(AnnotatedString(anyNote)) else labels
                    val n = words.size
                    val slot = if (labels.isEmpty()) room else d * WatchDial.pickerSlot(n)
                    val first = from + (room - slot * n) / 2f
                    // All set smaller together, so a row never mixes sizes.
                    val full = words.map { measurer.measure(it, style, maxLines = 1, softWrap = false) }
                    val widest = full.maxOf { it.size.width }
                    val fits = slot * WatchDial.PICKER_FILL
                    val texts = if (widest <= fits) full else {
                        val smaller = style.copy(fontSize = style.fontSize * (fits / widest))
                        words.map { measurer.measure(it, smaller, maxLines = 1, softWrap = false) }
                    }
                    val litHeight = size.height * WatchDial.PICKER_LIT
                    val litWidth = maxOf(litHeight, slot * WatchDial.PICKER_FILL).coerceAtMost(slot)
                    val litRound = CornerRadius(minOf(litHeight, litWidth) / 2f)
                    val litGreen = WatchColors.inTune.copy(alpha = WatchDial.PICKER_LIT_GREEN)
                    onDrawBehind {
                        drawRoundRect(WatchColors.surface, cornerRadius = round)
                        drawPath(arrow, WatchColors.muted)
                        for (i in 0 until n) {
                            val x = first + slot * (i + 0.5f)
                            val strings = labels.isNotEmpty()
                            val done = strings && i in tuned
                            val now = strings && i == playing
                            if (now) {
                                drawRoundRect(
                                    if (done) litGreen else WatchColors.stringLit,
                                    topLeft = Offset(x - litWidth / 2f, middle - litHeight / 2f),
                                    size = Size(litWidth, litHeight),
                                    cornerRadius = litRound,
                                )
                            }
                            val ink = when {
                                done -> WatchColors.inTune
                                now || !strings -> WatchColors.ink
                                else -> WatchColors.muted
                            }
                            val text = texts[i]
                            drawText(text, color = ink, topLeft = Offset(x - text.size.width / 2f, middle - text.size.height / 2f))
                        }
                    }
                },
        )
    }
}

/** What TalkBack says for [tuning]: "Guitar, Drop D" (the phone's picker chip), or "Any note". */
@Composable
private fun spokenTuningName(tuning: Tuning?): String {
    val instrument = WatchTunings.instrumentOf(tuning) ?: return stringResource(R.string.wear_any_note)
    return stringResource(
        R.string.wear_spoken_tuning,
        stringResource(WatchTunings.instrumentNameRes(instrument.id)),
        stringResource(WatchTunings.tuningNameRes(tuning!!.id)),
    )
}

/**
 * The list the bar opens (Phase 95), a screen of its own over the tuner that a swipe to the right closes: "What are you
 * tuning?", then Any note and the phone's instruments and their tunings ([WatchTunings.choices]), each a radio button
 * with its instrument's name and, under it, the tuning's name and open strings ("Drop D · D A D G B E"), turned with
 * the crown or bezel. A pick ([onPick]) closes it. At its end a small settings part under a quiet header, as the phone's
 * settings groups: the pitch of A ([a4Hz], "A = 440 Hz", a tap opening its picker, [A4Picker], [onStepA4]) and the
 * vibration guide's switch ([guideOn], [onGuide]), moved here from the dial in Phase 95, with what its taps mean in a
 * small line under its name (Phase 99).
 */
@Composable
internal fun TuningList(
    open: Boolean,
    tuning: Tuning?,
    guideOn: Boolean,
    onPick: (Tuning?) -> Unit,
    onGuide: (Boolean) -> Unit,
    onClose: () -> Unit,
    a4Hz: Float = NoteMapper.DEFAULT_A4_HZ,
    onStepA4: (Int) -> Unit = {},
) {
    var a4Open by rememberSaveable { mutableStateOf(false) }
    Dialog(visible = open, onDismissRequest = onClose) {
        WatchTheme {
            // Opened at the row picked, so the crown starts from there. Items: the title, then the choices.
            val picked = WatchTunings.choices.indexOfFirst { it.tuning == tuning }.coerceAtLeast(0)
            val state = rememberTransformingLazyColumnState(initialAnchorItemIndex = picked + 1)
            val spec = rememberTransformationSpec()
            val notation = Notation.forLanguage(LocalConfiguration.current.locales[0].language)
            val names = rememberWatchNoteNameSpeech()
            val guideSpoken = stringResource(R.string.wear_vibration_guide) + ". " + stringResource(R.string.wear_vibration_guide_line)
            ScreenScaffold(scrollState = state) { padding ->
                TransformingLazyColumn(
                    state = state,
                    contentPadding = padding,
                    modifier = Modifier.testTag(WatchDial.LIST_TAG),
                ) {
                    item {
                        ListHeader(
                            Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                // Scrolled to the top, low enough for a round screen to hold the title's width.
                                .minimumVerticalContentPadding(top = ListHeaderDefaults.minimumTopListContentPadding, bottom = 0.dp),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(stringResource(R.string.wear_tuning_title), textAlign = TextAlign.Center)
                        }
                    }
                    items(WatchTunings.choices.size) { index ->
                        val choice = WatchTunings.choices[index]
                        val choiceTuning = choice.tuning
                        val name = choice.instrument?.let { stringResource(WatchTunings.instrumentNameRes(it.id)) }
                            ?: stringResource(R.string.wear_any_note)
                        val tuningName = choiceTuning?.let { stringResource(WatchTunings.tuningNameRes(it.id)) }
                        val strings = remember(choiceTuning, notation) { choiceTuning?.let { WatchTunings.stringNames(it, notation) } }
                        val spoken = if (tuningName != null && strings != null) {
                            stringResource(R.string.wear_spoken_tuning, stringResource(R.string.wear_spoken_tuning, name, tuningName), strings.joinToString(", ") { names.name(it) })
                        } else {
                            name
                        }
                        RadioButton(
                            selected = choiceTuning == tuning,
                            onSelect = { onPick(choiceTuning) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .testTag(WatchDial.LIST_ROW_TAG + (choiceTuning?.id ?: WatchDial.ANY_NOTE_ID))
                                .semantics { contentDescription = spoken },
                            transformation = SurfaceTransformation(spec),
                            // The row's words are in its description above, so TalkBack says them once: with the texts too
                            // it said "Any note. Any note" and "Guitar, Drop D, D, A, …. Guitar. Drop D · D A D G B E" (the
                            // listen on the watch, 2026-12-14).
                            secondaryLabel = if (tuningName != null && strings != null) {
                                // The strings kept on one line (no-break spaces): a long name moves them to the next.
                                { Text(stringResource(R.string.wear_tuning_strings, tuningName, strings.joinToString(" ")), Modifier.clearAndSetSemantics {}, maxLines = 2) }
                            } else {
                                null
                            },
                            label = { Text(name, Modifier.clearAndSetSemantics {}, maxLines = 2) },
                        )
                    }
                    item {
                        // The settings part: a quiet header, as the phone's settings groups have.
                        ListSubHeader(
                            Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            // Centred: at the list's end it stands where the round screen is narrower than the list, and a
                            // line from the left would lose its first letter.
                            label = { Text(stringResource(R.string.wear_settings_header), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                        )
                    }
                    item {
                        FilledTonalButton(
                            onClick = { a4Open = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .testTag(WatchDial.A4_TAG),
                            transformation = SurfaceTransformation(spec),
                            secondaryLabel = { Text(a4Text(a4Hz, notation), maxLines = 1) },
                            label = { Text(stringResource(R.string.wear_a4_title), maxLines = 2) },
                        )
                    }
                    item {
                        SwitchButton(
                            checked = guideOn,
                            onCheckedChange = onGuide,
                            // A switch to TalkBack by itself ("On, Vibration guide, One tap: tighten…, Switch"); a role of
                            // our own on top had it say "Switch" twice (the listen on the watch, 2026-12-14).
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                // At the list's end, high enough for a round screen to hold the whole button: Play turned
                                // 2.4.0 away because its corners were cut off.
                                .minimumVerticalContentPadding(top = 0.dp, bottom = ButtonDefaults.minimumVerticalListContentPadding)
                                .testTag(WatchDial.GUIDE_TAG)
                                // TalkBack hears what the taps mean after the name (Phase 99). Not drawn: a line under the
                                // name made the row too tall for the list's end to stay whole on the round screen.
                                .semantics { contentDescription = guideSpoken },
                            transformation = SurfaceTransformation(spec),
                            // Its words are in the row's description above, so TalkBack says the name once.
                            label = { Text(stringResource(R.string.wear_vibration_guide), Modifier.clearAndSetSemantics {}, maxLines = 2) },
                        )
                    }
                }
            }
        }
        A4Picker(open = a4Open, a4Hz = a4Hz, onStep = onStepA4, onClose = { a4Open = false })
    }
}

/** "A = 440 Hz", A named in the watch's [notation] ("La = 440 Hz" in Do Re Mi). */
@Composable
private fun a4Text(a4Hz: Float, notation: Notation): String =
    stringResource(R.string.wear_a4_value, notation.nameOf(PitchClass.A), a4Hz.roundToInt())

/**
 * The pitch of A's picker (Phase 95), over the list: its title small, "A = 440 Hz" large in the middle, + above and -
 * below (Wear's [Stepper]), turned 1 Hz a click with the crown or bezel ([RotarySteps]), over the phone's range, 415 to
 * 466 Hz; each step is kept at once ([onStep]) and heard on the next frame. A swipe to the right goes back to the list.
 * TalkBack hears it as one adjustable value ("Reference pitch, A = 440 Hz"), the buttons as "Lower by 1 Hz" and "Raise
 * by 1 Hz".
 */
@Composable
private fun A4Picker(open: Boolean, a4Hz: Float, onStep: (Int) -> Unit, onClose: () -> Unit) {
    Dialog(visible = open, onDismissRequest = onClose) {
        WatchTheme {
            val hz = a4Hz.roundToInt()
            val step by rememberUpdatedState(onStep)
            val pixelsPerStep = rememberRotaryStepPixels()
            val steps = remember(pixelsPerStep) { RotarySteps(pixelsPerStep) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            val notation = Notation.forLanguage(LocalConfiguration.current.locales[0].language)
            val title = stringResource(R.string.wear_a4_title)
            val value = a4Text(a4Hz, notation)
            Stepper(
                value = hz,
                onValueChange = { step(it - hz) },
                valueProgression = NoteMapper.MIN_A4_HZ.toInt()..NoteMapper.MAX_A4_HZ.toInt(),
                decreaseIcon = { StepSign(plus = false, label = stringResource(R.string.wear_a4_lower)) },
                increaseIcon = { StepSign(plus = true, label = stringResource(R.string.wear_a4_raise)) },
                modifier = Modifier
                    .testTag(WatchDial.A4_PICKER_TAG)
                    .onRotaryScrollEvent { event ->
                        val n = steps.of(event.verticalScrollPixels)
                        if (n != 0) step(n)
                        true
                    }
                    .focusRequester(focus)
                    .focusTarget(),
            ) {
                Column(
                    Modifier
                        .testTag(WatchDial.A4_VALUE_TAG)
                        // One adjustable value for TalkBack, 1 Hz a step, as the metronome's tempo.
                        .clearAndSetSemantics {
                            contentDescription = title
                            stateDescription = value
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                hz.toFloat(),
                                NoteMapper.MIN_A4_HZ..NoteMapper.MAX_A4_HZ,
                                steps = (NoteMapper.MAX_A4_HZ - NoteMapper.MIN_A4_HZ).toInt() - 1,
                            )
                            setProgress { target ->
                                step(target.roundToInt() - hz)
                                true
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = WatchColors.muted, textAlign = TextAlign.Center, maxLines = 2)
                    // Set smaller where it would not fit ("La = 442 Hz" on a small watch at its largest text).
                    val style = MaterialTheme.typography.numeralSmall
                    BasicText(
                        value,
                        style = style.copy(textAlign = TextAlign.Center),
                        color = ColorProducer { WatchColors.ink },
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.6f, maxFontSize = style.fontSize, stepSize = 1.sp),
                    )
                }
            }
        }
    }
}

/** The stepper's + or -, drawn (Nunito's would sit off-centre), in the button's colour, named [label] for TalkBack. */
@Composable
private fun StepSign(plus: Boolean, label: String) {
    val colour = LocalContentColor.current
    Canvas(Modifier.size(StepperDefaults.IconSize).semantics { contentDescription = label }) {
        val w = size.minDimension
        val stroke = w * 0.12f
        val reach = w * 0.32f
        drawLine(colour, Offset(center.x - reach, center.y), Offset(center.x + reach, center.y), stroke, StrokeCap.Round)
        if (plus) drawLine(colour, Offset(center.x, center.y - reach), Offset(center.x, center.y + reach), stroke, StrokeCap.Round)
    }
}

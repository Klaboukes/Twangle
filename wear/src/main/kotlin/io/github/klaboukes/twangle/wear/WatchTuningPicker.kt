package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning

/**
 * The chip at the bottom of the tuner (Phase 95): what the watch tunes, "Guitar ▾" ([WatchTunings.chipNameRes]) or
 * "Any note ▾", small in the Classic scale's opening between the cents and the strings' beads. A tap ([onOpen]) opens
 * the list. Its touch area is larger than the chip drawn, reaching down to the screen's edge. TalkBack hears it as a
 * button named as the phone's picker chip: "Guitar, Drop D", or "Any note".
 */
@Composable
internal fun TuningChip(tuning: Tuning?, dial: Dp, onOpen: () -> Unit) {
    val density = LocalDensity.current
    fun Dp.fixedSp() = with(density) { toSp() }
    val anyNote = stringResource(R.string.wear_any_note)
    val shown = WatchTunings.chipNameRes(tuning)?.let { stringResource(it) } ?: anyNote
    val spoken = spokenTuningName(tuning)
    Box(
        Modifier
            .absoluteOffset(y = dial * WatchDial.CHIP_TOUCH_Y)
            .size(width = dial * WatchDial.CHIP_TOUCH_WIDTH, height = dial * WatchDial.CHIP_TOUCH_HEIGHT)
            .testTag(WatchDial.CHIP_TAG)
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { onOpen(); true }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            Modifier
                .padding(top = dial * WatchDial.CHIP_TOP)
                .height(dial * WatchDial.CHIP_HEIGHT)
                .widthIn(max = dial * WatchDial.CHIP_MAX_WIDTH)
                .background(WatchColors.surface, RoundedCornerShape(50))
                .padding(horizontal = dial * WatchDial.CHIP_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dial * WatchDial.CHIP_GAP),
        ) {
            BasicText(
                text = shown,
                style = TextStyle(
                    fontFamily = WatchFont,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                ),
                color = ColorProducer { WatchColors.ink },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = (dial * WatchDial.CHIP_MIN_TEXT).fixedSp(),
                    maxFontSize = (dial * WatchDial.CHIP_TEXT).fixedSp(),
                    stepSize = 0.5.sp,
                ),
                modifier = Modifier.weight(1f, fill = false),
            )
            // ▾ drawn, since Nunito has no such sign.
            Canvas(Modifier.size(dial * WatchDial.CHIP_ARROW)) {
                val w = size.width
                val path = Path().apply {
                    moveTo(0f, w * 0.3f)
                    lineTo(w, w * 0.3f)
                    lineTo(w / 2f, w * 0.85f)
                    close()
                }
                drawPath(path, WatchColors.muted)
            }
        }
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
 * The list the chip opens (Phase 95), a screen of its own over the tuner that a swipe to the right closes: "What are you
 * tuning?", then Any note and the phone's instruments and their tunings ([WatchTunings.choices]), each a radio button
 * with its instrument's name and, under it, the tuning's name and open strings ("Drop D · D A D G B E"), turned with
 * the crown or bezel. A pick ([onPick]) closes it. At its end the vibration guide's switch ([guideOn], [onGuide]),
 * moved here from the dial to make room for the chip and the beads.
 */
@Composable
internal fun TuningList(
    open: Boolean,
    tuning: Tuning?,
    guideOn: Boolean,
    onPick: (Tuning?) -> Unit,
    onGuide: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Dialog(visible = open, onDismissRequest = onClose) {
        WatchTheme {
            // Opened at the row picked, so the crown starts from there. Items: the title, then the choices.
            val picked = WatchTunings.choices.indexOfFirst { it.tuning == tuning }.coerceAtLeast(0)
            val state = rememberTransformingLazyColumnState(initialAnchorItemIndex = picked + 1)
            val spec = rememberTransformationSpec()
            val notation = Notation.forLanguage(LocalConfiguration.current.locales[0].language)
            val names = rememberWatchNoteNameSpeech()
            ScreenScaffold(scrollState = state) { padding ->
                TransformingLazyColumn(
                    state = state,
                    contentPadding = padding,
                    modifier = Modifier.testTag(WatchDial.LIST_TAG),
                ) {
                    item {
                        ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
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
                            secondaryLabel = if (tuningName != null && strings != null) {
                                // The strings kept on one line (no-break spaces): a long name moves them to the next.
                                { Text(stringResource(R.string.wear_tuning_strings, tuningName, strings.joinToString(" ")), maxLines = 2) }
                            } else {
                                null
                            },
                            label = { Text(name, maxLines = 1) },
                        )
                    }
                    item {
                        SwitchButton(
                            checked = guideOn,
                            onCheckedChange = onGuide,
                            // A switch to TalkBack too, as the dial's button was ("Vibration guide, switch, off").
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .testTag(WatchDial.GUIDE_TAG)
                                .semantics { role = Role.Switch },
                            transformation = SurfaceTransformation(spec),
                            label = { Text(stringResource(R.string.wear_vibration_guide), maxLines = 2) },
                        )
                    }
                }
            }
        }
    }
}

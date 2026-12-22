package io.github.klaboukes.twangle.feature.settings.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.klaboukes.twangle.feature.settings.rowTitleStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.designsystem.StepperButton
import io.github.klaboukes.twangle.core.designsystem.TwangleTextButton
import io.github.klaboukes.twangle.core.designsystem.focusRing
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.screenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.shownNotSaid
import io.github.klaboukes.twangle.core.dsp.music.NoteMapper
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.feature.settings.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A4 calibration: a slider over 415–466 Hz in 1 Hz steps (low on the left in every language), − and +
 * for single steps (the shared stepper, [StepperButton]), and a reset to 440 Hz, always shown in full. A drag is saved once the finger lifts; until the
 * saved value comes back the slider keeps showing where it was dropped, so it doesn't jump back.
 *
 * TalkBack (Phase 99) hears the title once, from the row above ("Reference pitch (A4)"), and the value once, from the
 * slider ("441 Hz, slider"); the value beside the title isn't said. Until 2026-12-14 the slider carried the title as its
 * description, which Compose hands TalkBack as a part inside the slider, and TalkBack, taking a slider for a list it
 * can scroll, made that part a stop of its own after the slider (the listen on the Galaxy S26: "440 Hz. Slider",
 * then "Reference pitch (A4)"). The slider says its new value itself as TalkBack moves it; − and + and the reset
 * have it said once the presses stop ([SaidValue]: the slider's polite live region, one "445 Hz" for five presses), and
 * the reset keeps TalkBack's focus.
 */
@Composable
fun A4Calibration(a4Hz: Float, onA4Change: (Float) -> Unit, modifier: Modifier = Modifier) {
    // The value being dragged (or just dropped and not saved yet), in whole Hz.
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(a4Hz) { pending = null }
    val shown = pending ?: a4Hz
    val said = rememberSaidValue(shown.roundToInt())
    val resetFocus = rememberScreenReaderFocus()
    val scope = rememberCoroutineScope()
    val sliderTouches = remember { MutableInteractionSource() }

    val a4Title = stringResource(R.string.settings_a4_title)
    val a4Value = stringResource(R.string.settings_a4_value, shown.roundToInt())
    val a4Said = stringResource(R.string.settings_a4_value, said.said)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = a4Title,
                style = rowTitleStyle(),
                modifier = Modifier.weight(1f),
            )
            // "442 Hz" stays on one line (the strings also join number and unit with a no-break space).
            Text(
                text = a4Value,
                style = rowTitleStyle(),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 8.dp).shownNotSaid(),
            )
        }
        Text(
            text = stringResource(R.string.settings_a4_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Lower on the left, higher on the right in every language, like the tuner's meter and a
        // keyboard: a pitch scale is not mirrored in right-to-left languages.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepperButton(
                    more = false,
                    label = stringResource(R.string.settings_a4_lower),
                    onClick = {
                        said.pressed()
                        onA4Change(AppSettings.normalizeA4(shown - 1f))
                    },
                    enabled = shown > MIN_HZ,
                )
                Slider(
                    interactionSource = sliderTouches,
                    value = shown,
                    onValueChange = { pending = AppSettings.normalizeA4(it) },
                    onValueChangeFinished = { pending?.let(onA4Change) },
                    valueRange = MIN_HZ..MAX_HZ,
                    // One stop per whole Hz: 415, 416 … 466.
                    steps = (MAX_HZ - MIN_HZ).toInt() - 1,
                    // 50 stops would draw a row of dots; the value above says where the thumb is.
                    colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                    // TalkBack would otherwise read the position as a percentage. It hears the value the presses
                    // settled on, not each step as they count; a move of the slider itself it hears at once.
                    modifier = Modifier
                        .weight(1f)
                        .focusRing(sliderTouches, MaterialTheme.shapes.medium)
                        .testTag(A4_SLIDER_TAG)
                        .semantics {
                            stateDescription = a4Said
                            if (said.live) liveRegion = LiveRegionMode.Polite
                        },
                )
                StepperButton(
                    more = true,
                    label = stringResource(R.string.settings_a4_raise),
                    onClick = {
                        said.pressed()
                        onA4Change(AppSettings.normalizeA4(shown + 1f))
                    },
                    enabled = shown < MAX_HZ,
                )
            }
        }
        // Always in the accent, at 440 Hz too (where a tap changes nothing): greyed out it was too faint to
        // find on a dimmed screen, and lit up only once the slider moved (owner, 2026-11-05).
        TwangleTextButton(
            onClick = {
                if (shown != NoteMapper.DEFAULT_A4_HZ) {
                    said.pressed()
                    onA4Change(NoteMapper.DEFAULT_A4_HZ)
                    // TalkBack's focus stays on the button (it went off it as the section changed).
                    scope.launch { resetFocus.bring() }
                }
            },
            modifier = Modifier.align(Alignment.End).screenReaderFocus(resetFocus),
        ) {
            Text(stringResource(R.string.settings_a4_reset, NoteMapper.DEFAULT_A4_HZ.roundToInt()))
        }
    }
}

/** The A4 slider's test tag. */
const val A4_SLIDER_TAG = "settings_a4_slider"

private const val MIN_HZ = NoteMapper.MIN_A4_HZ
private const val MAX_HZ = NoteMapper.MAX_A4_HZ

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun A4CalibrationPreview() {
    MaterialTheme { A4Calibration(a4Hz = 442f, onA4Change = {}) }
}

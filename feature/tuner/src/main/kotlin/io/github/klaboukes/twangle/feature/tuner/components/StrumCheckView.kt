package io.github.klaboukes.twangle.feature.tuner.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.designsystem.NameTooltip
import io.github.klaboukes.twangle.core.designsystem.StyleButton
import io.github.klaboukes.twangle.core.dsp.strum.StrumVerdict
import io.github.klaboukes.twangle.feature.tuner.R
import io.github.klaboukes.twangle.feature.tuner.TunerTestTags
import io.github.klaboukes.twangle.feature.tuner.TunerUiState

/** A check mark centred on [centre], [size] px wide. */
internal fun checkPath(centre: Offset, size: Float): Path = Path().apply {
    moveTo(centre.x - size * 0.45f, centre.y + size * 0.02f)
    lineTo(centre.x - size * 0.12f, centre.y + size * 0.32f)
    lineTo(centre.x + size * 0.45f, centre.y - size * 0.3f)
}

/**
 * A strum of the open strings counted, in the word's place while no single string is heard: "4 of 6 in tune", or
 * "All strings in tune" once every string is (the strings tuned on their own after the strum count too, see
 * `HeardShown`). Null before the strum's first reading.
 */
@Composable
fun strumCountText(check: TunerUiState.StrumCheck): String? {
    if (check.strings.isEmpty()) return null
    val inTune = check.strings.count { it.verdict == StrumVerdict.IN_TUNE }
    val total = check.strings.size
    return if (inTune == total) {
        stringResource(R.string.tuner_strum_all_in_tune)
    } else {
        pluralStringResource(R.plurals.tuner_strum_count, inTune, inTune, total)
    }
}

/** Whether a heard string of [check] was read less surely ([StrumString.sure]), so it is drawn pale. */
fun strumHasLessSure(check: TunerUiState.StrumCheck): Boolean =
    check.strings.any { !it.sure && it.verdict != StrumVerdict.NOT_HEARD }

/**
 * The strum check's button (2.0, Phase 74, the owner's pick of 2026-11-03 after the guitar check: deciding by itself
 * whether a sound was one string, a strum or a chord flickered): above the pegs at the row's end, its outline in line
 * with the last peg's face, the app's button ([StyleButton]) with 1.1's strum icon and no word, picked (the container
 * colour with an accent outline) while [on]. A tap turns it on: the next strum of the open strings is read into the
 * panel ([StrumPanel]), and once it has rung out the button turns itself off; a tap while on turns it off. TalkBack hears it
 * as a switch, "Strum check, on"; a long-press shows its name in a tooltip.
 */
@Composable
fun StrumCheckButton(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.tuner_strum_check)
    NameTooltip(label, above = true) {
        StyleButton(
            onClick = { onChange(!on) },
            label = label,
            modifier = modifier,
            face = TUNER_BUTTON_FACE,
            picked = on,
            role = Role.Switch,
            faceModifier = Modifier.semantics {
                testTag = TunerTestTags.STRUM_BUTTON
                toggleableState = ToggleableState(on)
            },
        ) {
            Icon(painterResource(R.drawable.ic_strum), contentDescription = null, modifier = Modifier.size(STRUM_ICON_SIZE))
        }
    }
}

private val STRUM_ICON_SIZE = 24.dp

package io.github.klaboukes.twangle.feature.tuner.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.designsystem.NameTooltip
import io.github.klaboukes.twangle.core.designsystem.StyleButton
import io.github.klaboukes.twangle.feature.tuner.R
import io.github.klaboukes.twangle.feature.tuner.TunerTestTags

/** What [FocusModeButton] does, which decides its icon and name. */
internal enum class FocusAction {
    /** Focus mode off: "full screen" (four corners pointing out; "Focus mode") turns it on. */
    ENTER,

    /** Focus mode on: "exit full screen" (pointing in; "Exit focus mode") turns it off. */
    EXIT,

    /** Focus mode's controls up after a tap: "full screen" again ("Hide controls") takes them away. */
    HIDE_CONTROLS,
}

/**
 * Focus mode's button (2.0, Phase 73: one button, no switch in Settings): "full screen" in the top right corner of the
 * tuner, upright and on its side, and its exit twin in the same corner of the full-screen tuner, so the way out is
 * where the way in was. The app's button ([StyleButton]), the same face and size as the gear across from it in the
 * top start corner (owner, 2026-10-19: a bare icon in a corner was hardly visible). No word, only the icon for its
 * [action]; TalkBack and the long-press tooltip say its name.
 *
 * TalkBack comes to it last on the tuner (Phase 99; the tuner is a traversal group of its own), after the strings:
 * a big meter on its side is nothing for a player who can't see the screen, and it was the third stop, before the
 * tuning and the strings. Its place on the screen and for a finger is the same.
 */
@Composable
internal fun FocusModeButton(action: FocusAction, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(
        when (action) {
            FocusAction.ENTER -> R.string.tuner_focus_mode
            FocusAction.EXIT -> R.string.tuner_exit_focus_mode
            FocusAction.HIDE_CONTROLS -> R.string.tuner_hide_controls
        },
    )
    NameTooltip(label, above = true, modifier = modifier) {
        StyleButton(
            onClick = onClick,
            label = label,
            // On the button's own stop: a box of its own round it would be a nameless stop of the same size.
            modifier = Modifier.semantics { traversalIndex = LAST_ON_THE_TUNER },
            face = TUNER_BUTTON_FACE,
            faceModifier = Modifier
                .testTag(
                    when (action) {
                        FocusAction.ENTER -> TunerTestTags.ENTER_FOCUS
                        FocusAction.EXIT -> TunerTestTags.EXIT_FOCUS
                        FocusAction.HIDE_CONTROLS -> TunerTestTags.HIDE_CONTROLS
                    },
                ),
        ) {
            Icon(
                painterResource(if (action == FocusAction.EXIT) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen),
                contentDescription = null,
                modifier = Modifier.size(FOCUS_ICON_SIZE),
            )
        }
    }
}

private val FOCUS_ICON_SIZE = 24.dp

/** After everything else on the tuner (whose stops have 0), for TalkBack. */
private const val LAST_ON_THE_TUNER = 1f

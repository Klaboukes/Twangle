package io.github.klaboukes.twangle.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.klaboukes.twangle.core.designsystem.FloatingPanel
import io.github.klaboukes.twangle.core.designsystem.PanelEdge
import io.github.klaboukes.twangle.core.designsystem.ScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.TwangleTextButton

/**
 * *Without looking*'s "How this works" (2026-12-14; until then the row went straight to the website): the short
 * explanation the tuner says once with TalkBack on (`tuner_how_it_works_taps`), at hand again without internet. What the
 * vibration guide's taps mean, worded so it is true with the guide on or off; that the helpers are this group's rows;
 * then a button to the website's Accessibility page in the app's language ([onOpenWebsite], the panel stays open, so
 * Back from the browser comes back to it).
 *
 * The shared floating panel ([FloatingPanel]) while [open], under its row ([anchor], from its start and as wide), so
 * TalkBack says its title as it opens, hears the screen behind it hidden, can close it with Dismiss, and is back on the
 * row ([opener]) once it closes. The title shows in the panel too, for a sighted player; TalkBack hears it as the
 * panel's name only, not twice.
 */
@Composable
internal fun HowItWorksPanel(
    open: Boolean,
    anchor: Rect?,
    onDismiss: () -> Unit,
    onOpenWebsite: () -> Unit,
    opener: ScreenReaderFocus,
) {
    val title = stringResource(R.string.settings_how_it_works_title)
    val width = with(LocalDensity.current) { anchor?.width?.toDp() } ?: PANEL_WIDTH
    FloatingPanel(
        open = open,
        anchor = anchor,
        onDismiss = onDismiss,
        title = title,
        width = width,
        edge = PanelEdge.START,
        tag = HOW_IT_WORKS_PANEL_TAG,
        opener = opener,
        // Its layer inside the system bars, as the page's rows: at 2× text on a phone on its side the panel is taller
        // than the room and would slide under them.
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            Modifier.padding(start = TEXT_INSET, end = TEXT_INSET, top = TEXT_INSET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = headingStyle(MaterialTheme.typography.titleMedium),
                color = MaterialTheme.colorScheme.onSurface,
                // The panel's name for TalkBack already.
                modifier = Modifier.semantics { hideFromAccessibility() },
            )
            Text(
                text = stringResource(R.string.settings_how_it_works_taps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_how_it_works_helpers),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        TwangleTextButton(
            onClick = onOpenWebsite,
            modifier = Modifier.align(Alignment.End).padding(top = 4.dp).testTag(HOW_IT_WORKS_WEBSITE_TAG),
        ) {
            Text(stringResource(R.string.settings_how_it_works_website))
        }
    }
}

/** Test tag of the How this works panel (2026-12-14). */
const val HOW_IT_WORKS_PANEL_TAG = "settings_how_it_works_panel"

/** Test tag of the panel's button to the website's Accessibility page. */
const val HOW_IT_WORKS_WEBSITE_TAG = "settings_how_it_works_website"

/** The panel's width before its row has been placed (it shows only once it has). */
private val PANEL_WIDTH = 328.dp

/** The texts stand this far in from the panel's parts, as a panel row's. */
private val TEXT_INSET = 8.dp

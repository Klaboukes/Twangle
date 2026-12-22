package io.github.klaboukes.twangle.feature.settings.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.klaboukes.twangle.feature.settings.rowTitleStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import io.github.klaboukes.twangle.core.designsystem.PressIndication
import io.github.klaboukes.twangle.core.designsystem.isHighContrast
import io.github.klaboukes.twangle.core.designsystem.pressFlash
import io.github.klaboukes.twangle.core.designsystem.pressSink
import io.github.klaboukes.twangle.core.designsystem.rememberAnimationsOff
import io.github.klaboukes.twangle.core.designsystem.shownNotSaid
import io.github.klaboukes.twangle.core.designsystem.softEdge
import io.github.klaboukes.twangle.core.designsystem.softFaceMuted
import io.github.klaboukes.twangle.core.designsystem.softFill
import kotlin.math.roundToInt

/**
 * A titled grid of look cards, three to a row (two from 1.3× system font on a small window,
 * [lookCardsPerRow]), which 1.1's style, wave look and meter look pickers shared and the lens's Meter cards use
 * since Phase 72 ([MeterPicker]). Each card shows [preview] above its [label], on a soft face (no art; the plain
 * background colour inside a hairline until Phase 100), 6 dp in from its sides. The [selected] card has a ring, and in
 * the high-contrast look, where every card has a line round it, a thicker one and its name on the ink; tapping a card
 * calls [onSelect]. A name too long for its card gets
 * smaller rather than breaking in the middle of a word. The cards form one selectable group for
 * TalkBack named [title], which reads each card as a radio button with its name and whether it is selected.
 *
 * [demo] is advanced on every animation frame while some of the cards are on screen; the previews
 * read what it moves in their layer and draw phases only, so nothing is recomposed. It is an
 * "infinite" animation, like the tuner's wave view: UI tests skip these. With Android's "Remove
 * animations" ([rememberAnimationsOff]) the cards hold still instead, on the demo's still moment
 * ([LookDemo.stillSeconds] in), and follow the setting if it changes.
 */
@Composable
internal fun <T> LookCardGrid(
    title: String,
    looks: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    cardTag: (T) -> String,
    label: @Composable (T) -> String,
    demo: LookDemo,
    modifier: Modifier = Modifier,
    preview: @Composable ColumnScope.(look: T) -> Unit,
) {
    var onScreen by remember { mutableStateOf(false) }
    val animationsOff = rememberAnimationsOff()
    // The still picture is set up once per demo; the loop then carries on from it if animations come back.
    LaunchedEffect(demo) { holdStill(demo) }
    LaunchedEffect(onScreen, demo, animationsOff) {
        if (!onScreen || animationsOff) return@LaunchedEffect
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            withInfiniteAnimationFrameNanos { now ->
                demo.advance((now - last) / 1_000_000_000f, now)
                last = now
            }
        }
    }
    val perRow = lookCardsPerRow(LocalDensity.current.fontScale, LocalSettingsWindow.current)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The group's own name says it, once.
        Text(text = title, style = rowTitleStyle(), modifier = Modifier.shownNotSaid())
        Column(
            modifier = Modifier
                .selectableGroup()
                .semantics { contentDescription = title }
                .onVisibilityChanged(minFractionVisible = MIN_VISIBLE) {
                    onScreen = it
                    demo.onScreenChanged(it)
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            looks.chunked(perRow).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { look ->
                        LookCard(
                            label = label(look),
                            selected = look == selected,
                            onClick = { onSelect(look) },
                            modifier = Modifier.weight(1f).testTag(cardTag(look)),
                        ) { preview(look) }
                    }
                    // Keeps the cards of a shorter last row as wide as the others.
                    repeat(perRow - row.size) { Column(Modifier.weight(1f)) {} }
                }
            }
        }
    }
}

/** The short loop a picker's previews play, the same for every card. */
internal interface LookDemo {
    /** Moves the loop on by [seconds] (at most [MAX_STEP_SECONDS] are used) to the frame at [frameNanos]. */
    fun advance(seconds: Float, frameNanos: Long)

    /** How far into its loop a still card shows ([holdStill]). */
    val stillSeconds: Float get() = STILL_SECONDS

    /** Told whether some of the cards are on screen, so a picture with a frame loop of its own can rest while none is. */
    fun onScreenChanged(onScreen: Boolean) {}
}

@Composable
private fun LookCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val highContrast = colors.isHighContrast
    // The press effect, as the metronome's meter cards: the card sinks and lights up, the light over
    // its preview (which fills most of it).
    val press = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .pressSink(press)
            .clip(shape)
            // A soft face as the Practice cards' (Phase 100; the flat background inside a hairline until then):
            // opaque, and about as light as the middle of the stage the tuner draws its meter on.
            .background(softFill(colors))
            .border(if (selected) BorderStroke(if (highContrast) PICKED_RING_HIGH_CONTRAST else PICKED_RING, colors.primary) else softEdge(colors), shape)
            .selectable(selected = selected, interactionSource = press, indication = PressIndication(shape, above = true), role = Role.RadioButton) {
                press.pressFlash()
                onClick()
            }
            .padding(vertical = CARD_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CARD_PADDING_SIDE),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = preview,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = when {
                selected && highContrast -> colors.onPrimary
                selected -> colors.onSurface
                else -> softFaceMuted(colors)
            },
            // One line, shrinking to fit: a long name never breaks in the middle of a word. Never wrapped, so the
            // auto-size sees a name too wide (Ear training's AnswerButton in IntervalsPart.kt says why).
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(
                minFontSize = LABEL_MIN_SIZE,
                maxFontSize = MaterialTheme.typography.bodyMedium.fontSize,
                stepSize = 1.sp,
            ),
            modifier = Modifier
                .padding(horizontal = CARD_PADDING_SIDE)
                .then(if (selected && highContrast) Modifier.onThePickedMark(colors.primary) else Modifier),
        )
    }
}

/** A pill of [ink] behind the picked card's name, a little wider than it and taking no room, so no card changes size. */
private fun Modifier.onThePickedMark(ink: Color): Modifier = drawBehind {
    val side = PICKED_MARK_SIDE.toPx()
    val above = PICKED_MARK_ABOVE.toPx()
    val height = size.height + 2 * above
    drawRoundRect(ink, Offset(-side, -above), Size(size.width + 2 * side, height), CornerRadius(height / 2))
}

private val PICKED_MARK_SIDE = 6.dp
private val PICKED_MARK_ABOVE = 1.dp

/** The picked card's ring; thicker in the high-contrast look, where the other cards have a line of the same ink. */
private val PICKED_RING = 2.dp
private val PICKED_RING_HIGH_CONTRAST = 4.dp

/** A card's room above its preview and below its name, and beside its preview and the name. */
private val CARD_PADDING = 8.dp
private val CARD_PADDING_SIDE = 6.dp

/** Plays [demo]'s first [LookDemo.stillSeconds] at once, in the steps a smooth frame rate would take. */
internal fun holdStill(demo: LookDemo) {
    val steps = (demo.stillSeconds * STILL_STEPS_PER_SECOND).roundToInt().coerceAtLeast(1)
    repeat(steps) { step -> demo.advance(demo.stillSeconds / steps, (step + 1) * STILL_STEP_NANOS) }
}

/** How far into its loop a still card shows unless its demo says otherwise: still flat, with the wave drawn and the needle at rest. */
internal const val STILL_SECONDS = 1f
private const val STILL_STEPS_PER_SECOND = 60
private const val STILL_STEP_NANOS = 1_000_000_000L / STILL_STEPS_PER_SECOND

/** A long pause (e.g. coming back to the app) counts as one short step in a preview loop. */
internal const val MAX_STEP_SECONDS = 0.1f

/** The previews move once this much of the grid is on screen (a sliver is enough). */
private const val MIN_VISIBLE = 0.01f

/**
 * How many look cards a row holds at [fontScale] in a settings page of [window]: three, or two from
 * [LARGE_FONT_SCALE] so their names stay big enough to read on a phone's narrow column (about 115 dp a
 * card three to a row on the Xiaomi). A large window ([LARGE_WINDOW_MIN] both ways, which no phone is:
 * the tallest on their side are about 430 dp high) keeps three at any font size (Phase 52): there the
 * column is 600 dp, so three cards are about 184 dp across, as wide as two on a phone, where two came
 * to about 280 × 385 dp each on the Lenovo Tab M11 at its 1.3× text and the six styles took a screen
 * and a half upright, three screens on its side. An unknown window ([DpSize.Unspecified], a picker
 * shown outside a settings page) counts as small.
 */
internal fun lookCardsPerRow(fontScale: Float, window: DpSize): Int {
    val large = window.isSpecified && minOf(window.width, window.height) >= LARGE_WINDOW_MIN
    return if (fontScale >= LARGE_FONT_SCALE && !large) PER_ROW_LARGE_FONT else PER_ROW
}

/** The size of the settings page the cards are in, for [lookCardsPerRow] (`SettingsPage` provides it). */
internal val LocalSettingsWindow = staticCompositionLocalOf { DpSize.Unspecified }

private const val PER_ROW = 3

/** From this system font size on, two cards to a row on a small window, so their names stay big enough to read. */
private const val LARGE_FONT_SCALE = 1.3f
private const val PER_ROW_LARGE_FONT = 2

/** A large window from this much both ways, as the tuner's bigger upright column and Practice's large layouts. */
private val LARGE_WINDOW_MIN = 560.dp

/**
 * The smallest a card's name gets to fit its card: at 2× text that is 12 sp's size, which French
 * "Barres lumineuses" needs in Classic's serif.
 */
private val LABEL_MIN_SIZE = 6.sp

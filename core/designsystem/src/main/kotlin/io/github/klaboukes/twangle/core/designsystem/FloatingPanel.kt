package io.github.klaboukes.twangle.core.designsystem

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * Twangle's one floating panel (Phase 77, docs/architecture/ui.md *Shared controls*): the metronome's options and
 * speed trainer, the Practice tools' chord or scale panel, the drone's and Capo's shapes. Until Phase 77 the metronome
 * drew its own (`FloatingPanel` in `:feature:metronome`) and Practice dropped Material's menu in the same look
 * (`FloatingMenu`, Phase 75), a window of its own that needed the screen's density and language handed to it.
 */

/** Which of its anchor's edges a [FloatingPanel] lines up with, in the reading direction: its start or its end. */
enum class PanelEdge { START, END }

/**
 * A floating panel while [open], on its own layer over the screen, holding [content] (one part under the other) on the
 * raised surface colour (`surfaceContainerHigh`: plain `surface` is the background's own colour in some schemes) in the
 * large corners (`shapes.large`, 22 dp) with a soft lift and no border, [width] wide (less on a narrow window), as tall
 * as its parts. Put it last in a box that covers the screen; it fills that box ([modifier] is the layer's).
 *
 * [anchor] is what opened it, in the root's coordinates (`boundsInRoot()`, [panelAnchor]): the panel opens under it when
 * it is in the top half of the layer, over it otherwise, its [edge] in line with the anchor's (the metronome's under its
 * ⋯ with their ends in line; Practice's under the name row from its start, as wide as it). Where the room there is
 * short (on its side, very large text) it slides along to stay [PANEL_MARGIN] inside the layer, beside its anchor where
 * it would slide over it and the layer has the room (2026-12-03), else over it; where the layer is too short it scrolls. While [anchor] is null (not placed yet) it doesn't show.
 *
 * Back or a tap beside it calls [onDismiss], and the tap does nothing else. [tag] is its test tag.
 *
 * **TalkBack** (Phase 99): the open panel is a group named [title] that takes TalkBack's focus as it opens, so TalkBack
 * says its name and goes on into its parts, and it can be closed from TalkBack's actions (Dismiss). With a screen
 * reader on, the screen behind it is hidden from TalkBack while it is open: what the nearest [PanelCover] hides
 * ([Modifier.hiddenUnderPanels], the screen's own and the app's bar or rail). Closed, TalkBack's focus goes back to
 * [opener], the button that opened it, unless another panel has opened meanwhile (the metronome's speed trainer from its
 * options).
 *
 * **With a keyboard** the focus goes to the panel's first control as it opens, Tab and the arrows stay inside it while
 * it is open (they never reach the screen behind it), and it goes back to [opener] as the panel closes.
 */
@Composable
fun FloatingPanel(
    open: Boolean,
    anchor: Rect?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    width: Dp = FLOATING_PANEL_WIDTH,
    edge: PanelEdge = PanelEdge.END,
    tag: String? = null,
    opener: ScreenReaderFocus? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val showing = open && anchor != null
    BackHandler(enabled = showing, onBack = onDismiss)
    // While it shows, the screen behind it is hidden from TalkBack (only while a screen reader is on: with none, nothing
    // reads the tree but the UI tests, which look at the screen behind it too).
    val cover = LocalPanelCover.current
    val hides = showing && rememberTouchExploration()
    DisposableEffect(hides, cover) {
        if (!hides || cover == null) return@DisposableEffect onDispose {}
        cover.change(1)
        onDispose { cover.change(-1) }
    }
    val panelFocus = rememberScreenReaderFocus()
    val keyboardFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(showing) {
        if (showing) {
            shown = true
            // A screen reader's focus goes to the panel itself, which says its name; a keyboard's to its first control,
            // once the panel is laid out (and after another panel's closing gave it back to that one's opener).
            if (!panelFocus.on && inputMode.inputMode == InputMode.Keyboard) {
                withFrameNanos { }
                runCatching { keyboardFocus.requestFocus() }
            }
            panelFocus.bring()
        } else if (shown) {
            shown = false
            if (opener != null && !opener.on && inputMode.inputMode == InputMode.Keyboard) {
                runCatching { opener.requester.requestFocus() }
            }
            // Once the screen behind it is back in TalkBack's view, and only if no other panel took over.
            delay(SCREEN_READER_FOCUS_DELAY_MILLIS)
            if (cover?.covering != true) opener?.bring(waitMillis = 0)
        }
    }
    // The layer is always there, so its place is known before the panel shows.
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Where it was opened from stays while the panel fades out.
    var place by remember { mutableStateOf(Rect.Zero) }
    if (anchor != null && open) place = anchor
    Box(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        AnimatedVisibility(
            visible = showing,
            enter = fadeIn(tween(PANEL_IN_MILLIS)),
            exit = fadeOut(tween(PANEL_OUT_MILLIS)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Layout(
                content = {
                    // A tap beside the panel closes it, and does nothing else.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(onDismiss) {
                                awaitEachGesture {
                                    awaitFirstDown().consume()
                                    onDismiss()
                                }
                            },
                    )
                    PanelSurface(title, tag, panelFocus, keyboardFocus, onDismiss, content)
                },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, constraints ->
                val layerWidth = constraints.maxWidth
                val layerHeight = constraints.maxHeight
                val margin = PANEL_MARGIN.roundToPx()
                val gap = PANEL_GAP.roundToPx()
                val scrim = measurables[0].measure(Constraints.fixed(layerWidth, layerHeight))
                val panelWidth = minOf(width.roundToPx(), (layerWidth - 2 * margin).coerceAtLeast(0))
                val panel = measurables[1].measure(
                    Constraints(minWidth = panelWidth, maxWidth = panelWidth, maxHeight = (layerHeight - 2 * margin).coerceAtLeast(0)),
                )
                val at = place.translate(-origin)
                val below = at.center.y < layerHeight / 2f
                // The edge asked for in the reading direction: the end is the right in left-to-right, the left in right-to-left.
                val right = (edge == PanelEdge.END) != (layoutDirection == LayoutDirection.Rtl)
                val x = if (right) at.right.roundToInt() - panel.width else at.left.roundToInt()
                val y = if (below) at.bottom.roundToInt() + gap else at.top.roundToInt() - gap - panel.height
                var panelX = x.coerceIn(margin, (layerWidth - margin - panel.width).coerceAtLeast(margin))
                val panelY = y.coerceIn(margin, (layerHeight - margin - panel.height).coerceAtLeast(margin))
                // Slid over its anchor (too tall for the room under and over it: a phone on its side), it stands beside
                // the anchor where the layer has room, so the button that opened it still shows (it covered the
                // metronome's ⋯, 2026-12-03).
                val covers = panelY < at.bottom && panelY + panel.height > at.top && panelX < at.right && panelX + panel.width > at.left
                if (covers) {
                    val beside = if (right) at.left.roundToInt() - gap - panel.width else at.right.roundToInt() + gap
                    if (beside >= margin && beside + panel.width <= layerWidth - margin) panelX = beside
                }
                layout(layerWidth, layerHeight) {
                    scrim.place(0, 0)
                    panel.place(panelX, panelY)
                }
            }
        }
    }
}

/** Tells [onPlaced] where this is in the root's coordinates, for a [FloatingPanel] to open from. */
fun Modifier.panelAnchor(onPlaced: (Rect) -> Unit): Modifier = onGloballyPositioned { onPlaced(it.boundsInRoot()) }

/**
 * What a [FloatingPanel] hides from TalkBack while it is open (Phase 99): each screen with panels has one
 * ([rememberPanelCover], provided as [LocalPanelCover] round the screen and its panels) and marks what lies behind
 * them with [Modifier.hiddenUnderPanels]; the app has one round every screen, which hides its bar or rail. A screen's
 * cover tells the app's ([parent]) too.
 */
@Stable
class PanelCover internal constructor(private val parent: PanelCover?) {
    private var open by mutableIntStateOf(0)

    /** Whether a panel is open over what this hides. */
    val covering: Boolean get() = open > 0

    internal fun change(by: Int) {
        open += by
        parent?.change(by)
    }
}

/** The [PanelCover] of the screen a [FloatingPanel] opens in; none, and the panel hides nothing. */
val LocalPanelCover = staticCompositionLocalOf<PanelCover?> { null }

/** A [PanelCover] for a screen (or the app), inside the one round it if there is one. */
@Composable
fun rememberPanelCover(): PanelCover {
    val parent = LocalPanelCover.current
    return remember(parent) { PanelCover(parent) }
}

/** This and all in it hidden from TalkBack while a panel of [cover] is open: a screen behind its panels. */
fun Modifier.hiddenUnderPanels(cover: PanelCover): Modifier = if (cover.covering) clearAndSetSemantics {} else this

/**
 * The panel's surface holding its parts: for TalkBack a group named [title], the place of [focus]; for a keyboard a
 * group that [keyboardFocus] enters and that Tab and the arrows don't leave.
 */
@Composable
private fun PanelSurface(
    title: String?,
    tag: String?,
    focus: ScreenReaderFocus,
    keyboardFocus: FocusRequester,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shadow = Color.Black.copy(alpha = if (MaterialTheme.styleTokens.dark) DARK_SHADOW else LIGHT_SHADOW)
    val shape = MaterialTheme.shapes.large
    // The buttons inside stand on the panel, not on the stage: their soft faces lift off its colour (Phase 100).
    CompositionLocalProvider(LocalFaceGround provides scheme.surfaceContainerHigh) {
        Column(
            Modifier
                .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                .semantics {
                    isTraversalGroup = true
                    if (title != null) contentDescription = title
                    dismiss {
                        onDismiss()
                        true
                    }
                }
                .focusRequester(keyboardFocus)
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection in MOVES) cancelFocusChange()
                    }
                }
                .focusGroup()
                .screenReaderFocus(focus)
                .shadow(PANEL_LIFT, shape, ambientColor = shadow, spotColor = shadow)
                .background(scheme.surfaceContainerHigh, shape)
                .verticalScroll(rememberScrollState())
                .padding(FLOATING_PANEL_PADDING),
            content = content,
        )
    }
}

/** A keyboard's own moves, Tab and the arrows; closing the panel and [ScreenReaderFocus] use others. */
private val MOVES = setOf(
    FocusDirection.Next,
    FocusDirection.Previous,
    FocusDirection.Up,
    FocusDirection.Down,
    FocusDirection.Left,
    FocusDirection.Right,
)

/** A panel's width unless asked otherwise: the metronome's, as its mock-up (280 dp). */
val FLOATING_PANEL_WIDTH = 280.dp

/** Between the panel's edge and its parts. */
val FLOATING_PANEL_PADDING = 8.dp

private const val PANEL_IN_MILLIS = 150
private const val PANEL_OUT_MILLIS = 120

/** Between the panel and its anchor. */
private val PANEL_GAP = 8.dp

/** The panel keeps this far from the layer's edges. */
private val PANEL_MARGIN = 8.dp
private val PANEL_LIFT = 12.dp
private const val LIGHT_SHADOW = 0.3f
private const val DARK_SHADOW = 0.6f

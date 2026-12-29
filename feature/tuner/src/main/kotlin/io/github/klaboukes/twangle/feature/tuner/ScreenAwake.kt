package io.github.klaboukes.twangle.feature.tuner

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.klaboukes.twangle.core.designsystem.rememberScreenReaderFocus
import io.github.klaboukes.twangle.core.designsystem.rememberTouchExploration
import io.github.klaboukes.twangle.core.designsystem.screenReaderFocus
import io.github.klaboukes.twangle.core.dsp.awake.ScreenAwakePhase
import io.github.klaboukes.twangle.core.dsp.awake.ScreenAwakeRule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Keep screen on's quiet timer on the screen ([ScreenAwakeRule], on the phone's clock): [phase]
 * says whether the screen is held on, the warning shows, or the phone's own timeout has it.
 */
@Stable
internal class ScreenAwake(private val rule: ScreenAwakeRule, private val clock: () -> Long) {
    var phase by mutableStateOf(rule.phase(clock()))
        private set

    // Goes up when activity ends the warning or the screen's release, so [run]'s wait starts afresh.
    private var restarts by mutableIntStateOf(0)

    fun touched() {
        rule.touched(clock())
        update()
    }

    fun heard(state: TunerUiState) {
        rule.heard(soundOf(state), clock())
        update()
    }

    /**
     * Gives the warning [ScreenAwakeRule.SCREEN_READER_WARNING_MILLIS] while [screenReader] is on (Phase 99), else its
     * usual length; the phase follows at once.
     */
    fun warnLonger(screenReader: Boolean) {
        val millis = if (screenReader) ScreenAwakeRule.SCREEN_READER_WARNING_MILLIS else ScreenAwakeRule.DEFAULT_WARNING_MILLIS
        if (rule.warningMillis == millis) return
        rule.warningMillis = millis
        phase = rule.phase(clock())
        restarts++
    }

    /** How much of the warning is left now, 1 to 0. */
    fun warningLeft(): Float = rule.warningLeft(clock())

    private fun update() {
        val was = phase
        phase = rule.phase(clock())
        if (was != ScreenAwakePhase.ON) restarts++
    }

    /** Moves [phase] on as the quiet time passes; runs until cancelled. */
    suspend fun run() {
        snapshotFlow { restarts }.collectLatest {
            while (true) {
                val now = clock()
                phase = rule.phase(now)
                delay(rule.millisUntilChange(now) ?: break)
            }
        }
    }
}

/** What [state] tells [ScreenAwakeRule] of the player. */
internal fun soundOf(state: TunerUiState): ScreenAwakeRule.Sound = when (state) {
    is TunerUiState.Detected -> if (state.held) ScreenAwakeRule.Sound.QUIET else ScreenAwakeRule.Sound.SOUNDING
    is TunerUiState.StrumCheck, is TunerUiState.IntonationCheck -> ScreenAwakeRule.Sound.PLAYED
    is TunerUiState.Listening, is TunerUiState.Error, TunerUiState.PermissionRequired -> ScreenAwakeRule.Sound.QUIET
}

/**
 * A listening screen's [ScreenAwake] (the tuner's, the pitch trail's), fed every state of [readings] while [enabled]
 * (Keep screen on, with the microphone allowed). Turning on, and the app coming back to the screen, start the quiet
 * time afresh.
 * While [screenReader] is on the warning lasts longer ([ScreenAwake.warnLonger]).
 */
@Composable
internal fun rememberScreenAwake(readings: State<TunerUiState>, enabled: Boolean, screenReader: Boolean = false): ScreenAwake {
    val awake = remember { ScreenAwake(ScreenAwakeRule(SystemClock.elapsedRealtime())) { SystemClock.elapsedRealtime() } }
    LaunchedEffect(awake, screenReader) { awake.warnLonger(screenReader) }
    LaunchedEffect(awake, enabled) {
        if (!enabled) return@LaunchedEffect
        awake.touched()
        awake.run()
    }
    LaunchedEffect(awake, readings) { snapshotFlow { readings.value }.collect(awake::heard) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, awake) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) awake.touched() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return awake
}

/**
 * Tells [awake] of every touch on this element or anything in it, and every key pressed there, before its children
 * see it and without taking it from them: a tap on a string still picks the string.
 */
internal fun Modifier.touchesKeepAwake(awake: ScreenAwake): Modifier = this
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) awake.touched()
        false
    }
    .pointerInput(awake) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            awake.touched()
        }
    }

/** [ScreenOffWarning] at the bottom of a screen that listens (the tuner, the pitch trail), over all else, while [awake] warns. */
@Composable
internal fun BoxScope.ScreenOffWarningOver(awake: ScreenAwake, enabled: Boolean, animationsOff: Boolean) {
    val fade = if (animationsOff) 0 else WARNING_FADE_MILLIS
    AnimatedVisibility(
        visible = enabled && awake.phase == ScreenAwakePhase.WARNING,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(1f),
        enter = fadeIn(tween(fade)),
        exit = fadeOut(tween(fade)),
    ) {
        ScreenOffWarning(left = awake::warningLeft, onKeepOn = awake::touched, animationsOff = animationsOff)
    }
}

/** How long Keep screen on's warning takes to fade in and out. */
private const val WARNING_FADE_MILLIS = 400

/**
 * The last seconds' warning before the screen is let go: "Screen turns off soon", "Tap to keep it
 * on", and a thin bar that empties as [left] (1 to 0) runs down; [onKeepOn] on a tap. TalkBack
 * reads it as it shows. With [animationsOff] the bar steps once a second instead of gliding.
 *
 * With a screen reader on (Phase 99) its second line says "Play a string or double-tap to keep it on": TalkBack's
 * exploring is no touch ([touchesKeepAwake] never hears it), and a played string keeps the screen on too. It then
 * takes TalkBack's focus as it shows, so it is said and a double-tap anywhere keeps the screen on, and once more
 * halfway through its longer time ([WARNING_SAID_AGAIN_MILLIS]), since a swipe cuts it off; it is no live region then,
 * so it is never said twice at once.
 */
@Composable
internal fun ScreenOffWarning(left: () -> Float, onKeepOn: () -> Unit, animationsOff: Boolean, modifier: Modifier = Modifier) {
    val focus = rememberScreenReaderFocus()
    val screenReader = rememberTouchExploration()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(focus, screenReader) {
        if (!screenReader) return@LaunchedEffect
        focus.bring()
        delay(WARNING_SAID_AGAIN_MILLIS)
        // Wherever TalkBack's focus went meanwhile, the input focus stayed here: let go of it, so taking it again is
        // a change TalkBack hears and follows.
        focusManager.clearFocus(force = true)
        focus.bring()
    }
    Surface(
        onClick = onKeepOn,
        modifier = modifier
            .padding(16.dp)
            .widthIn(max = 360.dp)
            .testTag(TunerTestTags.SCREEN_OFF_WARNING)
            .screenReaderFocus(focus)
            .semantics { if (!screenReader) liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.tuner_screen_off_soon),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(if (screenReader) R.string.tuner_screen_off_keep_on_screen_reader else R.string.tuner_screen_off_keep_on),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            DrainingBar(left, animationsOff)
        }
    }
}

/**
 * With a screen reader on, the warning is said again this long after it showed: halfway through its time, with
 * 15 s left to find the string, steady rather than repeated.
 */
internal const val WARNING_SAID_AGAIN_MILLIS = ScreenAwakeRule.SCREEN_READER_WARNING_MILLIS / 2

/** A thin bar, full at [left] 1 and empty at 0, emptying towards the start; redrawn without recomposing. */
@Composable
private fun DrainingBar(left: () -> Float, animationsOff: Boolean) {
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(animationsOff) {
        while (true) {
            if (animationsOff) {
                delay(1_000)
                frame++
            } else {
                withFrameMillis { frame = it }
            }
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.2f))
            .drawBehind {
                frame // Redraws with every frame (or second).
                val width = size.width * left()
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(color, topLeft = Offset(x, 0f), size = Size(width, size.height))
            },
    )
}

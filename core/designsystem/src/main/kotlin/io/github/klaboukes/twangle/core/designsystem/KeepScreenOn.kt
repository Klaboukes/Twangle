package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.klaboukes.twangle.core.dsp.awake.ScreenAwakeRule
import kotlinx.coroutines.delay

/** Keeps the screen from dimming and locking while this is in the composition (the metronome or the drone sounding). */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Keeps the screen on ([KeepScreenOn]) for a Practice tool that listens while both hands are on the instrument (Ear
 * training's Play it back, Chords' Listen), as long as something is played: until [quietMillis] after [played] last
 * changed (a value that changes with every note or chord heard) or the app's window last came in front. Then the phone's
 * own timeout has it, so a phone forgotten on a music stand goes dark, as the tuner's does
 * ([ScreenAwakeRule.DEFAULT_QUIET_MILLIS]; no warning here). Only while [enabled]: the Keep screen on setting.
 */
@Composable
fun KeepScreenOnWhilePlayed(enabled: Boolean, played: Any?, quietMillis: Long = ScreenAwakeRule.DEFAULT_QUIET_MILLIS) {
    if (!enabled) return
    val inFront = LocalWindowInfo.current.isWindowFocused
    var quiet by remember { mutableStateOf(false) }
    LaunchedEffect(played, inFront, quietMillis) {
        quiet = false
        delay(quietMillis)
        quiet = true
    }
    if (!quiet) KeepScreenOn()
}

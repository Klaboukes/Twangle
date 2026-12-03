package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable

/**
 * What `WindowInsets.safeDrawing` keeps clear of, but with the system bars' room kept while they are hidden: the room
 * they take when shown. Focus mode's full screen hides the bars and shows them again with the tuner's controls, and the
 * bars come and go a little after the app asks; laid out with these, a screen showing the bars again is laid out once,
 * where safeDrawing laid it out without them first and again as they slid in (2026-12-03, the owner's "two steps").
 * [hidden] (the screen knows the bars are going or gone) gives only the camera cutout, so the screen takes the room at
 * once too. Where nothing hides the bars this is safeDrawing.
 */
val steadySafeDrawing: WindowInsets
    // The bars' room ignoring whether they show (Android 11+; older Androids give the bars' room as it is).
    @OptIn(ExperimentalLayoutApi::class)
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).union(WindowInsets.ime)

/** [steadySafeDrawing], or with [barsHidden] only the camera cutout (and a keyboard). */
@Composable
fun steadySafeDrawing(barsHidden: Boolean): WindowInsets =
    if (barsHidden) WindowInsets.displayCutout.union(WindowInsets.ime) else steadySafeDrawing

package io.github.klaboukes.twangle.core.designsystem

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

/**
 * What `WindowInsets.safeDrawing` keeps clear of, but with the system bars' room kept while they are hidden: the room
 * they take when shown. Focus mode's full screen hides the bars and shows them again with the tuner's controls, and the
 * bars come and go a little after the app asks; laid out with these, a screen showing the bars again is laid out once,
 * where safeDrawing laid it out without them first and again as they slid in (2026-12-03, the owner's "two steps").
 * With `barsHidden` (the screen knows the bars are going or gone) only the camera cutout is kept, so the screen takes the
 * room at once too. Where nothing hides the bars this is safeDrawing.
 */
val steadySafeDrawing: WindowInsets
    // The bars' room ignoring whether they show (Android 11+; older Androids give the bars' room as it is).
    @OptIn(ExperimentalLayoutApi::class)
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).union(WindowInsets.ime)

/**
 * [steadySafeDrawing], or with [barsHidden] only the camera cutout (and a keyboard). Not in a window that shares the
 * screen ([sharesScreen]: split screen, a free-form or pop-up window): Android may keep the bars there whatever the app
 * asks (stock Android 12 and later keeps them while such a window shows; MIUI hides them over its top half, seen on the
 * Xiaomi 12X, 2026-12-04), so there the bars' room follows the bars as they really are, and the top of the screen never
 * lies under a status or caption bar that stayed.
 */
@Composable
fun steadySafeDrawing(barsHidden: Boolean, sharesScreen: Boolean = windowSharesScreen()): WindowInsets = when {
    !barsHidden -> steadySafeDrawing
    sharesScreen -> WindowInsets.safeDrawing
    else -> WindowInsets.displayCutout.union(WindowInsets.ime)
}

/** Whether the app's window shares the screen with others: split screen, a free-form or pop-up window. */
@Composable
fun windowSharesScreen(): Boolean {
    val activity = LocalActivity.current
    // A window going into or out of split screen changes the configuration (its size), which asks again.
    val configuration = LocalConfiguration.current
    return remember(activity, configuration) { activity?.isInMultiWindowMode == true }
}

package io.github.klaboukes.twangle.app

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowInsets as PlatformInsets
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** A rectangle or the thickness of each side, in pixels. */
internal data class Edges(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        val NONE = Edges(0, 0, 0, 0)
    }
}

/**
 * How far the system bars along the screen's edges ([bars], their thickness at each edge of [screen]) reach into
 * [window], at each of its sides. A window wholly inside the bars' frame gets [Edges.NONE].
 */
internal fun barsOverlap(screen: Edges, bars: Edges, window: Edges): Edges = Edges(
    left = (screen.left + bars.left - window.left).coerceIn(0, bars.left),
    top = (screen.top + bars.top - window.top).coerceIn(0, bars.top),
    right = (window.right - (screen.right - bars.right)).coerceIn(0, bars.right),
    bottom = (window.bottom - (screen.bottom - bars.bottom)).coerceIn(0, bars.bottom),
)

/**
 * Keeps every screen clear of system bars that a free-form or pop-up window lies under without Android saying so.
 * Android tells such a window of no system bars at all (stock Android's free-form windows, Samsung's pop-up windows:
 * the Galaxy S26 said 0 where its navigation bar covered the window's bottom 142 px, 2026-12-04), so the tab bar's
 * buttons lay under the phone's Back and Home. Here the bars' room on the whole screen (`maximumWindowMetrics`, which
 * still has them) is laid over where the window is, and what they cover is added to the navigation and status bars
 * the window's views are told of, so `safeDrawing` keeps clear of it on every screen. Moving or resizing the window
 * lays it out again, which asks for this again when the overlap changed. Outside such a window, and below Android 11
 * (no `maximumWindowMetrics`), nothing changes.
 */
internal fun Activity.keepClearOfUnreportedBars() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val content = findViewById<View>(android.R.id.content)
    var applied = Pair(Edges.NONE, Edges.NONE)

    fun overlaps(): Pair<Edges, Edges> {
        if (!isInMultiWindowMode) return Pair(Edges.NONE, Edges.NONE)
        val screen = windowManager.maximumWindowMetrics
        val window = windowManager.currentWindowMetrics.bounds
        val screenEdges = screen.bounds.let { Edges(it.left, it.top, it.right, it.bottom) }
        val windowEdges = Edges(window.left, window.top, window.right, window.bottom)
        fun over(type: Int) = screen.windowInsets.getInsets(type).let {
            barsOverlap(screenEdges, Edges(it.left, it.top, it.right, it.bottom), windowEdges)
        }
        return Pair(over(PlatformInsets.Type.navigationBars()), over(PlatformInsets.Type.statusBars()))
    }

    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
        applied = overlaps()
        val (navigation, status) = applied
        if (navigation == Edges.NONE && status == Edges.NONE) return@setOnApplyWindowInsetsListener insets
        val builder = WindowInsetsCompat.Builder(insets)
        for ((type, over) in listOf(
            WindowInsetsCompat.Type.navigationBars() to navigation,
            WindowInsetsCompat.Type.statusBars() to status,
        )) {
            if (over == Edges.NONE) continue
            val room = Insets.of(over.left, over.top, over.right, over.bottom)
            builder.setInsets(type, Insets.max(insets.getInsets(type), room))
            builder.setInsetsIgnoringVisibility(type, Insets.max(insets.getInsetsIgnoringVisibility(type), room))
        }
        builder.build()
    }
    content.viewTreeObserver.addOnGlobalLayoutListener {
        if (overlaps() != applied) content.requestApplyInsets()
    }
}

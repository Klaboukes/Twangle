package io.github.klaboukes.twangle.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingWindowInsetsTest {
    // The Galaxy S26 upright: 1080 x 2340, a 144 px navigation bar along the bottom (2026-12-04).
    private val screen = Edges(0, 0, 1080, 2340)
    private val navigationBar = Edges(0, 0, 0, 144)

    @Test
    fun `a pop-up window down to the screen's bottom is under the navigation bar`() {
        // The window as the S26 put it: from under the status bar to 2 px above the screen's bottom.
        assertEquals(Edges(0, 0, 0, 142), barsOverlap(screen, navigationBar, Edges(0, 115, 1026, 2338)))
    }

    @Test
    fun `a pop-up window above the navigation bar keeps all its room`() {
        assertEquals(Edges.NONE, barsOverlap(screen, navigationBar, Edges(100, 300, 900, 1800)))
    }

    @Test
    fun `a window dragged partly off the screen is covered by the bar's height at most`() {
        assertEquals(Edges(0, 0, 0, 144), barsOverlap(screen, navigationBar, Edges(39, 728, 1065, 2951)))
    }

    @Test
    fun `a navigation bar at the side on its side covers only a window reaching it`() {
        val sideways = Edges(0, 0, 2340, 1080)
        val sideBar = Edges(0, 0, 144, 0)
        assertEquals(Edges(0, 0, 60, 0), barsOverlap(sideways, sideBar, Edges(1000, 100, 2256, 1000)))
        assertEquals(Edges.NONE, barsOverlap(sideways, sideBar, Edges(1000, 100, 2196, 1000)))
    }

    @Test
    fun `a bar along the left edge and the status bar along the top`() {
        val bars = Edges(126, 115, 0, 0)
        assertEquals(Edges(26, 15, 0, 0), barsOverlap(screen, bars, Edges(100, 100, 900, 1800)))
    }
}

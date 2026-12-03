package io.github.klaboukes.twangle.feature.tuner.components

import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.settings.TunerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RulerGeometryTest {

    private val step = 58f
    private val pointer = 175f

    @Test
    fun `the reading sits at the target note plus its cents`() {
        assertEquals(40f, rulerPosition(40, 0f), 0f)
        assertEquals(40.25f, rulerPosition(40, 25f), 1e-6f)
        assertEquals(39.88f, rulerPosition(40, -12f), 1e-6f)
        // Guitar mode can be far off the string: E2 three semitones sharp sits on G2.
        assertEquals(43f, rulerPosition(40, 300f), 1e-6f)
    }

    @Test
    fun `the heard note is the one nearest the reading`() {
        assertEquals(40, rulerHeardMidi(40f))
        assertEquals(40, rulerHeardMidi(40.49f))
        assertEquals(41, rulerHeardMidi(40.5f))
        assertEquals(40, rulerHeardMidi(39.51f))
        assertEquals(43, rulerHeardMidi(rulerPosition(40, 300f)))
    }

    @Test
    fun `in tune the heard note's mark is under the pointer`() {
        assertEquals(pointer, rulerNoteX(40, rulerPosition(40, 0f), pointer, step), 0f)
        // Its neighbours a step to each side.
        assertEquals(pointer - step, rulerNoteX(39, 40f, pointer, step), 1e-3f)
        assertEquals(pointer + step, rulerNoteX(41, 40f, pointer, step), 1e-3f)
    }

    @Test
    fun `a sharp note slides the scale left, a flat one right, at the plain rate`() {
        // 25 cents sharp: the note's mark a quarter step left of the pointer, so the pointer stands right of it.
        assertEquals(pointer - step / 4f, rulerNoteX(40, rulerPosition(40, 25f), pointer, step), 1e-3f)
        assertEquals(pointer + step / 4f, rulerNoteX(40, rulerPosition(40, -25f), pointer, step), 1e-3f)
        // No zoom round the pointer (since 2026-12-03): 10 cents moves the scale a tenth of a step, near or far.
        assertEquals(step / 10f, rulerNoteX(40, 40f, pointer, step) - rulerNoteX(40, 40.1f, pointer, step), 1e-3f)
        assertEquals(step / 10f, rulerNoteX(44, 40f, pointer, step) - rulerNoteX(44, 40.1f, pointer, step), 1e-3f)
        // Half way between E and F the pointer is half way between their marks.
        val between = rulerPosition(40, 50f)
        assertEquals(pointer, (rulerNoteX(40, between, pointer, step) + rulerNoteX(41, between, pointer, step)) / 2f, 1e-3f)
    }

    @Test
    fun `sharps and flats are the piano's black keys`() {
        // C4 to B4: C C♯ D D♯ E F F♯ G G♯ A A♯ B.
        val black = (60..71).filter { rulerIsAccidental(it) }
        assertEquals(listOf(61, 63, 66, 68, 70), black)
        // The same in every octave, and below MIDI 0.
        assertTrue(rulerIsAccidental(61 - 48))
        assertTrue(rulerIsAccidental(-11))
        assertTrue(!rulerIsAccidental(40))
    }

    @Test
    fun `the string's target is a dot on the ruler, an arrow past either end`() {
        val width = 360f
        val room = 16f
        assertEquals(TARGET_ON_RULER, rulerTargetSide(180f, width, room))
        assertEquals(TARGET_ON_RULER, rulerTargetSide(room, width, room))
        assertEquals(TARGET_ON_RULER, rulerTargetSide(width - room, width, room))
        assertEquals(TARGET_LEFT, rulerTargetSide(room - 1f, width, room))
        assertEquals(TARGET_LEFT, rulerTargetSide(-500f, width, room))
        assertEquals(TARGET_RIGHT, rulerTargetSide(width - room + 1f, width, room))
        // The low E sounding as G: E2 three steps left of the pointer, off a ruler 360 wide.
        assertEquals(TARGET_LEFT, rulerTargetSide(rulerNoteX(40, rulerPosition(40, 300f), width / 2f, 72f), width, room))
        // 8 cents flat: E2 just right of the pointer, so the string goes up.
        val near = rulerNoteX(40, rulerPosition(40, -8f), width / 2f, 72f)
        assertEquals(TARGET_ON_RULER, rulerTargetSide(near, width, room))
        assertTrue(near > width / 2f)
    }

    @Test
    fun `the target's dot goes as the pointer reaches it`() {
        assertEquals(0f, rulerTargetDotShown(0f, 3f, 9f), 0f)
        assertEquals(0f, rulerTargetDotShown(-3f, 3f, 9f), 0f)
        assertEquals(0.5f, rulerTargetDotShown(6f, 3f, 9f), 1e-6f)
        assertEquals(0.5f, rulerTargetDotShown(-6f, 3f, 9f), 1e-6f)
        assertEquals(1f, rulerTargetDotShown(9f, 3f, 9f), 0f)
        assertEquals(1f, rulerTargetDotShown(-200f, 3f, 9f), 0f)
    }

    @Test
    fun `every note whose name can show is drawn, and few more`() {
        val width = 350f
        for (position in listOf(40f, 40.3f, 40.5f, 40.99f, 63.2f)) {
            val first = rulerFirstMidi(position, width, step)
            val last = rulerLastMidi(position, width, step)
            // The first and last are off the ruler (their names half a step wide may still reach in)…
            assertTrue(rulerNoteX(first, position, width / 2f, step) <= -step / 2f)
            assertTrue(rulerNoteX(last, position, width / 2f, step) >= width + step / 2f)
            // …and only a few semitones are drawn.
            assertTrue(last - first <= width / step + 4)
        }
    }

    @Test
    fun `the heard note is big and its neighbours small, growing and shrinking as the scale slides`() {
        assertEquals(1f, rulerEmphasis(40, 40f), 0f)
        assertEquals(1f, rulerEmphasis(40, 40.2f), 0f)
        assertEquals(0f, rulerEmphasis(41, 40f), 0f)
        assertEquals(0f, rulerEmphasis(39, 40.1f), 0f)
        // Half way both are the same size, between small and big.
        val half = rulerEmphasis(40, 40.5f)
        assertEquals(half, rulerEmphasis(41, 40.5f), 1e-6f)
        assertTrue(half in 0.1f..0.9f)
        // Smaller the further it is.
        var last = 1f
        for (i in 0..20) {
            val e = rulerEmphasis(40, 40f + i * 0.05f)
            assertTrue("$i", e <= last)
            last = e
        }
    }

    @Test
    fun `names fade out at the ruler's ends`() {
        assertEquals(1f, rulerEdgeFade(175f, 350f, 32f), 0f)
        assertEquals(0.5f, rulerEdgeFade(16f, 350f, 32f), 1e-6f)
        assertEquals(0.5f, rulerEdgeFade(334f, 350f, 32f), 1e-6f)
        assertEquals(0f, rulerEdgeFade(-5f, 350f, 32f), 0f)
        assertEquals(0f, rulerEdgeFade(360f, 350f, 32f), 0f)
    }

    @Test
    fun `in high contrast a name at the ends shows whole or not at all`() {
        for (x in listOf(0f, 4f, 15.9f, 334.1f, 346f, 350f)) {
            assertEquals("hidden at $x, where Ink would show it under half", 0f, rulerEdgeFade(x, 350f, 32f, hard = true), 0f)
        }
        for (x in listOf(16f, 20f, 31f, 175f, 319f, 334f)) {
            assertEquals("whole at $x, never faded", 1f, rulerEdgeFade(x, 350f, 32f, hard = true), 0f)
        }
        assertEquals("focus mode's clear zone still holds", 0f, rulerEdgeFade(70f, 800f, 32f, clear = 64f, hard = true), 0f)
        assertEquals(1f, rulerEdgeFade(80f, 800f, 32f, clear = 64f, hard = true), 0f)
    }

    @Test
    fun `focus mode keeps the ends clear, then the names fade in`() {
        assertEquals("under the exit button", 0f, rulerEdgeFade(740f, 800f, 32f, clear = 64f), 0f)
        assertEquals("at the clear zone's edge", 0f, rulerEdgeFade(64f, 800f, 32f, clear = 64f), 0f)
        assertEquals(0.5f, rulerEdgeFade(80f, 800f, 32f, clear = 64f), 1e-6f)
        assertEquals(0.5f, rulerEdgeFade(720f, 800f, 32f, clear = 64f), 1e-6f)
        assertEquals(1f, rulerEdgeFade(400f, 800f, 32f, clear = 64f), 0f)
        assertEquals("no fade, a hard edge", 1f, rulerEdgeFade(70f, 800f, 0f, clear = 64f), 0f)
        assertEquals(0f, rulerEdgeFade(60f, 800f, 0f, clear = 64f), 0f)
    }

    @Test
    fun `the names follow the notation setting`() {
        val standard = Tunings.STANDARD
        assertEquals(listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"), rulerNames(Notation.SHARPS, standard, guitar = true))
        assertEquals("D♭", rulerNames(Notation.FLATS, standard, guitar = false)[1])
        assertEquals("Sol♯", rulerNames(Notation.SOLFEGE, standard, guitar = false)[8])
        assertEquals("H", rulerNames(Notation.GERMAN, standard, guitar = false)[11])
        assertEquals("B", rulerNames(Notation.GERMAN, Tunings.HALF_STEP_DOWN, guitar = true)[10])
    }

    @Test
    fun `a string keeps its tuning's spelling, Any note the notation's`() {
        // Half step down is spelled with flats: E♭ A♭ D♭ G♭ B♭ E♭.
        assertEquals("E♭", rulerNames(Notation.SHARPS, Tunings.HALF_STEP_DOWN, guitar = true)[3])
        assertEquals("D♯", rulerNames(Notation.SHARPS, Tunings.HALF_STEP_DOWN, guitar = false)[3])
        assertEquals("Mi♭", rulerNames(Notation.SOLFEGE, Tunings.HALF_STEP_DOWN, guitar = true)[3])
    }

    @Test
    fun `quiet, the ruler rests on a locked string, else the last note, else the first string or A4`() {
        val standard = Tunings.STANDARD
        assertEquals(45, rulerRestMidi(TunerMode.AUTO, standard, locked = 1, lastHeard = 52))
        assertEquals(52, rulerRestMidi(TunerMode.AUTO, standard, locked = null, lastHeard = 52))
        assertEquals(40, rulerRestMidi(TunerMode.AUTO, standard, locked = null, lastHeard = null))
        assertEquals(69, rulerRestMidi(TunerMode.CHROMATIC, standard, locked = null, lastHeard = null))
        assertEquals(61, rulerRestMidi(TunerMode.CHROMATIC, standard, locked = null, lastHeard = 61))
    }
}

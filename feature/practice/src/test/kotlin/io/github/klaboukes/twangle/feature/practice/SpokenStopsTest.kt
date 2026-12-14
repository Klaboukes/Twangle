package io.github.klaboukes.twangle.feature.practice

import io.github.klaboukes.twangle.core.designsystem.StringOrdinals
import io.github.klaboukes.twangle.core.dsp.chord.Chord
import io.github.klaboukes.twangle.core.dsp.chord.ChordQuality
import io.github.klaboukes.twangle.core.dsp.chord.ChordShapeFinder
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.PitchClass
import io.github.klaboukes.twangle.core.dsp.music.Tunings
import io.github.klaboukes.twangle.core.dsp.scale.Scale
import io.github.klaboukes.twangle.core.dsp.scale.ScaleFinder
import io.github.klaboukes.twangle.core.dsp.scale.ScaleType
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The chord chart and the scale neck in TalkBack's stops (Phase 99): the name (with the shape's number, or the scale's
 * notes), a chart's barre, then one per string from the thickest, each over its own place on the drawing.
 */
class SpokenStopsTest {

    private val chartWords = ChartWords(
        separator = ", ",
        shape = "%1\$s, shape %2\$d of %3\$d",
        string = "%1\$s string, %2\$s",
        muted = "%1\$s, not played",
        open = "%1\$s, open",
        fret = "%1\$s, fret %2\$d, finger %3\$d, %4\$s",
        barre = "barre, fret %2\$d, finger %1\$d, strings %3\$s to %4\$s",
        locale = Locale.ENGLISH,
        ordinals = StringOrdinals(listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")),
    )

    private val scaleWords = ScaleWords(
        separator = ", ",
        notes = "%1\$s, notes %2\$s",
        string = "%1\$s string, %2\$s",
        open = "open %1\$s",
        fret = "fret %1\$d %2\$s",
        root = "%1\$s, root",
        locale = Locale.ENGLISH,
        colour = "%1\$s, colour note",
        ordinals = StringOrdinals(listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")),
    )

    private val say: (String) -> String = { it.replace("♭", " flat").replace("♯", " sharp") }

    private fun first(root: PitchClass, quality: ChordQuality) = ChordShapeFinder.shapesOf(Chord.of(root, quality), Tunings.STANDARD).first()

    @Test
    fun `a chart is its name with the shape's number, then a piece per string`() {
        val c = first(PitchClass.C, ChordQuality.MAJOR)
        val pieces = chartPieces(c, 0, 6, Tunings.STANDARD, Notation.SHARPS, "C major", chartWords, say)
        assertEquals("C major, shape 1 of 6", pieces.name)
        assertNull("no barre", pieces.barre)
        assertEquals(
            listOf(
                "sixth string, E 2, not played",
                "fifth string, A 2, fret 3, finger 3, C",
                "fourth string, D 3, fret 2, finger 2, E",
                "third string, G 3, open",
                "second string, B 3, fret 1, finger 1, C",
                "first string, E 4, open",
            ),
            pieces.strings,
        )
        assertEquals("the pieces read on read as the whole chart did", spokenChart(c, 0, 6, Tunings.STANDARD, Notation.SHARPS, "C major", chartWords, say), pieces.joined(", "))
    }

    @Test
    fun `a barre is a piece of its own, after the name`() {
        val f = first(PitchClass.F, ChordQuality.MAJOR)
        val pieces = chartPieces(f, 0, 3, Tunings.STANDARD, Notation.SHARPS, "F major", chartWords, say)
        assertEquals(listOf("F major, shape 1 of 3", "barre, fret 1, finger 1, strings E 2 to E 4", "sixth string, E 2, fret 1, finger 1, F"), pieces.pieces.take(3))
        assertEquals(8, pieces.pieces.size)
    }

    @Test
    fun `the chart's stops lie over what they say, the name over all of it and live`() {
        val f = first(PitchClass.F, ChordQuality.MAJOR)
        for (mirrored in listOf(false, true)) {
            val geometry = ChartGeometry(6, mirrored = mirrored)
            val stops = chartStops(chartPieces(f, 0, 3, Tunings.STANDARD, Notation.SHARPS, "F major", chartWords, say), f, geometry, nameLive = true)
            assertEquals(listOf(PracticeTestTags.SPOKEN_NAME, PracticeTestTags.SPOKEN_BARRE) + (0 until 6).map { PracticeTestTags.spokenString(it) }, stops.map { it.tag })
            val name = stops[0]
            assertTrue("the name is live", name.live)
            assertEquals("over the whole chart", geometry.width to geometry.height, name.rect.width to name.rect.height)
            assertFalse("the strings aren't live", stops.drop(1).any { it.live })
            for (string in 0 until 6) {
                val stop = stops[2 + string]
                assertEquals("string $string mirrored $mirrored centred on its line", geometry.stringX(string), stop.rect.center.x, 1e-4f)
                assertEquals("the whole height", geometry.height, stop.rect.height, 1e-4f)
            }
            val strips = stops.drop(2).map { it.rect }
            for (i in strips.indices) for (j in i + 1 until strips.size) assertFalse("strings $i and $j don't overlap", strips[i].overlaps(strips[j]))
            val barre = stops[1].rect
            assertTrue("the barre over the first fret row", barre.top < geometry.rowY(0) && barre.bottom > geometry.rowY(0))
            assertTrue("from the low E to the high E", barre.left < geometry.gridLeft && barre.right > geometry.gridRight)
        }
    }

    @Test
    fun `a scale is its name with its notes, then a piece per string`() {
        val scale = Scale(PitchClass.A, ScaleType.MINOR_PENTATONIC)
        val notes = ScaleFinder.notesOf(scale, Tunings.STANDARD)
        val pieces = scalePieces(scale, notes, Tunings.STANDARD, Notation.SHARPS, "A minor pentatonic", scaleWords, say)
        assertEquals("A minor pentatonic, notes A, C, D, E, G", pieces.name)
        assertEquals(6, pieces.strings.size)
        assertEquals("sixth string, E 2, open E, fret 3 G, fret 5 A, root, fret 8 C, fret 10 D, fret 12 E", pieces.strings[0])
        assertEquals("fifth string, A 2, open A, root, fret 3 C, fret 5 D, fret 7 E, fret 10 G, fret 12 A, root", pieces.strings[1])
        assertEquals(spokenScale(scale, notes, Tunings.STANDARD, Notation.SHARPS, "A minor pentatonic", scaleWords, say), pieces.joined(", "))
    }

    @Test
    fun `the neck's stops run along each string whichever way it lies, the thickest first`() {
        val scale = Scale(PitchClass.A, ScaleType.MINOR_PENTATONIC)
        val pieces = scalePieces(scale, ScaleFinder.notesOf(scale, Tunings.STANDARD), Tunings.STANDARD, Notation.SHARPS, "A minor pentatonic", scaleWords, say)
        for (mirrored in listOf(false, true)) for (lie in NeckLie.entries) {
            val geometry = NeckGeometry(6, mirrored = mirrored)
            val stops = neckStops(pieces, geometry, lie)
            assertEquals(listOf(PracticeTestTags.SPOKEN_NAME) + (0 until 6).map { PracticeTestTags.spokenString(it) }, stops.map { it.tag })
            assertFalse("none is live: the name button says a new scale", stops.any { it.live })
            assertEquals(geometry.width(lie) to geometry.height(lie), stops[0].rect.width to stops[0].rect.height)
            for (string in 0 until 6) {
                val rect = stops[1 + string].rect
                // A note on this string, at the 5th fret, lies inside its strip and no other.
                val dot = geometry.point(lie, geometry.fretMiddle(5), geometry.stringLine(string))
                for (other in 0 until 6) {
                    assertEquals("$lie mirrored $mirrored: fret 5 of string $string in strip $other", other == string, stops[1 + other].rect.contains(dot))
                }
                val along = if (lie == NeckLie.SIDEWAYS) rect.width else rect.height
                assertEquals("$lie: the whole length", geometry.along, along, 1e-4f)
            }
        }
    }
}

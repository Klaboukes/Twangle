package io.github.klaboukes.twangle.core.dsp.music

import io.github.klaboukes.twangle.core.dsp.synth.StringVoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class InstrumentTest {

    private val mapper = NoteMapper()

    @Test
    fun `presets have the expected notes in string order`() {
        val expected = mapOf(
            "guitar_12_standard" to "E2 A2 D3 G3 B3 E4",
            "guitar_7_standard" to "B1 E2 A2 D3 G3 B3 E4",
            "guitar_8_standard" to "F#1 B1 E2 A2 D3 G3 B3 E4",
            "bass_4_standard" to "E1 A1 D2 G2",
            "bass_5_standard" to "B0 E1 A1 D2 G2",
            "ukulele_standard" to "G4 C4 E4 A4",
            "ukulele_low_g" to "G3 C4 E4 A4",
            "ukulele_baritone" to "D3 G3 B3 E4",
            "violin_standard" to "G3 D4 A4 E5",
            "viola_standard" to "C3 G3 D4 A4",
            "cello_standard" to "C2 G2 D3 A3",
            "mandolin_standard" to "G3 D4 A4 E5",
            "banjo_open_g" to "G4 D3 G3 B3 D4",
            "banjo_double_c" to "G4 C3 G3 C4 D4",
            "banjo_double_d" to "A4 D3 A3 D4 E4",
            "banjo_open_d" to "F#4 D3 F#3 A3 D4",
        )
        for ((id, notes) in expected) {
            val tuning = requireNotNull(Instruments.tuningById(id)) { id }
            assertEquals(id, notes, tuning.strings.joinToString(" "))
        }
    }

    @Test
    fun `instruments have the expected string counts`() {
        val expected = mapOf(
            Instruments.GUITAR to 6,
            Instruments.GUITAR_12 to 6,
            Instruments.GUITAR_7 to 7,
            Instruments.GUITAR_8 to 8,
            Instruments.BASS_4 to 4,
            Instruments.BASS_5 to 5,
            Instruments.UKULELE to 4,
            Instruments.VIOLIN to 4,
            Instruments.VIOLA to 4,
            Instruments.CELLO to 4,
            Instruments.MANDOLIN to 4,
            Instruments.BANJO_5 to 5,
        )
        assertEquals(expected.keys.toList(), Instruments.all)
        for ((instrument, count) in expected) {
            assertEquals(instrument.id, count, instrument.stringCount)
            for (tuning in instrument.tunings) assertEquals(tuning.id, count, tuning.stringCount)
        }
    }

    @Test
    fun `the six-string guitar keeps today's tunings, ids and default`() {
        assertSame(Tunings.all, Instruments.GUITAR.tunings)
        assertSame(Tunings.DEFAULT, Instruments.GUITAR.defaultTuning)
        assertSame(Instruments.GUITAR, Instruments.DEFAULT)
        assertSame(Instruments.GUITAR, Instruments.all.first())
        for (tuning in Tunings.all) assertSame(Instruments.GUITAR, Instruments.ofTuning(tuning.id))
    }

    @Test
    fun `ids are unique across instruments and tunings`() {
        assertEquals(Instruments.all.size, Instruments.all.map { it.id }.toSet().size)
        val tuningIds = Instruments.all.flatMap { it.tunings }.map { it.id }
        assertEquals(tuningIds.size, tuningIds.toSet().size)
    }

    @Test
    fun `lookups find every instrument and tuning and return null for unknown ids`() {
        for (instrument in Instruments.all) {
            assertSame(instrument, Instruments.byId(instrument.id))
            for (tuning in instrument.tunings) {
                assertSame(tuning, Instruments.tuningById(tuning.id))
                assertSame(tuning, instrument.tuningById(tuning.id))
                assertSame(instrument, Instruments.ofTuning(tuning.id))
            }
        }
        assertNull(Instruments.byId("banjo"))
        assertNull(Instruments.tuningById("not_a_tuning"))
        assertNull(Instruments.ofTuning("not_a_tuning"))
        assertNull(Instruments.GUITAR.tuningById("bass_4_standard"))
    }

    @Test
    fun `an instrument's range spans every preset`() {
        // Guitar's Standard starts at E2, but Open C reaches C2; the baritone ukulele reaches D3.
        val expected = mapOf(
            Instruments.GUITAR to ("C2" to "E4"),
            Instruments.GUITAR_12 to ("E2" to "E4"),
            Instruments.GUITAR_7 to ("B1" to "E4"),
            Instruments.GUITAR_8 to ("F#1" to "E4"),
            Instruments.BASS_4 to ("E1" to "G2"),
            Instruments.BASS_5 to ("B0" to "G2"),
            Instruments.UKULELE to ("D3" to "A4"),
            Instruments.VIOLIN to ("G3" to "E5"),
            Instruments.VIOLA to ("C3" to "A4"),
            Instruments.CELLO to ("C2" to "A3"),
            Instruments.MANDOLIN to ("G3" to "E5"),
            Instruments.BANJO_5 to ("C3" to "A4"),
        )
        for ((instrument, range) in expected) {
            assertEquals(instrument.id, range.first, instrument.lowestNote.toString())
            assertEquals(instrument.id, range.second, instrument.highestNote.toString())
        }
    }

    @Test
    fun `re-entrant ukulele's lowest note is not its first string`() {
        val standard = Instruments.UKULELE.defaultTuning
        assertEquals("C4", standard.lowestNote.toString())
        assertEquals("A4", standard.highestNote.toString())
        assertEquals("G3", Instruments.UKULELE.tuningById("ukulele_low_g")!!.lowestNote.toString())
        val baritone = Instruments.UKULELE.tuningById("ukulele_baritone")!!
        assertEquals("D3", baritone.lowestNote.toString())
        assertEquals(baritone.strings.first(), baritone.lowestNote)
    }

    @Test
    fun `lowest five-string bass note is B0 at about 30_9 Hz`() {
        assertEquals(30.8677f, mapper.frequencyOf(Instruments.BASS_5.lowestNote), 1e-3f)
        assertEquals(41.2034f, mapper.frequencyOf(Instruments.BASS_4.lowestNote), 1e-3f)
        assertEquals(659.2551f, mapper.frequencyOf(Instruments.VIOLIN.highestNote), 1e-2f)
    }

    @Test
    fun `the banjo's double D is double C with a capo at the 2nd fret`() {
        val doubleC = Instruments.BANJO_5.tuningById("banjo_double_c")!!
        val doubleD = Instruments.BANJO_5.tuningById("banjo_double_d")!!
        assertEquals(doubleC.strings.map { it.midi + 2 }, doubleD.strings.map { it.midi })
    }

    @Test
    fun `presets know how players spell them`() {
        assertEquals(Accidental.SHARP, Instruments.GUITAR_8.defaultTuning.spelling)
        assertEquals(Accidental.SHARP, Instruments.BANJO_5.tuningById("banjo_open_d")!!.spelling)
        for (instrument in Instruments.all - Instruments.GUITAR - Instruments.GUITAR_8) {
            for (tuning in instrument.tunings) if (tuning.id != "banjo_open_d") assertNull(tuning.id, tuning.spelling)
        }
    }

    @Test
    fun `each in-tune string of every preset is its own nearest string`() {
        for (instrument in Instruments.all) {
            for (tuning in instrument.tunings) {
                tuning.strings.forEachIndexed { i, note ->
                    val midi = mapper.midiOf(mapper.frequencyOf(note))
                    assertEquals("${tuning.id} string $i", i, tuning.nearestStringIndex(midi))
                    assertEquals("${tuning.id} string $i", 0f, tuning.centsFromString(midi, i), 0.01f)
                }
            }
        }
    }

    @Test
    fun `each instrument sounds like its own kind`() {
        for (instrument in Instruments.all) {
            val voice = instrument.voice
            val bowed = instrument.id in setOf("violin", "viola", "cello")
            assertEquals("${instrument.id} bowed", bowed, voice.bowed)
            assertEquals("${instrument.id} courses", if (instrument.id in setOf("mandolin", "guitar_12")) 2 else 1, voice.courses)
            assertEquals("${instrument.id} has a known voice", true, voice in StringVoices.all)
        }
        assertEquals(StringVoices.STEEL_GUITAR, Instruments.GUITAR.voice)
        assertEquals(StringVoices.STEEL_GUITAR, Instruments.GUITAR_8.voice)
        assertEquals(StringVoices.TWELVE_STRING, Instruments.GUITAR_12.voice)
        assertEquals(StringVoices.ELECTRIC_BASS, Instruments.BASS_5.voice)
        assertEquals(StringVoices.UKULELE, Instruments.UKULELE.voice)
        assertEquals(StringVoices.BANJO, Instruments.BANJO_5.voice)
        assertEquals(StringVoices.DEFAULT, Instruments.DEFAULT.voice)
    }

    @Test
    fun `invalid instruments are rejected`() {
        val four = Tuning("four", listOf(Note(40), Note(45), Note(50), Note(55)))
        assertThrows(IllegalArgumentException::class.java) { Instrument(" ", 4, listOf(four), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { Instrument("none", 4, emptyList(), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { Instrument("zero", 0, listOf(four), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { Instrument("wrong_count", 6, listOf(four), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { Instrument("twice", 4, listOf(four, four), StringVoices.STEEL_GUITAR) }
        val paired = four.copy(id = "paired", octaveCourses = setOf(0))
        assertThrows(IllegalArgumentException::class.java) { Instrument("mixed", 4, listOf(four, paired), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { four.copy(octaveCourses = setOf(4)) }
        val short = four.copy(id = "short", shortStrings = setOf(0))
        assertThrows(IllegalArgumentException::class.java) { Instrument("mixed_short", 4, listOf(four, short), StringVoices.STEEL_GUITAR) }
        assertThrows(IllegalArgumentException::class.java) { four.copy(shortStrings = setOf(-1)) }
    }

    @Test
    fun `the 12-string's lower four courses have an octave string, the top two are in unison`() {
        val twelve = Instruments.GUITAR_12
        assertEquals(setOf(0, 1, 2, 3), twelve.octaveCourses)
        assertEquals(listOf(true, true, true, true, false, false), (0 until 6).map(twelve.defaultTuning::hasOctaveString))
        // Tuned like the guitar, strung differently: no other instrument has octave strings.
        assertEquals(Tunings.STANDARD.strings, twelve.defaultTuning.strings)
        for (instrument in Instruments.all - twelve) assertEquals(instrument.id, emptySet<Int>(), instrument.octaveCourses)
        // A lowered 12-string keeps its pairs.
        assertEquals(twelve.octaveCourses, twelve.defaultTuning.lowered(2).octaveCourses)
    }

    @Test
    fun `a 12-string's octave string is its course's from the first note`() {
        val twelve = Instruments.GUITAR_12.defaultTuning
        // The octave strings sound E3 A3 D4 G4: each its own course, not the guitar's D, G, B or E string.
        listOf("E3" to 52, "A3" to 57, "D4" to 62, "G4" to 67).forEachIndexed { course, (octave, note) ->
            val midi = note.toFloat()
            assertEquals(octave, course, twelve.nearestStringIndex(midi))
            assertEquals(octave, 0f, twelve.distanceToString(midi, course), 1e-4f)
            // On the six-string guitar the same note is another string's, or off between two.
            assertEquals(octave, true, Tunings.STANDARD.nearestStringIndex(midi) != course)
        }
        // 20 cents sharp of the octave string is 20 cents off its course; the top two have none.
        assertEquals(0.2f, twelve.distanceToString(52.2f, 0), 1e-4f)
        assertEquals(12f, twelve.distanceToString(71f, 4), 1e-4f)
        assertEquals(5, twelve.nearestStringIndex(64f))
    }

    @Test
    fun `a 12-string lowered half a step is Half step down, like the guitar`() {
        val lowered = Instruments.GUITAR_12.defaultTuning.lowered(1)
        assertEquals(LoweredName.Preset(Tunings.HALF_STEP_DOWN), lowered.loweredName)
        assertEquals(Accidental.FLAT, lowered.spelling)
        assertEquals(LoweredName.Common(CommonTuning.C_STANDARD), Instruments.GUITAR_12.defaultTuning.lowered(4).loweredName)
    }

    @Test
    fun `the banjo's short fifth string comes first, in every tuning, lowered too`() {
        val banjo = Instruments.BANJO_5
        assertEquals(setOf(0), banjo.shortStrings)
        for (tuning in banjo.tunings) {
            assertEquals(tuning.id, setOf(0), tuning.shortStrings)
            assertEquals(tuning.id, true, tuning.hasShortString)
            // Re-entrant: the short string sounds above the fourth and third.
            assertEquals(tuning.id, true, tuning.strings[0].midi > tuning.strings[1].midi)
            assertEquals(tuning.id, setOf(0), tuning.lowered(1).shortStrings)
        }
        assertEquals("open G is its standard tuning", "banjo_open_g", banjo.defaultTuning.id)
        // No other instrument has a short string.
        for (instrument in Instruments.all - banjo) assertEquals(instrument.id, emptySet<Int>(), instrument.shortStrings)
    }

    @Test
    fun `the banjo's short string starts at the 5th fret, its frets counted on the neck`() {
        val openG = Instruments.BANJO_5.defaultTuning
        assertEquals(5, openG.startFretOf(0))
        for (string in 1 until openG.stringCount) assertEquals("string $string starts at the nut", 0, openG.startFretOf(string))
        assertEquals("open, its own g", "G4", Note(openG.midiAt(0, 0)).toString())
        assertEquals("its own first fret is the neck's 6th", "G#4", Note(openG.midiAt(0, 6)).toString())
        assertEquals("the 7th fret, as banjo tab writes it: the first string's 7th", openG.midiAt(4, 7), openG.midiAt(0, 7))
        assertEquals("A4", Note(openG.midiAt(0, 7)).toString())
        for (fret in 1..5) assertThrows("no fret $fret below its start", IllegalArgumentException::class.java) { openG.midiAt(0, fret) }
        // Lowered, it still starts there; every other instrument's strings start at the nut.
        assertEquals(5, openG.lowered(2).startFretOf(0))
        for (tuning in Instruments.all.flatMap { it.tunings } - Instruments.BANJO_5.tunings.toSet()) {
            for (string in 0 until tuning.stringCount) {
                assertEquals(tuning.id, 0, tuning.startFretOf(string))
                assertEquals(tuning.id, tuning.strings[string].midi + 3, tuning.midiAt(string, 3))
            }
        }
    }

    @Test
    fun `a banjo tuning lowered has no other name, and the five-string bass keeps its own`() {
        val openG = Instruments.BANJO_5.defaultTuning
        assertEquals(LoweredName.Shifted(2), openG.lowered(2).loweredName)
        // A five-string tuning of the player's own (no preset id) is still named against the bass, not the banjo.
        val bass = Tuning("custom_bass", Instruments.BASS_5.defaultTuning.strings.map { Note(it.midi + 1) })
        assertEquals(LoweredName.Preset(Instruments.BASS_5.defaultTuning), bass.lowered(1).loweredName)
    }
}

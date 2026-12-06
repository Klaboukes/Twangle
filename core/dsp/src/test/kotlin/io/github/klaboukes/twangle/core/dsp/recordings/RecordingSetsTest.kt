package io.github.klaboukes.twangle.core.dsp.recordings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The recording sessions beside the first one (`scripts/record-plucks.sh --set <name>`: another
 * guitar, another phone; docs/architecture/testing.md, *More guitars and phones*): that their files
 * are read as the script names them, and that every set in the fixtures is as the recorder writes
 * it. What the tuner makes of a set is `RecordingSetsReport`'s to print; a limit on it comes with
 * the set, once it is measured.
 */
internal class RecordingSetsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `a recording's name says its instrument, string, touch and take`() {
        val low = requireNotNull(PluckName.of("guitar-E2-pick-1.wav"))
        assertEquals("guitar", low.instrument)
        assertEquals("E2", low.string.toString())
        assertEquals(Touch.PICK, low.touch)
        assertEquals(1, low.take)
        val noisy = requireNotNull(PluckName.of("guitar-B3-pick-noisy-1.wav"))
        assertEquals(Touch.PICK_NOISY, noisy.touch)
        val ukulele = requireNotNull(PluckName.of("ukulele-G4-finger-2.wav"))
        assertEquals("ukulele", ukulele.instrument)
        assertEquals("G4", ukulele.string.toString())
        assertEquals(Touch.FINGER, ukulele.touch)
        assertEquals(2, ukulele.take)
        // Every string the script asks for has a name that is read back.
        for ((instrument, strings) in PluckName.INSTRUMENTS) for (string in strings) {
            assertNotNull("$instrument-$string", PluckName.of("$instrument-$string-pick-1.wav"))
        }
    }

    @Test
    fun `a name the script doesn't write is no recording's`() {
        for (name in listOf(
            "guitar-F2-pick-1.wav", // no open string of a guitar
            "ukulele-E2-pick-1.wav", // nor of a ukulele
            "bass-E1-pick-1.wav",
            "guitar-E2-thumb-1.wav",
            "guitar-E2-pick-0.wav",
            "guitar-E2-pick.wav",
            "test-recording-1.wav",
            "guitar-E2-pick-1.txt",
        )) assertNull(name, PluckName.of(name))
    }

    @Test
    fun `the phone is read from the recorder's note`() {
        val comment = "Twangle pluck recorder (scripts/record-plucks.sh): 6th string, low E (E2): hard, with a pick; Xiaomi 2112123AG, Android 13; input UNPROCESSED; 48000 Hz"
        assertEquals("Xiaomi 2112123AG, Android 13", RecordingSet.phoneOf(comment))
        assertEquals("", RecordingSet.phoneOf(""))
        // The first session's own files carry it.
        assertEquals(listOf("Xiaomi 2112123AG, Android 13"), RealPlucks.all.map { RecordingSet.phoneOf(it.wav.comment) }.distinct())
    }

    @Test
    fun `a set is read from its folder, in the order the session asks for the strings`() {
        val folder = temp.newFolder("steel-copy")
        copy("guitar-E4-finger-1.wav", File(folder, "guitar-E4-finger-1.wav"))
        copy("guitar-E2-pick-2.wav", File(folder, "guitar-E2-pick-2.wav"))
        copy("guitar-E2-pick-1.wav", File(folder, "guitar-E2-pick-1.wav"))
        val set = RecordingSets.read(folder)
        assertEquals("steel-copy", set.name)
        assertEquals("guitar", set.instrument)
        assertEquals(listOf("steel-copy/guitar-E2-pick-1", "steel-copy/guitar-E2-pick-2", "steel-copy/guitar-E4-finger-1"), set.plucks.map { it.name })
        assertEquals(listOf("Xiaomi 2112123AG, Android 13"), set.phones)
        // The copy reads as the first session's take does.
        val original = RealPlucks.all.first { it.name == "guitar-E2-pick-1" }
        assertEquals(original.onsetSample, set.plucks.first().onsetSample)

        // A ukulele's strings come as it is strung, the G before the C under it.
        val ukulele = temp.newFolder("ukulele-copy")
        copy("guitar-G3-pick-1.wav", File(ukulele, "ukulele-C4-pick-1.wav"))
        copy("guitar-G3-pick-1.wav", File(ukulele, "ukulele-G4-pick-1.wav"))
        assertEquals(listOf("G4", "C4"), RecordingSets.read(ukulele).plucks.map { it.string.toString() })
    }

    @Test
    fun `a set of two instruments, a stray file or a wrong folder name is refused`() {
        val mixed = temp.newFolder("mixed")
        copy("guitar-E2-pick-1.wav", File(mixed, "guitar-E2-pick-1.wav"))
        copy("guitar-E2-pick-1.wav", File(mixed, "ukulele-G4-pick-1.wav"))
        assertThrows(IllegalArgumentException::class.java) { RecordingSets.read(mixed) }

        val stray = temp.newFolder("stray")
        copy("guitar-E2-pick-1.wav", File(stray, "guitar-E2-pick-1.wav"))
        File(stray, "notes.txt").writeText("no recording")
        assertThrows(IllegalArgumentException::class.java) { RecordingSets.read(stray) }

        val named = temp.newFolder("Steel S26")
        copy("guitar-E2-pick-1.wav", File(named, "guitar-E2-pick-1.wav"))
        assertThrows(IllegalArgumentException::class.java) { RecordingSets.read(named) }
    }

    @Test
    fun `every set in the fixtures is as the recorder writes it`() {
        for (set in RecordingSets.all) {
            assertTrue("$set: no recordings", set.plucks.isNotEmpty())
            assertEquals("$set: recorded on one phone, by the recorder's note", 1, set.phones.size)
            assertTrue("$set: the phone in the recorder's note", set.phones.single().isNotEmpty())
            for (pluck in set.plucks) {
                assertTrue("${pluck.name}: rate ${pluck.sampleRate}", pluck.sampleRate == 44_100 || pluck.sampleRate == 48_000)
                assertTrue("${pluck.name}: ${pluck.wav.seconds} s", pluck.wav.seconds >= 3f)
                assertTrue("${pluck.name}: comment '${pluck.wav.comment}'", "input " in pluck.wav.comment && "${pluck.sampleRate} Hz" in pluck.wav.comment)
                // The pluck's attack is inside the file, after the recorder's first 50 ms of silence, with time to ring.
                assertTrue("${pluck.name}: onset at ${pluck.onsetSeconds} s", pluck.onsetSeconds in 0.05f..(pluck.wav.seconds - 1.5f))
            }
            // Takes count from 1 without a gap, for each string and way of playing.
            for ((group, takes) in set.plucks.groupBy { it.string to it.touch }) {
                assertEquals("$set: takes of $group", (1..takes.size).toList(), takes.map { it.take })
            }
        }
    }

    private fun copy(fixture: String, to: File) {
        val source = requireNotNull(javaClass.getResourceAsStream("/fixtures/$fixture")) { "no fixture $fixture" }
        source.use { input -> to.outputStream().use { input.copyTo(it) } }
    }
}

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
 * are read as the script names them, and that a set not as the recorder writes it says where. The
 * sets themselves are kept on the PC, out of git, so this test reads none of them: what the tuner
 * makes of a set, and whether its files are whole, is `RecordingSetsReport`'s to print. A set a
 * test must hold a limit on moves into the fixtures, and is then checked here too.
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
    fun `a set as the recorder writes it has no problems, and one that isn't says where`() {
        val whole = temp.newFolder("whole")
        for (take in 1..2) copy("guitar-E2-pick-$take.wav", File(whole, "guitar-E2-pick-$take.wav"))
        copy("guitar-A2-finger-1.wav", File(whole, "guitar-A2-finger-1.wav"))
        assertEquals(emptyList<String>(), RecordingSets.read(whole).problems())

        // A take missing from the count.
        val gap = temp.newFolder("gap")
        copy("guitar-E2-pick-2.wav", File(gap, "guitar-E2-pick-2.wav"))
        assertTrue(RecordingSets.read(gap).problems().single().startsWith("takes of E2 pick"))

        // A take cut short: the pluck has no time left to ring, or isn't found.
        val take = RealPlucks.all.first { it.name == "guitar-E2-pick-1" }
        val cut = WavFile(take.sampleRate, take.samples.copyOfRange(0, take.onsetSample + take.sampleRate / 2), take.wav.comment)
        val problems = RecordingSet("short", "guitar", listOf(RealPluck("short/guitar-E2-pick-1", take.string, take.touch, 1, cut))).problems()
        assertTrue("$problems", problems.any { "only" in it } && problems.any { "pluck" in it })

        // No takes at all.
        assertEquals(listOf("no recordings"), RecordingSet("empty", "guitar", emptyList()).problems())
    }

    @Test
    fun `the sets are read from a folder of them, and a missing folder holds none`() {
        val sets = temp.newFolder("sets")
        copy("guitar-E2-pick-1.wav", File(sets, "steel-b/guitar-E2-pick-1.wav").also { it.parentFile.mkdirs() })
        copy("guitar-E2-pick-1.wav", File(sets, "steel-a/guitar-E2-pick-1.wav").also { it.parentFile.mkdirs() })
        File(sets, "readme.txt").writeText("a file beside the sets is left alone")
        assertEquals(listOf("steel-a", "steel-b"), RecordingSets.readAll(sets).map { it.name })
        assertEquals(emptyList<RecordingSet>(), RecordingSets.readAll(File(sets, "none")))
        assertEquals(emptyList<RecordingSet>(), RecordingSets.readAll(null))
    }

    @Test
    fun `every set this run sees is as the recorder writes it`() {
        // In `test` these are the sets moved into the fixtures for a limit of their own (none so far);
        // the sets kept on the PC are checked where they are read, by RecordingSetsReport.
        for (set in RecordingSets.all) assertEquals("$set", emptyList<String>(), set.problems())
    }

    private fun copy(fixture: String, to: File) {
        val source = requireNotNull(javaClass.getResourceAsStream("/fixtures/$fixture")) { "no fixture $fixture" }
        source.use { input -> to.outputStream().use { input.copyTo(it) } }
    }
}

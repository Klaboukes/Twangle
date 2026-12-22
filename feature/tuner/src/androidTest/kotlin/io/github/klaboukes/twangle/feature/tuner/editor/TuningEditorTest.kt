package io.github.klaboukes.twangle.feature.tuner.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.then
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.klaboukes.twangle.core.designsystem.LocalTouchExplorationOverride
import io.github.klaboukes.twangle.core.designsystem.R as DesignR
import io.github.klaboukes.twangle.core.designsystem.TwangleTheme
import io.github.klaboukes.twangle.core.dsp.music.Instrument
import io.github.klaboukes.twangle.core.dsp.music.Instruments
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.settings.AppSettings
import io.github.klaboukes.twangle.core.settings.CustomTuning
import io.github.klaboukes.twangle.core.settings.FakeSettingsRepository
import io.github.klaboukes.twangle.core.testing.PhoneScreen
import io.github.klaboukes.twangle.core.testing.assertWhollyShown
import io.github.klaboukes.twangle.core.testing.createSharedActivityComposeRule
import io.github.klaboukes.twangle.feature.tuner.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse

@RunWith(AndroidJUnit4::class)
class TuningEditorTest {

    val compose = createSharedActivityComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build(),
    ).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var closed = 0
    private lateinit var repository: FakeSettingsRepository


    /**
     * Shows the editor for [instrument] (a new tuning, or the custom tuning [editingId]) over a fake
     * repository holding [settings], at [fontScale] and in [locale] (the phone's own when null).
     */
    private fun show(
        instrument: Instrument = Instruments.GUITAR,
        settings: AppSettings = AppSettings(),
        editingId: String? = null,
        fontScale: Float = 1f,
        locale: String? = null,
        screenReader: Boolean = false,
    ) {
        repository = FakeSettingsRepository(settings)
        val override = DeviceConfigurationOverride.FontScale(fontScale).let { scale ->
            locale?.let { scale then DeviceConfigurationOverride.Locales(LocaleList(it)) } ?: scale
        }
        compose.setContent {
            DeviceConfigurationOverride(override) {
                TwangleTheme(darkTheme = false, animate = false) {
                    val current by repository.settings.collectAsStateWithLifecycle()
                    CompositionLocalProvider(LocalTouchExplorationOverride provides screenReader) {
                        TuningEditorScreen(repository, current, instrument, editingId, onClose = { closed++ })
                    }
                }
            }
        }
    }

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    /**
     * A string's row as TalkBack names it, by its [number] as guitarists count, the thinnest the first (Phase 99):
     * "sixth string".
     */
    private fun spokenString(number: Int) = string(R.string.tuner_spoken_string_number, string(ORDINALS[number - 1]))

    /** The note of a string, found by what TalkBack says: "sixth string, D 2". */
    private fun noteOf(string: String, note: String) =
        compose.onNodeWithContentDescription(string(R.string.tuning_editor_spoken_note, string, note))

    private fun lower(string: String) = compose.onNodeWithContentDescription(string(R.string.tuning_editor_lower, string))
    private fun raise(string: String) = compose.onNodeWithContentDescription(string(R.string.tuning_editor_raise, string))
    private val name get() = compose.onNodeWithTag(TuningEditorTestTags.NAME)
    private val save get() = compose.onNodeWithTag(TuningEditorTestTags.SAVE)

    /**
     * Phase 99: with TalkBack on the editor says its name as it opens, from its title, and its notes are no live
     * regions until a string is stepped (all six were said as it opened, over the title); with none, nothing moves the focus.
     */
    @Test
    fun withTalkBackTheEditorStartsFromItsTitle() {
        show(screenReader = true)
        val title = compose.onNodeWithTag(TuningEditorTestTags.TITLE).assertTextEquals(string(R.string.tuner_new_tuning))
        compose.waitUntil(5_000) { title.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true }
        val note = noteOf(spokenString(6), "E 2")
        assertFalse("not live before a step", note.fetchSemanticsNode().config.contains(SemanticsProperties.LiveRegion))
        raise(spokenString(6)).performScrollTo().performClick()
        assertTrue("live once stepped", noteOf(spokenString(6), "F 2").fetchSemanticsNode().config.contains(SemanticsProperties.LiveRegion))
    }

    @Test
    fun withoutAScreenReaderTheEditorMovesNoFocus() {
        show(screenReader = false)
        compose.mainClock.advanceTimeBy(2_000)
        assertFalse("no focus without a screen reader", compose.onNodeWithTag(TuningEditorTestTags.TITLE).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true)
    }

    @Test
    fun aNewTuningStartsFromTheStandardNotes() {
        show()
        compose.onNodeWithText(string(R.string.tuner_new_tuning)).assert(isHeading())
        compose.onNodeWithText(string(R.string.tuning_editor_strings)).assert(isHeading())
        compose.onNodeWithText(string(R.string.tuning_editor_instrument, string(R.string.instrument_guitar))).assertIsDisplayed()
        for ((index, note) in Instruments.GUITAR.defaultTuning.strings.withIndex()) {
            val spoken = spokenString(6 - index)
            noteOf(spoken, "${note.pitchClass.symbol} ${note.octave}").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag(TuningEditorTestTags.string(index)).assertExists()
        }
    }

    @Test
    fun minusAndPlusMoveTheStringASemitoneAndSaveKeepsIt() {
        show()
        val lowE = spokenString(6)
        lower(lowE).performClick()
        lower(lowE).performClick()
        noteOf(lowE, "D 2").assertIsDisplayed()
        val highE = spokenString(1)
        raise(highE).performScrollTo().performClick()
        // The note is said again when it changes.
        noteOf(highE, "F 4").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        name.performTextReplacement("Drop D up")
        save.performClick()
        compose.waitForIdle()
        val saved = repository.current.customTunings.single()
        assertEquals("Drop D up", saved.name)
        assertEquals(listOf(38, 45, 50, 55, 59, 65), saved.notes.map { it.midi })
        assertEquals(Instruments.GUITAR, saved.instrument)
        // Saved and picked, then the editor closes.
        assertEquals(saved.tuning, repository.current.tuning)
        assertEquals(1, closed)
    }

    @Test
    fun aSaveThePhoneCannotWriteKeepsTheEditorOpenAndSaysSo() {
        show()
        repository.failWrites = true
        val notSaved = string(R.string.tuning_editor_not_saved)
        compose.onNodeWithText(notSaved).assertDoesNotExist()
        name.performTextReplacement("Mine")
        save.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(notSaved, useUnmergedTree = true).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        assertTrue(repository.current.customTunings.isEmpty())
        assertEquals(0, closed)
        // The edits stay, and Save tries again.
        repository.failWrites = false
        save.performClick()
        compose.waitForIdle()
        assertEquals("Mine", repository.current.customTunings.single().name)
        assertEquals(1, closed)
    }

    @Test
    fun theNextOpeningDoesNotShowAnEarlierFailedSave() {
        repository = FakeSettingsRepository(AppSettings()).apply { failWrites = true }
        var open by mutableStateOf(true)
        compose.setContent {
            TwangleTheme(darkTheme = false, animate = false) {
                val current by repository.settings.collectAsStateWithLifecycle()
                // The app shows the editor only while it is open; its saver lives on between openings.
                if (open) TuningEditorScreen(repository, current, Instruments.GUITAR, null, onClose = { closed++ })
            }
        }
        val notSaved = string(R.string.tuning_editor_not_saved)
        name.performTextReplacement("Mine")
        save.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(notSaved, useUnmergedTree = true).assertIsDisplayed()
        // Left without saving, then opened again: a fresh editor, with no old error.
        open = false
        compose.waitForIdle()
        open = true
        compose.waitForIdle()
        compose.onNodeWithText(notSaved, useUnmergedTree = true).assertDoesNotExist()
        name.assertExists()
    }

    @Test
    fun anEmptyNameIsRefusedOnlyWhenSaving() {
        show()
        val empty = string(R.string.tuning_editor_name_empty)
        compose.onNodeWithText(empty).assertDoesNotExist()
        name.performTextReplacement("   ")
        compose.onNodeWithText(empty).assertDoesNotExist()
        save.performClick()
        compose.onNodeWithText(empty).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        assertTrue(repository.current.customTunings.isEmpty())
        assertEquals(0, closed)
        // It goes as soon as the name changes.
        name.performTextReplacement("Low")
        compose.onNodeWithText(empty).assertDoesNotExist()
    }

    /**
     * Save stands in the top row, so it is tapped with the name field scrolled away too: each refused Save brings the
     * message into view, and makes it a new line, which TalkBack says again (the same line unchanged is never said twice).
     */
    @Test
    fun everyRefusedSaveShowsAndSaysItsMessage() {
        // A phone's window, on the tablet too, so the strings scroll the name away.
        repository = FakeSettingsRepository(AppSettings())
        compose.setContent {
            PhoneScreen(DpSize(360.dp, 640.dp), fontScale = 2f) {
                TwangleTheme(darkTheme = false, animate = false) {
                    val current by repository.settings.collectAsStateWithLifecycle()
                    TuningEditorScreen(repository, current, Instruments.GUITAR_8, null, onClose = { closed++ })
                }
            }
        }
        val message = compose.onNodeWithText(string(R.string.tuning_editor_name_empty), useUnmergedTree = true)
        name.performTextReplacement("  ")
        val said = List(2) {
            raise(spokenString(1)).performScrollTo()
            name.assertIsNotDisplayed()
            save.performClick()
            compose.waitForIdle()
            message.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
            message.fetchSemanticsNode().id
        }
        assertTrue("a new line each time, not $said", said[0] != said[1])
    }

    @Test
    fun aNameAlreadyUsedIsRefusedWhateverTheCaseOrSpaces() {
        val mine = CustomTuning("custom_1", "Slide C", Instruments.GUITAR, listOf(36, 43, 48, 55, 60, 64).map(::Note))
        show(settings = AppSettings(customTunings = listOf(mine)))
        val taken = string(R.string.tuning_editor_name_taken)
        // A preset's name, typed in full: no message while typing.
        name.performTextReplacement(string(R.string.tuning_drop_d))
        compose.onNodeWithText(taken).assertDoesNotExist()
        save.performClick()
        compose.onNodeWithText(taken).assertIsDisplayed()
        // One of the player's own, in other letters and spaces.
        name.performTextReplacement("  slide   c")
        compose.onNodeWithText(taken).assertDoesNotExist()
        save.performClick()
        compose.onNodeWithText(taken).assertIsDisplayed()
        assertEquals(listOf(mine), repository.current.customTunings)
        assertEquals(0, closed)
    }

    @Test
    fun aNameOfAnotherInstrumentsTuningIsFree() {
        val violins = CustomTuning("custom_1", "Fiddle", Instruments.VIOLIN, Instruments.VIOLIN.defaultTuning.strings)
        show(settings = AppSettings(customTunings = listOf(violins)))
        name.performTextReplacement("Fiddle")
        save.performClick()
        compose.waitForIdle()
        assertEquals(2, repository.current.customTunings.size)
        assertEquals(1, closed)
    }

    @Test
    fun editingStartsFromTheTuningAndKeepsItsOwnName() {
        // Not "Open C": that is the guitar's preset's name since Phase 51, which a tuning of the player's can't take.
        val mine = CustomTuning("custom_1", "Slide C", Instruments.GUITAR, listOf(36, 43, 48, 55, 60, 64).map(::Note))
        show(settings = AppSettings(customTunings = listOf(mine)), editingId = mine.id)
        compose.onNodeWithText(string(R.string.tuning_editor_title_edit)).assert(isHeading())
        name.assert(hasText("Slide C"))
        val lowE = spokenString(6)
        noteOf(lowE, "C 2").assertIsDisplayed()
        raise(lowE).performClick()
        save.performClick()
        compose.waitForIdle()
        val saved = repository.current.customTunings.single()
        assertEquals(mine.id, saved.id)
        assertEquals("Slide C", saved.name)
        assertEquals(37, saved.notes.first().midi)
        assertEquals(1, closed)
    }

    private val close get() = compose.onNodeWithTag(TuningEditorTestTags.CLOSE)
    private val discardDialog get() = compose.onNodeWithTag(TuningEditorTestTags.DISCARD_DIALOG)

    @Test
    fun closingWithEditsAsksFirstAndSavesNothing() {
        show()
        name.performTextReplacement("Something")
        close.assert(hasContentDescription(string(R.string.tuning_editor_close))).performClick()
        discardDialog.assertIsDisplayed()
        compose.onNodeWithText(string(R.string.tuning_editor_discard_title)).assertIsDisplayed()
        assertEquals(0, closed)
        compose.onNodeWithTag(TuningEditorTestTags.DISCARD)
            .assert(hasText(string(R.string.tuning_editor_discard)))
            .performClick()
        discardDialog.assertDoesNotExist()
        assertEquals(1, closed)
        assertTrue(repository.current.customTunings.isEmpty())
    }

    @Test
    fun keepEditingStaysWithTheEdits() {
        show()
        val lowE = spokenString(6)
        lower(lowE).performClick()
        lower(lowE).performClick()
        close.performClick()
        compose.onNodeWithTag(TuningEditorTestTags.KEEP_EDITING)
            .assert(hasText(string(R.string.tuning_editor_keep_editing)))
            .performClick()
        discardDialog.assertDoesNotExist()
        assertEquals(0, closed)
        noteOf(lowE, "D 2").assertIsDisplayed()
        // Back the note goes: nothing is changed any more, so closing doesn't ask.
        raise(lowE).performClick()
        raise(lowE).performClick()
        close.performClick()
        discardDialog.assertDoesNotExist()
        assertEquals(1, closed)
    }

    @Test
    fun closingWithoutEditsDoesNotAsk() {
        val mine = CustomTuning("custom_1", "Slide C", Instruments.GUITAR, listOf(36, 43, 48, 55, 60, 64).map(::Note))
        show(settings = AppSettings(customTunings = listOf(mine)), editingId = mine.id)
        // Spaces alone change nothing that would be saved.
        name.performTextReplacement(" Slide C ")
        close.performClick()
        discardDialog.assertDoesNotExist()
        assertEquals(1, closed)
        assertEquals(listOf(mine), repository.current.customTunings)
    }

    @Test
    fun notesStopWhereTheTunerCanNoLongerHearThem() {
        show(instrument = Instruments.BASS_5)
        // The five-string bass's B0 is already the lowest note.
        val lowB = spokenString(5)
        lower(lowB).assertIsNotEnabled()
        raise(lowB).assertIsEnabled()
    }

    @Test
    fun theHighestNoteIsE6() {
        show(instrument = Instruments.VIOLIN)
        val e5 = spokenString(1)
        repeat(EDITOR_NOTE_RANGE.last - 76) { raise(e5).performScrollTo().performClick() }
        noteOf(e5, "E 6").assertIsDisplayed()
        raise(e5).assertIsNotEnabled()
        lower(e5).assertIsEnabled()
    }

    @Test
    fun inDutch() {
        show(locale = "nl")
        compose.onNodeWithText("Nieuwe stemming").assert(isHeading())
        compose.onNodeWithText("Instrument: Gitaar").assertIsDisplayed()
        compose.onNodeWithText("Opslaan").assertIsDisplayed()
        // "zesde snaar, halve toon lager": the string by its number (Phase 99), its note the Dutch way.
        val lowE = "zesde snaar"
        compose.onNodeWithText("E2-snaar").assertIsDisplayed()
        compose.onNodeWithContentDescription("$lowE, halve toon lager").performClick()
        compose.onNodeWithContentDescription("$lowE, dis 2").assertIsDisplayed()
        save.performClick()
        compose.onNodeWithText("Geef de stemming een naam").assertIsDisplayed()
    }

    @Test
    fun everythingShowsWhollyAtTwiceTheTextSize() {
        // The longest case: eight strings (F♯1 the lowest), Dutch.
        val instrument = Instruments.GUITAR_8
        show(instrument = instrument, fontScale = 2f, locale = "nl")
        // First with the line of a save the phone couldn't write under the field.
        repository.failWrites = true
        name.performTextReplacement("Iets")
        save.performClick()
        compose.waitForIdle()
        assertWhollyShown(compose.onNodeWithTag(TuningEditorTestTags.NOT_SAVED, useUnmergedTree = true), "not saved")
        // Then with the empty name's message there.
        name.performTextReplacement("")
        save.performClick()
        checkWhollyShown(instrument)
    }

    /**
     * The dialog is a window of its own, which takes the phone's language and text size rather than
     * the test's (as the delete question's): Dutch at 2× is checked on the phone.
     */
    @Test
    fun theDiscardQuestionShowsWholly() {
        show()
        name.performTextReplacement("Iets")
        close.performClick()
        assertWhollyShown(compose.onNodeWithText(string(R.string.tuning_editor_discard_title)), "question", scroll = false)
        assertWhollyShown(compose.onNodeWithText(string(R.string.tuning_editor_discard)), "discard", scroll = false)
        assertWhollyShown(compose.onNodeWithText(string(R.string.tuning_editor_keep_editing)), "keep editing", scroll = false)
    }

    /** At 2× text, the page: every control and text reachable and not cut off. */
    private fun checkWhollyShown(instrument: Instrument) {
        compose.onNodeWithTag(TuningEditorTestTags.NAME).performScrollTo()
        assertWhollyShown(save, "Opslaan", scroll = false)
        assertWhollyShown(compose.onNodeWithTag(TuningEditorTestTags.CLOSE), "close", scroll = false)
        assertWhollyShown(compose.onNodeWithText("Nieuwe stemming"), "title")
        assertWhollyShown(name, "name")
        val numbers = listOf("achtste", "zevende", "zesde", "vijfde", "vierde", "derde", "tweede", "eerste")
        for ((index, note) in instrument.defaultTuning.strings.withIndex()) {
            val spoken = "${numbers[index]} snaar"
            assertWhollyShown(compose.onNodeWithTag(TuningEditorTestTags.string(index)), "string $index")
            assertWhollyShown(compose.onNodeWithText("${Notation.SHARPS.nameOf(note.pitchClass)}${note.octave}-snaar"), "caption $index")
            assertWhollyShown(compose.onNodeWithContentDescription("$spoken, halve toon lager"), "− $index")
            assertWhollyShown(compose.onNodeWithContentDescription("$spoken, halve toon hoger"), "+ $index")
            assertWhollyShown(compose.onNodeWithContentDescription("$spoken, ${dutch(note)}"), "note $index")
        }
        assertWhollyShown(compose.onNodeWithText("Geef de stemming een naam"), "message")
    }

    /** A note as Dutch TalkBack says it: "fis 1", "b 1", "e 2". */
    private fun dutch(note: Note): String {
        val name = Notation.SHARPS.nameOf(note.pitchClass).lowercase(Locale.ROOT)
        return (if (name.endsWith("♯")) name.dropLast(1) + "is" else name) + " ${note.octave}"
    }

    private companion object {
        /** More than the usual 10 s: one test checks eight strings at 2× text. */
        const val TEST_TIMEOUT_SECONDS = 30L
    }
}

/** The strings' numbers as TalkBack says them, 1 to 8 (Phase 99). */
private val ORDINALS = listOf(
    DesignR.string.spoken_string_ordinal_1,
    DesignR.string.spoken_string_ordinal_2,
    DesignR.string.spoken_string_ordinal_3,
    DesignR.string.spoken_string_ordinal_4,
    DesignR.string.spoken_string_ordinal_5,
    DesignR.string.spoken_string_ordinal_6,
    DesignR.string.spoken_string_ordinal_7,
    DesignR.string.spoken_string_ordinal_8,
)

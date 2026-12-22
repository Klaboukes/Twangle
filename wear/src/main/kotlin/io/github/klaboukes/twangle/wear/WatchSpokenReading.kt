package io.github.klaboukes.twangle.wear

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.dsp.speech.NoteNameSpeech
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingKey
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import io.github.klaboukes.twangle.core.dsp.speech.SpokenSide
import io.github.klaboukes.twangle.core.dsp.speech.noteNameSpeech
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * What the watch's polite live region gives TalkBack, paced by the phone's [SpokenReadingThrottle]
 * (`:core:dsp`): the first text at once, a plucked note once it has been heard settling for 1.2 s, a new word after that
 * (Tighten, Loosen, In tune) after 400 ms (a reading with no word yet after a second), losing
 * the note after 1.5 s, the cents alone never (Phase 81: a reading is said once); "Play a note" again after a pluck dies away
 * is not said ([say]). The phone's `PacedSpeech` does the same; this one
 * keeps the watch free of the phone's design system. Remember it above the tuner's states, so the
 * pacing carries over from a note to "Play a note".
 *
 * **The first text is stated, not announced** (2026-12-14): the spoken layer is the tuner's first stop, and TalkBack
 * puts its focus there as the page appears and says it, so announcing it too said "Play a string" twice as the tuner
 * opened (heard on the Galaxy Watch 5: the live region, the window's name "Twangle", then the focus). Everything
 * after it is announced as before.
 *
 * **"Play a string" after a pluck is left out, not only unannounced:** TalkBack's focus stays on that layer, and it says
 * every change of what its focus is on, live region or not (found on the phone, 2026-12-15, `PacedSpeech.focused`). The
 * layer then keeps the last reading, which a touch says again, until the next one or until the app leaves the screen
 * ([restate]).
 */
@Stable
class WatchPacedSpeech {
    // A plucked note is heard settling before its first reading is said, as on the phone (2026-12-15).
    private val throttle = SpokenReadingThrottle(noteSettleMillis = SpokenReadingThrottle.NOTE_SETTLE_MILLIS)

    /** The text TalkBack has been given, "" before the first. */
    var spoken by mutableStateOf("")
        private set

    /**
     * Whether the live region should announce [spoken]: set the live region only while this is true. False for the
     * first text, which TalkBack's focus says as the page appears.
     */
    var announced by mutableStateOf(false)
        private set

    // [spoken] is a reading, and whether a text was left out since it was said: the same words again are then new.
    private var spokeReading = false
    private var leftOut = false

    /** Waits as long as the throttle says, then gives TalkBack [text]; nothing if it already has it. */
    suspend fun offer(text: String, key: Any?) {
        var wait = throttle.delayFor(text, key, SystemClock.uptimeMillis())
        if (key == null && throttle.holdsUnsaid) {
            // A note that died away before it had settled: its last reading now, then this text.
            delay(SpokenReadingThrottle.NOTE_GAP_MILLIS)
            throttle.takeUnsaid()?.let { say(it.text, it.key) }
            wait = throttle.delayFor(text, null, SystemClock.uptimeMillis())
        }
        if (wait == null) return
        if (wait > 0) delay(wait)
        say(text, key)
    }

    private fun say(text: String, key: Any?) {
        val first = spoken.isEmpty()
        throttle.publish(text, key, SystemClock.uptimeMillis())
        if (!throttle.announced && spokeReading) {
            leftOut = true
            return
        }
        announced = throttle.announced && !first
        // "In tune, E 2" of the next pluck after "In tune, E 2": TalkBack says only what changes, so they differ in a space.
        spoken = if (leftOut && text == spoken) "$text " else text
        spokeReading = key != null
        leftOut = false
    }

    /** The app has left the screen: [text] ("Play a string") is what TalkBack's focus finds on coming back, unannounced. */
    fun restate(text: String) {
        // Before the first text the layer says the screen's own words already.
        if (spoken.isEmpty()) return
        throttle.publish(text, null, SystemClock.uptimeMillis())
        announced = false
        spoken = text
        spokeReading = false
        leftOut = false
    }
}

@Composable
fun rememberWatchPacedSpeech(): WatchPacedSpeech = remember { WatchPacedSpeech() }

/**
 * [text] passed on to TalkBack through [speech] ([key] as [SpokenReadingThrottle] takes it): what to say now. Until the
 * first text has been passed on (the first frame) it is [text] itself, so the layer TalkBack's focus lands on as the
 * page appears is never empty ("Unlabelled"), as on the phone.
 */
@Composable
fun watchPacedSpeech(text: String, key: Any?, speech: WatchPacedSpeech): String {
    LaunchedEffect(speech, text, key) { speech.offer(text, key) }
    return speech.spoken.ifEmpty { text }
}

/**
 * The situation a spoken reading belongs to, for its pacing ([SpokenReadingKey]), as on the phone: the note and which
 * way the [word] under it says to turn the peg (Tighten, Loosen, In tune; none while there is none yet). The reading is
 * said once it has lasted 400 ms, then not again while only its cents move (Phase 81): a new note, in tune, or
 * Tighten ↔ Loosen is a new situation. The word keeps its direction near the note ([WatchWord.of]), so a reading
 * wobbling across the note doesn't make TalkBack speak.
 */
internal fun watchReadingKey(reading: WatchTunerState.Detected, word: WatchWord?): SpokenReadingKey =
    SpokenReadingKey(
        "${reading.note.pitchClass}${reading.note.octave}",
        when (word) {
            WatchWord.TIGHTEN -> SpokenSide.FLAT
            WatchWord.LOOSEN -> SpokenSide.SHARP
            WatchWord.IN_TUNE -> SpokenSide.IN_TUNE
            null -> null
        },
    )

/**
 * The reading as TalkBack says it, in words as on the phone, what to do first (Phase 94): "Tighten, A sharp 2, 12 cents
 * flat", "In tune, E 2", and "E 2, 0 cents" while right on the note but not yet counted in tune (no word yet). The [word]
 * shown under the note leads when it says which way to turn the peg, so TalkBack says what the screen shows. The note
 * is named as on screen (the watch's language's notation; a string of [tuning] in its spelling, "E flat 2" in Half
 * step down) and said as the phone says it ([NoteNameSpeech]: "ais 2" in Dutch). With a tuning picked the reading is
 * the string's, which the phone says the same way in guitar mode.
 */
@Composable
internal fun spokenWatchReading(reading: WatchTunerState.Detected, word: WatchWord?, tuning: Tuning? = null): String {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val names = rememberWatchNoteNameSpeech()
    val note = names.name(WatchNoteName.letter(reading.note, Notation.forLanguage(locale.language), tuning))
    val octave = reading.note.octave
    val amount = abs(reading.cents)
    val side = SpokenSide.of(reading.cents, reading.inTune)
    val state = when (side) {
        SpokenSide.IN_TUNE -> stringResource(R.string.wear_in_tune)
        SpokenSide.FLAT -> resources.getQuantityString(R.plurals.wear_spoken_cents_flat, amount, amount)
        SpokenSide.SHARP -> resources.getQuantityString(R.plurals.wear_spoken_cents_sharp, amount, amount)
        SpokenSide.ON_THE_NOTE -> resources.getQuantityString(R.plurals.wear_cents, 0, digits(0, locale))
    }
    val direction = when (word) {
        WatchWord.TIGHTEN -> stringResource(R.string.wear_word_tighten)
        WatchWord.LOOSEN -> stringResource(R.string.wear_word_loosen)
        WatchWord.IN_TUNE, null -> null
    }
    return when {
        direction != null -> stringResource(R.string.wear_spoken_reading_hint, note, octave, state, direction)
        side == SpokenSide.IN_TUNE -> stringResource(R.string.wear_spoken_reading_in_tune, note, octave, inTuneWord())
        else -> stringResource(R.string.wear_spoken_reading, note, octave, state)
    }
}

/**
 * The [NoteNameSpeech] for the watch's language, from its `wear_spoken_*` resources (a copy of the
 * phone's `speech.xml`, and the phone's words for ♯ and ♭): flats since Phase 95, for a tuning's strings.
 */
@Composable
internal fun rememberWatchNoteNameSpeech(): NoteNameSpeech {
    val sharp = stringResource(R.string.wear_spoken_sharp)
    val flat = stringResource(R.string.wear_spoken_flat)
    val letters = stringResource(R.string.wear_spoken_letter_names)
    val solfege = stringResource(R.string.wear_spoken_solfege)
    return remember(sharp, flat, letters, solfege) { noteNameSpeech(sharp, flat, letters, solfege) }
}

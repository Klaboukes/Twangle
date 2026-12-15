package io.github.klaboukes.twangle.core.designsystem

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingKey
import io.github.klaboukes.twangle.core.dsp.speech.SpokenReadingThrottle
import kotlinx.coroutines.delay

/**
 * What a polite live region gives TalkBack, no faster than [SpokenReadingThrottle] allows, for texts
 * that change many times a second (the tuner's reading, Listen's tempo). Remember it above anything
 * that comes and goes with the state (e.g. a `when` over the screen's states): a fresh one starts the
 * pacing afresh, so its first text is said at once.
 */
@Stable
class PacedSpeech {
    // A tuner reading's word is held steady where it comes from, so it may be said a little sooner (Phase 94).
    // A plucked note is heard settling before its first reading is said (2026-12-15).
    private val throttle = SpokenReadingThrottle(
        readingSettleMillis = SpokenReadingThrottle.HELD_WORD_SETTLE_MILLIS,
        noteSettleMillis = SpokenReadingThrottle.NOTE_SETTLE_MILLIS,
    )

    // The shorter form of the last reading offered, for one said only once its note has died away.
    private var lastShort: String? = null

    /** The text TalkBack has been given, "" before the first. */
    var spoken by mutableStateOf("")
        private set

    /**
     * Whether TalkBack's focus is on the place this speaks for (the tuner opens with it there). TalkBack then says every
     * change of it, announced or not, so a text that is only there to be touched ("Play a string" again after a pluck
     * dies away) is left out: a touch says the last thing said.
     */
    var focused = false

    // A text was left out since [spoken] was said: the same words again are then new.
    private var leftOut = false

    /**
     * Whether the live region should announce [spoken] ([SpokenReadingThrottle.announced]): false for
     * "Play a string" said again after a pluck dies away. Set the live region only while this is true.
     */
    var announced by mutableStateOf(true)
        private set

    /**
     * Waits as long as the throttle says, then gives TalkBack [text]; nothing if it already has it. [short] is the same
     * reading said shorter, given in its place when the reading before it was of the same note
     * ([SpokenReadingThrottle.sameNote]): "Tighten, 12 cents" for "Tighten, E 2, 12 cents flat" (2026-12-12, a blind
     * player's review: TalkBack took up to 2.4 s a reading, and the tuner doesn't listen while it talks).
     * [voice], when given, gets what the live region announces now (a new text, [announced]): the tuner's spoken
     * guide says exactly that, nothing it only publishes (Phase 98). [standsFor], for a text with no note, is the shorter
     * text it counts as having said too ([SpokenReadingThrottle.publish]; Phase 99). [prompt]: a text with no note said
     * as soon as it comes, the first time ([SpokenReadingThrottle.delayFor]). [hold]: a reading not to be said yet
     * ([SpokenReadingThrottle.hold]). [stated]: a text with no note that TalkBack's focus is about to say: given at once
     * and not announced.
     */
    internal suspend fun offer(
        text: String,
        key: Any?,
        short: String? = null,
        standsFor: String? = null,
        prompt: Boolean = false,
        hold: Boolean = false,
        stated: Boolean = false,
        voice: (() -> ((String) -> Unit)?)? = null,
    ) {
        if (key is SpokenReadingKey) {
            lastShort = short
            if (hold) return throttle.hold(key, SystemClock.uptimeMillis())
        }
        if (stated && key == null) {
            throttle.publish(text, null, SystemClock.uptimeMillis(), standsFor ?: text)
            leftOut = false
            announced = false
            spoken = text
            return
        }
        var wait = throttle.delayFor(text, key, SystemClock.uptimeMillis(), prompt)
        if (key == null && throttle.holdsUnsaid) {
            // A note that died away before it had settled: its last reading now, then this text.
            delay(SpokenReadingThrottle.NOTE_GAP_MILLIS)
            throttle.takeUnsaid()?.let { say(it.text, it.key, lastShort, it.text, voice) }
            wait = throttle.delayFor(text, null, SystemClock.uptimeMillis(), prompt)
        }
        if (wait == null) return
        if (wait > 0) delay(wait)
        say(text, key, short, standsFor ?: text, voice)
    }

    private fun say(text: String, key: Any?, short: String?, standsFor: String, voice: (() -> ((String) -> Unit)?)?) {
        throttle.publish(text, key, SystemClock.uptimeMillis(), standsFor)
        if (focused && !throttle.announced) {
            leftOut = true
            return
        }
        val before = spoken
        announced = throttle.announced
        val words = if (short != null && throttle.sameNote) short else text
        // "In tune" of the next pluck after "In tune": TalkBack says only what changes, so the same words differ in a space.
        spoken = if (leftOut && words == before) "$words " else words
        leftOut = false
        if (announced && spoken != before) voice?.invoke()?.invoke(spoken)
    }
}

/** A [PacedSpeech] that starts afresh when any of [keys] changes. */
@Composable
fun rememberPacedSpeech(vararg keys: Any?): PacedSpeech = remember(*keys) { PacedSpeech() }

/**
 * [text], passed on to TalkBack through [speech] (see [SpokenReadingThrottle] for [key]): what the
 * live region should say now. Until the first text has been passed on (the first frame) it is [text]
 * itself, so the region never has an empty name that TalkBack would call "Unlabeled" (Phase 94).
 * [short], when given, is said in [text]'s place for a reading of the note said last ([PacedSpeech.offer]).
 * [voice], when given, says aloud what TalkBack's live region would announce, as it is announced (the tuner's spoken
 * guide, Phase 98); null at that moment (a reference tone sounds) says nothing. [standsFor], when given for a text with
 * no note, is a shorter text that counts as said with it, so it isn't announced again later (Phase 99: the tuner's
 * first words under a screen reader, how its helpers work, then "Play the E 2 string", stand for the hint alone).
 * [prompt]: a text with no note that is said as soon as it comes ("Next: fifth string, A 2"). [hold]: the reading [text]
 * is of may not be said yet; TalkBack keeps what it has. [stated]: [text], with no note, is for TalkBack's focus, which is
 * on its way there: not announced.
 */
@Composable
fun pacedSpeech(
    text: String,
    key: Any?,
    speech: PacedSpeech = rememberPacedSpeech(),
    short: String? = null,
    voice: ((String) -> Unit)? = null,
    standsFor: String? = null,
    prompt: Boolean = false,
    hold: Boolean = false,
    stated: Boolean = false,
): String {
    // Read when the text is published, not when its wait began: a reference tone starting meanwhile hushes it.
    val currentVoice by rememberUpdatedState(voice)
    val currentStandsFor by rememberUpdatedState(standsFor)
    val currentPrompt by rememberUpdatedState(prompt)
    LaunchedEffect(speech, text, key, hold, stated) { speech.offer(text, key, short, currentStandsFor, currentPrompt, hold, stated) { currentVoice } }
    return speech.spoken.ifEmpty { text }
}

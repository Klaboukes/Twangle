package io.github.klaboukes.twangle.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Twangle's own voice (Phase 98, Settings' *Spoken guide*): says the tuner's reading aloud through the phone's own
 * text-to-speech engine, for players without TalkBack (low vision, or eyes on the guitar). The tuner gives it the
 * texts TalkBack's live region would announce, paced the same, and only while no screen reader is on, which says them
 * already. Only words of the app's own go to the engine, never sound, and the engine is the phone's own app: no
 * internet permission is needed.
 *
 * [open] and [close] follow the tuner's screen and the switch; [say], [open] and [close] return at once (the engine's
 * calls run on a thread of their own, hard rule 3).
 */
interface SpokenGuide {

    /**
     * True from the moment a text is handed to the engine until it has played its last sample, while the voice goes
     * where the microphone can hear it (not into earbuds or headphones, as for TalkBack's voice). The tuner sets the
     * microphone's frames aside while it is true and for [ScreenReaderSpeech.TAIL_SECONDS] after.
     */
    val speaking: StateFlow<Boolean>

    /**
     * Gets the engine ready, speaking [locale] (the app's language), and keeps it until [close]. Called again with
     * another locale it only changes the voice's language. A text [say] gets before the engine is ready waits for it.
     */
    fun open(locale: Locale)

    /**
     * Says [text] as soon as the voice is free: what it says now is never cut off, and of the texts given meanwhile
     * only the newest waits, so it never falls more than one behind the reading. Nothing while not [open].
     */
    fun say(text: String)

    /** Stops the voice at once, forgets what waits and lets the engine go. */
    fun close()

    companion object {
        /** No voice: previews, tests that don't listen for it, and a phone without a speech engine. */
        val NONE: SpokenGuide = object : SpokenGuide {
            override val speaking: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

            override fun open(locale: Locale) = Unit

            override fun say(text: String) = Unit

            override fun close() = Unit
        }
    }
}

/**
 * What the spoken guide says next ([SpokenGuide.say]): a text is said at once while the engine is [ready] and the
 * voice free; otherwise it waits, the newest text in place of one waiting already. [finished] (the voice said its
 * text, or failed to) and [ready] give the text that waits, to be said now. Not thread-safe: one thread uses it.
 */
internal class SpokenQueue {

    /** Whether the engine can speak. */
    var ready: Boolean = false
        private set

    /** Whether the voice is saying a text now. */
    var busy: Boolean = false
        private set

    /** The text that waits, null for none. */
    var waiting: String? = null
        private set

    /** [text] to say now, or null: it waits (in place of any text waiting already). */
    fun offer(text: String): String? {
        waiting = text
        return next()
    }

    /** The engine is ready: the text that waits, to say now, or null. */
    fun ready(): String? {
        ready = true
        return next()
    }

    /** The voice is done with its text: the text that waits, to say now, or null (the voice is quiet). */
    fun finished(): String? {
        busy = false
        return next()
    }

    /**
     * The engine died or refused [unsaid]: not ready until a new one is, the voice free, and [unsaid] waits for it
     * unless a newer text does already.
     */
    fun lost(unsaid: String?) {
        ready = false
        busy = false
        if (waiting == null) waiting = unsaid
    }

    /** Back to the start: not ready, quiet, nothing waiting. */
    fun clear() {
        ready = false
        busy = false
        waiting = null
    }

    private fun next(): String? {
        val text = waiting ?: return null
        if (!ready || busy) return null
        waiting = null
        busy = true
        return text
    }
}

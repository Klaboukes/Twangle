package io.github.klaboukes.twangle.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * [SpokenGuide] for tests: says nothing, remembers what it was asked. [said] lists every text [say] got while open,
 * oldest first; [isOpen] and [locale] say whether it is open and in which language, [opens] and [closes] count the
 * calls. The test says when the voice plays ([isSpeaking]).
 */
class FakeSpokenGuide(speaking: Boolean = false) : SpokenGuide {

    private val state = MutableStateFlow(speaking)
    override val speaking: StateFlow<Boolean> = state

    private val texts = mutableListOf<String>()

    /** Every text said while open, oldest first. */
    val said: List<String> get() = synchronized(texts) { texts.toList() }

    /** Whether it is open now. */
    @Volatile
    var isOpen: Boolean = false
        private set

    /** The language it was last opened in, null before the first [open]. */
    @Volatile
    var locale: Locale? = null
        private set

    /** How many times [open] and [close] were called. */
    @Volatile
    var opens: Int = 0
        private set

    @Volatile
    var closes: Int = 0
        private set

    /** Whether the voice plays now; set it to start or stop the voice. */
    var isSpeaking: Boolean
        get() = state.value
        set(value) {
            state.value = value
        }

    override fun open(locale: Locale) {
        opens++
        isOpen = true
        this.locale = locale
    }

    override fun say(text: String) {
        if (isOpen) synchronized(texts) { texts += text }
    }

    override fun close() {
        closes++
        isOpen = false
        state.value = false
    }
}

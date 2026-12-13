package io.github.klaboukes.twangle.core.audio

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * [SpokenGuide] through the phone's own text-to-speech engine (`TextToSpeech`, the phone's default engine, Google's
 * on most phones). The app reaches it through the `<queries>` entry for `android.intent.action.TTS_SERVICE` in this
 * module's manifest (Android 11's package visibility); no internet permission is involved.
 *
 * The engine is made on [open] and let go on [close], so it is held only while the tuner shows with the switch on.
 * Every call to it runs on one thread of this class's own (binding the engine and its calls are binder calls, never on
 * the main thread, hard rule 3); the engine's callbacks hand on to that thread too, so [SpokenQueue] needs no lock.
 *
 * The voice plays as media (`USAGE_MEDIA`, `CONTENT_TYPE_SPEECH`), so the volume keys that set the reference tone's
 * loudness on the tuner set the voice's too, and a screen reader's own watch ([AndroidScreenReaderSpeech], which
 * looks for the accessibility usage) never takes it for TalkBack. It asks for no audio focus, as the sound guide asks
 * for none: a reading every second or two would pause another app's music each time.
 *
 * The language is the app's; where the engine has no voice for it, the engine's own default voice speaks (Google's
 * engine has a voice for every language Twangle has).
 */
class AndroidSpokenGuide(context: Context) : SpokenGuide {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** The engine's thread, made the first time the guide opens. */
    private val worker: ScheduledExecutorService by lazy {
        Executors.newSingleThreadScheduledExecutor { task -> Thread(task, THREAD_NAME).apply { isDaemon = true } }
    }

    /** Whether [open] was ever called: before it, [close] has nothing to do (and makes no thread). */
    @Volatile
    private var used = false

    private val audible = MutableStateFlow(false)
    override val speaking: StateFlow<Boolean> = audible.asStateFlow()

    // Used only on [worker].
    private var engine: TextToSpeech? = null
    private var locale: Locale = Locale.getDefault()
    private val queue = SpokenQueue()
    private var utterance = 0L
    private var saying: String? = null
    private var watchdog: ScheduledFuture<*>? = null

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) = Unit

        override fun onDone(utteranceId: String) = ended(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = ended(utteranceId)

        override fun onError(utteranceId: String, errorCode: Int) = ended(utteranceId)

        override fun onStop(utteranceId: String, interrupted: Boolean) = ended(utteranceId)
    }

    override fun open(locale: Locale) {
        used = true
        worker.execute {
            this.locale = locale
            val current = engine
            if (current == null) {
                var made: TextToSpeech? = null
                // Its answer comes later, on a thread of the engine's; handed on to the worker, by when [made] is set.
                made = TextToSpeech(appContext) { status -> worker.execute { initialised(made, status) } }
                engine = made
            } else if (queue.ready) {
                speakIn(current, locale)
            }
        }
    }

    override fun say(text: String) {
        if (!used) return
        worker.execute { queue.offer(text)?.let(::speak) }
    }

    override fun close() {
        if (!used) return
        audible.value = false
        worker.execute {
            watchdog?.cancel(false)
            watchdog = null
            queue.clear()
            saying = null
            engine?.let {
                it.stop()
                it.shutdown()
            }
            engine = null
            audible.value = false
        }
    }

    /** The engine [tts] answered [status]; nothing if the guide was closed (or opened anew) meanwhile. */
    private fun initialised(tts: TextToSpeech?, status: Int) {
        if (tts == null || tts !== engine) return
        if (status != TextToSpeech.SUCCESS) {
            // No engine after all (or it failed): quiet until the next open.
            tts.shutdown()
            engine = null
            return
        }
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(progress)
        speakIn(tts, locale)
        queue.ready()?.let(::speak)
    }

    /** The voice in [locale] where the engine has it; otherwise its default voice stays. */
    private fun speakIn(tts: TextToSpeech, locale: Locale) {
        tts.setLanguage(locale)
    }

    /** Hands [text] to the engine, a new utterance; the voice counts as heard from now on until it has ended. */
    private fun speak(text: String) {
        val tts = engine ?: return
        val id = (++utterance).toString()
        saying = id
        audible.value = audioManager.voiceIntoTheRoom(attributes)
        watchdog?.cancel(false)
        // An engine that never says it ended (one that crashed) must not keep the tuner deaf.
        watchdog = worker.schedule({ ended(id, now = true) }, WATCHDOG_SECONDS, TimeUnit.SECONDS)
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) ended(id, now = true)
    }

    /** Utterance [id] ended (said, stopped or failed): the text that waits is said next, or the voice is quiet. */
    private fun ended(id: String, now: Boolean = false) {
        if (!now) {
            worker.execute { ended(id, now = true) }
            return
        }
        if (id != saying) return
        saying = null
        watchdog?.cancel(false)
        watchdog = null
        val next = queue.finished()
        if (next != null) speak(next) else audible.value = false
    }

    companion object {
        private const val THREAD_NAME = "SpokenGuide"

        /** Far longer than any reading takes to say (about 2.5 s at most). */
        private const val WATCHDOG_SECONDS = 10L

        /**
         * Whether the phone has a text-to-speech engine at all (Settings' switch says so and stays off without one).
         * A quick look in the phone's list of apps.
         */
        fun engineInstalled(context: Context): Boolean {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            val packages = context.packageManager
            val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packages.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packages.queryIntentServices(intent, 0)
            }
            return found.isNotEmpty()
        }
    }
}

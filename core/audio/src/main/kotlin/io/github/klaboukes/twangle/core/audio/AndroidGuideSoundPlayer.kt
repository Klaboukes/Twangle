package io.github.klaboukes.twangle.core.audio

import android.content.Context
import android.media.AudioAttributes
import io.github.klaboukes.twangle.core.dsp.guide.GuidePulse
import io.github.klaboukes.twangle.core.dsp.guide.GuideSounds
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [GuideSoundPlayer] through a streaming `AudioTrack`, by the same [PlayerSessions] as the reference tone and the drone:
 * on its own writer thread at audio priority ([audioThreadExecutor]), mono float at the phone's native rate,
 * `USAGE_MEDIA` so the media volume sets its loudness, as the reference tone's.
 *
 * Unlike the tone it asks for **no audio focus**: its sounds come up to three times a second, and another app's music
 * would pause and resume with each. (A screen reader's voice ducks it as it ducks any media.) At media volume 0 it shows
 * the phone's volume panel once after each [stop] (once a visit to the tuner), not with every sound.
 *
 * The sounds are made on the writer thread the first time each is asked for (each of the beats' lengths,
 * `GuideSounds.BEAT_LEVELS` a direction, and the in-tune chord) and kept while the same string is tuned: playing one
 * again copies from the kept array into the session's buffer, allocating nothing. A new sound waits for
 * the one playing to end (the tuner never asks for one while it plays: it waits until [isSounding] is false and it has
 * heard the string again); [stop] fades the one playing out over [STOP_FADE_SECONDS].
 */
class AndroidGuideSoundPlayer(context: Context) : GuideSoundPlayer {

    /** Whether the volume panel may show at the next session's start: once after each [stop]. */
    private val volumeUnchecked = AtomicBoolean(true)

    private val sessions = PlayerSessions<Request>(
        context = context,
        name = WRITER_THREAD_NAME,
        bufferedChunks = BUFFERED_CHUNKS,
        stopsWhenNoisy = false,
        stop = ::stop,
        startSession = { GuideSession() },
        holdsFocus = false,
        showsVolume = { volumeUnchecked.getAndSet(false) },
        contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
    )

    private val sampleRate: Int = sessions.sampleRate

    // Used only on the writer thread: the string's sounds made so far (a beat per level), the chord at the length last asked for.
    private var madeFor = Float.NaN
    private val high = arrayOfNulls<FloatArray>(GuideSounds.BEAT_LEVELS)
    private val low = arrayOfNulls<FloatArray>(GuideSounds.BEAT_LEVELS)
    private var chord: FloatArray? = null
    private var chordSeconds = 0f

    override val isSounding: StateFlow<Boolean> = sessions.active

    override fun play(pulse: GuidePulse, targetHz: Float, inTuneSeconds: Float, closeness: Float) {
        // A few small requests a second, as the beats come; the sounds themselves are kept.
        if (pulse == GuidePulse.NONE || !(targetHz > 0f)) return
        sessions.request(Request.Play(pulse, targetHz, inTuneSeconds, GuideSounds.beatLevel(closeness)), startsSession = true)
    }

    override fun stop() {
        volumeUnchecked.set(true)
        sessions.request(Request.Stop, startsSession = false)
    }

    /** The samples for [request], made the first time (on the writer thread). */
    private fun samplesFor(request: Request.Play): FloatArray {
        if (request.targetHz != madeFor) {
            madeFor = request.targetHz
            high.fill(null)
            low.fill(null)
            chord = null
        }
        fun made() = GuideSounds.of(request.pulse, request.targetHz, sampleRate, request.inTuneSeconds, request.level)
        return when (request.pulse) {
            GuidePulse.LOOSEN -> high[request.level] ?: made().also { high[request.level] = it }
            GuidePulse.TIGHTEN -> low[request.level] ?: made().also { low[request.level] = it }
            else -> chord?.takeIf { chordSeconds == request.inTuneSeconds } ?: made().also {
                chord = it
                chordSeconds = request.inTuneSeconds
            }
        }
    }

    /** One session: the sound playing, where it is, and the next one waiting for it to end. */
    private inner class GuideSession : PlayerSessions.Chunks<Request> {
        private var sound: FloatArray? = null
        private var position = 0
        private var next: Request.Play? = null

        /** Samples left of the stop's fade, or -1 while none. */
        private var fadeLeft = -1
        private val fadeLength = maxOf(1, (STOP_FADE_SECONDS * sampleRate).toInt())

        override fun render(request: Request?, buffer: FloatArray): Int {
            when (request) {
                is Request.Stop -> {
                    next = null
                    if (sound != null && fadeLeft < 0) fadeLeft = fadeLength
                }
                is Request.Play -> if (sound == null) start(request) else next = request
                null -> Unit
            }
            if (sound == null) next?.let { start(it) }
            val playing = sound ?: return 0
            var count = 0
            while (count < buffer.size && position < playing.size && fadeLeft != 0) {
                var v = playing[position++]
                if (fadeLeft > 0) v *= (--fadeLeft).toFloat() / fadeLength
                buffer[count++] = v
            }
            if (position >= playing.size || fadeLeft == 0) {
                sound = null
                fadeLeft = -1
            }
            return count
        }

        private fun start(request: Request.Play) {
            sound = samplesFor(request)
            position = 0
            fadeLeft = -1
            next = null
        }
    }

    /** What [play] and [stop] ask the session for. */
    private sealed interface Request {
        data object Stop : Request

        /** A sound: [pulse]'s for a string tuned to [targetHz], the chord [inTuneSeconds] long, a beat at [level]. */
        class Play(val pulse: GuidePulse, val targetHz: Float, val inTuneSeconds: Float, val level: Int) : Request
    }

    private companion object {
        const val WRITER_THREAD_NAME = "GuideSoundPlayer"
        const val BUFFERED_CHUNKS = 4

        /** How quickly [stop] silences a sound: quick, yet long enough not to click. */
        const val STOP_FADE_SECONDS = 0.005f
    }
}

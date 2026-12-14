package io.github.klaboukes.twangle.core.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

/**
 * What the app's sound players (reference tone, drone, metronome) share: a mono float `AudioTrack`
 * at the phone's native output rate, blocking writes, and the volume panel (or, with a screen reader, a word) at media
 * volume 0. The
 * tone's and the drone's sessions around it are [PlayerSessions].
 */
internal object AudioOutput {

    private const val CHANNEL_MASK = AudioFormat.CHANNEL_OUT_MONO
    private const val ENCODING = AudioFormat.ENCODING_PCM_FLOAT
    private const val MIN_SAMPLE_RATE = 16_000
    private const val MAX_SAMPLE_RATE = 192_000
    private const val DEFAULT_SAMPLE_RATE = 48_000

    /** The phone's native output rate, or 48 kHz if it reports nothing usable. */
    fun nativeSampleRate(): Int = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
        .takeIf { it in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE } ?: DEFAULT_SAMPLE_RATE

    /**
     * A streaming mono float track whose buffer holds at least [minFrames] samples.
     *
     * @throws IllegalStateException if it doesn't initialize; [UnsupportedOperationException] from
     *   the builder when the format can't be played.
     */
    fun openTrack(sampleRate: Int, attributes: AudioAttributes, minFrames: Int): AudioTrack {
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, CHANNEL_MASK, ENCODING)
        val bufferBytes = maxOf(minBytes, minFrames * Float.SIZE_BYTES)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(CHANNEL_MASK)
                    .setEncoding(ENCODING)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            throw IllegalStateException("AudioTrack did not initialize at $sampleRate Hz")
        }
        return track
    }

    /**
     * Blocks until [count] samples of [buffer] are queued. A failing write, or a run of writes
     * that take nothing (a track the system stopped), throws [IllegalStateException] rather than
     * spinning; the players end their session quietly on it.
     */
    fun write(track: AudioTrack, buffer: FloatArray, count: Int) {
        transferFully(
            count = count,
            pause = ::pauseAfterEmptyStep,
            onError = { throw IllegalStateException("AudioTrack.write failed: $it") },
            onStalled = { throw IllegalStateException("AudioTrack.write took nothing $MAX_EMPTY_STEPS times in a row") },
        ) { done -> track.write(buffer, done, count - done, AudioTrack.WRITE_BLOCKING) }
    }

    /** Stops and frees [track], ignoring a track that is already broken. */
    fun close(track: AudioTrack) {
        runCatching {
            track.pause()
            track.flush()
        }
        track.release()
    }

    /** One pace for every player's "Media volume is off" ([VolumeOffNotice]). */
    private val volumeOffNotice = VolumeOffNotice(SystemClock::elapsedRealtime)

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * At media volume 0 a sound would be silent. Without a screen reader: show the phone's volume panel (at its level,
     * not changing it), so the player sees why and can turn it up with the volume keys ([showsVolumePanel]). With one:
     * the screen reader is told "Media volume is off", once and at a steady pace ([VolumeOffNotice]), through an
     * announcement, which doesn't move its focus as the panel's window did.
     */
    fun showVolumeIfSilent(context: Context, audioManager: AudioManager) {
        runCatching {
            val accessibility = context.getSystemService(AccessibilityManager::class.java)
            val screenReader = accessibility?.isTouchExplorationEnabled == true
            val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (showsVolumePanel(volume, screenReader)) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            } else if (accessibility != null && volumeOffNotice.saysNow(volume, screenReader)) {
                announce(context, accessibility, inAppLanguage(context).getString(R.string.media_volume_off))
            }
        }
    }

    /**
     * Has the screen reader say [text] where it is, without moving its focus: an announcement event from the app, sent
     * on the main thread (the players call from their writer threads). Android's `announceForAccessibility` does the
     * same from a view; the players have none.
     */
    private fun announce(context: Context, accessibility: AccessibilityManager, text: String) {
        mainHandler.post {
            runCatching {
                if (accessibility.isEnabled) {
                    val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        AccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
                    } else {
                        @Suppress("DEPRECATION")
                        AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT)
                    }
                    event.packageName = context.packageName
                    event.className = AudioOutput::class.java.name
                    event.text.add(text)
                    accessibility.sendAccessibilityEvent(event)
                }
            }
        }
    }

    /**
     * [context] in the app's own language. Android 13+ gives the application context the language picked in Settings
     * itself; before, AppCompat sets it on the app's activities and, as it does, the process's default locales, which a
     * sound's start (always from an open screen) follows. Where neither says, the phone's language is kept. The lint
     * check is about Play's per-language splits, which `:app` turns off (`bundle.language.enableSplit = false`).
     */
    @SuppressLint("AppBundleLocaleChanges")
    private fun inAppLanguage(context: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return context
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocales(LocaleList.getDefault()) })
    }

    /**
     * Whether a sound starting at media [volume] shows the volume panel: only at 0, and never while a [screenReader] is
     * on (Phase 99). The panel is a window of its own that takes the focus; as it went, TalkBack put its focus on the
     * screen's first stop (Ear training's Back, seconds after the player picked an exercise) and said the app's name.
     */
    fun showsVolumePanel(volume: Int, screenReader: Boolean): Boolean = volume == 0 && !screenReader
}

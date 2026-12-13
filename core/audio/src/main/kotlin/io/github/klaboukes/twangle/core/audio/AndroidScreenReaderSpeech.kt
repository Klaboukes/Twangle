package io.github.klaboukes.twangle.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * [ScreenReaderSpeech] from the phone's own reports (Phase 81).
 *
 * A screen reader is on while touch exploration is (`AccessibilityManager.isTouchExplorationEnabled`, followed through
 * its listener): TalkBack and the screen readers built like it turn it on. Only then is the playback watched, with
 * `AudioManager.registerAudioPlaybackCallback` (API 26, the app's minSdk), which reports every app's players whenever
 * one starts, pauses, stops or goes.
 *
 * What it relies on, checked on the Xiaomi 12X (Android 13) on 2026-11-07:
 * - TalkBack's speech is played by the text-to-speech engine's app, not TalkBack's, as an `AudioTrack` with the usage
 *   `USAGE_ASSISTANCE_ACCESSIBILITY` (and content type unknown); its earcons are a `SoundPool` with the same usage.
 *   So a sound is the screen reader's by its usage alone, never by its app.
 * - Each spoken phrase is a new player, started, then stopped once the engine has played its last sample (Android's
 *   `BlockingAudioTrack` waits for that before it stops), then released; the next phrase starts within ~0.1 s. The
 *   earcons' `SoundPool` goes back to idle when quiet.
 * - An app without the system's privileges is told only of the players that are playing now (Android leaves out the
 *   idle, paused and stopped ones, and blanks their app; their usage stays), and this class can't ask a player's state
 *   (`getPlayerState` is hidden). So "an accessibility player is in the list" means "the screen reader sounds now".
 *   The same held on the Android 17 emulator (2026-12-12): Google's speech engine starts and stops a player per phrase.
 *
 * Only a voice the microphone can hear counts (2026-12-12): while TalkBack speaks into earbuds or headphones
 * ([voiceIntoTheRoom]) the tuner keeps listening, since each spoken reading took 1.5 to 2.4 s on the Xiaomi and the
 * tuner deaf for all of it left about one vibration-guide tap a pluck.
 */
class AndroidScreenReaderSpeech(context: Context) : ScreenReaderSpeech {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val voiceAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).build()
    private val accessibilityManager = context.getSystemService(AccessibilityManager::class.java)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val speaking: Flow<Boolean> = touchExploration()
        .flatMapLatest { on -> if (on) accessibilityPlayback() else flowOf(false) }
        .distinctUntilChanged()

    override val screenReaderOn: Flow<Boolean> = touchExploration()

    /** Whether a screen reader is on, now and on every change. */
    private fun touchExploration(): Flow<Boolean> = callbackFlow {
        // Told on the main thread; the listener only hands the answer on.
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on -> trySend(on) }
        accessibilityManager.addTouchExplorationStateChangeListener(listener)
        trySend(accessibilityManager.isTouchExplorationEnabled)
        awaitClose { accessibilityManager.removeTouchExplorationStateChangeListener(listener) }
    }.conflate().distinctUntilChanged()

    /** Whether any app plays a sound with the accessibility usage now, and on every change. */
    internal fun accessibilityPlayback(): Flow<Boolean> = callbackFlow {
        // Called on the main thread (no handler given), a few times per spoken phrase; it only looks through a short list.
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                trySend(anyAccessibility(configs))
            }
        }
        audioManager.registerAudioPlaybackCallback(callback, null)
        trySend(anyAccessibility(audioManager.activePlaybackConfigurations))
        awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
    }.conflate().distinctUntilChanged()

    private fun anyAccessibility(configs: List<AudioPlaybackConfiguration>): Boolean =
        configs.any { it.audioAttributes.usage == AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY } &&
            audioManager.voiceIntoTheRoom(voiceAttributes)

    internal companion object {
        /**
         * Outputs heard only by the player: wired and USB headsets and headphones, hearing aids, and Bluetooth
         * earbuds and headsets. Classic Bluetooth (A2DP) can't be told from a Bluetooth speaker without a Bluetooth
         * permission the app doesn't ask for; earbuds are by far the commoner, and in a speaker the voice comes a
         * moment late and soft against a plucked string, while the reading's pacing says it only once anyway.
         */
        private val IN_EAR = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
        )

        /** The voice plays on [types] (Android 13+): heard in the room unless all are in the ear; none known counts as heard. */
        fun routedIntoTheRoom(types: List<Int>): Boolean = types.isEmpty() || types.any { it !in IN_EAR }

        /** [types] are the connected outputs (before Android 13): heard in the room unless one is in the ear. */
        fun connectedIntoTheRoom(types: List<Int>): Boolean = types.none { it in IN_EAR }
    }
}

/**
 * Whether a voice played with [attributes] (the screen reader's, or Twangle's own spoken guide's) goes where the
 * microphone can hear it. From Android 13 the system says where a sound with those attributes goes now; before, a
 * connected earbud or headphone counts as where it goes, as Android sends media and speech there when one is connected.
 */
internal fun AudioManager.voiceIntoTheRoom(attributes: AudioAttributes): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AndroidScreenReaderSpeech.routedIntoTheRoom(getAudioDevicesForAttributes(attributes).map { it.type })
    } else {
        AndroidScreenReaderSpeech.connectedIntoTheRoom(getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type })
    }

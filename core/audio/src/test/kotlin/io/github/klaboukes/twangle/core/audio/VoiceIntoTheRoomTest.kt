package io.github.klaboukes.twangle.core.audio

import android.media.AudioDeviceInfo
import io.github.klaboukes.twangle.core.audio.AndroidScreenReaderSpeech.Companion.connectedIntoTheRoom
import io.github.klaboukes.twangle.core.audio.AndroidScreenReaderSpeech.Companion.routedIntoTheRoom
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether TalkBack's voice can reach the microphone, from where it plays (2026-12-12). */
class VoiceIntoTheRoomTest {

    @Test
    fun `the phone's speaker is heard`() {
        assertTrue(routedIntoTheRoom(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertTrue(routedIntoTheRoom(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)))
    }

    @Test
    fun `earbuds and headphones are not`() {
        for (type in listOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
        )) {
            assertFalse("type $type", routedIntoTheRoom(listOf(type)))
        }
    }

    @Test
    fun `a sound played on earbuds and the speaker at once is heard`() {
        assertTrue(routedIntoTheRoom(listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
    }

    @Test
    fun `an unknown route counts as heard`() {
        assertTrue(routedIntoTheRoom(emptyList()))
    }

    @Test
    fun `before Android 13 a connected headphone takes the voice`() {
        assertTrue(connectedIntoTheRoom(listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertFalse(
            connectedIntoTheRoom(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)),
        )
    }
}

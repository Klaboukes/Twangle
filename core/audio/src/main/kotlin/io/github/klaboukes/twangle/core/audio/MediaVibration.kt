package io.github.klaboukes.twangle.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * The vibration motor played as media vibrations: every vibration Twangle makes on the phone and the watch (the
 * vibration guide, the in-tune click, the metronome's beat). Played without attributes, Android 13 and later file a
 * vibration under a second as touch feedback (`Usage=TOUCH` in `dumpsys vibrator_manager`, on the Xiaomi 12X and the
 * Galaxy Watch 5): the touch-feedback strength then scales it and its switch silences it, with no word to the player,
 * though nobody touched anything. A player who turned touch feedback off for the whole device still feels these.
 * The watch's guide played this way since Phase 80; the phone's guide and in-tune click since 2026-12-12, from a blind
 * player's review on Accessible Android (the taps were hard to feel); the metronome's beats and the watch's in-tune tap
 * the same day. On the watch media vibrations start as quickly as touch ones (strum-and-metronome.md, *On the watch*).
 *
 * The attributes are made once, so a vibration allocates nothing.
 */
class MediaVibration(private val vibrator: Vibrator) {
    private val attributes: Any = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA)
    } else {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    }

    val hasVibrator: Boolean get() = vibrator.hasVibrator()

    @Suppress("DEPRECATION")
    fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, attributes as VibrationAttributes)
        } else {
            vibrator.vibrate(effect, attributes as AudioAttributes)
        }
    }

    fun cancel() = vibrator.cancel()

    companion object {
        /** The device's own motor (the default one where there are several), as media vibrations. */
        fun of(context: Context): MediaVibration = MediaVibration(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            },
        )
    }
}

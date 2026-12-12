package io.github.klaboukes.twangle.feature.tuner.components

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import io.github.klaboukes.twangle.core.dsp.smoothing.InTuneTickRule

/**
 * Plays [tick] when the note becomes in tune, if [enabled] (rules in [InTuneTickRule]). [target]
 * identifies the target note, so a short drop-out on the same note doesn't tick twice. Whether it
 * was in tune survives rotation and a trip to settings, so coming back to a note that is still in
 * tune doesn't tick again.
 */
@Composable
fun InTuneHaptic(
    inTune: Boolean,
    target: Any?,
    enabled: Boolean,
    tick: () -> Unit = rememberVibratorTick(),
    clock: () -> Long = SystemClock::uptimeMillis,
) {
    val currentTarget by rememberUpdatedState(target)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentTick by rememberUpdatedState(tick)
    val rule = rememberSaveable(saver = TICK_RULE_SAVER) { InTuneTickRule(initiallyInTune = inTune) }
    LaunchedEffect(inTune) {
        if (rule.update(inTune, currentTarget, clock()) && currentEnabled) currentTick()
    }
}

private val TICK_RULE_SAVER = Saver<InTuneTickRule, Boolean>(
    save = { it.wasInTune },
    restore = { InTuneTickRule(initiallyInTune = it) },
)

/**
 * One short click on the vibration motor, as a media vibration ([MediaVibration]): not touch feedback, which many
 * people switch off for the whole phone; the tuner has its own switch.
 */
@Composable
private fun rememberVibratorTick(): () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        val vibrator = MediaVibration(context.vibrator())
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(TICK_MILLIS, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        { if (vibrator.hasVibrator) vibrator.vibrate(effect) }
    }
}

/** The phone's vibration motor (the default one on phones with several). */
internal fun Context.vibrator(): Vibrator =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        getSystemService(Vibrator::class.java)
    }

/**
 * [vibrator] played as media vibrations (2026-12-12, from a blind player's review on Accessible Android: the taps
 * were hard to feel). Played without attributes, Android 13 and later file any vibration under a second as touch
 * feedback (`Usage=TOUCH` in `dumpsys vibrator_manager` on the Xiaomi 12X): the phone's touch-feedback setting then
 * scales it down, and turned off, silences it without a word. The watch's guide has played as media since Phase 80
 * (`AndroidWatchGuideVibrator`). The attributes are made once, so a vibration allocates nothing.
 */
internal class MediaVibration(private val vibrator: Vibrator) {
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
}

/** Length of the fallback tick on Android 8–9, which have no predefined click. */
private const val TICK_MILLIS = 20L

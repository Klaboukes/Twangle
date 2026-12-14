package io.github.klaboukes.twangle.core.audio

/**
 * Whether a sound starting at media volume 0 tells a screen reader so (Phase 99): "Media volume is off", said once.
 * A sighted player gets the phone's volume panel there ([AudioOutput.showsVolumePanel]); with a screen reader on the
 * panel's window took TalkBack's focus, so it isn't shown, and without this a blind player would hear nothing and not
 * know why.
 *
 * At most once per sound start, and not again within [QUIET_MILLIS] of the last time, whichever sound starts (the
 * reference tone, the drone, the metronome and Ear training's question share one pace through [AudioOutput]): a player
 * going through six pegs' tones, or starting and stopping the metronome, hears it once, not each time.
 *
 * Thread-safe: the players' writer threads ask it.
 */
internal class VolumeOffNotice(private val clockMillis: () -> Long) {

    // Guarded by this: when it was last said, or null for never.
    private var lastSaidMillis: Long? = null

    /** Asked as a sound starts at media [volume]: true if it is to be said now, which counts as said. */
    @Synchronized
    fun saysNow(volume: Int, screenReader: Boolean): Boolean {
        val now = clockMillis()
        if (!says(volume, screenReader, now, lastSaidMillis)) return false
        lastSaidMillis = now
        return true
    }

    companion object {
        /**
         * How long after it was said it stays unsaid: long enough for a round of the six reference tones or a few
         * metronome starts, short enough that a player who comes back to a sound later hears it again.
         */
        const val QUIET_MILLIS = 30_000L

        /** Said only at volume 0 with a [screenReader] on, and not within [QUIET_MILLIS] of [lastSaidMillis]. */
        fun says(volume: Int, screenReader: Boolean, nowMillis: Long, lastSaidMillis: Long?): Boolean =
            volume == 0 && screenReader && (lastSaidMillis == null || nowMillis - lastSaidMillis >= QUIET_MILLIS)
    }
}

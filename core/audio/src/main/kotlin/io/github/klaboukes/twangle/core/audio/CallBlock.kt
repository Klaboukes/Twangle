package io.github.klaboukes.twangle.core.audio

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Tells the screens that a call (ringing, a phone call, a voice or video chat, [isCallMode]) kept a player from
 * sounding, so a button that seems to do nothing says why ([MetronomePlayer.blockedByCall] and the others'). Nothing
 * is replayed to a new collector, and a burst nobody has read yet counts as one.
 */
class CallBlock {
    private val told = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Once for each sound a call kept from starting, or stopped. */
    val flow: Flow<Unit> = told.asSharedFlow()

    /** A call was in the way; from any thread. */
    fun tell() {
        told.tryEmit(Unit)
    }
}

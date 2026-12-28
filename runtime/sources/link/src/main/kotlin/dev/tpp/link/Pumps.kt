package dev.tpp.link

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.launch

/**
 * The two coroutines that move the transport's events into the owner's channel and the owner's units into the
 * transport. They never touch the core. The channel of commands is unbounded and every event is posted, so nothing is
 * dropped, merged or reordered between the transport and the owner.
 */
internal class Pumps(
    private val transport: Transport,
    private val commands: SendChannel<Command>,
    private val outbox: ReceiveChannel<Outgoing>,
    private val currentEpoch: () -> Int,
) {
    /** Starts the two coroutines as children of [scope] under one job, which the owner cancels at the end. */
    fun start(scope: CoroutineScope): Job =
        scope.launch {
            launch { readEvents() }
            launch { sendUnits() }
        }

    private suspend fun readEvents() {
        val failure = runCatching { transport.events.collect { commands.trySend(Command.Event(it)) } }.exceptionOrNull()
        if (failure is CancellationException) throw failure
        commands.trySend(Command.Fault(failure ?: IllegalStateException("the event stream of the transport ended")))
    }

    private suspend fun sendUnits() {
        for (outgoing in outbox) {
            if (outgoing.epoch != currentEpoch()) { // Q163
                commands.trySend(Command.SendDone) // the connection it was made for is gone: it is not sent
                continue
            }
            val failure = runCatching { transport.send(outgoing.bytes) }.exceptionOrNull()
            if (failure is CancellationException) throw failure
            commands.trySend(if (failure == null) Command.SendDone else Command.SendFailed(failure))
        }
    }
}

package dev.tpp.link

import dev.tpp.link.core.CallSide
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel

/** What the owner reads from its channel: events of the transport, and requests of callers. */
internal sealed interface Command {
    /** The next event of [Transport.events]; they are posted in the order of the stream. */
    class Event(
        val event: TransportEvent,
    ) : Command

    /** The unit handed to the sender coroutine was taken by the transport (or dropped as stale). */
    data object SendDone : Command

    /** [Transport.send] threw: a fault of the transport object. */
    class SendFailed(
        val cause: Throwable,
    ) : Command

    /** [Transport.events] ended or threw: a fault of the transport. */
    class Fault(
        val cause: Throwable,
    ) : Command

    /** A caller (or a handler) wants a send done. */
    class Submit(
        val op: Operation,
    ) : Command

    /** The coroutine that waits for [op] was cancelled. */
    class Abandon(
        val op: Operation,
    ) : Command

    /** [Link.counters]: runs [read] on the owner; [abandon] runs instead when the link was closed first. */
    class Inspect(
        val read: () -> Unit,
        val abandon: () -> Unit,
    ) : Command

    /** The application has taken [n] items of the stream that [side] receives in the call [callId]. */
    class Consume(
        val side: CallSide,
        val callId: Int,
        val n: Int,
    ) : Command

    /** [Link.close]: close the session with [reason], hand the CLOSE to the transport, then stop. */
    class Close(
        val reason: Int,
        val done: CompletableDeferred<Unit>,
    ) : Command
}

/**
 * Runs [read] on the owner and returns what it gives. When the owner has stopped (the link is closed) nobody else
 * touches the core any more, so [read] runs here and gives the last values.
 */
internal suspend fun <T> SendChannel<Command>.inspect(read: () -> T): T {
    val done = CompletableDeferred<T>()
    val run: () -> Unit = { done.complete(read()) }
    if (!trySend(Command.Inspect(run, run)).isSuccess) run()
    return done.await()
}

/**
 * Closes the channel and ends every command that is still queued: a submit fails with [error], a close or an inspect
 * is completed. Nothing is queued after this.
 */
internal fun Channel<Command>.closeAndDrain(error: LinkException) {
    close()
    var next = tryReceive().getOrNull()
    while (next != null) {
        if (next is Command.Submit) next.op.result.completeExceptionally(error)
        if (next is Command.Close) next.done.complete(Unit)
        if (next is Command.Inspect) next.abandon()
        next = tryReceive().getOrNull()
    }
}

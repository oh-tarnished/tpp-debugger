package dev.tpp.link

import dev.tpp.link.core.CallSide
import dev.tpp.link.core.LinkEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.SendChannel

/** What a coroutine of the application uses to put an operation into the owner's queue and to wait for it. */
internal class Submitter(
    private val commands: SendChannel<Command>,
) {
    /** Posts [op]; [LinkClosed] when the link is closed. */
    fun submit(op: Operation) {
        if (!commands.trySend(Command.Submit(op)).isSuccess) throw LinkClosed()
    }

    /** The caller of [op] gave up: it leaves the queue, or its call is cancelled in the core. */
    fun abandon(op: Operation) {
        commands.trySend(Command.Abandon(op))
    }

    /** Posts [op] and waits for its end: its payload, or the failure. A cancelled caller abandons [op]. */
    suspend fun execute(op: Operation): ByteArray {
        submit(op)
        try {
            return op.result.await()
        } catch (cancelled: CancellationException) {
            abandon(op)
            throw cancelled
        }
    }

    /** The application has taken [n] items of the call [callId] (spec 7.7 rule 2); the core may then grant more. */
    fun consume(
        side: CallSide,
        callId: Int,
        n: Int,
    ) {
        commands.trySend(Command.Consume(side, callId, n))
    }
}

/** The consume() of the core for the application, run on the owner (spec 7.7 rule 2). */
internal class Consumes(
    private val core: LinkEndpoint,
    private val clock: LinkClock,
) {
    /** The application took [n] items of the stream of [callId]: a grant may follow (a call that ended: no effect). */
    fun consume(
        side: CallSide,
        callId: Int,
        n: Int,
    ) {
        core.consume(side, callId, n, clock.nowMs())
    }
}

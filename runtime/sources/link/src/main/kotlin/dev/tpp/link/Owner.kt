package dev.tpp.link

import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

/**
 * The owner of one link: the one coroutine that holds the core. It takes commands from a channel, sleeps until the
 * next deadline of the core (or of a queued call), runs the timers, and after every step settles: acts on what the
 * callbacks recorded, hands the next unit to the sender, and publishes state and events. Nothing else touches the core.
 */
internal class Owner(
    private val clock: LinkClock,
    private val commands: Channel<Command>,
    private val session: Session,
    private val sends: Sends,
    private val consumes: Consumes,
    private val outputs: Outputs,
) {
    private var closing: Command.Close? = null

    /** Runs until the link is closed, or the coroutine is cancelled; [shutdown] always runs. */
    suspend fun run(
        pumps: Pumps,
        scope: CoroutineScope,
        shutdown: (Command.Close?) -> Unit,
    ) {
        val helpers = pumps.start(scope)
        try {
            settle()
            while (!finished()) step()
        } finally {
            helpers.cancel()
            shutdown(closing)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun step() {
        val wake = minOf(session.nextDeadline(), sends.nextExpiry())
        if (wake == Long.MAX_VALUE) {
            handle(commands.receive())
        } else {
            select {
                commands.onReceive { handle(it) }
                onTimeout((wake - clock.nowMs()).coerceAtLeast(0)) { session.tick() }
            }
        }
        settle()
    }

    private fun finished(): Boolean = closing != null && session.drained

    private fun handle(command: Command) {
        when (command) {
            is Command.Event -> transportEvent(command.event)
            Command.SendDone -> session.sendDone()
            is Command.SendFailed -> sendFailed(command.cause)
            is Command.Fault -> fault(command.cause)
            is Command.Submit -> sends.submit(command.op)
            is Command.Abandon -> sends.abandon(command.op)
            is Command.Consume -> consumes.consume(command.side, command.callId, command.n)
            is Command.Inspect -> command.read()
            is Command.Close -> close(command)
        }
    }

    /** Passes one event of the stream to the core, in order; a unit is never held back or checked (Q162). */
    private fun transportEvent(event: TransportEvent) {
        when (event) {
            is TransportEvent.Up -> unitSize(session.up(event.unitSize), event.unitSize)
            is TransportEvent.UnitSize -> unitSize(session.resize(event.size), event.size)
            is TransportEvent.Received -> session.receive(event.bytes)
            is TransportEvent.Down -> session.down()
        }
    }

    /** A unit size that the core refuses is a fault of the transport: the session is lost (Q164). */
    private fun unitSize(
        result: LinkResult,
        size: Int,
    ) {
        if (result != LinkResult.OK) fault(InvalidArgument("the unit size $size was refused"))
    }

    private fun sendFailed(cause: Throwable) {
        session.sendDone()
        fault(cause)
    }

    private fun fault(cause: Throwable) { // Q60, Q61, Q160
        session.fault()
        sends.failQueued(CallFailed(LinkStatus.UNAVAILABLE))
        outputs.fault(cause)
    }

    private fun close(command: Command.Close) {
        val result = session.close(command.reason)
        if (result == LinkResult.OK) {
            closing = command
            sends.failQueued(CallFailed(LinkStatus.UNAVAILABLE))
        } else {
            command.done.completeExceptionally(result.toException())
        }
    }

    private fun settle() {
        val reports = outputs.reports
        do {
            if (reports.takeLost()) sends.failQueued(CallFailed(LinkStatus.UNAVAILABLE)) // Q61
            if (reports.takeOpened()) sends.resumeParked()
            if (reports.takeCanSend()) sends.retry()
            sends.expire()
            session.pump()
        } while (reports.hasWork())
        outputs.refresh()
    }
}

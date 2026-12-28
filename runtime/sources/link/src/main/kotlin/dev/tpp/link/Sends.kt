package dev.tpp.link

import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CancellationException

/**
 * The sends of the application, from the owner's side: it runs each operation in the core, queues the ones that get
 * WOULD_BLOCK (backpressure, spec 6.7) and retries them, whenever the core reports CAN_SEND or a new send arrives. The
 * order is strict for each channel (api.md 5.2: first come, first served): a send never passes an earlier waiting
 * send of its channel, whatever the earlier one waits for; the pings have a lane of their own, and sends of other
 * channels are not held up. A waiter that leaves (cancelled, expired) lets the ones behind it move up. Owner only.
 */
internal class Sends(
    private val core: LinkEndpoint,
    private val clock: LinkClock,
    private val served: Served,
    private val pending: Pending,
    private val streams: Streams,
) {
    private val waiters = Waiters()

    /** Takes a new operation: it queues behind the waiting ones and every queued send is tried in order. */
    fun submit(op: Operation) {
        if (op.kind == OpKind.CALL) op.expiresAt = clock.nowMs() + op.arg // Q62
        waiters.add(op)
        retry()
    }

    /**
     * The event OPEN: the replies that the core refused as NOT_OPEN (receive-ready, not yet OPEN, spec 7.3) are sent
     * now, in their place in the lane, unless their call ended meanwhile (CANCEL, expiry, session loss), which
     * [attempt] finds out. Q120
     */
    fun resumeParked() {
        if (waiters.unpark()) retry()
    }

    /** Offers the queued sends, lane by lane in order; the ones taken or refused for good leave the queue (Q67). */
    fun retry() {
        val now = clock.nowMs()
        waiters.drain { attempt(it, now) }
    }

    /** The caller of [op] was cancelled: it leaves the queue, or its call is cancelled in the core (once). */
    fun abandon(op: Operation) {
        if (waiters.remove(op)) {
            if (waiters.waiting(op.lane)) retry() // Q234: the ones behind it move up, and nothing else would wake them
            return
        }
        if (pending.forget(op) && op.kind == OpKind.CALL && !op.cancelSent) {
            op.cancelSent = true
            core.cancel(op.callId, clock.nowMs())
            streams.endCaller(op.callId, null)
        }
    }

    /** The time of the first queued call that runs out, or Long.MAX_VALUE. */
    fun nextExpiry(): Long = waiters.nextExpiry()

    /** Fails the queued calls whose time has run out; the sends behind them move up (Q234). */
    fun expire() {
        val now = clock.nowMs()
        val removed =
            waiters.removeIf { op ->
                op.expired(now).also { if (it) op.result.completeExceptionally(deadlineExceeded()) }
            }
        if (removed) retry()
    }

    /** The session ended: what was never accepted fails with [error]. What the core accepted fails by itself. */
    fun failQueued(error: LinkException) {
        waiters.clear().forEach { it.result.completeExceptionally(error) }
    }

    /** The link is closed: everything fails with [error]. */
    fun failAll(error: LinkException) {
        failQueued(error)
        pending.failAll(error)
    }

    private fun attempt(
        op: Operation,
        now: Long,
    ): Boolean {
        if (!op.claim(served)) return true // the call of this reply ended while it waited: nothing is sent
        val outcome =
            if (op.expired(now)) {
                Result.failure<LinkResult>(deadlineExceeded())
            } else {
                runCatching { op.execute(core, now) }
            }
        return outcome.fold({ conclude(op, it, now) }, { error ->
            if (error is CancellationException) throw error
            op.fail(error)
        })
    }

    /** True when [op] is done with the queue; false when it stays (WOULD_BLOCK, or parked until OPEN). */
    private fun conclude(
        op: Operation,
        result: LinkResult,
        now: Long,
    ): Boolean =
        when {
            result == LinkResult.WOULD_BLOCK -> {
                op.blocked = true
                op.noCredit = core.lacksCredit(op)
                false
            }

            result == LinkResult.TOO_LARGE && op.kind == OpKind.REPLY && op.payload.isNotEmpty() -> {
                op.arg = LinkStatus.INTERNAL.code
                op.payload = ByteArray(0)
                attempt(op, now)
            }

            result == LinkResult.NOT_OPEN && op.kind == OpKind.REPLY && op.token != null -> {
                op.parked = true // Q120: kept, with the lane behind it, until the event OPEN (Q233)
                op.claimed = false
                op.token?.let(served::park)
                false
            }

            result == LinkResult.OK -> {
                streams.accepted(op)
                pending.register(op)
                true
            }

            else -> {
                op.result.completeExceptionally(result.toException())
                true
            }
        }
}

/** True when an ITEM or an RITEM was refused for want of credit: only a grant of the peer frees it (spec 7.7). */
private fun LinkEndpoint.lacksCredit(op: Operation): Boolean {
    val call = op.streamCall ?: return false
    return (op.kind == OpKind.ITEM || op.kind == OpKind.RITEM) && !hasCredit(call.side, call.id)
}

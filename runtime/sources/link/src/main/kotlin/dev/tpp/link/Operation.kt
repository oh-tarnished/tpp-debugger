package dev.tpp.link

import dev.tpp.link.core.CallSide
import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.LinkResult
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The lane of the pings: they have a queue of their own, apart from every channel (Q233). */
internal const val PING_LANE = -1

/** A call at one end: the [side] that holds it and its [id] there. */
internal data class StreamCall(
    val side: CallSide,
    val id: Int,
)

/** The sends that the owner performs for a caller or for a handler. */
internal enum class OpKind { PUBLISH, ACK_PUBLISH, CALL, PING, REPLY, ITEM, END, RITEM }

/**
 * One send of the application, from its command until it ends. It is created by a caller (or a handler) and is
 * given to the owner, which alone reads and writes the mutable fields. [arg] is the timeout in ms of a call, the
 * status of a reply; [id] is the call id of a reply.
 */
internal class Operation(
    val kind: OpKind,
    val channel: Int,
    val id: Int,
    var arg: Int,
    var payload: ByteArray,
) {
    /** Completed by the owner: the payload of the REPLY for a call, empty for the others. */
    val result: CompletableDeferred<ByteArray> = CompletableDeferred()

    /** The streams of a streamed call: set by the typed layer before the op is submitted (see [Inbox]). */
    var stream: Inbox? = null

    /** The reply of a served call: the entry of [Served] that it answers. */
    var token: ServeToken? = null
    var callId: Int = 0
    var expiresAt: Long = Long.MAX_VALUE
    var blocked: Boolean = false
    var cancelSent: Boolean = false

    /** True once a reply has taken its served call from [Served] (it is then no longer cancelled by the core). */
    var claimed: Boolean = false

    /** True while a reply that the core refused as NOT_OPEN waits for the event OPEN (Q120). */
    var parked: Boolean = false

    /** True when the core refused an ITEM or RITEM for want of stream credit, which only a grant of the peer frees. */
    var noCredit: Boolean = false

    /**
     * The call that the op belongs to at this end, for the kinds that its stream orders: the issued call of an ITEM or
     * an END, the served call of an RITEM or a REPLY (the two call tables have ids of their own); null for the others.
     */
    val streamCall: StreamCall?
        get() =
            when (kind) {
                OpKind.ITEM, OpKind.END -> StreamCall(CallSide.CALLER, id)
                OpKind.RITEM, OpKind.REPLY -> StreamCall(CallSide.CALLEE, id)
                else -> null
            }

    /** The queue that keeps the order of this send: its channel (a reply: the channel of its call), or [PING_LANE]. */
    val lane: Int get() = if (kind == OpKind.PING) PING_LANE else channel

    /** True when the op waited in the queue of WOULD_BLOCK and its call deadline has passed. */
    fun expired(now: Long): Boolean = blocked && expiresAt <= now

    /**
     * A reply takes its served call from [served] when it is first offered, so that a CANCEL or an expiry can still end
     * it before; false when the call has ended. Any other op, and a reply that took it already, gives true.
     */
    fun claim(served: Served): Boolean {
        if (kind != OpKind.REPLY || claimed) return true
        claimed = served.finish(token)
        return claimed
    }

    /** Ends the op with [error] (one that is no [LinkException] is wrapped as [CoreFailure]); true: it is done. */
    fun fail(error: Throwable): Boolean {
        result.completeExceptionally(error as? LinkException ?: CoreFailure(error))
        return true
    }

    /** Runs the op in the core at [now]. */
    fun execute(
        core: LinkEndpoint,
        now: Long,
    ): LinkResult =
        when (kind) {
            OpKind.PUBLISH -> {
                core.publish(channel, id, false, payload, now)
            }

            OpKind.ACK_PUBLISH -> {
                core.publish(channel, id, true, payload, now)
            }

            OpKind.PING -> {
                core.ping(now)
            }

            OpKind.REPLY -> {
                core.reply(id, arg, payload, now)
            }

            OpKind.ITEM -> {
                core.item(id, payload, now)
            }

            OpKind.END -> {
                core.end(id, now)
            }

            OpKind.RITEM -> {
                core.ritem(id, payload, now)
            }

            OpKind.CALL -> {
                call(core, now)
            }
        }
}

/** The CALL of [this]: a streamed call is refused UNSUPPORTED before its REQUEST when streaming is not usable (7.7). */
private fun Operation.call(
    core: LinkEndpoint,
    now: Long,
): LinkResult {
    if (stream != null && !core.peerInfo().streamingUsable) return LinkResult.UNSUPPORTED
    val remaining = if (blocked) (expiresAt - now).toInt() else arg
    val start = core.call(channel, id, remaining, payload, now)
    callId = start.callId
    return start.result
}

/** The operation of [Link.call]: the payload is copied, the timeout rounded up to whole milliseconds. */
internal fun callOperation(
    channel: Int,
    id: Int,
    timeout: Duration,
    payload: ByteArray,
): Operation = Operation(OpKind.CALL, channel, id, timeout.wholeMillisecondsUp(), payload.copyOf())

/** The timeout in whole milliseconds, rounded up, within an Int (the core refuses what is outside its range). */
internal fun Duration.wholeMillisecondsUp(): Int {
    val whole = inWholeMilliseconds
    val rounded = if (this > whole.milliseconds) whole + 1 else whole
    return rounded.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

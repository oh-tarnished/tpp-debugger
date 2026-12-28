package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.core.engine.channel.ChannelEnv

/**
 * How a call ends for the application (spec 7.4, 7.5): the completion is reported, and a freed entry is CAN_SEND.
 * Q38: the completion carries the channel of the REQUEST.
 */
internal class CallEnds(
    private val env: ChannelEnv,
) {
    /** Reports the end of the call of [entry] with [status]; the entry stays (Replied, Cancelling). */
    fun complete(
        entry: IssuedEntry,
        status: LinkStatus,
        payload: ByteArray = EMPTY,
    ) = report(LinkCompletion(entry.callId, entry.channel, status, payload))

    /**
     * The call ends and its entry is freed: the entry first (so that the callback finds a finished call), then the
     * completion, then CAN_SEND (spec 6.7: a completion is reported before it).
     */
    fun finish(
        entry: IssuedEntry,
        status: LinkStatus,
        payload: ByteArray = EMPTY,
    ) {
        val completion = LinkCompletion(entry.callId, entry.channel, status, payload)
        entry.free()
        report(completion)
        env.canSend.freed()
    }

    /** Reports [completion] to the listener. */
    fun report(completion: LinkCompletion) {
        env.reporter.callback { it.onResult(completion) }
    }
}

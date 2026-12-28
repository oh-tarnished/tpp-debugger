package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkItem
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.handlerStatus
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.EndHeader
import dev.tpp.link.core.packet.GrantHeader
import dev.tpp.link.core.packet.ItemHeader
import dev.tpp.link.core.packet.RgrantHeader
import dev.tpp.link.core.packet.RitemHeader
import dev.tpp.link.core.packet.StreamHeader

/**
 * What arrives of the five streaming kinds (spec 5.4 step 8, 7.3, 7.7): each is looked up in the table that spec 7.1
 * names for it (ITEM, END and RGRANT in the served calls, RITEM and GRANT in the issued calls).
 */
internal class StreamRx(
    private val env: ChannelEnv,
    private val issued: IssuedTable,
    private val served: ServedTable,
) {
    /**
     * Admission, step 8: null when the message goes on; OK when no call is open (the normal race of a call that has
     * ended: delivered to nobody); MALFORMED for an ITEM or END after the END, and an ITEM or RITEM outside the window.
     */
    fun admit(header: StreamHeader): Int? {
        val state = lookup(header) ?: return AckStatus.OK
        val afterEnd = (header is ItemHeader || header is EndHeader) && state.ended
        val outside = (header is ItemHeader || header is RitemHeader) && state.received == state.granted
        return if (afterEnd || outside) AckStatus.MALFORMED else null
    }

    /** Completion: the final status of the message (spec 7.3). A call that ended since the admission answers OK. */
    fun deliver(
        channel: Int,
        header: StreamHeader,
        payload: ByteArray,
    ): Int {
        val state = lookup(header) ?: return AckStatus.OK
        return when (header) {
            is ItemHeader -> item(LinkItem(channel, header.callId, false, payload), header)
            is RitemHeader -> item(LinkItem(channel, header.callId, true, payload), header)
            is EndHeader -> end(state, header)
            is GrantHeader -> grant(state, header.limit)
            is RgrantHeader -> grant(state, header.limit)
        }
    }

    private fun lookup(header: StreamHeader): StreamState? =
        when (header) {
            is ItemHeader, is EndHeader, is RgrantHeader -> served.handling(header.callId)?.stream
            is RitemHeader, is GrantHeader -> issued.openCall(header.callId)?.stream
        }

    /** The item goes to the handler; its result is the final status; an OK counts the item as received. */
    private fun item(
        item: LinkItem,
        header: StreamHeader,
    ): Int {
        val status = handlerStatus(env.reporter.handler { it.onItem(item) }, env.counters)
        if (status == AckStatus.OK) lookup(header)?.countReceived() // the handler may have ended the call
        return status
    }

    private fun end(
        state: StreamState,
        header: EndHeader,
    ): Int {
        state.ended = true
        env.reporter.event(LinkEventCode.REQUEST_END, header.callId)
        return AckStatus.OK
    }

    private fun grant(
        state: StreamState,
        limit: Int,
    ): Int {
        if (state.applyGrant(limit)) env.canSend.freed()
        return AckStatus.OK
    }
}

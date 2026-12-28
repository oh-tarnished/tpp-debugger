package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.RequestHeader
import dev.tpp.link.core.packet.StreamHeader

/**
 * What the channel layer needs from the calls layer (spec 7.3, 7.4, 14.5): the callee side of REQUEST, and the
 * delivery of REQUEST, REPLY and CANCEL at completion. [NoCalls] stands for a side with no call layer.
 */
internal interface CallLayer {
    /** Step 8 of spec 5.4 for a REQUEST: null when its entry is reserved, else the status of the answer. */
    fun admitRequest(header: RequestHeader): Int? = null

    /**
     * Step 8 of spec 5.4 for the kinds ITEM, END, RITEM, GRANT and RGRANT: null when the message goes on to its slot
     * or its delivery, else the final status of the answer (OK when no call is open: delivered to nobody).
     */
    fun admitStream(header: StreamHeader): Int? = null

    /** A REQUEST that was admitted (its entry reserved) never completed: refused later, slot timeout, session lost. */
    fun abandoned(header: RequestHeader) = Unit

    /** A REQUEST, REPLY or CANCEL is complete (spec 7.3): the final status of the answer (an OK frees nothing). */
    fun deliver(
        channel: Int,
        header: MessageHeader,
        payload: ByteArray,
        nowMs: Long,
    ): Int

    /** The session ended: the call tables are cleared (the completions are the calls layer's). */
    fun sessionEnded() = Unit

    /** The channel layer is built: the calls layer may now send through [senders] (called once). */
    fun attach(
        env: ChannelEnv,
        senders: ChannelSenders,
    ) = Unit

    /**
     * True when a CANCEL, a grant or an END waits for the in-flight position of [channel]: it blocks acknowledged
     * sends (spec 7.4, 7.7).
     */
    fun waitingForPosition(channel: Int): Boolean = false

    /** The position of [channel] is free: the waiting message that takes it (CANCEL, grants, then END), or null. */
    fun nextForPosition(channel: Int): TxMessage? = null
}

/**
 * A side with no call layer (Q27): a REQUEST finds no handler (NO_HANDLER); a REPLY of a call that is not open and
 * a CANCEL of an unknown call are answered OK (spec 7.3).
 */
internal object NoCalls : CallLayer { // Q27
    override fun deliver(
        channel: Int,
        header: MessageHeader,
        payload: ByteArray,
        nowMs: Long,
    ): Int = if (header is RequestHeader) AckStatus.NO_HANDLER else AckStatus.OK
}

package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkMessage
import dev.tpp.link.core.engine.control.Control
import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.PublishHeader

/** The kind of a message that has none: a continuation that found no slot (its own nibble is not looked at). */
internal const val NO_KIND = 255

/** A message that arrived whole: where it came from, its kind and its parsed header (none on channel 0). */
internal class Arrived(
    val channel: Int,
    val ackReq: Boolean,
    val kind: Int,
    val header: MessageHeader?,
) {
    /** The message of a packet that passed admission. */
    constructor(
        packet: DataPacket,
        accepted: Accepted,
    ) : this(packet.channel, packet.ackReq, accepted.kind, accepted.header)

    /** The message of a slot that is complete. */
    constructor(slot: RxSlot) : this(slot.channel, slot.ackReq, slot.kind, slot.header)
}

/** The application's answer to a complete message and the counting of every answer (spec 5.4 completion, 7.3). */
internal class Completion(
    private val env: ChannelEnv,
    private val control: Control,
    private val calls: CallLayer,
) {
    /** Delivers the complete [message] with [payload] and returns the final status of the answer. */
    fun deliver(
        message: Arrived,
        payload: ByteArray,
        nowMs: Long,
    ): Int {
        val header = message.header
        return when {
            message.channel == 0 -> control.complete(message.kind, payload)
            header is PublishHeader -> publish(message, header, payload)
            header != null -> calls.deliver(message.channel, header, payload, nowMs)
            else -> AckStatus.UNSUPPORTED
        }
    }

    /**
     * The message is answered with [status]: a refusal is counted (also a best-effort one, spec 3.6), and the refusal
     * of the peer's SETUP is told to the session (spec 8.6).
     */
    fun answered(
        message: Arrived,
        status: Int,
    ) {
        when {
            status == AckStatus.AUTH -> {
                env.counters.add(LinkCounter.AUTH) // counted by that name (spec 3.6)
            }

            status != AckStatus.OK -> {
                env.counters.add(REFUSED[status - 1])
            }
        }
        if (message.channel == 0 && message.kind == 0) control.setupAnswered(status)
        if (message.channel == 0 && message.kind == OP_SECURE) control.secure.refusedAtAdmission(status)
        if (message.channel == 0) env.services.secure?.finished(message.kind)
    }

    private fun publish(
        message: Arrived,
        header: PublishHeader,
        payload: ByteArray,
    ): Int {
        val delivered = LinkMessage(message.channel, header.id, message.ackReq, payload)
        val result = env.reporter.handler { it.onMessage(delivered) }
        return handlerStatus(result, env.counters)
    }

    private companion object {
        /** The counters of the refused statuses 1..7 in the order of the statuses. */
        val REFUSED =
            listOf(
                LinkCounter.REFUSED_BUSY,
                LinkCounter.REFUSED_TOO_LARGE,
                LinkCounter.REFUSED_UNKNOWN_ID,
                LinkCounter.REFUSED_UNSUPPORTED,
                LinkCounter.REFUSED_NOT_OPEN,
                LinkCounter.REFUSED_NO_HANDLER,
                LinkCounter.REFUSED_MALFORMED,
            )
    }
}

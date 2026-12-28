package dev.tpp.link.core.engine.security

import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.FinalAck
import dev.tpp.link.core.packet.HelloPacket
import dev.tpp.link.core.packet.Packet

/** What the channel layer knows that the plain-packet rules of spec 3.7 ask about channel 0. */
internal interface HandshakeFacts {
    /** True when [packet] is a copy (d = 255) of the SECURE message that channel 0 finished last (spec 5.2). */
    fun repeatsSecure(packet: DataPacket): Boolean = false

    /** True when [packet] is an ACK of this side's own SECURE message that is still in flight (spec 3.7). */
    fun handshakeAck(packet: AckPacket): Boolean = false

    /** True when the receive slot of channel 0 holds a SECURE message (its first fragment gave the kind). */
    fun secureSlotOpen(): Boolean = false
}

/** The facts of a layer that has no handshake: nothing repeats, nothing matches. */
internal object NoHandshake : HandshakeFacts

/** What a packet taken for sending becomes at a required side (spec 3.7). */
internal enum class Outbound {
    /** Goes out as it is: a HELLO or a packet of the handshake. */
    PLAIN,

    /** Goes out inside a SEALED packet. */
    SEAL,

    /** Not sent: a side that is not keyed sends only a HELLO, SECURE messages and ACKs of channel 0. */
    SKIP,
}

/**
 * The PLAIN rule (spec 3.7): in ESTABLISHED and OPEN a required side processes a plain packet only when it belongs
 * to the handshake. A side that is not keyed (a side with secure_refused too) takes a SECURE message or an ACK of
 * channel 0; a keyed side only the d = 255 copy of a SECURE message that it answered, and an ACK of its own SECURE
 * message in flight.
 */
internal fun SecureLink.plainOk(
    packet: Packet,
    facts: HandshakeFacts,
): Boolean =
    when (packet) {
        is DataPacket -> packet.channel == 0 && packet.kind == OP_SECURE && (!keyed || repeat(packet, facts))
        is AckPacket -> packet.channel == 0 && (!keyed || facts.handshakeAck(packet))
        else -> false
    }

private fun SecureLink.repeat(
    packet: DataPacket,
    facts: HandshakeFacts,
): Boolean = packet.ackReq && facts.repeatsSecure(packet) && note

/**
 * Which way a packet goes out (spec 3.7): a HELLO, a SECURE message and the ACKs of a SECURE message are plain; with
 * keys every other packet is sealed; without keys nothing else leaves. The initiator that takes a packet of its message
 * 1 now expects message 2.
 */
internal fun SecureLink.outbound(
    packet: Packet,
    facts: HandshakeFacts,
): Outbound {
    val secure = packet is DataPacket && packet.channel == 0 && packet.kind == OP_SECURE
    if (secure && initiator) handshake.sent1 = true
    val handshakeKind = packet is HelloPacket || secure || (packet is AckPacket && packet.channel == 0)
    return when {
        !handshakeKind -> if (keyed) Outbound.SEAL else Outbound.SKIP
        keyed && packet is AckPacket && !ackIsPlain(packet, facts) -> Outbound.SEAL
        else -> Outbound.PLAIN
    }
}

/** A final ACK of channel 0 is plain by the note, a progress ACK when the slot of channel 0 holds a SECURE message. */
private fun SecureLink.ackIsPlain(
    packet: AckPacket,
    facts: HandshakeFacts,
): Boolean = if (packet is FinalAck) note else facts.secureSlotOpen()

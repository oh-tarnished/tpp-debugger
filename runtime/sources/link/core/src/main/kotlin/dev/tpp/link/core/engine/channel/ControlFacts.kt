package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.engine.security.HandshakeFacts
import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.DataPacket

private const val SEQ_MASK = 255

/** What channel 0 knows for the plain-packet rules of spec 3.7: the receive state, the sender and the slot. */
internal class ControlFacts(
    private val senders: ChannelSenders,
    private val out: AckOut,
    private val slots: RxSlots,
) : HandshakeFacts {
    override fun repeatsSecure(packet: DataPacket): Boolean {
        val distance = (packet.seq - out.states[0].expected) and SEQ_MASK
        return distance == SEQ_MASK
    }

    override fun handshakeAck(packet: AckPacket): Boolean {
        val flight = senders.acknowledged[0].flight
        return flight != null && flight.message.kind == OP_SECURE && flight.seq == packet.seq
    }

    override fun secureSlotOpen(): Boolean = slots.controlHolds(OP_SECURE)
}

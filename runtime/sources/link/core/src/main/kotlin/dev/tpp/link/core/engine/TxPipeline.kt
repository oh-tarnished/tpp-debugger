package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.engine.security.Outbound
import dev.tpp.link.core.engine.security.SecureLink
import dev.tpp.link.core.engine.security.Sizes
import dev.tpp.link.core.engine.security.outbound
import dev.tpp.link.core.frame.CrcTrailer
import dev.tpp.link.core.frame.StreamFrames
import dev.tpp.link.core.packet.HelloPacket
import dev.tpp.link.core.packet.Packet
import dev.tpp.link.core.packet.PacketCodec

/**
 * What the core returns when asked for a unit: the choice of the next packet (spec 5.5: the queued CLOSE, a pending
 * HELLO, then ACKs and DATA of the channel layer) and its wire form: the packet, the CRC trailer with the prefix of
 * spec 4.3, the stream frame with the extra 00 of spec 4.4.
 */
internal class TxPipeline(
    private val services: Services,
    private val channels: ChannelLayer,
    private val hello: HelloSender,
    private val port: SessionPort,
) {
    private val session = services.session
    private val binding = services.binding
    private var scratch = ByteArray(0)

    /** Writes the next unit into [out] (at least [Binding.wireUnitSize] bytes) and returns its length, 0 for none. */
    fun poll(
        out: ByteArray,
        nowMs: Long,
    ): Int {
        var size = SKIPPED
        while (size == SKIPPED) {
            val packet = channels.takeClose(nowMs) ?: hello.take(nowMs) ?: takeData(nowMs)
            size = if (packet == null) 0 else write(packet, out, nowMs)
        }
        return size
    }

    private fun takeData(nowMs: Long): Packet? = if (session.isOpenSession) channels.takePacket(nowMs) else null

    private fun write(
        packet: Packet,
        out: ByteArray,
        nowMs: Long,
    ): Int {
        val capacity = binding.usablePacketSize()
        if (scratch.size < capacity + CrcTrailer.SIZE) scratch = ByteArray(capacity + CrcTrailer.SIZE)
        val link = services.secure
        val way = if (link == null) Outbound.PLAIN else link.outbound(packet, channels.handshake)
        val size =
            when (way) {
                Outbound.PLAIN -> PacketCodec.build(packet, scratch, 0, capacity)
                Outbound.SEAL -> sealed(checkNotNull(link), packet, capacity)
                Outbound.SKIP -> SKIPPED
            }
        // Q143: a packet that does not fit cannot happen (the sizes are kept, spec 4.2): a lost unit, none returned
        return when (size) {
            PacketCodec.NO_FIT, LOST -> 0
            SKIPPED -> SKIPPED
            else -> unit(packet, size, out, nowMs)
        }
    }

    /**
     * Seals [packet] into the scratch buffer (spec 3.7) and returns the size of the SEALED packet. When the counter
     * FFFFFFFF would be needed or the library fails, the session is lost with the cause SECURITY inside this call and
     * no packet is returned (spec 3.7, 10.3): [LOST]. The CLOSE of a local close takes the keys with it.
     */
    private fun sealed(
        link: SecureLink,
        packet: Packet,
        capacity: Int,
    ): Int {
        val inner = PacketCodec.toBytes(packet, capacity - Sizes.SEAL_BYTES)
        val wire = if (inner == null) null else link.channel.seal(inner)
        val size =
            when {
                inner == null -> PacketCodec.NO_FIT
                wire == null -> LOST.also { port.lose(SessionLostCause.SECURITY) }
                else -> wire.size.also { System.arraycopy(wire, 0, scratch, 0, it) }
            }
        // the CLOSE of a local close was the last packet: the keys go
        if (session.state == LinkState.CLOSED) link.sessionEnded(false)
        return size
    }

    private fun unit(
        packet: Packet,
        size: Int,
        out: ByteArray,
        nowMs: Long,
    ): Int {
        val content = if (binding.crc) CrcTrailer.append(sender(packet), receiver(packet), scratch, 0, size) else size
        services.counters.add(LinkCounter.PACKETS_OUT)
        return if (binding.framed) {
            StreamFrames.writeUnit(scratch, 0, content, binding.takeFrame(nowMs), out)
        } else {
            System.arraycopy(scratch, 0, out, 0, content)
            content
        }
    }

    /** The CRC prefix (spec 4.3): zero for a HELLO, else my nonce then the peer's. */
    private fun sender(packet: Packet): UInt = if (packet is HelloPacket) 0u else session.myNonce

    private fun receiver(packet: Packet): UInt = if (packet is HelloPacket) 0u else session.peerNonce
}

/** poll: the packet is not sent and the next one is looked at (a side that is not keyed sends only the handshake). */
private const val SKIPPED = -2

/** write: the session was lost inside the call (spec 3.7), no packet. */
private const val LOST = -3

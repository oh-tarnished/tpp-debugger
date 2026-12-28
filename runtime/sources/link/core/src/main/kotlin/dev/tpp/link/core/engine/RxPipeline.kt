package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.engine.security.plainOk
import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.frame.FrameSink
import dev.tpp.link.core.frame.StreamSplitter
import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.CrcCheck
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.HelloPacket
import dev.tpp.link.core.packet.Packet
import dev.tpp.link.core.packet.PacketCodec
import dev.tpp.link.core.packet.ParseResult
import dev.tpp.link.core.packet.ReceiveRules
import dev.tpp.link.core.packet.SealedPacket

/**
 * What a receiver does with bytes (spec 3.5): framing on a stream binding, the checks of steps 1 to 5 by
 * [PacketCodec.receive], then step 6 by state. A valid HELLO goes to the [HelloReceiver]; a valid DATA or ACK packet of
 * an open session goes to the [ChannelLayer]. Every drop is counted here.
 */
internal class RxPipeline(
    private val services: Services,
    private val channels: ChannelLayer,
    private val hello: HelloReceiver,
) : FrameSink {
    private val session = services.session
    private val secure get() = services.secure
    private val splitter =
        if (services.binding.framed) StreamSplitter(services.config.maxPacket, services.binding.crc) else null
    private var now = 0L

    /** Bytes arrived at [nowMs]: one unit (boundaries) or any chunk of a stream. */
    fun receive(
        data: ByteArray,
        offset: Int,
        length: Int,
        nowMs: Long,
    ) {
        now = nowMs
        if (splitter != null) splitter.feed(data, offset, length, this) else unit(data, offset, length)
    }

    override fun onUnit(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) = unit(bytes, offset, length)

    override fun onDrop(reason: DropReason) = services.counters.drop(reason)

    /** A unit after deframing: an empty one is dropped and not counted, any other is handed to step 2 (PACKETS_IN). */
    private fun unit(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) {
        if (length > 0) services.counters.add(LinkCounter.PACKETS_IN)
        val crc =
            if (services.binding.crc) CrcCheck(session.peerNonce, session.myNonce, session.isOpenSession) else null
        val rules = ReceiveRules(services.config.maxPacket, crc, allowSealed = secure != null)
        when (val result = PacketCodec.receive(bytes, offset, length, rules)) {
            is ParseResult.Dropped -> services.counters.drop(result.reason)
            is ParseResult.Parsed -> byState(result.packet, false)
        }
    }

    /**
     * Spec 3.5 step 6 and the table of 8.3: what the state does with a valid packet. [sealed] is true for the packet
     * inside a SEALED packet, which is not plain: the PLAIN rule of spec 3.7 does not apply to it.
     */
    private fun byState(
        packet: Packet,
        sealed: Boolean,
    ) {
        when {
            session.state == LinkState.CLOSED -> {
                services.counters.drop(DropReason.NOT_ESTABLISHED)
            }

            packet is HelloPacket -> {
                hello.receive(packet, now)
            }

            session.state == LinkState.HELLO -> {
                services.counters.drop(DropReason.NOT_ESTABLISHED)
                hello.stray(now)
            }

            packet is SealedPacket -> {
                openSealed(packet)
            }

            !passesPlainRule(packet, sealed) -> {
                services.counters.drop(DropReason.PLAIN)
            }

            packet is DataPacket -> {
                channels.onData(packet, now)
            }

            packet is AckPacket -> {
                channels.onAck(packet, now)
            }
        }
    }

    /** The PLAIN rule (spec 3.7): true for an off side, for a packet that came sealed, or for one of the handshake. */
    private fun passesPlainRule(
        packet: Packet,
        sealed: Boolean,
    ): Boolean {
        val link = secure
        return if (link == null) {
            true
        } else {
            link.rxPlain = !sealed
            sealed || link.plainOk(packet, channels.handshake)
        }
    }

    /** A SEALED packet in ESTABLISHED or OPEN: checks 3 to 8 of spec 3.7, then the packet inside from step 5 on. */
    private fun openSealed(packet: SealedPacket) {
        val inner = checkNotNull(secure).channel.open(packet.bytes)
        if (inner != null) {
            val control = inner[0].toInt() and CONTROL_MASK
            val type = (control ushr TYPE_SHIFT) and TYPE_MASK
            if ((control ushr FORMAT_SHIFT) != 0 || (type != TYPE_DATA && type != TYPE_ACK)) {
                services.counters.drop(DropReason.BAD_TYPE)
            } else {
                when (val parsed = PacketCodec.parse(inner)) {
                    is ParseResult.Dropped -> services.counters.drop(parsed.reason)
                    is ParseResult.Parsed -> byState(parsed.packet, true)
                }
            }
        }
    }
}

private const val CONTROL_MASK = 0xFF
private const val TYPE_SHIFT = 4
private const val TYPE_MASK = 3
private const val FORMAT_SHIFT = 6
private const val TYPE_DATA = 1
private const val TYPE_ACK = 2

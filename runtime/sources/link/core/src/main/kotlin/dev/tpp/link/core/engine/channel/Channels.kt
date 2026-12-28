package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.engine.ChannelLayer
import dev.tpp.link.core.engine.Services
import dev.tpp.link.core.engine.SessionPort
import dev.tpp.link.core.engine.control.CloseQueue
import dev.tpp.link.core.engine.control.Control
import dev.tpp.link.core.engine.security.HandshakeFacts
import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.FinalAck
import dev.tpp.link.core.packet.Packet
import dev.tpp.link.core.packet.ProgressAck

/**
 * The channel layer (spec 5 to 7 and 8.5): the senders and the receivers of every channel, the pending ACKs, channel 0
 * with SETUP, PING and CLOSE. The calls layer plugs in as [calls] ([NoCalls] until it is written).
 */
internal class Channels(
    services: Services,
    port: SessionPort,
    private val calls: CallLayer = NoCalls,
) : ChannelLayer {
    private val env = ChannelEnv(services, port)
    private val senders = ChannelSenders(env)
    private val out = AckOut(env.limits.channels)
    private val slots = RxSlots(env, calls)
    private val control = Control(env, senders)
    private val closing = CloseQueue(senders)
    private val parts = ReceiveParts(slots, AdmissionSteps(env, control, calls), Completion(env, control, calls), calls)
    private val receiver = Receiver(env, out, parts)

    init {
        env.calls = calls
        calls.attach(env, senders)
    }

    override val app: AppChannels = AppOps(Publisher(env, senders), control)

    override val handshake: HandshakeFacts = ControlFacts(senders, out, slots)

    override fun onData(
        packet: DataPacket,
        nowMs: Long,
    ) = receiver.onData(packet, nowMs)

    override fun onAck(
        packet: AckPacket,
        nowMs: Long,
    ) {
        val channel = packet.channel
        when {
            channel >= env.limits.channels -> env.counters.drop(DropReason.NO_CHANNEL)
            packet is FinalAck -> senders.acks[channel].onFinal(packet.seq, packet.status, nowMs)
            packet is ProgressAck -> senders.acks[channel].onProgress(packet.seq, packet.offset, nowMs)
        }
    }

    override fun established(nowMs: Long) = control.established()

    override fun sessionEnded() {
        env.canSend.clear()
        env.txSlots.clear()
        slots.clear()
        out.clear()
        control.reset()
        calls.sessionEnded()
        senders.endSession()
    }

    override fun queueClose(
        reason: Int,
        nowMs: Long,
    ) = closing.queue(reason)

    override fun discardClose() = closing.discard()

    override fun takeClose(nowMs: Long): Packet? = closing.take()

    override fun takePacket(nowMs: Long): Packet? = out.take() ?: senders.takeData(nowMs)

    override fun largestKeptPacketSize(): Int = senders.largestKept()
}

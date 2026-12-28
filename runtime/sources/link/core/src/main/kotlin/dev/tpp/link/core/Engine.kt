package dev.tpp.link.core

import dev.tpp.link.core.engine.ConfigCheck
import dev.tpp.link.core.engine.EngineCore
import dev.tpp.link.core.engine.security.SecureLink

/*
 * The engine behind LinkCore: the session layer, the channel layer and the calls layer (package engine and below).
 * LinkCore only delegates to the three parts, so replacing what is inside this file (and the files it uses) does not
 * touch the public files. The three parts exist because detekt allows 11 functions per class.
 */

/** The engine of one link: the three sides that LinkCore delegates to. */
internal class Engine(
    config: LinkConfig,
    facts: TransportFacts,
    nonces: NonceSource,
    listener: LinkListener,
) {
    init {
        ConfigCheck.check(config, facts)
    }

    private val core = EngineCore(config, facts, nonces, listener)

    /** The transport side. */
    val transport: TransportSide = TransportPart(core)

    /** The application side. */
    val application: ApplicationSide = ApplicationPart(core)

    /** The streaming side: items, END and consume (spec 7.7). */
    val streaming: StreamingSide = StreamingPart(core)

    /** The inspection side. */
    val inspection: Inspection = InspectionPart(core)

    /** The nonce of the latest session attempt: my_nonce, which stays after the session ends (see `SessionData`). */
    val latestNonce: UInt get() = core.services.session.myNonce

    /** The protection of this link, null for an off side; read by the test hook of the vector runner only. */
    val secureLink: SecureLink? get() = core.services.secure
}

/** The transport side: every entry point is one call into the [EngineCore]. */
internal class TransportPart(
    private val core: EngineCore,
) : TransportSide {
    override fun transportUp(
        nonce: UInt,
        nowMs: Long,
    ): LinkResult = core.up(nonce, nowMs)

    override fun transportDown(nowMs: Long): LinkResult = core.down(nowMs)

    override fun setMtu(
        mtu: Int,
        nowMs: Long,
    ): LinkResult = core.setMtu(mtu, nowMs)

    override fun receive(
        data: ByteArray,
        nowMs: Long,
    ): LinkResult = core.receive(data, 0, data.size, nowMs)

    override fun receive(
        data: ByteArray,
        offset: Int,
        length: Int,
        nowMs: Long,
    ): LinkResult = core.receive(data, offset, length, nowMs)

    override fun tick(nowMs: Long): LinkResult = core.tick(nowMs)

    override fun nextDeadline(): Long = core.nextDeadline()

    override fun wireUnitSize(): Int = core.wireUnitSize()

    override fun pollSend(
        out: ByteArray,
        nowMs: Long,
    ): Int = core.pollSend(out, nowMs)
}

/**
 * The application side: publish and ping are the channel layer's, call, cancel and reply the calls layer's, [close]
 * is the session's. Every call runs the due timers first, except inside a callback.
 */
internal class ApplicationPart(
    private val core: EngineCore,
) : ApplicationSide {
    override fun publish(
        channel: Int,
        id: Int,
        acknowledged: Boolean,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { core.application.publish(channel, id, acknowledged, payload, it) }

    override fun call(
        channel: Int,
        id: Int,
        deadlineMs: Int,
        payload: ByteArray,
        nowMs: Long,
    ): CallStart = core.entries.application(nowMs) { core.calls.caller.call(channel, id, deadlineMs, payload, it) }

    override fun cancel(
        callId: Int,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { core.calls.caller.cancel(callId) }

    override fun reply(
        callId: Int,
        status: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { core.calls.callee.reply(callId, status, payload) }

    override fun ping(nowMs: Long): LinkResult = core.entries.application(nowMs) { core.application.ping(it) }

    override fun close(
        reason: Int,
        nowMs: Long,
    ): LinkResult = core.close(reason, nowMs)
}

/** The streaming side (spec 7.7): the calls layer's items, END and consume, allowed in a callback like `call`. */
internal class StreamingPart(
    private val core: EngineCore,
) : StreamingSide {
    private val caller get() = core.calls.caller.streams
    private val callee get() = core.calls.callee.streams

    override fun item(
        callId: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { caller.item(callId, payload) }

    override fun end(
        callId: Int,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { caller.end(callId) }

    override fun ritem(
        callId: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = core.entries.application(nowMs) { callee.ritem(callId, payload) }

    override fun consume(
        side: CallSide,
        callId: Int,
        n: Int,
        nowMs: Long,
    ): LinkResult =
        core.entries.application(nowMs) {
            if (side == CallSide.CALLER) caller.consume(callId, n) else callee.consume(callId, n)
        }
}

/** The inspection side: reads of the session variables and the counters; no timers, no callbacks. */
internal class InspectionPart(
    private val core: EngineCore,
) : Inspection {
    private val services = core.services

    override val state: LinkState get() = services.session.state

    override fun peerInfo(): PeerInfo {
        val session = services.session
        val peer = session.peer
        return PeerInfo(
            state = session.state,
            version = session.version,
            peerMaxPacket = peer.maxPacket,
            peerMaxMessage = peer.maxMessage,
            peerFragWindow = peer.fragWindow,
            agreedNames = session.agreedNames,
            schemasEqual = session.schemasEqual,
            txCodec = session.txCodec,
            rxCodec = session.rxCodec,
            peerStreamWindow = peer.streamWindow,
            streamingUsable = peer.streamWindow > 0 && services.config.streamWindow > 0,
        )
    }

    override fun counter(counter: LinkCounter): Long = services.counters.get(counter)

    override fun hasCredit(
        side: CallSide,
        callId: Int,
    ): Boolean = core.calls.hasCredit(side, callId)
}

package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkListener
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.NonceSource
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.TransportFacts
import dev.tpp.link.core.engine.call.Calls
import dev.tpp.link.core.engine.channel.AppChannels
import dev.tpp.link.core.engine.channel.Channels
import dev.tpp.link.core.engine.security.SecureLink
import dev.tpp.link.core.engine.security.Sizes

private const val MAX_CLOSE_REASON = 255

/** A message in flight no longer fits (spec 4.2), or a protected session is below the unit floor of 41 (spec 10.3). */
private fun tooSmall(
    services: Services,
    channels: ChannelLayer,
): Boolean {
    val usable = services.binding.usablePacketSize()
    val below = minOf(usable, services.session.peer.maxPacket) < Sizes.FLOOR
    return (services.secure?.keyed == true && below) || channels.largestKeptPacketSize() > usable
}

/** The settings with their own copies of the two lists: a caller that changes a list later changes nothing here. */
private fun own(config: LinkConfig): LinkConfig {
    val digests = config.namesDigests.toList()
    return config.copy(namesDigests = digests, codecs = config.codecs.toList())
}

/**
 * The session layer wired together, and the entry points of the transport side. Every entry point that takes a time
 * first runs the due timers (spec 1), and answers BAD_STATE inside a callback (api.md 4, rule 5).
 */
internal class EngineCore(
    config: LinkConfig,
    facts: TransportFacts,
    nonces: NonceSource,
    listener: LinkListener,
    channelFactory: ChannelFactory? = null,
) {
    /** What the layers share; the inspection reads it. The settings are validated by [ConfigCheck] (Q23). */
    val services = Services(own(config), SessionData(), Binding(facts), Counters(), Reporter(listener), Timers())

    /** The common start of the entry points: the clock, the due timers. */
    val entries = Entries(services)

    /** The calls layer: call, cancel and reply of the application, allowed in a callback. */
    val calls = Calls()
    private val hello = HelloSender(services).also { services.timers.add(it) }
    private val security = config.security?.let { SecureLink(services, it, hello) }.also { services.secure = it }
    private val lifecycle = Lifecycle(services, nonces, hello)
    private val channels =
        (channelFactory ?: ChannelFactory { services, port -> Channels(services, port, calls) })
            .create(services, lifecycle)
            .also { lifecycle.channels = it }
    private val rx = RxPipeline(services, channels, HelloReceiver(services, hello, lifecycle))
    private val tx = TxPipeline(services, channels, hello, lifecycle)

    /** The application's sends of the channel layer (publish, ping), allowed in a callback. */
    val application: AppChannels get() = channels.app

    /** Transport up (spec 8.2); a nonce of 0 is INVALID_ARGUMENT (Q20). */
    fun up(
        nonce: UInt,
        nowMs: Long,
    ): LinkResult =
        entry(nowMs) {
            if (nonce == 0u) {
                LinkResult.INVALID_ARGUMENT
            } else {
                lifecycle.up(nonce)
                LinkResult.OK
            }
        }

    /** Transport down (spec 8.3, 8.7). */
    fun down(nowMs: Long): LinkResult =
        entry(nowMs) {
            lifecycle.down()
            LinkResult.OK
        }

    /** Local close with [reason] 0..255 (spec 8.5). */
    fun close(
        reason: Int,
        nowMs: Long,
    ): LinkResult =
        entry(nowMs) {
            if (reason !in 0..MAX_CLOSE_REASON) {
                LinkResult.INVALID_ARGUMENT
            } else {
                lifecycle.close(reason, it)
                LinkResult.OK
            }
        }

    /** A new unit size (spec 4.2); smaller than a message in flight uses: the session is lost (MTU). Q20 */
    fun setMtu(
        mtu: Int,
        nowMs: Long,
    ): LinkResult =
        entry(nowMs) {
            val binding = services.binding
            if (!binding.accepts(mtu)) {
                LinkResult.INVALID_ARGUMENT
            } else {
                binding.changeMtu(mtu)
                if (tooSmall(services, channels)) lifecycle.lose(SessionLostCause.MTU)
                LinkResult.OK
            }
        }

    /** Bytes arrived. */
    fun receive(
        data: ByteArray,
        offset: Int,
        length: Int,
        nowMs: Long,
    ): LinkResult =
        entry(nowMs) {
            if (offset < 0 || length < 0 || length > data.size - offset) {
                LinkResult.INVALID_ARGUMENT
            } else {
                rx.receive(data, offset, length, it)
                LinkResult.OK
            }
        }

    /** Time is now: the due timers ran. */
    fun tick(nowMs: Long): LinkResult = entry(nowMs) { LinkResult.OK }

    /** The earliest deadline of any timer. */
    fun nextDeadline(): Long = services.timers.nextDeadline()

    /** The size of the buffer for [pollSend]. */
    fun wireUnitSize(): Int = services.binding.wireUnitSize()

    /** The next unit to send, or 0; a negative [LinkResult] code when [out] is too small. */
    fun pollSend(
        out: ByteArray,
        nowMs: Long,
    ): Int {
        var written = 0
        val result =
            entry(nowMs) {
                if (out.size < wireUnitSize()) {
                    LinkResult.BUFFER_TOO_SMALL
                } else {
                    written = tx.poll(out, it)
                    LinkResult.OK
                }
            }
        return if (result == LinkResult.OK) written else result.code
    }

    private fun entry(
        nowMs: Long,
        work: (Long) -> LinkResult,
    ): LinkResult = entries.transport(nowMs, work)
}

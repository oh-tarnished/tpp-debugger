package dev.tpp.link.udp

import dev.tpp.link.ConnectFailed
import dev.tpp.link.Link
import dev.tpp.link.LinkUnsupported
import dev.tpp.link.Ownership
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.startLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.nio.channels.DatagramChannel

/**
 * The factories of a link over UDP (spec 4.5), in the pair of runtime-go: [connect] opens what it needs and owns it, so
 * that [Link.close] closes it again; [use] borrows what the caller opened and never closes it. Both return a [Link], so
 * that changing the transport changes one line.
 */
public object Udp {
    /**
     * Binds [UdpOptions.local], sends to and accepts from the peer at [address], and returns the [Link]. It returns
     * when the socket is bound, which is when UDP can carry bytes; there is no connection to wait for, the handshake
     * with the peer runs in the link ([Link.state]). [Link.close] closes the socket.
     *
     * Cancelling the caller closes whatever was opened. Nothing stays open after a failure.
     *
     * @param address the peer, "host:port" (an IPv6 address in brackets)
     * @param config the settings of the core
     * @param scope the scope of the link and of the reader of the socket
     * @param options the local address, the unit size and the options of the link
     * @throws dev.tpp.link.InvalidArgument for an address that is not host:port
     * @throws LinkUnsupported for a unit size outside [MIN_UNIT_SIZE]..[MAX_UNIT_SIZE]
     * @throws ConnectFailed for a host that cannot be resolved or a local address that cannot be bound, with the cause
     */
    public suspend fun connect(
        address: String,
        config: LinkConfig,
        scope: CoroutineScope,
        options: UdpOptions = UdpOptions(),
    ): Link = connectHolding(address, config, scope, options) { yield() }

    /**
     * Starts a link over a [channel] that the caller opened and connected to the peer. The channel is only borrowed:
     * [Link.close] stops reading it and leaves it open, bound and connected, so it can be used again at once (by a
     * second [use], or by the caller). The channel must be in blocking mode, which is its default, and nothing else may
     * read it while the link runs. [UdpOptions.local] is ignored.
     *
     * @param channel an open datagram channel connected to the peer
     * @param config the settings of the core
     * @param scope the scope of the link and of the reader of the channel
     * @param options the unit size and the options of the link
     * @throws LinkUnsupported for a channel with no peer, or a unit size outside [MIN_UNIT_SIZE]..[MAX_UNIT_SIZE]
     * @throws ConnectFailed for a channel that is closed
     */
    public fun use(
        channel: DatagramChannel,
        config: LinkConfig,
        scope: CoroutineScope,
        options: UdpOptions = UdpOptions(),
    ): Link {
        checkUnitSize(options.unitSize)
        if (!channel.isOpen) throw ConnectFailed("the datagram channel is closed")
        val transport = UdpTransport(channel, peerOf(channel), options.unitSize, scope, owned = false)
        return startLink(scope, config, transport, Ownership.OWNED, options.link)
    }

    /**
     * [connect] with a point where a test can hold it: [held] runs with the bound channel before the transport is
     * made, and what it suspends on is where a cancellation finds the channel open.
     */
    internal suspend fun connectHolding(
        address: String,
        config: LinkConfig,
        scope: CoroutineScope,
        options: UdpOptions,
        held: suspend (DatagramChannel) -> Unit,
    ): Link {
        checkUnitSize(options.unitSize)
        val peer = withContext(Dispatchers.IO) { resolvePeer(address) }
        val channel = openBound(options.local)
        var started = false
        try {
            held(channel)
            val transport = UdpTransport(channel, peer, options.unitSize, scope, owned = true)
            val link = startLink(scope, config, transport, Ownership.OWNED, options.link)
            started = true
            return link
        } finally {
            if (!started) runCatching { channel.close() }.getOrDefault(Unit)
        }
    }
}

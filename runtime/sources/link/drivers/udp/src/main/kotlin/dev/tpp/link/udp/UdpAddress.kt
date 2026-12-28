package dev.tpp.link.udp

import dev.tpp.link.ConnectFailed
import dev.tpp.link.InvalidArgument
import dev.tpp.link.LinkUnsupported
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.channels.DatagramChannel

private const val MAX_PORT = 65535

/** The peer of a channel that the caller connected: [LinkUnsupported] when it has none or reads would not block. */
internal fun peerOf(channel: DatagramChannel): InetSocketAddress {
    val peer = channel.remoteAddress as? InetSocketAddress
    if (peer == null) throw LinkUnsupported("the datagram channel has no peer: connect it to the peer before use")
    if (!channel.isBlocking) throw LinkUnsupported("the datagram channel is not in blocking mode")
    return peer
}

/** The unit size is one that the UDP binding carries (spec 4.5), or [LinkUnsupported] names the range. */
internal fun checkUnitSize(unitSize: Int) {
    if (unitSize !in MIN_UNIT_SIZE..MAX_UNIT_SIZE) {
        throw LinkUnsupported("unit size $unitSize is not supported: UDP carries $MIN_UNIT_SIZE..$MAX_UNIT_SIZE bytes")
    }
}

/**
 * The peer from "host:port" (a host name, an IPv4 address, or an IPv6 address in brackets): [InvalidArgument] when the
 * text is not of that form or the port is not 1..65535, [ConnectFailed] with the cause when the host is unknown.
 * Resolving may wait for a name server.
 */
internal fun resolvePeer(address: String): InetSocketAddress {
    val colon = address.lastIndexOf(':')
    val port = if (colon > 0) address.substring(colon + 1).toIntOrNull() else null
    val host = address.substring(0, maxOf(colon, 0)).removeSurrounding("[", "]")
    if (port == null || port !in 1..MAX_PORT || host.isEmpty()) {
        throw InvalidArgument("the peer address '$address' is not host:port with a port of 1..65535")
    }
    val resolved =
        try {
            InetSocketAddress(InetAddress.getByName(host), port)
        } catch (failure: IOException) {
            throw ConnectFailed("the host of '$address' cannot be resolved: $failure", failure)
        }
    return resolved
}

/** A channel bound to [local]; [ConnectFailed] with the cause when it cannot be bound, and nothing is left open. */
internal fun openBound(local: InetSocketAddress): DatagramChannel {
    val channel = DatagramChannel.open()
    try {
        channel.bind(local)
        return channel
    } catch (failure: IOException) {
        channel.close()
        throw ConnectFailed("cannot bind $local: $failure", failure)
    } catch (failure: IllegalArgumentException) {
        channel.close()
        throw ConnectFailed("cannot bind $local: $failure", failure)
    }
}

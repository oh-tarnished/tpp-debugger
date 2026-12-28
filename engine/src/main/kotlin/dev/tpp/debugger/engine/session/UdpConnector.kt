package dev.tpp.debugger.engine.session

import dev.tpp.link.Link
import dev.tpp.link.Ownership
import dev.tpp.link.Transport
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.startLink
import dev.tpp.link.udp.UdpTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress

private const val UNIT_SIZE = 1200
private const val LAST_PORT = 65535

/** Connects to an address over UDP. There is nothing to wait for: the device answers later, or never. */
object UdpConnector : Connector {
    override suspend fun connect(
        target: Target,
        config: LinkConfig,
        scope: CoroutineScope,
        watch: (Transport) -> Transport,
    ): Link =
        withContext(Dispatchers.IO) {
            val (host, port) = hostAndPort(target.id) ?: throw ConnectProblem("${target.id} is not an address with a port", ProblemKind.ADDRESS)
            try {
                val peer = InetSocketAddress(InetAddress.getByName(host), port)
                val transport = UdpTransport(InetSocketAddress(target.localPort), peer, UNIT_SIZE, scope)
                startLink(scope, config, watch(transport), Ownership.OWNED)
            } catch (failed: IOException) {
                throw ConnectProblem("${target.id} cannot be used: ${failed.message}", ProblemKind.ADDRESS, cause = failed)
            }
        }
}

/** The host and the port in [text], written as host:port, or null when it is something else. */
fun hostAndPort(text: String): Pair<String, Int>? {
    val colon = text.lastIndexOf(':')
    val port = if (colon > 0) text.substring(colon + 1).toIntOrNull() else null
    val host = text.take(maxOf(colon, 0)).trim().removeSurrounding("[", "]")
    return if (port == null || port !in 1..LAST_PORT || host.isEmpty() || host.any(Char::isWhitespace)) null else host to port
}

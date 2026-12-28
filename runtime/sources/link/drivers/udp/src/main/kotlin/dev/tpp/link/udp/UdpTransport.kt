package dev.tpp.link.udp

import dev.tpp.link.Transport
import dev.tpp.link.TransportEvent
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The smallest unit of a datagram binding with the CRC trailer: a packet of 20 and the trailer of 4 (spec 4.2). */
public const val MIN_UNIT_SIZE: Int = 24

/** The largest unit of the UDP binding (spec 4.5: unit 24..1400 bytes, so a packet of 20..1396). */
public const val MAX_UNIT_SIZE: Int = 1400

private const val RECEIVE_BUFFER = 65535
private const val POLL_MS = 20
private const val STOP_WAIT_MS = 1000L

/**
 * Link over UDP (spec 4.5): one unit per datagram, on a [DatagramChannel] bound to [local], to and from [peer].
 *
 * The facts are boundaries yes, integrity no, ordered no, reliable no (a UDP checksum is weak and datagrams can be
 * lost, duplicated and reordered), so Link adds the CRC trailer, progress ACKs and the fragment window (spec 4.2).
 * [unitSize] is the whole datagram, trailer included, and must be [MIN_UNIT_SIZE]..[MAX_UNIT_SIZE] (Q184).
 *
 * UDP has no connection: [TransportEvent.Up] is the first event, at once after the bind, and [TransportEvent.Down]
 * comes only with [close], followed by the end of [events]. A datagram that arrives is [TransportEvent.Received], whole
 * and as it is, also when it is longer than the unit size (the core decides what to do with it, Q185); a datagram from
 * an address other than [peer] is ignored (Q186). A send that fails is a lost datagram (the protocol repeats what
 * matters, Q187), except after [close].
 *
 * The reader is one coroutine on [Dispatchers.IO] in [scope]; [send] runs on the same dispatcher, so no thread of the
 * caller blocks. Cancelling [scope] closes the transport.
 *
 * The transport made by [Udp.connect] and by this constructor owns its channel: [close] closes it. The one made by
 * [Udp.use] reads a connected channel of the caller, which [close] never closes: it stops reading (the reader waits
 * for a datagram for at most [POLL_MS] ms at a time, because a blocked read cannot be stopped without closing the
 * channel) and returns after the reader is gone, so that the channel can be used again at once. The reader puts back
 * the `soTimeout` it found when it stops, whether by [close] or because its coroutine or [scope] was cancelled.
 *
 * @param channel the channel; a connected one is written with write, an unconnected one with send to [peer]
 * @param peer the address of the other end, resolved
 * @param unitSize the unit size: the largest datagram this side sends
 * @param scope the scope of the reader coroutine
 * @param owned whether [close] closes [channel]
 */
public class UdpTransport internal constructor(
    private val channel: DatagramChannel,
    private val peer: InetSocketAddress,
    unitSize: Int,
    scope: CoroutineScope,
    private val owned: Boolean,
) : Transport {
    /**
     * Binds a new channel to [local] and owns it.
     *
     * @param local the address to bind (port 0: any free port, see [localAddress])
     * @param peer the address of the other end, resolved
     * @param unitSize the unit size: the largest datagram this side sends
     * @param scope the scope of the reader coroutine
     */
    public constructor(
        local: InetSocketAddress,
        peer: InetSocketAddress,
        unitSize: Int,
        scope: CoroutineScope,
    ) : this(bind(local, peer, unitSize), peer, unitSize, scope, owned = true)

    private val stopped = CountDownLatch(1)
    private val inbox = Channel<TransportEvent>(Channel.UNLIMITED)
    private val lock = Any()

    @Volatile private var closed = false

    override val facts: TransportFacts =
        TransportFacts(mtu = unitSize, boundaries = true, integrity = false, ordered = false, reliable = false)

    override val events: Flow<TransportEvent> = inbox.receiveAsFlow()

    /** The address the channel is bound to, with the port that was chosen when [local] had port 0. */
    public val localAddress: InetSocketAddress = channel.localAddress as InetSocketAddress

    init {
        inbox.trySend(TransportEvent.Up(unitSize)) // Q188
        scope.launch(Dispatchers.IO) { readDatagrams(this) }.invokeOnCompletion {
            stopped.countDown()
            close()
        }
    }

    override suspend fun send(unit: ByteArray) {
        check(!closed) { "the transport is closed" }
        withContext(Dispatchers.IO) { runCatching { write(ByteBuffer.wrap(unit)) } }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            inbox.trySend(TransportEvent.Down())
            inbox.close()
        }
        if (owned) {
            runCatching { channel.close() }.getOrDefault(Unit)
        } else {
            stopped.await(STOP_WAIT_MS, TimeUnit.MILLISECONDS) // the reader sees [closed] within POLL_MS
        }
    }

    private fun write(buffer: ByteBuffer) {
        if (channel.isConnected) channel.write(buffer) else channel.send(buffer, peer)
    }

    // A failure of receive other than a timeout or an ICMP refusal of a connected channel is the end of the channel
    // (close, or a fault of the socket): the loop ends, close() follows. The loop also ends when [reader] is cancelled
    // (its scope ends without close(): a blocked read returns within POLL_MS), and the timeout that a borrowed channel
    // had is put back before the coroutine completes, so before close() returns.
    private fun readDatagrams(reader: CoroutineScope) {
        val socket = channel.socket()
        val found = if (owned) null else runCatching { socket.soTimeout }.getOrNull()
        try {
            if (found != null) socket.soTimeout = POLL_MS
            val packet = DatagramPacket(ByteArray(RECEIVE_BUFFER), RECEIVE_BUFFER)
            while (!closed && reader.isActive) {
                packet.length = RECEIVE_BUFFER
                val received = runCatching { socket.receive(packet) }
                val ended = received.exceptionOrNull()
                if (ended is SocketTimeoutException || ended is PortUnreachableException) continue // no datagram yet
                if (received.isFailure) return
                if (packet.socketAddress == peer) deliver(packet.data.copyOf(packet.length)) // Q186
            }
        } finally {
            if (found != null) runCatching { socket.soTimeout = found }.getOrDefault(Unit)
        }
    }

    private fun deliver(unit: ByteArray) {
        synchronized(lock) { if (!closed) inbox.trySend(TransportEvent.Received(unit)) }
    }
}

private fun bind(
    local: InetSocketAddress,
    peer: InetSocketAddress,
    unitSize: Int,
): DatagramChannel {
    require(unitSize in MIN_UNIT_SIZE..MAX_UNIT_SIZE) { "unit size $unitSize is not $MIN_UNIT_SIZE..$MAX_UNIT_SIZE" }
    require(!peer.isUnresolved) { "the peer address is not resolved" }
    val channel = DatagramChannel.open()
    var bound = false
    try {
        channel.bind(local)
        bound = true
    } finally {
        if (!bound) channel.close()
    }
    return channel
}

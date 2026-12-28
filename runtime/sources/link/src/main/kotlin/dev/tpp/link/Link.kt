package dev.tpp.link

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkCore
import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.LinkListener
import dev.tpp.link.core.LinkMessage
import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.NonceSource
import dev.tpp.link.core.PeerInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration

private const val EVENT_BUFFER = 64
private const val DEFAULT_SUBSCRIPTION_BUFFER = 16

/**
 * One link: coroutines over a [dev.tpp.link.core.LinkCore] and a [Transport] (api.md section 5.2). One internal
 * coroutine, started in [scope], owns the core; every function here is safe to call from any coroutine and only
 * posts a command to that owner. Closing or cancelling [scope] stops the owner and fails every waiter with
 * [LinkClosed].
 *
 * @constructor starts the owner. A transport that is already up starts the handshake at once: its first event is Up.
 * @param scope the scope of the owner and of the handler coroutines of [serve]
 * @param config the settings of the core
 * @param transport the transport; its facts are given to the core
 * @param clock the clock: milliseconds, monotonic, never negative
 * @param nonces the source of the nonces of the handshakes (spec 8.1: the core and [FreshNonces] apply its rules)
 * @param subscriptionBuffer how many messages a collector of [subscribe] may lag behind before it is answered BUSY
 */
public class Link internal constructor(
    private val scope: CoroutineScope,
    transport: Transport,
    clock: LinkClock,
    nonces: NonceSource,
    subscriptionBuffer: Int,
    endpoint: CoreFactory,
) {
    /**
     * The settings the link was made with, as they were given (the default [LinkConfig] when a test scripts the core).
     * A generated table unit compares its numbers with them, so that a service refuses a link of another table.
     */
    public val config: LinkConfig = endpoint.config

    /** A link over a real [LinkCore]. */
    public constructor(
        scope: CoroutineScope,
        config: LinkConfig,
        transport: Transport,
        clock: LinkClock,
        nonces: NonceSource,
        subscriptionBuffer: Int = DEFAULT_SUBSCRIPTION_BUFFER,
    ) : this(scope, transport, clock, nonces, subscriptionBuffer, RealCore(config, transport.facts))

    private val commands = Channel<Command>(Channel.UNLIMITED)
    internal val registry = Registry(subscriptionBuffer)
    internal val submitter = Submitter(commands)
    private val streams = Streams()
    private val served = Served(scope, registry, commands, streams, submitter)
    private val pending = Pending()
    private val reports = Reports()
    private val core = endpoint.create(Listener(registry, served, pending, reports, streams), nonces)
    private val fresh = FreshNonces(nonces, core)
    private val sends = Sends(core, clock, served, pending, streams)
    private val outputs = Outputs(core, reports, served, EVENT_BUFFER)

    init {
        val outbox = Channel<Outgoing>(1)
        val session = Session(core, clock, fresh, outbox, transport.facts.mtu)
        val owner = Owner(clock, commands, session, sends, Consumes(core, clock), outputs)
        val pumps = Pumps(transport, commands, outbox) { session.epoch }
        scope.launch { owner.run(pumps, this) { shutdown(transport, it) } }
    }

    /** The state of the session, starting as [LinkState.Closed]; always current: use it for what must not be missed. */
    public val state: StateFlow<LinkState> get() = outputs.state

    /**
     * The events of the core and the faults of the transport, in order, for a log. Lossy: a slow collector keeps 64
     * events and loses the oldest when more pile up, so it can miss an OPEN or a SESSION_LOST (no replay). It never
     * slows the link; Link never depends on it. Use [state] for what must not be missed.
     */
    public val events: SharedFlow<LinkNotice> get() = outputs.events

    /** What the core knew about the peer after its last step (api.md section 2, tpp_link_peer_info). */
    public val peerInfo: PeerInfo get() = outputs.peer

    /**
     * Publishes [payload] on [channel] with topic [id]. A best-effort publish returns when the core has taken it
     * (it suspends while the core answers WOULD_BLOCK, first come first served). An [acknowledged] one returns after
     * its final ACK, or throws [CallFailed] (UNAVAILABLE when the session is lost). Other failures are subclasses of
     * [LinkException] (for example [NotOpen], [UnknownId], [TooLarge]).
     *
     * Order: sends of one channel reach the core in the order in which this link took them; none passes an earlier one
     * that waits, whatever for (a slot, a call entry, an acknowledgement), except a reply passing a call (Q235).
     */
    public suspend fun publish(
        channel: Int,
        id: Int,
        payload: ByteArray,
        acknowledged: Boolean = false,
    ) {
        val kind = if (acknowledged) OpKind.ACK_PUBLISH else OpKind.PUBLISH
        submitter.execute(Operation(kind, channel, id, 0, payload.copyOf()))
    }

    /**
     * Calls method [id] on [channel] and returns the payload of the REPLY. [timeout] counts from this call, also
     * while the call waits for a free slot; it is rounded up to whole milliseconds and must be 1..2097151 ms. A
     * non-zero status of the callee, a lost session or a deadline throws [CallFailed]. Cancelling the calling coroutine
     * completes the call at once and sends a CANCEL; the caller sees [CancellationException] and never a late result.
     */
    public suspend fun call(
        channel: Int,
        id: Int,
        payload: ByteArray,
        timeout: Duration,
    ): ByteArray = submitter.execute(callOperation(channel, id, timeout, payload))

    /** Sends a PING on channel 0 and returns after its final ACK; [CallFailed] (UNAVAILABLE) if the session is lost. */
    public suspend fun ping() {
        submitter.execute(Operation(OpKind.PING, 0, 0, 0, ByteArray(0)))
    }

    /**
     * The messages published on [channel] with topic [id], as a cold flow: each collector has its own bounded queue and
     * its own copy of every payload (v1 has no subscribe message: it is local). Without a collector a message is
     * answered NO_HANDLER. The owner never waits: a collector that lags by more than the subscription buffer is full.
     * An acknowledged message goes to all collectors or to none: when any is full it is offered to nobody and answered
     * BUSY, so the peer sends it again to all; the slowest collector delays it for all, and one that never reads ends
     * the publish RESOURCE_EXHAUSTED at the peer. A best-effort message goes to each collector with room only.
     */
    public fun subscribe(
        channel: Int,
        id: Int,
    ): Flow<LinkMessage> = registry.flowOf(channel, id) { it }

    /**
     * Serves the calls of method [id] on [channel]: [handler] runs in its own coroutine (a child of the returned job,
     * in the dispatcher of the scope), never in the owner; its result is the REPLY. It may throw [CallFailed] to reply
     * with a status; any other exception is the status INTERNAL. The coroutine is cancelled when the core reports
     * CALL_CANCELLED or CALL_EXPIRED, or the session ends, and then no reply is sent. Cancelling the returned job
     * stops serving. One handler per channel and id.
     */
    public fun serve(
        channel: Int,
        id: Int,
        handler: suspend (LinkRequest) -> ByteArray,
    ): Job = serveCalls(channel, id, false, handler)

    /** [serve], for a handler that takes the items of its call ([streaming], see [ServedCall]). */
    internal fun serveCalls(
        channel: Int,
        id: Int,
        streaming: Boolean,
        handler: suspend (LinkRequest) -> ByteArray,
    ): Job {
        val job = Job(scope.coroutineContext[Job])
        val handling = Handler(job, CoroutineScope(scope.coroutineContext + job), streaming, handler)
        runCatching { registry.serve(channel, id, handling) }.onFailure { job.cancel() }.getOrThrow()
        return job
    }

    /**
     * Closes the session with [reason] (0..255; spec 8.5), waits until the CLOSE has been handed to the transport,
     * closes the transport and stops the link. Afterwards every call throws [LinkClosed]. Does nothing when the link
     * is closed.
     */
    public suspend fun close(reason: Int = 0) { // Q66
        val done = CompletableDeferred<Unit>()
        if (commands.trySend(Command.Close(reason, done)).isSuccess) done.await()
    }

    /** The local counters [which] (spec section 3.6), read on the owner, in the order given; u32 values. */
    public suspend fun counters(which: List<LinkCounter>): List<Long> = commands.inspect { which.map(core::counter) }

    private fun shutdown(
        transport: Transport,
        closing: Command.Close?,
    ) {
        val error = LinkClosed()
        commands.closeAndDrain(error)
        sends.failAll(error)
        registry.closeAll(error)
        streams.closeAll(error)
        served.cancelAll()
        outputs.finish()
        runCatching { transport.close() }.exceptionOrNull()?.let { outputs.fault(it) }
        closing?.done?.complete(Unit)
    }
}

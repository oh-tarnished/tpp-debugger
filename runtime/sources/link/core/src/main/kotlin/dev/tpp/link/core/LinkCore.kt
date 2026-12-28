package dev.tpp.link.core

import dev.tpp.link.core.engine.security.SecureLink

/**
 * The plain Kotlin core of one link (api.md section 5.2): the three entry points on [ByteArray] with a [Long] clock
 * in milliseconds, the calls of the application and the inspection. No coroutines, no I/O, no threads. One link has
 * one owner thread.
 *
 * The functions are those of [TransportSide], [ApplicationSide] and [Inspection]; each is a call into the internal
 * engine.
 *
 * @constructor builds a link in state CLOSED; call `transportUp` when the transport is connected.
 * @param config the settings of the link
 * @param facts the facts of the transport binding, with the unit size at the start
 * @param nonces the source of the nonces of the handshake restarts after the first
 * @param listener the application side: deliveries, requests, results and events
 */
public class LinkCore private constructor(
    private val engine: Engine,
) : LinkEndpoint,
    TransportSide by engine.transport,
    ApplicationSide by engine.application,
    StreamingSide by engine.streaming,
    Inspection by engine.inspection {
    /** A link with the given settings. */
    public constructor(
        config: LinkConfig,
        facts: TransportFacts,
        nonces: NonceSource,
        listener: LinkListener,
    ) : this(Engine(config, facts, nonces, listener))

    override val latestNonce: UInt get() = engine.latestNonce

    /** The protection of this link, null for an off side. Internal: only the test hook of the runner reads it. */
    internal val secureLink: SecureLink? get() = engine.secureLink

    /** Constants of the core. */
    public companion object {
        /** The result of `nextDeadline` when no timer is running (the C contract has UINT64_MAX). */
        public const val NO_DEADLINE: Long = Long.MAX_VALUE // Q12: a Long, not a u64
    }
}

package dev.tpp.link

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkCore
import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.LinkListener
import dev.tpp.link.core.NonceSource
import dev.tpp.link.core.TransportFacts

/** How [Link] gets its core. A test gives a lambda, which scripts the core; [Link.config] is then the default one. */
internal fun interface CoreFactory {
    /** The settings that the core is made with: what [Link.config] shows. */
    val config: LinkConfig get() = LinkConfig()

    /** Makes the core, which reports to [events] and draws its nonces from [nonces]. */
    fun create(
        events: LinkListener,
        nonces: NonceSource,
    ): LinkEndpoint
}

/** A real [LinkCore] over [facts] that gets the nonce source of the caller as it is. */
internal class RealCore(
    override val config: LinkConfig,
    private val facts: TransportFacts,
) : CoreFactory {
    override fun create(
        events: LinkListener,
        nonces: NonceSource,
    ): LinkEndpoint = LinkCore(config, facts, nonces, events)
}

/**
 * The first nonce of an attempt, on the owner only (spec 8.1). Who does what:
 * - the core applies the whole rule to every nonce that it picks itself (a restart after a session loss, or the
 *   replacement in state HELLO): a value that is 0, the previous own nonce or the peer nonce last seen becomes the
 *   previous own nonce plus 1, again plus 1 while still forbidden, and FFFFFFFF + 1 wraps to 0, which is forbidden;
 * - this class applies it to the first nonce of an attempt, the one given to `transportUp`, which the core takes as it
 *   is. No peer nonce is held then (the state is CLOSED, and the next entry into HELLO clears it), so only 0 and the
 *   previous own nonce are forbidden. It does not predict that nonce: it asks the core, whose
 *   [LinkEndpoint.latestNonce] is the nonce of its latest attempt, whoever picked it (the caller, a restart, or the
 *   replacement in state HELLO).
 *
 * The core gets the source of the caller unchanged; this class draws from the same source.
 */
internal class FreshNonces(
    private val source: NonceSource,
    private val core: LinkEndpoint,
) {
    /** The first nonce of an attempt: from the source, but not 0 and not the latest own nonce of the core. */
    fun next(): UInt {
        val previous = core.latestNonce
        var nonce = source.nextNonce()
        if (forbidden(nonce, previous)) nonce = previous + 1u
        while (forbidden(nonce, previous)) nonce += 1u
        return nonce
    }

    private fun forbidden(
        nonce: UInt,
        previous: UInt,
    ): Boolean = nonce == 0u || nonce == previous
}

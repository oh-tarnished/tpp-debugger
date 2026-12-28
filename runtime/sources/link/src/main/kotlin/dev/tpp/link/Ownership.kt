package dev.tpp.link

import dev.tpp.link.core.LinkConfig
import kotlinx.coroutines.CoroutineScope

/** Who closes the [Transport] under a [Link]: the link that was started over it, or the caller who lent it. */
public enum class Ownership {
    /** The link owns the transport: [Link.close], or the end of its scope, closes it. A connect function does this. */
    OWNED,

    /** The caller owns the transport: the link never closes it, whatever happens to it. A use function does this. */
    BORROWED,
}

/**
 * Starts a [Link] over [transport] for a transport factory (`connect`, `use`): the same as the public constructor of
 * [Link], plus [ownership], so that a transport that is [Ownership.BORROWED] is left as it is when the link ends. When
 * the link cannot be started (a configuration that the core refuses), an [Ownership.OWNED] transport is closed again
 * and the failure reaches the caller, so that a failure leaves nothing open; a borrowed one is not touched.
 *
 * @param scope the scope of the link
 * @param config the settings of the core
 * @param transport the transport, up or not yet
 * @param ownership who closes [transport]
 * @param options the clock, the nonces and the buffer of the link
 * @throws IllegalArgumentException for a [config] or transport facts that the core refuses
 */
public fun startLink(
    scope: CoroutineScope,
    config: LinkConfig,
    transport: Transport,
    ownership: Ownership,
    options: LinkOptions = LinkOptions(),
): Link {
    val handed = if (ownership == Ownership.OWNED) transport else BorrowedTransport(transport)
    var started = false
    try {
        val link = Link(scope, config, handed, options.clock, options.nonces, options.subscriptionBuffer)
        started = true
        return link
    } finally {
        if (!started) runCatching { handed.close() }.getOrDefault(Unit)
    }
}

/** [inner] as it is, but [close] does nothing: the link that reads it does not own it. */
private class BorrowedTransport(
    private val inner: Transport,
) : Transport by inner {
    override fun close(): Unit = Unit
}

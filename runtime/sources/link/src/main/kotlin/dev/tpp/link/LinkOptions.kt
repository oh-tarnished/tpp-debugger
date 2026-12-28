package dev.tpp.link

import dev.tpp.link.core.NonceSource
import java.security.SecureRandom

private const val NANOS_PER_MS = 1_000_000L
private const val DEFAULT_SUBSCRIPTION_BUFFER = 16

/**
 * What every transport factory lets the caller choose about the [Link] it starts, with defaults that suit a program:
 * a monotonic clock, random nonces and a short queue for each collector of [Link.subscribe]. Tests give their own
 * clock and nonces.
 *
 * @property clock the clock of the link, in milliseconds, monotonic and never negative; by default a clock of
 *   [System.nanoTime] that starts at 0 when the options are made
 * @property nonces the source of the nonces of the handshakes (spec 8.1); by default [SecureRandom], never 0
 * @property subscriptionBuffer how many messages a collector of [Link.subscribe] may lag behind before it is answered
 *   BUSY; at least 1
 */
public class LinkOptions(
    public val clock: LinkClock = monotonicClock(),
    public val nonces: NonceSource = SecureNonces(),
    public val subscriptionBuffer: Int = DEFAULT_SUBSCRIPTION_BUFFER,
) {
    init {
        require(subscriptionBuffer >= 1) { "subscriptionBuffer $subscriptionBuffer is below 1" }
    }
}

private fun monotonicClock(): LinkClock {
    val origin = System.nanoTime()
    return LinkClock { (System.nanoTime() - origin) / NANOS_PER_MS }
}

/** Nonces from the secure random generator of the platform, never 0. */
private class SecureNonces : NonceSource {
    private val random = SecureRandom()

    override fun nextNonce(): UInt {
        var nonce = random.nextInt().toUInt()
        while (nonce == 0u) nonce = random.nextInt().toUInt()
        return nonce
    }
}

package dev.tpp.link.adapters.jca

/**
 * An algorithm that the provider needs is not on this platform: the provider is not made, so security cannot be
 * enabled (spec section 10.2: a platform without the primitives MUST refuse to enable security). Nothing falls back to
 * another algorithm and nothing to a plain session.
 *
 * @property algorithm the JCA name that is missing, with the service that was asked for
 */
public class CryptoUnavailable(
    public val algorithm: String,
    cause: Throwable?,
) : Exception("this platform lacks $algorithm: Link security is not enabled", cause)

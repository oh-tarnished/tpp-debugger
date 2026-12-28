package dev.tpp.link.core

/** The pre-shared keys of the application (spec section 10.4): a function from key_id to a 32-byte key. */
public fun interface KeyLookup {
    /**
     * The 32-byte key of [keyId] (0..255), or null when there is none. Link calls it only while a handshake runs, wipes
     * its copy after use, stores none and logs none. It must not call into the link.
     */
    public fun keyFor(keyId: Int): ByteArray?
}

/**
 * The settings that make a side required (spec section 10.2): a link whose [LinkConfig] has this is a required side, a
 * link without it is an off side and behaves as a build without security. There is no other mode.
 *
 * This design needs an independent review before a product relies on it (spec section 10).
 *
 * @property crypto the primitives; it must outlive the link
 * @property keyId the key_id of this side's own handshake when it is the initiator, 0..255
 * @property keys the pre-shared keys by key_id
 */
public class SecurityConfig(
    public val crypto: LinkCrypto,
    public val keyId: Int,
    public val keys: KeyLookup,
) {
    init {
        require(keyId in 0..MAX_KEY_ID) { "key_id must be 0..255" }
    }

    override fun toString(): String = "SecurityConfig(keyId=$keyId)"

    private companion object {
        const val MAX_KEY_ID = 255
    }
}

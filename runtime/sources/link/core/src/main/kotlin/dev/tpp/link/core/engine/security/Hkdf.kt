package dev.tpp.link.core.engine.security

import dev.tpp.link.core.LinkCrypto

/** The sizes of Link's protection (spec 3.7, 10.1): keys and hashes are 32 bytes, tags 16, nonces 12. */
internal object Sizes {
    const val KEY = 32
    const val TAG = 16
    const val NONCE = 12
    const val COUNTER_BYTES = 4
    const val LONG_BYTES = 8
    const val BYTE_MASK = 0xFF

    /** What a SEALED packet adds to its inner packet: control 1, counter 4, tag 16 (spec 3.7). */
    const val SEAL_BYTES = 21

    /** The smallest SEALED packet: the smallest inner packet, a final ACK of 3, plus 21. */
    const val MIN_SEALED = 24

    /** The usable packet size that a protected session needs: an inner packet of 20 and the 21 (spec 10.3). */
    const val FLOOR = 41

    /** Where the ciphertext starts in a SEALED packet: after the control byte and the counter. */
    const val SEALED_HEAD = 5

    /** The suite of this specification, and the payload of a SECURE message in suite 1: suite, key_id, 48 bytes. */
    const val SUITE = 1
    const val SECURE_PAYLOAD = 50
    const val HANDSHAKE_MESSAGE = 48
    const val SECURE_HEAD = 2

    /** The control byte of a SEALED packet: format 0, type 3, flags 0. */
    const val SEALED_CONTROL = 0x30

    /** The counter FFFFFFFF is never used (spec 3.7). */
    const val COUNTER_LIMIT = 0xFFFFFFFFL
}

/** The 96-bit nonce of ChaCha20-Poly1305 in Noise (section 12.3): 4 zero bytes, then [counter] as 64 bits LE. */
internal fun nonceOf(counter: Long): ByteArray {
    val nonce = ByteArray(Sizes.NONCE)
    for (i in 0 until Sizes.LONG_BYTES) {
        nonce[Sizes.COUNTER_BYTES + i] = (counter ushr (Byte.SIZE_BITS * i)).toByte()
    }
    return nonce
}

private const val MIN_OUTPUTS = 2
private const val MAX_OUTPUTS = 3

/** The HKDF of Noise (section 4.3), built from the HMAC of the crypto interface. */
internal object Hkdf {
    /**
     * HKDF([chainingKey], [input], [outputs]) with 2 or 3 outputs of 32 bytes: the temporary key is
     * HMAC(chainingKey, input), output i is HMAC(temporary key, output i-1 followed by the byte i), output 0
     * being empty.
     */
    fun derive(
        crypto: LinkCrypto,
        chainingKey: ByteArray,
        input: ByteArray,
        outputs: Int,
    ): List<ByteArray> {
        require(outputs in MIN_OUTPUTS..MAX_OUTPUTS) { "Noise takes two or three outputs" }
        val temporary = crypto.hmacSha256(chainingKey, input)
        val result = ArrayList<ByteArray>(outputs)
        var previous = ByteArray(0)
        for (index in 1..outputs) {
            previous = crypto.hmacSha256(temporary, previous, byteArrayOf(index.toByte()))
            result.add(previous)
        }
        crypto.wipe(temporary)
        return result
    }
}

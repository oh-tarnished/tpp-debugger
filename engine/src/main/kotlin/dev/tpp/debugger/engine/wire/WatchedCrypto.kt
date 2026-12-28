package dev.tpp.debugger.engine.wire

import dev.tpp.link.core.LinkCrypto
import java.nio.ByteBuffer

/** A sealed packet starts with its type and the number of the packet (specification of Link, 3.7). */
private const val HEAD_BYTES = 5

/** What the seal adds at the end. */
private const val TAG_BYTES = 16
private const val KEPT = 256

/**
 * The crypto of a protected link that also shows what is inside the sealed packets, because the wire no longer does.
 * It sees packets only: keys go to [inner] and are not looked at.
 *
 * @param opened is told what a received packet holds and the size of that packet, or null when its seal does not fit
 */
internal class WatchedCrypto(
    private val inner: LinkCrypto,
    private val opened: (ByteArray?, Int) -> Unit,
) : LinkCrypto by inner {
    /** What was sealed and has not been sent yet, by the first bytes of the sealed form. */
    private val sealed =
        object : LinkedHashMap<ByteBuffer, ByteArray>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ByteBuffer, ByteArray>?): Boolean = size > KEPT
        }

    // Only the handshake has associated data, and it holds nothing to show.
    override fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plain: ByteArray,
    ): ByteArray {
        val result = inner.seal(key, nonce, aad, plain)
        if (aad.isEmpty()) synchronized(sealed) { sealed[ByteBuffer.wrap(result.copyOf(TAG_BYTES))] = plain.copyOf() }
        return result
    }

    override fun open(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        sealed: ByteArray,
    ): ByteArray? {
        val plain = inner.open(key, nonce, aad, sealed)
        if (aad.isEmpty()) opened(plain?.copyOf(), HEAD_BYTES + sealed.size)
        return plain
    }

    /** What the packet in [unit] holds, once, when this side has just sealed it; otherwise null. */
    fun insideOf(unit: ByteArray): ByteArray? {
        if (unit.size < HEAD_BYTES + TAG_BYTES || !isSealed(unit)) return null
        return synchronized(sealed) { sealed.remove(ByteBuffer.wrap(unit, HEAD_BYTES, TAG_BYTES).slice()) }
    }
}

package dev.tpp.link.core.engine.security

import dev.tpp.link.core.CryptoFailure
import dev.tpp.link.core.LinkCrypto
import dev.tpp.link.core.engine.Counters
import dev.tpp.link.core.frame.DropReason

private const val COUNTER_BITS = 8

/**
 * The two cipher keys of a keyed side with the send counter and the replay window (spec 3.7): what seals the packets
 * of this side and opens the packets of the peer. A side is keyed from [install] until [clear]. The nonce, the empty
 * associated data and the checks 3 to 7 of the receiver are written here; every primitive is the crypto interface's.
 */
internal class SealedChannel(
    private val crypto: LinkCrypto,
    private val counters: Counters,
) {
    private var sendKey: ByteArray? = null
    private var recvKey: ByteArray? = null
    private var sendCounter = 0L
    private val replay = ReplayWindow()

    /** True when this side holds the key it seals with. */
    val keyed: Boolean get() = sendKey != null

    /** The keys of Split: [send] seals this side's packets, [recv] opens the peer's; the counters start at 0. */
    fun install(
        send: ByteArray,
        recv: ByteArray,
    ) {
        clear()
        sendKey = send
        recvKey = recv
    }

    /**
     * The SEALED packet for [inner] (spec 3.7), or null when none can be made: the counter FFFFFFFF would be needed, or
     * the library failed. The session is lost then, and nothing goes out plain.
     */
    @Suppress("SwallowedException") // a failure of the library is the result null, which loses the session
    fun seal(inner: ByteArray): ByteArray? {
        val key = sendKey
        val counter = sendCounter
        val sealed =
            if (key == null || counter >= Sizes.COUNTER_LIMIT) {
                null
            } else {
                try {
                    crypto.seal(key, nonceOf(counter), LinkCrypto.EMPTY, inner)
                } catch (e: CryptoFailure) {
                    null
                }
            }
        return sealed?.let { body ->
            sendCounter++
            val out = ByteArray(Sizes.SEALED_HEAD + body.size)
            out[0] = Sizes.SEALED_CONTROL.toByte()
            for (i in 0 until Sizes.COUNTER_BYTES) out[1 + i] = (counter ushr (COUNTER_BITS * i)).toByte()
            System.arraycopy(body, 0, out, Sizes.SEALED_HEAD, body.size)
            out
        }
    }

    /**
     * Checks 3 to 7 of spec 3.7 on the SEALED packet [packet]: no keys (NO_KEYS), shorter than 24 bytes (TRUNCATED),
     * the replay window (REPLAY), the tag (AUTH; a fault of the library is AUTH too, nothing is marked), then the
     * counter is marked. Returns the inner packet, or null when the packet is dropped and counted.
     */
    @Suppress("SwallowedException") // a fault of the library is a drop as AUTH (spec 10.3)
    fun open(packet: ByteArray): ByteArray? {
        val key = recvKey
        val counter = counterOf(packet)
        val early =
            when {
                key == null -> DropReason.NO_KEYS
                packet.size < Sizes.MIN_SEALED -> DropReason.TRUNCATED
                !replay.fresh(counter) -> DropReason.REPLAY
                else -> null
            }
        val plain =
            if (early != null || key == null) {
                null
            } else {
                try {
                    val body = packet.copyOfRange(Sizes.SEALED_HEAD, packet.size)
                    crypto.open(key, nonceOf(counter), LinkCrypto.EMPTY, body)
                } catch (e: CryptoFailure) {
                    null
                }
            }
        if (plain != null) replay.mark(counter)
        if (plain == null) counters.drop(early ?: DropReason.AUTH)
        return plain
    }

    /** Sets the counter of the next packet (the `send_counter` step of the vector files, a test hook). */
    fun setSendCounter(value: Long) {
        sendCounter = value
    }

    /** Wipes both keys and forgets the counters and the window. */
    fun clear() {
        sendKey?.let { crypto.wipe(it) }
        recvKey?.let { crypto.wipe(it) }
        sendKey = null
        recvKey = null
        sendCounter = 0L
        replay.clear()
    }

    /** Keeps the send key and its counter, wipes the rest: the CLOSE of a local close is still sealed (spec 8.5). */
    fun keepSendOnly() {
        recvKey?.let { crypto.wipe(it) }
        recvKey = null
        replay.clear()
    }

    private fun counterOf(packet: ByteArray): Long {
        var counter = 0L
        if (packet.size >= Sizes.SEALED_HEAD) {
            for (i in 0 until Sizes.COUNTER_BYTES) {
                counter = counter or ((packet[1 + i].toLong() and Sizes.BYTE_MASK.toLong()) shl (COUNTER_BITS * i))
            }
        }
        return counter
    }
}

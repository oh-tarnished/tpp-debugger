package dev.tpp.debugger.engine.session

import dev.tpp.debugger.engine.wire.WatchedCrypto
import dev.tpp.link.adapters.jca.CryptoUnavailable
import dev.tpp.link.adapters.jca.JcaLinkCrypto
import dev.tpp.link.core.KeyLookup
import dev.tpp.link.core.SecurityConfig
import dev.tpp.link.core.packet.AckStatus

private const val HEX = 16

/**
 * A key that the phone and one device share, to protect the link between them (specification of Link, section 10). It
 * never writes itself anywhere: its text holds only its number.
 *
 * @property id the number of the key, 0 to 255; both sides must use the same one
 * @param secret the key, [BYTES] bytes; a copy is kept until [wipe]
 */
class LinkKey(
    val id: Int,
    secret: ByteArray,
) {
    private val secret = secret.copyOf()

    @Volatile
    private var wiped = false

    init {
        require(id in 0..LAST_ID) { "a key number is 0 to $LAST_ID" }
        require(secret.size == BYTES) { "a key has $BYTES bytes" }
    }

    /** Overwrites the key; it protects nothing any more. A managed runtime may still hold another copy. */
    fun wipe(): Unit =
        synchronized(secret) {
            wiped = true
            secret.fill(0)
        }

    /** Gives a copy to [use] and overwrites it afterwards. */
    fun <T> read(use: (ByteArray) -> T): T {
        val copy = synchronized(secret) { secret.copyOf() }
        return try {
            use(copy)
        } finally {
            copy.fill(0)
        }
    }

    override fun toString(): String = "LinkKey(id=$id)"

    /** What Link needs to use this key. [opened] is told what each sealed packet from the device holds. */
    internal fun protection(opened: (ByteArray?, Int) -> Unit): Protection {
        val crypto =
            try {
                WatchedCrypto(JcaLinkCrypto.create(), opened)
            } catch (missing: CryptoUnavailable) {
                throw ConnectProblem("This phone cannot protect a link. It lacks ${missing.algorithm}. The app does not connect without protection instead.", ProblemKind.OTHER, cause = missing)
            }
        val keys = KeyLookup { asked -> synchronized(secret) { if (asked == id && !wiped) secret.copyOf() else null } }
        return Protection(SecurityConfig(crypto, id, keys), crypto)
    }

    /** How to read a key. */
    companion object {
        /** The bytes of a key. */
        const val BYTES: Int = 32

        /** The last number that a key can have. */
        const val LAST_ID: Int = 255

        /** The key in [digits], two hexadecimal digits for each byte, or null. Spaces and line ends do not count. */
        fun fromHex(digits: CharSequence): ByteArray? {
            val plain = digits.filterNot(Char::isWhitespace)
            if (plain.length != 2 * BYTES || plain.any { it.digitToIntOrNull(HEX) == null }) return null
            return ByteArray(BYTES) { (plain[2 * it].digitToInt(HEX) * HEX + plain[2 * it + 1].digitToInt(HEX)).toByte() }
        }

        /** The key in a file with [content]: the bytes themselves, or their hexadecimal digits; null when it holds none. */
        fun fromFile(content: ByteArray): ByteArray? = if (content.size == BYTES) content.copyOf() else fromHex(String(content, Charsets.US_ASCII))

        /** Whether [key] is no secret at all: the same byte everywhere, as in an empty file. */
        fun isBlank(key: ByteArray): Boolean = key.all { it == key[0] }
    }
}

/** The settings for a protected link, and the crypto that knows what is inside the packets. */
internal class Protection(
    val config: SecurityConfig,
    val crypto: WatchedCrypto,
)

/** Why the handshake was refused with [status], as a sentence about the key with the number [id]. */
internal fun refusedKey(
    status: Int,
    id: Int,
): String =
    when (status) {
        AckStatus.AUTH -> "The key of this phone and the key of the device are not the same"
        AckStatus.UNKNOWN_ID -> "The device has no key with the number $id"
        AckStatus.UNSUPPORTED -> NO_PROTECTION
        else -> "The device refused the protected session (status $status)"
    }

/** The device does not protect its side, and the phone does not go on without. */
internal const val NO_PROTECTION: String = "The device does not protect its links, but this phone has a key for it. Give the device the key, or delete it on this phone"

/** The device protects its side, and the phone has nothing to do it with. */
internal const val KEY_WANTED: String = "The device wants a protected link. Add its key in Tools, Encryption"

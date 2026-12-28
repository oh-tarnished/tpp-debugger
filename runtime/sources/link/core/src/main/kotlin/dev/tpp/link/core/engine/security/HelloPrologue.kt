package dev.tpp.link.core.engine.security

import dev.tpp.link.core.packet.HelloPacket
import dev.tpp.link.core.packet.PacketCodec

private const val VERSIONS_AT = 1
private const val SIZES_FROM = 10
private const val SIZES_TO = 18

/** The 9 bytes of a HELLO that the prologue binds (spec 10.3): byte 1, the versions, and bytes 10 to 17. */
internal object HelloPrologue {
    /** The bytes of [hello] as they go on the wire. */
    fun bytes(hello: HelloPacket): ByteArray {
        val wire = checkNotNull(PacketCodec.toBytes(hello)) { "a HELLO always builds" }
        return byteArrayOf(wire[VERSIONS_AT]) + wire.copyOfRange(SIZES_FROM, SIZES_TO)
    }
}

private const val NONCE_BITS = 8
private val PROLOGUE_NAME = "tpp.link".toByteArray(Charsets.US_ASCII)

/** The 36-byte prologue of spec 10.3: the initiator's nonce and HELLO part first, then the responder's. */
internal fun prologueOf(
    link: SecureLink,
    keyId: Int,
): ByteArray {
    val own = HelloPrologue.bytes(link.ownHello())
    val peer = link.session.peer.helloBytes
    val mine = link.session.myNonce
    val theirs = link.session.peerNonce
    val head = PROLOGUE_NAME + byteArrayOf(Sizes.SUITE.toByte(), keyId.toByte())
    return if (link.initiator) {
        head + nonceBytes(mine) + own + nonceBytes(theirs) + peer
    } else {
        head + nonceBytes(theirs) + peer + nonceBytes(mine) + own
    }
}

private fun nonceBytes(value: UInt) = ByteArray(Sizes.COUNTER_BYTES) { (value shr (NONCE_BITS * it)).toByte() }

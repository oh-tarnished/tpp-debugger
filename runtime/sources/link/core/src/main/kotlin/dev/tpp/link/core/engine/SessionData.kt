package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkState

/** The sizes of the peer's last valid HELLO (spec 8.1); a later HELLO of the same session never changes them. */
internal class PeerSizes {
    var maxPacket = 0
    var maxMessage = 0
    var fragWindow = 0
    var reliable = false
    var namesCount = 0

    /** The peer's stream_window W (spec 3.4, 7.7); 0 when it has no streaming. */
    var streamWindow = 0

    /** The peer's HELLO capabilities bit 1, SECURE (spec 3.4); a hint only. */
    var secure = false

    /** HELLO bytes 1 and 10 to 17 of the peer as received, for the prologue of spec 10.3; empty until recorded. */
    var helloBytes = ByteArray(0)

    /** Forgets the peer. */
    fun clear() {
        secure = false
        helloBytes = ByteArray(0)
        maxPacket = 0
        maxMessage = 0
        fragWindow = 0
        streamWindow = 0
        reliable = false
        namesCount = 0
    }
}

/**
 * The variables of the session (spec 8.1) in plain fields. The session layer changes them; the channel layer reads
 * them, and writes the four fields of the agreement (spec 9) when the peer's SETUP is processed.
 */
internal class SessionData {
    var state: LinkState = LinkState.CLOSED

    /** My nonce; 0 before the first transport up. It stays when the state becomes CLOSED (the CLOSE needs it). */
    var myNonce: UInt = 0u

    /** The peer's nonce, 0 for "unknown". */
    var peerNonce: UInt = 0u

    /** The last peer nonce that was answered as incompatible (spec 8.2 step 3), 0 for none. */
    var incompatibleNonce: UInt = 0u

    /** The agreed link version, 0 while none. */
    var version = 0
    val peer = PeerSizes()

    /** Usable ids are 32..31+agreedNames (spec 9.3). */
    var agreedNames = 0
    var schemasEqual = false
    var txCodec = -1
    var rxCodec = -1

    /** True in ESTABLISHED and OPEN: a session exists, DATA and ACK are processed. */
    val isOpenSession: Boolean get() = state == LinkState.ESTABLISHED || state == LinkState.OPEN

    /** Forgets what a session agreed: version, the peer's sizes, the agreement. */
    fun clearAgreement() {
        version = 0
        peer.clear()
        agreedNames = 0
        schemasEqual = false
        txCodec = -1
        rxCodec = -1
    }
}

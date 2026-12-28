package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.engine.security.HelloPrologue
import dev.tpp.link.core.engine.security.SECURE_BIT
import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.HelloPacket

/**
 * A valid HELLO in HELLO, ESTABLISHED or OPEN (spec 8.2, steps 1 to 5 in this order) and the stray rule. A HELLO in
 * CLOSED never gets here: the receive pipeline drops it (spec 8.3).
 */
internal class HelloReceiver(
    private val services: Services,
    private val sender: HelloSender,
    private val lifecycle: Lifecycle,
) {
    private val session = services.session

    /** Handles [hello], received at [nowMs]. */
    fun receive(
        hello: HelloPacket,
        nowMs: Long,
    ) {
        when {
            hello.myNonce == session.myNonce -> ownNonce()
            session.isOpenSession && hello.myNonce != session.peerNonce -> otherNonce(hello, nowMs)
            session.state == LinkState.HELLO -> inHello(hello, nowMs)
            else -> replyRule(hello, nowMs)
        }
    }

    /** A DATA or ACK packet in state HELLO, dropped already: tell the peer that this side restarted (spec 8.2). */
    fun stray(nowMs: Long) {
        sender.sendStray(nowMs)
    }

    /** Step 1: my own nonce. Dropped, nothing sent; in state HELLO the nonce is replaced. */
    private fun ownNonce() {
        services.counters.drop(DropReason.BAD_HELLO)
        if (session.state == LinkState.HELLO) lifecycle.replaceNonce()
    }

    /** Step 2: another nonce than the session's. An echo of my nonce is a restart (a); else the session is kept (b). */
    private fun otherNonce(
        hello: HelloPacket,
        nowMs: Long,
    ) {
        if (hello.echoNonce == session.myNonce) {
            lifecycle.lose(SessionLostCause.PEER_RESTART)
            inHello(hello, nowMs)
        } else {
            sender.sendLimited(nowMs)
        }
    }

    /** Step 3, state HELLO: the version check, the record of the peer, ESTABLISHED when my nonce is echoed. */
    private fun inHello(
        hello: HelloPacket,
        nowMs: Long,
    ) {
        val agreed = minOf(OWN_VERSION, hello.highestVersion)
        if (agreed < maxOf(OWN_VERSION, hello.lowestVersion)) {
            incompatible(hello)
        } else {
            record(hello, agreed)
            if (hello.echoNonce == session.myNonce) lifecycle.establish(nowMs) else sender.send()
        }
    }

    /** Incompatible versions: one event and one reply per peer nonce; nothing is recorded, nothing changes (step 3). */
    private fun incompatible(hello: HelloPacket) {
        if (hello.myNonce != session.incompatibleNonce) {
            session.incompatibleNonce = hello.myNonce
            services.reporter.event(LinkEventCode.INCOMPATIBLE_VERSION)
            sender.send()
        }
    }

    /** Step 3 records the peer's nonce and sizes; the version is shown from now on (Q24). */
    private fun record(
        hello: HelloPacket,
        agreed: Int,
    ) {
        session.peerNonce = hello.myNonce
        session.version = agreed
        session.peer.maxPacket = hello.maxPacket
        session.peer.maxMessage = hello.maxMessage
        session.peer.fragWindow = hello.fragWindow
        session.peer.reliable = hello.reliable
        session.peer.streamWindow = hello.streamWindow
        session.peer.namesCount = hello.namesCount
        if (services.secure != null) {
            session.peer.secure = (hello.capabilities and SECURE_BIT) != 0
            session.peer.helloBytes = HelloPrologue.bytes(hello)
        }
    }

    /** Steps 4 and 5 for the peer of the session: nothing is recorded; E = 0 or no echo of my nonce gets a reply. */
    private fun replyRule(
        hello: HelloPacket,
        nowMs: Long,
    ) {
        if (!hello.echo || hello.echoNonce != session.myNonce) sender.sendLimited(nowMs)
    }
}

package dev.tpp.link

import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.PeerInfo
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import dev.tpp.link.core.LinkState as CoreState

/**
 * What the world outside sees of the link: the state, the events and the peer information. The owner calls
 * [refresh] after every step; nothing here blocks, so a slow collector never slows the owner (the event flow drops
 * its oldest event when its buffer is full: the spec lets a flood of events be coalesced, section 8.7).
 */
internal class Outputs(
    private val core: LinkEndpoint,
    val reports: Reports,
    private val served: Served,
    eventBuffer: Int,
) {
    /** The state flow of [Link.state]. */
    val state: MutableStateFlow<LinkState> = MutableStateFlow(LinkState.Closed)

    /** The event flow of [Link.events]; lossy by design, Link never reads it (Q236). */
    val events: MutableSharedFlow<LinkNotice> =
        MutableSharedFlow(extraBufferCapacity = eventBuffer, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The last peer information of the core, for [Link.peerInfo]. */
    @Volatile
    var peer: PeerInfo = PeerInfo(CoreState.CLOSED, 0, 0, 0, 0, 0, schemasEqual = false, txCodec = -1, rxCodec = -1)
        private set

    /** Publishes the events recorded since the last call, then the peer information and the state. */
    fun refresh() {
        reports.takeEvents().forEach { events.tryEmit(LinkNotice.Event(it)) }
        val coreState = core.state
        peer = core.peerInfo()
        if (coreState != CoreState.HELLO) reports.incompatible = false
        if (coreState != CoreState.ESTABLISHED) reports.refused = null
        if (coreState != CoreState.ESTABLISHED && coreState != CoreState.OPEN) served.cancelAll()
        state.value = stateOf(coreState)
    }

    /** Reports a failure of the transport. */
    fun fault(cause: Throwable) {
        events.tryEmit(LinkNotice.TransportFault(cause))
    }

    /** The link is closed. */
    fun finish() {
        state.value = LinkState.Closed
    }

    private fun stateOf(coreState: CoreState): LinkState =
        when (coreState) {
            CoreState.CLOSED -> {
                LinkState.Closed
            }

            CoreState.HELLO -> {
                if (reports.incompatible && peer.version == 0) LinkState.Incompatible else LinkState.Connecting
            }

            CoreState.ESTABLISHED -> {
                LinkState.Established(reports.refused)
            }

            CoreState.OPEN -> {
                LinkState.Open(peer.agreedNames, peer.schemasEqual)
            }
        }
}

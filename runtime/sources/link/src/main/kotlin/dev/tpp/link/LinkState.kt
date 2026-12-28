package dev.tpp.link

import dev.tpp.link.core.AckStatus
import dev.tpp.link.core.LinkEvent

/** The state of a [Link] as the application sees it (api.md section 6.3). */
public sealed interface LinkState {
    /** No transport, or closed locally. */
    public data object Closed : LinkState

    /** The transport is up and the handshake runs (also after a session was lost, while the transport stays up). */
    public data object Connecting : LinkState

    /** The peer's link version is not compatible; the link stays in the handshake. */
    public data object Incompatible : LinkState

    /**
     * Alive, control channel only. A SETUP the peer refused is the reason why the session is not OPEN. So is a refused
     * handshake of a link with [dev.tpp.link.core.LinkConfig.security]: its status is not in [refused] but in the event
     * [dev.tpp.link.core.LinkEventCode.SECURITY_REFUSED] of [Link.events].
     *
     * @property refused the final status of the refused SETUP (TOO_LARGE, UNSUPPORTED or MALFORMED), or null while
     *   the SETUP has not been answered
     */
    public data class Established(
        public val refused: AckStatus? = null,
    ) : LinkState

    /**
     * The application channels work.
     *
     * @property namesAgreed the agreed count of names: ids 32..31+namesAgreed are usable; 0 when the tables differ
     * @property schemasEqual false when the schema digests differ; the application decides what to do
     */
    public data class Open(
        public val namesAgreed: Int,
        public val schemasEqual: Boolean,
    ) : LinkState
}

/** Something that happened to a [Link] and is not a state: a core event or a failure of the transport. */
public sealed interface LinkNotice {
    /**
     * An event of the core (api.md section 2, TPP_LINK_EV_*), in the order in which the core reported it.
     *
     * @property event the event
     */
    public class Event(
        public val event: LinkEvent,
    ) : LinkNotice

    /**
     * The transport failed (a send threw, [Transport.events] ended or threw, the unit size was refused). The session
     * is lost; the link is closed until the next [TransportEvent.Up] (never, when the stream has ended).
     *
     * @property cause the failure
     */
    public class TransportFault(
        public val cause: Throwable,
    ) : LinkNotice
}

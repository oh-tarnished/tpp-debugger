package dev.tpp.link.core

/**
 * The side of the transport driver: the three entry points of the specification ("bytes arrived", "time is now",
 * "give me bytes to send") and the transport events. Every entry point that takes `nowMs` first runs the timers
 * that are due (spec section 1) and may report through the [LinkListener] before it returns. Times are milliseconds
 * of a monotonic clock that the caller supplies.
 */
public interface TransportSide {
    /**
     * The transport is connected: start the handshake from CLOSED (in any other state it is ignored and returns
     * OK). [nonce] is not 0 and differs from the previous attempt's (spec section 8.1).
     */
    public fun transportUp(
        nonce: UInt,
        nowMs: Long,
    ): LinkResult

    /** The transport is disconnected: the session is lost (TRANSPORT_DOWN) and the state is CLOSED. */
    public fun transportDown(nowMs: Long): LinkResult

    /**
     * The transport reports a new unit size (at least 20, at least 24 with the CRC trailer on a datagram binding;
     * and at most 65535; else INVALID_ARGUMENT). A size below the packet size kept for a message
     * that uses the old size loses the session inside the call (cause MTU); the completions and the event are reported
     * before it returns (spec section 4.2).
     */
    public fun setMtu(
        mtu: Int,
        nowMs: Long,
    ): LinkResult

    /** Bytes arrived: one unit (boundaries) or any chunk of a stream. Nothing is kept. */
    public fun receive(
        data: ByteArray,
        nowMs: Long,
    ): LinkResult

    /** Bytes arrived, as [receive], the [length] bytes of [data] from [offset]. */
    public fun receive(
        data: ByteArray,
        offset: Int,
        length: Int,
        nowMs: Long,
    ): LinkResult

    /** Time is now: run the due timers. */
    public fun tick(nowMs: Long): LinkResult

    /** When `tick` must run next (absolute ms), or [LinkCore.NO_DEADLINE]. */
    public fun nextDeadline(): Long

    /** The size in bytes that the buffer of [pollSend] must have (framing included), for the mtu now. */
    public fun wireUnitSize(): Int

    /**
     * Writes the next unit to send into [out] and returns its length, or 0 when there is none. A negative value is
     * the code of a [LinkResult] ([LinkResult.BUFFER_TOO_SMALL] when [out] is smaller than [wireUnitSize]). A unit
     * returned here is taken (spec section 1): the core never offers it again.
     */
    public fun pollSend(
        out: ByteArray,
        nowMs: Long,
    ): Int
}

/**
 * The side of the application: messages, calls and the control operations. Each call first runs the due timers,
 * except inside a callback.
 */
public interface ApplicationSide {
    /**
     * Queues a publish on [channel] (1..channels-1) with topic [id] (32 and above); [acknowledged] asks for an ACK,
     * whose final status is reported by [LinkListener.onResult] with call id 0. The payload is copied.
     */
    public fun publish(
        channel: Int,
        id: Int,
        acknowledged: Boolean,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult

    /**
     * Starts a call. [deadlineMs] is relative, 1..2097151, counted from now. The call ends with
     * [LinkListener.onResult]; on [LinkResult.OK] the result carries the call id.
     */
    public fun call(
        channel: Int,
        id: Int,
        deadlineMs: Int,
        payload: ByteArray,
        nowMs: Long,
    ): CallStart

    /**
     * Completes the call at once with CANCELLED (reported inside the call) and sends a CANCEL when needed (spec
     * section 7.4).
     */
    public fun cancel(
        callId: Int,
        nowMs: Long,
    ): LinkResult

    /**
     * Answers a served call; [status] is 0..16 (else INVALID_ARGUMENT); [payload] is the response when 0, else
     * optional detail.
     */
    public fun reply(
        callId: Int,
        status: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult

    /**
     * Sends a PING on channel 0 (ESTABLISHED and OPEN); its end is reported by [LinkListener.onResult] with call id
     * 0.
     */
    public fun ping(nowMs: Long): LinkResult

    /** Closes the session locally (spec section 8.5); [reason] is 0..255. */
    public fun close(
        reason: Int,
        nowMs: Long,
    ): LinkResult
}

/** Inspection: reads of the state, which never change it and run no timers and no callbacks. */
public interface Inspection {
    /** The state of the session. */
    public val state: LinkState

    /** What the core knows about the peer. */
    public fun peerInfo(): PeerInfo

    /** The value of a local counter: a u32 number that wraps. */
    public fun counter(counter: LinkCounter): Long

    /**
     * Whether the outgoing stream of an open call has credit for one more item (spec 7.7 rule 1): the ITEMs of the
     * issued call [callId] when [side] is CALLER, the RITEMs of the served call when it is CALLEE. A call that is not
     * open at that side has none. A layer that queues sends uses it to tell a send refused for want of credit, which
     * only a grant of the peer frees, from one refused for want of the channel or a slot. It changes nothing. The
     * default, for a scripted endpoint that does not know, is false.
     */
    public fun hasCredit(
        side: CallSide,
        callId: Int,
    ): Boolean = false
}

/** One link: the three sides together. [LinkCore] is the implementation. */
public interface LinkEndpoint :
    TransportSide,
    ApplicationSide,
    StreamingSide,
    Inspection {
    /**
     * The nonce of this side's latest session attempt, 0 before the first. It is the nonce that the core holds as
     * my_nonce (spec section 8.1): the one given to `transportUp`, or the one that the core picked itself at a
     * restart or at the replacement in state HELLO, after the core applied its rule to it. It keeps its value when the
     * session is lost and when the link is closed, until the next attempt, so a caller that picks the first nonce of
     * the next attempt can keep it distinct from this one. It is a read: no timer runs.
     */
    public val latestNonce: UInt
}

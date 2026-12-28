package dev.tpp.link.core

/** Which end of a streaming call an operation names: the table of issued calls or the table of served calls. */
public enum class CallSide {
    /** The caller: it sends the ITEMs and consumes the RITEMs; its calls are in the table of issued calls. */
    CALLER,

    /** The callee: it consumes the ITEMs and sends the RITEMs; its calls are in the table of served calls. */
    CALLEE,
}

/**
 * The application side of streaming calls (spec 7.7): the items, the END and `consume`. Each call first runs the due
 * timers, except inside a callback, and may be made from a callback like publish and call. A link that is not built
 * with streaming answers [LinkResult.UNSUPPORTED].
 */
public interface StreamingSide {
    /**
     * Sends an ITEM of the request stream of the issued call [callId] (the caller). The local results are those of spec
     * 6.7, in its order: INVALID_ARGUMENT (the END of the call was accepted), NOT_FOUND, NOT_OPEN, UNSUPPORTED (the
     * stream_window of either side is 0), TOO_LARGE, NO_CODEC, WOULD_BLOCK (no credit, the channel's position or a
     * transmit slot is taken).
     */
    public fun item(
        callId: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = LinkResult.UNSUPPORTED

    /**
     * Sends the END of the request stream of the issued call [callId], once, after the last ITEM. It needs no credit
     * and no transmit slot: it waits for the channel's position behind the ITEM. The results are those of [item].
     */
    public fun end(
        callId: Int,
        nowMs: Long,
    ): LinkResult = LinkResult.UNSUPPORTED

    /**
     * Sends an RITEM of the reply stream of the served call [callId] (the callee). The results are those of [item],
     * except that there is no END to be after.
     */
    public fun ritem(
        callId: Int,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = LinkResult.UNSUPPORTED

    /**
     * The application has taken [n] items of the incoming stream of call [callId] (the RITEMs at the caller, the ITEMs
     * at the callee; spec 7.7 rule 2). Delivery never consumes. INVALID_ARGUMENT when [n] is 0 or larger than the
     * items delivered and not yet consumed, NOT_FOUND when the call is not open at this side (cancelled, expired,
     * replied or lost: the items the application kept for it are no longer owed, and a count that still holds them
     * makes the consume of the next call INVALID_ARGUMENT).
     */
    public fun consume(
        side: CallSide,
        callId: Int,
        n: Int,
        nowMs: Long,
    ): LinkResult = LinkResult.UNSUPPORTED
}

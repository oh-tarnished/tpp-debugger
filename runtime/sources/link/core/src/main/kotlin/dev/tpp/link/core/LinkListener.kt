package dev.tpp.link.core

/**
 * The application side of one link: what the core reports. Callbacks run inside the entry point that caused them
 * (api.md section 4 rule 5), on the thread of that call. A callback may call `publish`, `call`, `cancel`, `reply`
 * and `ping` of the same core; every other entry point then returns BAD_STATE. The arguments are copies: keep them
 * as long as needed.
 */
public interface LinkListener {
    /**
     * A publish arrived. The result becomes the ACK status of an acknowledged one: [LinkResult.OK], BUSY,
     * NO_HANDLER, UNKNOWN_ID, UNSUPPORTED or INVALID_ARGUMENT (answered MALFORMED); any other value is answered
     * MALFORMED and counted as HANDLER_BAD_RESULT.
     */
    public fun onMessage(message: LinkMessage): LinkResult

    /**
     * A call arrived. Reply now or later with `reply`; when a reply was accepted before this returns, the result is
     * ignored (spec section 7.3). The results are those of [onMessage].
     */
    public fun onRequest(request: LinkRequest): LinkResult

    /**
     * An item of a streaming call arrived (spec 7.3, 7.7). The result is the final status of the item, from the list
     * of [onMessage]; an item that is accepted with [LinkResult.OK] is not consumed: only `consume` does that. The
     * default answers NO_HANDLER, as a side with no handler for the items of that call.
     */
    public fun onItem(item: LinkItem): LinkResult = LinkResult.NO_HANDLER

    /** An acknowledged publish, a call or a ping ended (api.md section 6.1). */
    public fun onResult(completion: LinkCompletion)

    /** A session or flow event. */
    public fun onEvent(event: LinkEvent)
}

/**
 * The source of the nonces of the handshake restarts (api.md section 6.3; the first nonce is given to
 * `transportUp`).
 */
public fun interface NonceSource {
    /** Returns a fresh non-zero nonce, different from the previous one, for the next restart of the handshake. */
    public fun nextNonce(): UInt
}

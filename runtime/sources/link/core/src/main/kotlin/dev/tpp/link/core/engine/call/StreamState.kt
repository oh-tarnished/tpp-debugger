package dev.tpp.link.core.engine.call

import dev.tpp.link.core.engine.channel.TxMessage

private const val U8_MASK = 255
private const val LARGEST_WINDOW = 15

/**
 * The credit counters and flags that a call entry keeps for the stream ends it plays (spec 7.7). All counters are u8,
 * modulo 256. The sender end is [sent] and [limit]; the receiver end is [received], [consumed] and [granted].
 */
internal class StreamState {
    /** Items accepted by send calls. */
    var sent = 0

    /** The count that [sent] may reach: the receiver's W at the start, then the grants. */
    var limit = 0

    /** Items delivered and answered OK. */
    var received = 0

    /** Items the application has taken. */
    var consumed = 0

    /** The limit of the last grant built, or the initial limit (the own W). */
    var granted = 0

    /** The caller accepted its END, or the callee received it. */
    var ended = false

    /** The caller's END waits for the position of its channel. */
    var endWait = false

    /** A grant is pending: it is built when it takes the position of the channel. */
    var grantWait = false

    /** The ITEM, RITEM, END, GRANT or RGRANT of this call that is queued or in flight, if any. */
    var out: TxMessage? = null

    /** A new call: the limit is the peer's window [peerWindow], granted is the own window [ownWindow]. */
    fun start(
        peerWindow: Int,
        ownWindow: Int,
    ) {
        reset()
        limit = peerWindow
        granted = ownWindow
    }

    /** The entry is free again. */
    fun reset() {
        sent = 0
        limit = 0
        received = 0
        consumed = 0
        granted = 0
        ended = false
        endWait = false
        grantWait = false
        out = null
    }

    /** Rule 1: an item may be sent only while sent differs from limit. */
    val hasCredit: Boolean get() = sent != limit

    /** Items delivered and not yet consumed. */
    val unconsumed: Int get() = (received - consumed) and U8_MASK

    /** The current limit of the receiving end, (consumed + W) mod 256 with the own window [window] (rule 2). */
    fun current(window: Int): Int = (consumed + window) and U8_MASK

    /** An item was accepted by a send call. */
    fun countSent() {
        sent = (sent + 1) and U8_MASK
    }

    /** An item was delivered and answered OK. */
    fun countReceived() {
        received = (received + 1) and U8_MASK
    }

    /** Rules 2 and 3: [n] more items are consumed; true when a grant is pending afterwards. */
    fun consume(
        n: Int,
        window: Int,
    ): Boolean {
        consumed = (consumed + n) and U8_MASK
        if (((current(window) - granted) and U8_MASK) >= (window + 1) / 2) grantWait = true
        return grantWait
    }

    /** Rule 4: the grant is built now; it carries the current limit and granted becomes that value. */
    fun buildGrant(window: Int): Int {
        granted = current(window)
        grantWait = false
        return granted
    }

    /** Rule 5: a grant with the value [v] arrived; true when it raised the limit (that is a CAN_SEND event). */
    fun applyGrant(v: Int): Boolean {
        val d = (v - sent) and U8_MASK
        val raised = d <= LARGEST_WINDOW && d > ((limit - sent) and U8_MASK)
        if (d <= LARGEST_WINDOW) limit = v
        return raised
    }
}

package dev.tpp.link.core

/**
 * A publish that arrived (spec section 7.3).
 *
 * @property channel the channel, 1..channels-1
 * @property id the topic id, 32 and above
 * @property acknowledged true when the sender asked for an ACK
 * @property payload the payload, a copy
 */
public class LinkMessage(
    public val channel: Int,
    public val id: Int,
    public val acknowledged: Boolean,
    public val payload: ByteArray,
)

/**
 * A call that arrived (spec section 7.3).
 *
 * @property channel the channel, 1..channels-1
 * @property id the method id, 32 and above
 * @property callId the call id, to be given to `reply`
 * @property deadlineMs the relative deadline field of the REQUEST, in ms, as it arrived
 * @property payload the payload, a copy
 */
public class LinkRequest(
    public val channel: Int,
    public val id: Int,
    public val callId: Int,
    public val deadlineMs: Int,
    public val payload: ByteArray,
)

/**
 * An item of a streaming call that arrived (spec 7.3, 7.7).
 *
 * @property channel the channel, 1..channels-1
 * @property callId the call id, to be given to `consume` when the application has taken the item
 * @property reply false for an ITEM of the request stream (delivered at the callee), true for an RITEM of the reply
 *   stream (delivered at the caller)
 * @property payload the payload, a copy
 */
public class LinkItem(
    public val channel: Int,
    public val callId: Int,
    public val reply: Boolean,
    public val payload: ByteArray,
)

/**
 * The end of a call, of an acknowledged publish or of a ping (spec section 7.5).
 *
 * @property callId the call id; 0 for an acknowledged publish and for a ping
 * @property channel the channel of the message; 0 for a ping (one acknowledged message is in flight per channel, Q13)
 * @property status the final status
 * @property payload the bytes of the REPLY, also with a non-zero status (optional error detail); empty when there
 *   are none
 */
public class LinkCompletion(
    public val callId: Int,
    public val channel: Int,
    public val status: LinkStatus,
    public val payload: ByteArray,
)

/**
 * The result of `call`.
 *
 * @property result [LinkResult.OK] when the call was accepted
 * @property callId the call id when [result] is OK, else 0
 */
public data class CallStart(
    public val result: LinkResult,
    public val callId: Int,
)

/**
 * What the core knows about the peer (api.md section 2, tpp_link_peer_info).
 *
 * @property state the state of the session
 * @property version the agreed link version, 0 if none
 * @property peerMaxPacket the peer's max_packet
 * @property peerMaxMessage the peer's max_message
 * @property peerFragWindow the peer's frag_window
 * @property agreedNames usable ids are 32..31+agreedNames; 0 when the names differ
 * @property schemasEqual true when the schema digests are equal
 * @property txCodec the codec id used for sending, -1 for none
 * @property rxCodec the codec id used for receiving, -1 for none
 * @property peerStreamWindow the peer's stream_window (0 = no streaming), frozen at ESTABLISHED
 * @property streamingUsable true when both sides have a stream_window of 1 or more (spec 7.7)
 */
public data class PeerInfo(
    public val state: LinkState,
    public val version: Int,
    public val peerMaxPacket: Int,
    public val peerMaxMessage: Int,
    public val peerFragWindow: Int,
    public val agreedNames: Int,
    public val schemasEqual: Boolean,
    public val txCodec: Int,
    public val rxCodec: Int,
    public val peerStreamWindow: Int = 0,
    public val streamingUsable: Boolean = false,
)

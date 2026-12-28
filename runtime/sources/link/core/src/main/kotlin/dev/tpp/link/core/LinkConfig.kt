package dev.tpp.link.core

/**
 * The facts of the transport binding (spec section 4.2 and api.md section 7). CRC is on when [integrity] or
 * [ordered] is false; COBS framing is on when [boundaries] is false. The sixth fact, connected, is the pair of
 * calls `transportUp` and `transportDown`.
 *
 * @property mtu the transport unit size at the start: with the CRC trailer on a datagram binding the whole unit,
 *   trailer included, at least 24; on another datagram binding at least 20; on a stream binding the packet bytes
 *   only, at least 20; at most 65535 for every binding (a larger value makes the constructor throw)
 * @property boundaries units arrive whole or not at all
 * @property integrity corrupt units are not delivered
 * @property ordered a unit is never delivered after a later one
 * @property reliable while connected, every unit arrives
 */
public data class TransportFacts(
    public val mtu: Int = 20,
    public val boundaries: Boolean = true,
    public val integrity: Boolean = true,
    public val ordered: Boolean = true,
    public val reliable: Boolean = true,
)

/**
 * The settings of one link (api.md section 2, tpp_link_config, less the callbacks and the transport facts). A value
 * of 0 for a timer or a count that says "0 = default" selects the default of spec section 6.5 and section 13.
 *
 * @property maxPacket the largest packet this side can receive, at least 20; advertised in HELLO
 * @property channels channels 0..channels-1 exist; 1..16
 * @property maxMessage the largest payload received and sent, 1..65535
 * @property rxSlots reassembly slots, 0 = default 2, at most 255
 * @property txSlots transmit slots, 0 = default 2, at most 255
 * @property maxCalls entries in each of the two call tables, 0 = default 4, at most 255
 * @property fragWindow fragments the peer may have outstanding, 1..255, 0 = default 8
 * @property ackTimeoutMs the retransmission timeout, 0 = default, at most 65535
 * @property retries the retries before the session is lost, 0 = default, at most 255
 * @property reassemblyTimeoutMs the reassembly timeout, 0 = default 3000, at most 65535
 * @property setupTimeoutMs ESTABLISHED but not OPEN after this: session lost; 0 = default 10000, below 2^31
 * @property namesCount entries in this side's names table (n), 0..12256
 * @property namesDigests (Q10: no separate whole-table digest) d(0)..d(n), the digests of the table prefixes (spec
 *   section 9.3): n + 1 values, or empty when there is no table
 * @property schemaDigest the digest of this side's payload schemas
 * @property codecs the codec ids this side decodes and encodes, most preferred first, 1..8 of them
 * @property streamWindow the stream_window W of this side (spec 3.4, 7.7), 0..15: the number of items of one stream
 *   that this side accepts beyond those its application has consumed, advertised in HELLO byte 15 bits 7-4. 0 means
 *   no streaming at all: the kinds 4 to 8 are unknown kinds, as in a link made before streaming existed. Default 4.
 * @property security null (the default): an off side, which behaves in every byte as a link without security (spec
 *   10.2); else the settings of a required side, which never opens a plain session (spec 3.7, 10). An independent
 *   review of the design is needed before a product relies on it (spec section 10).
 */
public data class LinkConfig(
    public val maxPacket: Int = 244,
    public val channels: Int = 4,
    public val maxMessage: Int = 1024,
    public val rxSlots: Int = 2,
    public val txSlots: Int = 2,
    public val maxCalls: Int = 4,
    public val fragWindow: Int = 8,
    public val ackTimeoutMs: Int = 0,
    public val retries: Int = 0,
    public val reassemblyTimeoutMs: Int = 0,
    public val setupTimeoutMs: Int = 0,
    public val namesCount: Int = 0,
    public val namesDigests: List<UInt> = emptyList(),
    public val schemaDigest: UInt = 0u,
    public val codecs: List<Int> = listOf(1),
    public val streamWindow: Int = 4,
    public val security: SecurityConfig? = null,
)

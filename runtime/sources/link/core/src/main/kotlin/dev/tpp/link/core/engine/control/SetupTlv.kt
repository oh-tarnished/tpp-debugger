package dev.tpp.link.core.engine.control

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.packet.AckStatus

private const val TLV_NAMES = 1
private const val TLV_SCHEMA = 2
private const val TLV_CODECS = 3
private const val CRITICAL = 0x80
private const val NAMES_LENGTH = 6
private const val SCHEMA_LENGTH = 4
private const val MAX_CODECS = 8
private const val HEADER = 2
private const val BYTE = 0xFF
private const val BYTE_BITS = 8
private const val COUNT_BYTES = 2
private const val DIGEST_BYTES = 4
private const val WORD_BITS = 16

/** What the peer's SETUP carries: the NAMES (k, digest), the SCHEMA digest and the CODECS list. */
internal class SetupInfo(
    val namesCount: Int,
    val namesDigest: UInt,
    val schema: UInt,
    val codecs: List<Int>,
)

/** The result of reading a SETUP: [info] when the status is OK, else the answer MALFORMED or UNSUPPORTED. */
internal class SetupParse(
    val status: Int,
    val info: SetupInfo?,
)

/** The TLV list of a SETUP (spec 8.5): reading the peer's, writing mine. */
internal object SetupTlv {
    /** Scans [payload] left to right; the first failure decides (spec 8.5). */
    fun parse(payload: ByteArray): SetupParse {
        val scan = Scan(payload)
        var pos = 0
        var status = AckStatus.OK
        while (pos < payload.size && status == AckStatus.OK) {
            val length = if (payload.size - pos < HEADER) payload.size else u8(payload, pos + 1)
            val fits = pos + HEADER + length <= payload.size
            status = if (fits) scan.take(u8(payload, pos), pos + HEADER, length) else AckStatus.MALFORMED
            pos += HEADER + length
        }
        val complete = status == AckStatus.OK && scan.complete()
        return when {
            complete -> SetupParse(AckStatus.OK, scan.info())
            status == AckStatus.OK -> SetupParse(AckStatus.MALFORMED, null)
            else -> SetupParse(status, null)
        }
    }

    /** My SETUP payload: NAMES with [names] (k, digest), SCHEMA, CODECS (spec 8.5). */
    fun build(
        config: LinkConfig,
        names: Pair<Int, UInt>,
    ): ByteArray {
        val codecs = config.codecs.map { it.toByte() }.toByteArray()
        val namesValue = le(names.first.toUInt(), COUNT_BYTES) + le(names.second, DIGEST_BYTES)
        val schemaValue = le(config.schemaDigest, DIGEST_BYTES)
        return tlv(TLV_NAMES, namesValue) + tlv(TLV_SCHEMA, schemaValue) + tlv(TLV_CODECS, codecs)
    }

    private class Scan(
        private val payload: ByteArray,
    ) {
        private var seen = 0
        private var namesCount = 0
        private var namesDigest = 0u
        private var schema = 0u
        private var codecs: List<Int> = emptyList()

        fun complete(): Boolean = seen == (1 shl TLV_NAMES) or (1 shl TLV_SCHEMA) or (1 shl TLV_CODECS)

        fun info() = SetupInfo(namesCount, namesDigest, schema, codecs)

        /** One TLV of [type] whose [length] value bytes start at [at]: its answer. */
        fun take(
            type: Int,
            at: Int,
            length: Int,
        ): Int =
            when {
                type == TLV_NAMES && length == NAMES_LENGTH && order(type) -> {
                    namesCount = u16(payload, at)
                    namesDigest = u32(payload, at + COUNT_BYTES)
                    AckStatus.OK
                }

                type == TLV_SCHEMA && length == SCHEMA_LENGTH && order(type) -> {
                    schema = u32(payload, at)
                    AckStatus.OK
                }

                type == TLV_CODECS && length in 1..MAX_CODECS && order(type) -> {
                    codecs = payload.copyOfRange(at, at + length).map { it.toInt() and BYTE }
                    AckStatus.OK
                }

                type in TLV_NAMES..TLV_CODECS -> {
                    AckStatus.MALFORMED
                }

                type >= CRITICAL -> {
                    AckStatus.UNSUPPORTED
                }

                else -> {
                    AckStatus.OK
                }
            }

        /** True when [type] is new and no later v1 type was seen; it is then marked seen. */
        private fun order(type: Int): Boolean {
            val bit = 1 shl type
            val ok = (seen and bit) == 0 && (seen shr type) == 0
            if (ok) seen = seen or bit
            return ok
        }
    }
}

private fun tlv(
    type: Int,
    value: ByteArray,
): ByteArray = byteArrayOf(type.toByte(), value.size.toByte()) + value

private fun u8(
    bytes: ByteArray,
    at: Int,
): Int = bytes[at].toInt() and BYTE

private fun u16(
    bytes: ByteArray,
    at: Int,
): Int = u8(bytes, at) or (u8(bytes, at + 1) shl BYTE_BITS)

private fun u32(
    bytes: ByteArray,
    at: Int,
): UInt = u16(bytes, at).toUInt() or (u16(bytes, at + COUNT_BYTES).toUInt() shl WORD_BITS)

private fun le(
    value: UInt,
    size: Int,
): ByteArray = ByteArray(size) { (value shr (BYTE_BITS * it)).toByte() }

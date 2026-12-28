package dev.tpp.link.core.packet

import dev.tpp.link.core.frame.DropReason

private const val OFFSET_MAX_LENGTH = 3
private const val MAX_OFFSET = 65534
private const val MAX_TOTAL_LEN = 65535

internal fun dropped(reason: DropReason): ParseResult = ParseResult.Dropped(reason)

private fun varintReason(error: Long): DropReason =
    when (error) {
        Varint.TRUNCATED -> DropReason.TRUNCATED
        else -> DropReason.BAD_VARINT
    }

/** HELLO of at least 18 bytes (spec 3.4, 3.5 step 5); the bytes after the 18th are ignored. */
internal fun parseHello(
    bytes: ByteArray,
    offset: Int,
    length: Int,
): ParseResult =
    if (length < HELLO_SIZE) {
        dropped(DropReason.TRUNCATED)
    } else {
        val versions = u8(bytes, offset + HELLO_VERSIONS)
        val hello =
            HelloPacket(
                echo = (u8(bytes, offset) and 1) != 0,
                highestVersion = versions ushr NIBBLE_BITS,
                lowestVersion = versions and NIBBLE_MASK,
                myNonce = u32(bytes, offset + HELLO_MY_NONCE),
                echoNonce = u32(bytes, offset + HELLO_ECHO_NONCE),
                maxPacket = u16(bytes, offset + HELLO_MAX_PACKET),
                maxMessage = u16(bytes, offset + HELLO_MAX_MESSAGE),
                fragWindow = u8(bytes, offset + HELLO_FRAG_WINDOW),
                capabilities = u8(bytes, offset + HELLO_CAPABILITIES),
                namesCount = u16(bytes, offset + HELLO_NAMES_COUNT),
            )
        if (hello.isValid()) ParseResult.Parsed(hello) else dropped(DropReason.BAD_HELLO)
    }

/** DATA, checked in the order of spec 3.5 step 5: reserved flags, fixed part, varints, BAD_FRAGMENT. */
internal fun parseData(
    bytes: ByteArray,
    offset: Int,
    length: Int,
): ParseResult {
    val control = u8(bytes, offset)
    return when {
        (control and DATA_RESERVED) != 0 -> dropped(DropReason.RESERVED_FLAG)
        length < FIXED_SIZE -> dropped(DropReason.TRUNCATED)
        else -> parseFragmentFields(bytes, offset, length)
    }
}

private fun parseFragmentFields(
    bytes: ByteArray,
    offset: Int,
    length: Int,
): ParseResult {
    val end = offset + length
    val frag = (u8(bytes, offset) and FLAG_FRAG) != 0
    val offsetField =
        if (frag) {
            Varint.checked(Varint.read(bytes, offset + FIXED_SIZE, end, OFFSET_MAX_LENGTH), 0, MAX_OFFSET)
        } else {
            0L
        }
    val fragOffset = Varint.valueOf(offsetField)
    val totalPos = offset + FIXED_SIZE + Varint.lengthOf(offsetField)
    val totalField =
        if (frag && offsetField >= 0 && fragOffset == 0) {
            Varint.checked(Varint.read(bytes, totalPos, end, OFFSET_MAX_LENGTH), 1, MAX_TOTAL_LEN)
        } else {
            0L
        }
    val bodyStart = totalPos + Varint.lengthOf(totalField)
    return when {
        offsetField < 0 -> {
            dropped(varintReason(offsetField))
        }

        totalField < 0 -> {
            dropped(varintReason(totalField))
        }

        frag && fragOffset > 0 && bodyStart >= end -> {
            // Q4: only a continuation without payload; a first fragment is judged after its header
            dropped(DropReason.BAD_FRAGMENT)
        }

        else -> {
            val fragment = if (frag) Fragment(fragOffset, Varint.valueOf(totalField)) else null
            val control = u8(bytes, offset)
            val chKind = u8(bytes, offset + 1)
            ParseResult.Parsed(
                DataPacket(
                    channel = chKind ushr NIBBLE_BITS,
                    kind = chKind and NIBBLE_MASK,
                    ackReq = (control and FLAG_ACKREQ) != 0,
                    seq = u8(bytes, offset + 2),
                    fragment = fragment,
                    body = bytes.copyOfRange(bodyStart, end),
                ),
            )
        }
    }
}

/** ACK, final or progress; bytes after the defined end are ignored (spec 3.3). */
internal fun parseAck(
    bytes: ByteArray,
    offset: Int,
    length: Int,
): ParseResult {
    val control = u8(bytes, offset)
    val progress = (control and FLAG_PROGRESS) != 0
    return when {
        (control and ACK_RESERVED) != 0 -> {
            dropped(DropReason.RESERVED_FLAG)
        }

        length < FIXED_SIZE -> {
            dropped(DropReason.TRUNCATED)
        }

        progress && (u8(bytes, offset + 1) and NIBBLE_MASK) != 0 -> {
            dropped(DropReason.RESERVED_FLAG)
        }

        progress -> {
            parseProgress(bytes, offset, length)
        }

        else -> {
            // Q5: the status nibble of a final ACK is not checked, 8..15 parse
            val chStatus = u8(bytes, offset + 1)
            ParseResult.Parsed(FinalAck(chStatus ushr NIBBLE_BITS, chStatus and NIBBLE_MASK, u8(bytes, offset + 2)))
        }
    }
}

private fun parseProgress(
    bytes: ByteArray,
    offset: Int,
    length: Int,
): ParseResult {
    val field =
        Varint.checked(
            Varint.read(bytes, offset + FIXED_SIZE, offset + length, OFFSET_MAX_LENGTH),
            1,
            MAX_OFFSET,
        )
    return if (field < 0) {
        dropped(varintReason(field))
    } else {
        val channel = u8(bytes, offset + 1) ushr NIBBLE_BITS
        ParseResult.Parsed(ProgressAck(channel, u8(bytes, offset + 2), Varint.valueOf(field)))
    }
}

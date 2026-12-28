package dev.tpp.link.core.packet

internal const val BYTE_MASK = 0xFF
internal const val BITS_PER_BYTE = 8
internal const val NIBBLE_BITS = 4
internal const val NIBBLE_MASK = 0x0F
internal const val FORMAT_SHIFT = 6
internal const val TYPE_MASK = 0x03
internal const val TYPE_HELLO = 0
internal const val TYPE_DATA = 1
internal const val TYPE_ACK = 2
internal const val TYPE_SEALED = 3
internal const val FLAG_FRAG = 0x01
internal const val FLAG_ACKREQ = 0x02
internal const val DATA_RESERVED = 0x0C
internal const val FLAG_PROGRESS = 0x01
internal const val ACK_RESERVED = 0x0E
internal const val FIXED_SIZE = 3
internal const val HELLO_SIZE = 18
internal const val U16_SIZE = 2
internal const val U32_SIZE = 4
internal const val HELLO_VERSIONS = 1
internal const val HELLO_MY_NONCE = 2
internal const val HELLO_ECHO_NONCE = 6
internal const val HELLO_MAX_PACKET = 10
internal const val HELLO_MAX_MESSAGE = 12
internal const val HELLO_FRAG_WINDOW = 14
internal const val HELLO_CAPABILITIES = 15
internal const val HELLO_NAMES_COUNT = 16

internal fun u8(
    bytes: ByteArray,
    index: Int,
): Int = bytes[index].toInt() and BYTE_MASK

internal fun u16(
    bytes: ByteArray,
    index: Int,
): Int = u8(bytes, index) or (u8(bytes, index + 1) shl BITS_PER_BYTE)

internal fun u32(
    bytes: ByteArray,
    index: Int,
): UInt = u16(bytes, index).toUInt() or (u16(bytes, index + U16_SIZE).toUInt() shl (BITS_PER_BYTE * U16_SIZE))

internal fun putU16(
    bytes: ByteArray,
    index: Int,
    value: Int,
) {
    bytes[index] = value.toByte()
    bytes[index + 1] = (value ushr BITS_PER_BYTE).toByte()
}

internal fun putU32(
    bytes: ByteArray,
    index: Int,
    value: UInt,
) {
    putU16(bytes, index, value.toInt())
    putU16(bytes, index + U16_SIZE, (value shr (BITS_PER_BYTE * U16_SIZE)).toInt())
}

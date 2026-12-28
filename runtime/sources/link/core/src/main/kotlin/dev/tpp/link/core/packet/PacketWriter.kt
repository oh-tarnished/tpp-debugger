package dev.tpp.link.core.packet

private const val CONTROL_DATA = TYPE_DATA shl NIBBLE_BITS
private const val CONTROL_ACK = TYPE_ACK shl NIBBLE_BITS

/** The size in bytes of the packet as built. */
internal fun encodedSize(packet: Packet): Int =
    when (packet) {
        is HelloPacket -> HELLO_SIZE
        is FinalAck -> FIXED_SIZE
        is ProgressAck -> FIXED_SIZE + Varint.size(packet.offset)
        is DataPacket -> FIXED_SIZE + fragmentSize(packet.fragment) + packet.body.size
        is SealedPacket -> packet.bytes.size
    }

private fun fragmentSize(fragment: Fragment?): Int =
    when {
        fragment == null -> 0
        fragment.offset == 0 -> Varint.size(0) + Varint.size(fragment.totalLen)
        else -> Varint.size(fragment.offset)
    }

/** Writes the packet at [offset]; the room has been checked by the caller. */
internal fun writePacket(
    packet: Packet,
    out: ByteArray,
    offset: Int,
) {
    when (packet) {
        is HelloPacket -> {
            writeHello(packet, out, offset)
        }

        is FinalAck -> {
            out[offset] = CONTROL_ACK.toByte()
            out[offset + 1] = ((packet.channel shl NIBBLE_BITS) or packet.status).toByte()
            out[offset + 2] = packet.seq.toByte()
        }

        is ProgressAck -> {
            out[offset] = (CONTROL_ACK or FLAG_PROGRESS).toByte()
            out[offset + 1] = (packet.channel shl NIBBLE_BITS).toByte()
            out[offset + 2] = packet.seq.toByte()
            Varint.write(packet.offset, out, offset + FIXED_SIZE)
        }

        is DataPacket -> {
            writeData(packet, out, offset)
        }

        is SealedPacket -> {
            System.arraycopy(packet.bytes, 0, out, offset, packet.bytes.size)
        }
    }
}

private fun writeHello(
    hello: HelloPacket,
    out: ByteArray,
    offset: Int,
) {
    require(hello.isValid()) { "HELLO field out of range" }
    out[offset] = (if (hello.echo) 1 else 0).toByte()
    out[offset + HELLO_VERSIONS] = ((hello.highestVersion shl NIBBLE_BITS) or hello.lowestVersion).toByte()
    putU32(out, offset + HELLO_MY_NONCE, hello.myNonce)
    putU32(out, offset + HELLO_ECHO_NONCE, hello.echoNonce)
    putU16(out, offset + HELLO_MAX_PACKET, hello.maxPacket)
    putU16(out, offset + HELLO_MAX_MESSAGE, hello.maxMessage)
    out[offset + HELLO_FRAG_WINDOW] = hello.fragWindow.toByte()
    out[offset + HELLO_CAPABILITIES] = hello.capabilities.toByte()
    putU16(out, offset + HELLO_NAMES_COUNT, hello.namesCount)
}

private fun writeData(
    data: DataPacket,
    out: ByteArray,
    offset: Int,
) {
    val fragment = data.fragment
    val flags = (if (fragment != null) FLAG_FRAG else 0) or (if (data.ackReq) FLAG_ACKREQ else 0)
    out[offset] = (CONTROL_DATA or flags).toByte()
    out[offset + 1] = ((data.channel shl NIBBLE_BITS) or data.kind).toByte()
    out[offset + 2] = data.seq.toByte()
    var pos = offset + FIXED_SIZE
    if (fragment != null) {
        pos += Varint.write(fragment.offset, out, pos)
        if (fragment.offset == 0) {
            pos += Varint.write(fragment.totalLen, out, pos)
        }
    }
    System.arraycopy(data.body, 0, out, pos, data.body.size)
}

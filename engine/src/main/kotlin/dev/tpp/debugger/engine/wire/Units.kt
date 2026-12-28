package dev.tpp.debugger.engine.wire

private const val TYPE_SHIFT = 4
private const val TYPE_MASK = 3
private const val TYPE_DATA = 1
private const val TYPE_SEALED = 3
private const val CHANNEL_BITS = 0xF0

private fun typeOf(unit: ByteArray): Int = unit[0].toInt() shr TYPE_SHIFT and TYPE_MASK

/** Whether the packet in [unit] is sealed (specification of Link, 3.7). */
internal fun isSealed(unit: ByteArray): Boolean = unit.isNotEmpty() && typeOf(unit) == TYPE_SEALED

/** Whether [packet] is a data packet of an application channel (specification of Link, 3.1 and 3.2). */
internal fun carriesMessage(packet: ByteArray): Boolean =
    packet.size > 1 && typeOf(packet) == TYPE_DATA && packet[1].toInt() and CHANNEL_BITS != 0

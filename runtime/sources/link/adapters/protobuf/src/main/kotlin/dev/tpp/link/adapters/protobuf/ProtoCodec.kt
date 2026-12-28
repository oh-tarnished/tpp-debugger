package dev.tpp.link.adapters.protobuf

import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.Message
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import dev.tpp.link.Codec
import dev.tpp.link.DecodeFailed

/** The bound of a codec that checks no size: the largest [Int]. */
public const val UNBOUNDED: Int = Int.MAX_VALUE

/**
 * The [Codec] of one protobuf-java message class (generator.md 13.3): [Codec.encode] is `toByteArray` and
 * [Codec.decode] is the `parseFrom` of [parser]; nothing else is added to the wire format. The bound is the generated
 * one: `HOST_TO_DEVICE_MAX_SIZE` or `DEVICE_TO_HOST_MAX_SIZE` of the generated service object, whichever side sends
 * the type, or `MAX_MESSAGE` of the table.
 *
 * What fails, and how:
 * - [Codec.encode] of a value that encodes to more than [maxSize] bytes throws [IllegalArgumentException] that names
 *   the message type, the size and the bound, before any byte is produced. It reaches the caller of publish or call
 *   unchanged, and a handler of `serve` that returns such a reply makes the call INTERNAL (see [Codec]);
 * - [Codec.decode] of bytes that are not a valid message of the type, or are longer than [maxSize], throws
 *   [DecodeFailed] that names the type; for a parse failure its cause is the [InvalidProtocolBufferException].
 *
 * @param parser the parser of the message class (`Reading.parser()`, or the parser of a `DynamicMessage`)
 * @param defaultInstance the default instance of the same class; it names the type in the messages of the failures
 * @param maxSize the largest encoded size in bytes, 0 or more; [UNBOUNDED] when the size is not checked
 * @throws IllegalArgumentException when [maxSize] is negative
 */
public fun <T : MessageLite> protoCodec(
    parser: Parser<T>,
    defaultInstance: T,
    maxSize: Int = UNBOUNDED,
): Codec<T> {
    require(maxSize >= 0) { "the bound of a codec is 0 or more, not $maxSize" }
    return ProtoCodec(parser, typeNameOf(defaultInstance), maxSize)
}

/**
 * [protoCodec] with the parser that the default instance gives (`getParserForType`), so that a message class is
 * named once: `protoCodec(Reading.getDefaultInstance(), 30)`.
 *
 * @param defaultInstance the default instance of the message class, for example `Reading.getDefaultInstance()`
 * @param maxSize the largest encoded size in bytes, 0 or more; [UNBOUNDED] when the size is not checked
 * @throws IllegalArgumentException when [maxSize] is negative
 */
public fun <T : MessageLite> protoCodec(
    defaultInstance: T,
    maxSize: Int = UNBOUNDED,
): Codec<T> {
    // The parser of a default instance parses the class of that instance: the cast restores the type that Java erased.
    @Suppress("UNCHECKED_CAST")
    val parser = defaultInstance.parserForType as Parser<T>
    return protoCodec(parser, defaultInstance, maxSize)
}

/** The full name of a message type of the full runtime; the class name of a lite one. */
private fun typeNameOf(message: MessageLite): String =
    if (message is Message) message.descriptorForType.fullName else message.javaClass.name

private class ProtoCodec<T : MessageLite>(
    private val parser: Parser<T>,
    private val typeName: String,
    private val maxSize: Int,
) : Codec<T> {
    override fun encode(value: T): ByteArray {
        val size = value.serializedSize
        require(size <= maxSize) { "$typeName encodes to $size bytes, more than its bound of $maxSize" }
        return value.toByteArray()
    }

    override fun decode(bytes: ByteArray): T {
        if (bytes.size > maxSize) throw DecodeFailed("$typeName: ${bytes.size} bytes, more than its bound of $maxSize")
        try {
            return parser.parseFrom(bytes)
        } catch (e: InvalidProtocolBufferException) {
            throw DecodeFailed("$typeName: ${e.message}", e)
        }
    }
}

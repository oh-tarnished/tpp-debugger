package dev.tpp.link

/**
 * Turns the values of one message type into the bytes of a payload and back (api.md sections 1.3 and 5.1). Link never
 * looks inside a payload; a [Topic] or a [Method] names the codecs, and the typed functions of [Link] call them.
 * Generated code and hand-written code implement exactly this interface.
 *
 * What a failure of [decode] does is the same rule everywhere, and the typed functions apply it (Q180, Q181, Q182):
 * - a publish that cannot be decoded is offered to every collector of [subscribe]; a collector that cannot decode it
 *   never sees it, and when no collector took it and none was merely full, the message is answered ACK MALFORMED
 *   (spec 7.3, api.md 6.1: the handler result INVALID_ARGUMENT); a best-effort publish is dropped and counted by the
 *   core as refused;
 * - a request that cannot be decoded is answered with a REPLY of status INVALID_ARGUMENT (3) and no detail; the
 *   handler of [serve] does not run;
 * - a reply that cannot be decoded makes [call] throw [DecodeFailed] (the call itself succeeded: status 0).
 */
public interface Codec<T : Any> {
    /**
     * Encodes [value] into the payload of a message. A failure is an exception of the codec: it reaches the caller of
     * publish or call unchanged, and makes a handler of [serve] reply INTERNAL (13).
     */
    public fun encode(value: T): ByteArray

    /**
     * Decodes the payload of a message. Throws [DecodeFailed] when [bytes] are not a valid [T]; any other exception
     * of a codec is taken as a decode failure too (it is wrapped as the cause of a [DecodeFailed] where one is thrown).
     */
    public fun decode(bytes: ByteArray): T
}

/**
 * The bytes of a payload are not a valid value of the type of their [Codec]. A codec throws it from [Codec.decode];
 * [Link.call] throws it when a REPLY with status 0 cannot be decoded.
 */
public class DecodeFailed(
    message: String = "the payload cannot be decoded",
    cause: Throwable? = null,
) : LinkException(message, cause)

/** Decodes [bytes], and turns every exception of the codec but an [Error] into a [DecodeFailed]. */
internal fun <T : Any> Codec<T>.decodeOrFail(bytes: ByteArray): T =
    runCatching { decode(bytes) }.getOrElse { failure ->
        if (failure is Error) throw failure
        throw failure as? DecodeFailed ?: DecodeFailed(cause = failure)
    }

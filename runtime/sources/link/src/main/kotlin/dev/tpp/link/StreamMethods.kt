package dev.tpp.link

/**
 * A method whose call carries streams of items (spec 7.7). The three shapes are the classes [ClientStreamMethod],
 * [ServerStreamMethod] and [BidiStreamMethod]; a unary method is a [Method]. The convention table of the spec says what
 * goes into the REQUEST and the REPLY of each shape, so that two generators agree; the typed functions
 * ([callStream] and [serve] of each shape) follow it. Plain data, so that generated code is a list of constants.
 *
 * @param Q the type of the request, or of each item of the request stream
 * @param R the type of the reply, or of each item of the reply stream
 * @property id the method id, 32 and above (spec 7.2)
 * @property channel the channel of the call, 1 and above; a long stream should have a channel of its own
 * @property request encodes and decodes the request, or the items of the request stream
 * @property reply encodes and decodes the reply, or the items of the reply stream
 */
public sealed class StreamMethod<Q : Any, R : Any>(
    public val id: Int,
    public val channel: Int,
    public val request: Codec<Q>,
    public val reply: Codec<R>,
)

/**
 * A request stream and a single reply: the caller sends items and then END, the REQUEST has no payload, the REPLY is
 * the response (a [Codec] of [R] for the response, of [Q] for each item).
 *
 * @param id the method id
 * @param channel the channel
 * @param request the codec of each item
 * @param reply the codec of the response
 */
public class ClientStreamMethod<Q : Any, R : Any>(
    id: Int,
    channel: Int,
    request: Codec<Q>,
    reply: Codec<R>,
) : StreamMethod<Q, R>(id, channel, request, reply)

/**
 * A single request and a reply stream: the REQUEST carries the request, the callee sends every reply as an item, the
 * REPLY has no payload when its status is 0.
 *
 * @param id the method id
 * @param channel the channel
 * @param request the codec of the request
 * @param reply the codec of each reply item
 */
public class ServerStreamMethod<Q : Any, R : Any>(
    id: Int,
    channel: Int,
    request: Codec<Q>,
    reply: Codec<R>,
) : StreamMethod<Q, R>(id, channel, request, reply)

/**
 * A request stream and a reply stream: the REQUEST has no payload, items go both ways, the REPLY has no payload when
 * its status is 0.
 *
 * @param id the method id
 * @param channel the channel
 * @param request the codec of each request item
 * @param reply the codec of each reply item
 */
public class BidiStreamMethod<Q : Any, R : Any>(
    id: Int,
    channel: Int,
    request: Codec<Q>,
    reply: Codec<R>,
) : StreamMethod<Q, R>(id, channel, request, reply)

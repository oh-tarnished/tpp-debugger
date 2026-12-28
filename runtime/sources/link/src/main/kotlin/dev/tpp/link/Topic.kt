package dev.tpp.link

/**
 * A topic: the place where one type of message is published (api.md section 1.3). Plain data, so that generated code
 * is a list of constants: `Topic(id = 32, channel = 1, codec = ReadingCodec)`.
 *
 * @param T the type of the messages
 * @property id the topic id, 32 and above (spec 7.2)
 * @property channel the channel, 1 and above
 * @property codec encodes and decodes the payload
 */
public class Topic<T : Any>(
    public val id: Int,
    public val channel: Int,
    public val codec: Codec<T>,
)

/**
 * A method: a call with a request and a reply type (api.md section 1.3). A call is always acknowledged and has a
 * deadline, so unlike a [Topic] it has no flag.
 *
 * @param Q the type of the request
 * @param R the type of the reply
 * @property id the method id, 32 and above (spec 7.2)
 * @property channel the channel of the REQUEST, 1 and above
 * @property request encodes and decodes the payload of the REQUEST
 * @property reply encodes and decodes the payload of the REPLY
 */
public class Method<Q : Any, R : Any>(
    public val id: Int,
    public val channel: Int,
    public val request: Codec<Q>,
    public val reply: Codec<R>,
)

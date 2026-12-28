package dev.tpp.link

import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus

/** The base of every error that a [Link] reports to its callers. Coroutine cancellation is not one of them. */
public sealed class LinkException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** A bad argument: a channel the link does not have, a call deadline outside 1..2097151 ms, a bad close reason. */
public class InvalidArgument(
    message: String = "invalid argument",
) : LinkException(message)

/** The session is not OPEN (a ping needs only ESTABLISHED). */
public class NotOpen : LinkException("the session is not open")

/** The id is not usable: above the agreed count, reserved, or the names tables differ. */
public class UnknownId : LinkException("the id is not usable")

/** The payload is above the peer's max_message or the own slot size. */
public class TooLarge : LinkException("the payload is too large")

/** No codec in common with the peer (a message with a non-empty payload). */
public class CodecMismatch : LinkException("no codec in common with the peer")

/** The core refused the call as not allowed now. */
public class BadState : LinkException("not allowed in this state")

/** No such call. */
public class NotFound : LinkException("no such call")

/** The link is closed (by [Link.close] or because its scope ended): nothing more is sent or received. */
public class LinkClosed(
    cause: Throwable? = null,
) : LinkException("the link is closed", cause)

/**
 * The core answered with a code that has no meaning for a caller of this operation.
 *
 * @property result the code
 */
public class UnexpectedResult(
    public val result: LinkResult,
) : LinkException("unexpected result $result")

/**
 * The transport lacks a capability, or cannot carry a setting (a unit size outside its range, a channel with no peer):
 * the message names it. Nothing was opened, or what was opened is closed again.
 */
public class LinkUnsupported(
    message: String,
) : LinkException(message)

/**
 * The transport could not be opened: an address that cannot be bound, a permission that is missing, a connection that
 * did not come up in time. The message names the reason, [cause] is the failure of the platform when there is one, and
 * nothing stays open.
 */
public class ConnectFailed(
    message: String,
    cause: Throwable? = null,
) : LinkException(message, cause)

/** The core threw: a bug of the core, never an answer of the protocol. The operation is lost; [cause] says why. */
public class CoreFailure(
    cause: Throwable,
) : LinkException("the core failed: $cause", cause)

/**
 * A call, an acknowledged publish or a ping ended with a status other than OK (spec 7.5): the peer's status, or
 * UNAVAILABLE when the session was lost, DEADLINE_EXCEEDED when the time ran out.
 *
 * A serving handler fails its call by throwing this with the status to answer. [status] is never [LinkStatus.OK]: a
 * failure with OK would be a REPLY of a success with no payload, so the constructor refuses it with an
 * [IllegalArgumentException]. A handler that throws that one instead (by constructing it) gets the call answered
 * INTERNAL, as for any other exception; it never sends OK.
 *
 * @property status the final status, other than OK
 * @property detail the optional error detail of the REPLY, empty when there is none
 * @throws IllegalArgumentException when [status] is [LinkStatus.OK]
 */
public class CallFailed(
    public val status: LinkStatus,
    public val detail: ByteArray = ByteArray(0),
) : LinkException("failed with status $status") {
    init {
        require(status != LinkStatus.OK) { "a call cannot fail with status OK: return the reply of a success instead" }
    }
}

/** Streaming is not usable in this session: the stream_window of this side or of the peer is 0 (spec 7.7). */
public class StreamingUnsupported : LinkException("streaming is not usable in this session")

internal fun LinkResult.toException(): LinkException =
    when (this) {
        LinkResult.INVALID_ARGUMENT -> InvalidArgument()
        LinkResult.BAD_STATE -> BadState()
        LinkResult.NOT_OPEN -> NotOpen()
        LinkResult.UNKNOWN_ID -> UnknownId()
        LinkResult.TOO_LARGE -> TooLarge()
        LinkResult.NO_CODEC -> CodecMismatch()
        LinkResult.NOT_FOUND -> NotFound()
        LinkResult.UNSUPPORTED -> StreamingUnsupported()
        else -> UnexpectedResult(this)
    }

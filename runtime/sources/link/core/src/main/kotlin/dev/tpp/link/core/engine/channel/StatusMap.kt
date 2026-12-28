package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.core.engine.Counters
import dev.tpp.link.core.packet.AckStatus

/**
 * What the sender of an acknowledged message sees without a REPLY (spec 7.5): the [outcome] is the final status 0..15
 * or [OUTCOME_LOST] for a session lost. An acknowledged publish and a PING map in the same way.
 */
internal fun completionStatus(outcome: Int): LinkStatus =
    when (outcome) {
        AckStatus.OK -> LinkStatus.OK
        AckStatus.BUSY -> LinkStatus.RESOURCE_EXHAUSTED
        AckStatus.TOO_LARGE, AckStatus.MALFORMED -> LinkStatus.INVALID_ARGUMENT
        AckStatus.UNKNOWN_ID, AckStatus.NO_HANDLER, AckStatus.UNSUPPORTED -> LinkStatus.UNIMPLEMENTED
        AckStatus.NOT_OPEN -> LinkStatus.FAILED_PRECONDITION
        OUTCOME_LOST -> LinkStatus.UNAVAILABLE
        else -> LinkStatus.INTERNAL
    }

/**
 * The final status that a handler [result] gives (spec 7.3): OK, BUSY, NO_HANDLER, UNKNOWN_ID, UNSUPPORTED and
 * INVALID_ARGUMENT (MALFORMED, Q6) are used as they are; any other result is answered MALFORMED and counted as
 * HANDLER_BAD_RESULT.
 */
internal fun handlerStatus(
    result: LinkResult,
    counters: Counters,
): Int =
    when (result) {
        LinkResult.OK -> AckStatus.OK
        LinkResult.BUSY -> AckStatus.BUSY
        LinkResult.NO_HANDLER -> AckStatus.NO_HANDLER
        LinkResult.UNKNOWN_ID -> AckStatus.UNKNOWN_ID
        LinkResult.UNSUPPORTED -> AckStatus.UNSUPPORTED
        LinkResult.INVALID_ARGUMENT -> AckStatus.MALFORMED
        else -> AckStatus.MALFORMED.also { counters.add(LinkCounter.HANDLER_BAD_RESULT) }
    }

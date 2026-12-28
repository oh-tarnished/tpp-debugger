package dev.tpp.debugger.engine.log

import dev.tpp.link.core.LinkStatus
import dev.tpp.link.core.packet.AckStatus

/** The status of a call in plain words. */
fun wordsOf(status: LinkStatus): String =
    when (status) {
        LinkStatus.OK -> "OK"
        LinkStatus.INVALID_ARGUMENT -> "the value is not allowed"
        LinkStatus.DEADLINE_EXCEEDED -> "no answer in time"
        LinkStatus.UNIMPLEMENTED -> "the device does not know this call"
        LinkStatus.UNAVAILABLE -> "the connection was lost"
        LinkStatus.RESOURCE_EXHAUSTED -> "the device stayed busy"
        LinkStatus.CANCELLED -> "cancelled"
        else -> status.name.lowercase().replace('_', ' ')
    }

/** The status number of an answer in plain words. */
fun wordsOfStatus(code: Int): String = LinkStatus.fromCode(code)?.let(::wordsOf) ?: "status $code"

/** Why a message was refused before anybody read it, in plain words. */
internal fun wordsOfReceipt(status: Int): String =
    when (status) {
        AckStatus.TOO_LARGE -> "it is too large"
        AckStatus.UNKNOWN_ID, AckStatus.NO_HANDLER -> "nobody listens to it"
        AckStatus.UNSUPPORTED -> "it is not supported"
        AckStatus.NOT_OPEN -> "the session is not open yet"
        AckStatus.MALFORMED -> "it could not be read"
        else -> "status $status"
    }

package dev.tpp.debugger.engine.session

import dev.tpp.debugger.engine.contract.Decoded
import dev.tpp.debugger.engine.contract.Entry

/** How the connection is doing. */
sealed interface Status {
    /** Nobody answered yet, or the session was lost and starts again. [sinceMs] is when that began. */
    data class Connecting(
        val sinceMs: Long,
        val lostBefore: Boolean,
    ) : Status

    /** Messages can pass. [sinceMs] is when the session opened; [sameContract] is false when the two sides differ. */
    data class Open(
        val sinceMs: Long,
        val sameContract: Boolean,
    ) : Status

    /** The two sides cannot work together; [why] is for a person. [aboutKey] when another key, or none, may help. */
    data class Refused(
        val why: String,
        val aboutKey: Boolean = false,
    ) : Status

    /** It did not connect; [problem] says why. */
    data class Failed(
        val problem: ConnectProblem,
    ) : Status

    /** The person ended it. */
    data object Ended : Status
}

/** How a call ended. */
enum class Outcome {
    /** The device answered. */
    ANSWERED,

    /** The device refused it. */
    REFUSED,

    /** There was no answer, or the call never left the phone. */
    FAILED,
}

/**
 * The end of one call.
 *
 * @property entry what was called
 * @property outcome how it ended
 * @property words the end in a few words
 * @property answers what the device answered; more than one for a stream
 * @property tookMs how long it took
 */
class CallResult(
    val entry: Entry,
    val outcome: Outcome,
    val words: String,
    val answers: List<Decoded>,
    val tookMs: Long,
)

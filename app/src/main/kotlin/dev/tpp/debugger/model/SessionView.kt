package dev.tpp.debugger.model

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.Counts
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.session.CallResult
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.tests.TestLine
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.engine.tests.TroubleResult

/** What a person started and what came of it; the newest result is first. */
data class Work(
    /** Whether the tests run. */
    val testing: Boolean = false,
    /** The trouble that is being made now, or null. */
    val causing: Trouble? = null,
    /** What came of the troubles. */
    val troubles: List<TroubleResult> = emptyList(),
    /** Whether a call waits for its answer. */
    val calling: Boolean = false,
    /** How the calls ended. */
    val results: List<CallResult> = emptyList(),
    /** How many of 100 packets are lost on purpose. */
    val losePercent: Int = 0,
    /** How long every packet is held back on purpose. */
    val delayMs: Long = 0,
) {
    /** Whether a test or a trouble runs, so that no other one may start. */
    val busy: Boolean get() = testing || causing != null
}

/** Everything that the screens show about one session at one moment. */
class SessionView(
    /** The name of the target. */
    val name: String,
    /** What carries the messages, in one word. */
    val carrier: String,
    /** What the target speaks. */
    val contract: Contract,
    /** How the connection is doing. */
    val status: Status,
    /** The verdict about it. */
    val health: Health,
    /** What was counted. */
    val counts: Counts,
    /** Everything that happened, oldest first. */
    val events: List<LogEvent>,
    /** The time since the session was started. */
    val elapsedMs: Long,
    /** The bytes of the largest packet, 0 while nothing is connected. */
    val unitSize: Int,
    /** Every test and how it stands. */
    val tests: List<TestLine>,
    /** What a person started. */
    val work: Work,
    /** The number of the key that protects the link, or null when nothing does. */
    val keyId: Int? = null,
) {
    /** Whether calls can be made now. */
    val isOpen: Boolean get() = status is Status.Open

    /** Whether what passes is protected, in words. Link opens a session with a key only when both sides proved that they have it. */
    val protection: String
        get() =
            when {
                keyId == null -> "No"
                isOpen -> "Yes, with key $keyId"
                else -> "Not open, key $keyId is ready"
            }

    /** Whether the session is over, so that connecting again makes sense. */
    val isOver: Boolean get() = status is Status.Failed || status == Status.Ended
}

package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.session.CallResult
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.wire.Way
import kotlinx.coroutines.delay

private const val CUT_MS = 1000L
private const val OPEN_LIMIT_MS = 20_000L
private const val SECOND_COPY_MS = 500L

/** What a person can do to the connection, on purpose. */
enum class Trouble(
    /** The words on the button. */
    val title: String,
) {
    /** Nothing passes for one second. */
    CUT("Cut the connection"),

    /** A value just outside a rule. */
    WRONG_VALUE("Send a wrong value"),

    /** A call that the device does not serve. */
    UNKNOWN_CALL("Call something unknown"),

    /** The same packet two times. */
    TWICE("Send one twice"),
}

/** What came of a [trouble]: whether the device did [well], in words. */
class TroubleResult(
    val trouble: Trouble,
    val well: Boolean,
    val words: String,
)

/** Gets in the way of [session] and says what happened. */
class BreakIt(
    private val session: DebugSession,
) {
    /** Makes [trouble] once. */
    suspend fun cause(trouble: Trouble): TroubleResult {
        session.tracker.onPurpose = true
        return try {
            when (trouble) {
                Trouble.CUT -> cut()
                Trouble.WRONG_VALUE -> wrongValue()
                Trouble.UNKNOWN_CALL -> unknown()
                Trouble.TWICE -> twice()
            }
        } finally {
            session.tracker.onPurpose = false
        }
    }

    private suspend fun cut(): TroubleResult {
        val began = session.elapsedMs()
        session.cut(CUT_MS)
        val open = session.awaitOpen(OPEN_LIMIT_MS)
        val seconds = "%.1f".format((session.elapsedMs() - began) / 1000.0)
        return TroubleResult(Trouble.CUT, open, if (open) "Connected again after $seconds s" else "Not connected again after $seconds s")
    }

    private suspend fun wrongValue(): TroubleResult {
        val (call, sample) =
            session.contract.calls.firstNotNullOfOrNull { call -> samplesOf(call).firstOrNull { !it.allowed }?.let { call to it } }
                ?: return TroubleResult(Trouble.WRONG_VALUE, false, "No rule of this contract can be broken")
        val payload = call.request.encode(startValues(call) + (sample.field.path to sample.value))
        var result: CallResult? = null
        try {
            result = session.call(call, payload)
        } finally {
            if (call.repeatable && result?.outcome != Outcome.REFUSED) PutBack(session).surely(call)
        }
        val sent = "${call.name} with ${sample.words}"
        return when (result.outcome) {
            Outcome.REFUSED -> TroubleResult(Trouble.WRONG_VALUE, true, "$sent was refused")
            Outcome.FAILED -> TroubleResult(Trouble.WRONG_VALUE, false, "$sent: ${result.words}")
            Outcome.ANSWERED -> TroubleResult(Trouble.WRONG_VALUE, false, "$sent was not refused. It answered: ${result.words}")
        }
    }

    private suspend fun unknown(): TroubleResult {
        val call = unknownCall(session.contract) ?: return TroubleResult(Trouble.UNKNOWN_CALL, false, "Every name of this contract is a call")
        val result = session.call(call, ByteArray(0))
        val well = result.outcome == Outcome.REFUSED
        return TroubleResult(Trouble.UNKNOWN_CALL, well, if (well) "Refused: ${result.words}" else result.words.replaceFirstChar(Char::uppercase))
    }

    private suspend fun twice(): TroubleResult {
        val call = session.contract.calls.firstOrNull { it.repeatable } ?: return TroubleResult(Trouble.TWICE, false, "No call of this contract is safe to repeat")
        val payload = session.tracker.lastAccepted(call.id) ?: call.request.encode(startValues(call))
        val after = session.log.snapshot().lastOrNull()?.id ?: 0
        session.faults.sendNextTwice()
        val result = session.call(call, payload)
        delay(SECOND_COPY_MS)
        val answers = session.log.snapshot().count { it.id > after && it.kind == EventKind.CALL && it.way == Way.RECEIVED && it.entry == call.id }
        val well = result.outcome == Outcome.ANSWERED && answers == 1
        return TroubleResult(Trouble.TWICE, well, if (well) "The second copy was ignored" else "$answers answers. ${result.words}")
    }
}

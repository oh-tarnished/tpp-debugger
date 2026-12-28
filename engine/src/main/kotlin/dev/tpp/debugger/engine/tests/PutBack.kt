package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Outcome
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val PATIENCE_MS = 30_000L
private const val PAUSE_MS = 100L

/** Sets a device back after a test changed it: to the last value that a person sent, or else to the one a form starts with. */
internal class PutBack(
    private val session: DebugSession,
) {
    /** Sends the old value one time. Returns what the device answered, or null when it did not take it. */
    suspend fun once(call: Entry): String? {
        val payload = session.tracker.lastAccepted(call.id) ?: payloadOrNull(call, startValues(call)) ?: return null
        val result = session.call(call, payload)
        return result.words.takeIf { result.outcome == Outcome.ANSWERED }
    }

    /** Sends the old value until the device takes it, for half a minute; a stop does not end it, and a lost link is awaited. */
    suspend fun surely(call: Entry): String? =
        withContext(NonCancellable) {
            val end = System.nanoTime() + PATIENCE_MS * NANOS
            var left = PATIENCE_MS
            var answer: String? = null
            while (answer == null && left > 0 && session.awaitOpen(left)) {
                answer = once(call)
                if (answer == null) delay(PAUSE_MS)
                left = (end - System.nanoTime()) / NANOS
            }
            answer
        }

    private companion object {
        const val NANOS = 1_000_000L
    }
}

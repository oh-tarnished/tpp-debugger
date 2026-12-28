package dev.tpp.android.bluetooth.gatt

import kotlinx.coroutines.CompletableDeferred

private class Item(
    val unit: ByteArray,
    val done: CompletableDeferred<Unit>,
    val deadline: Long,
)

/**
 * The units to write, in order. One unit is with the stack at a time (until its completion callback); a unit that
 * the stack refuses now stays at the head and is offered again after [GattConfig.writeRetryMs], with the same bytes,
 * before any later unit. [send] waits on [Item.done], which completes exactly once: when the stack completed the
 * write (that is "taken", Q107), or when the connection is gone (the unit is then not sent, and never carried to the
 * next connection).
 */
internal class Writer(
    private val gatt: Gatt,
    private val config: GattConfig,
    private val clock: GattClock,
    private val out: GattOutputs,
    private val failed: (GattFailure) -> Unit,
) {
    private val queue = ArrayDeque<Item>()
    private var inFlight = false
    private var retryAt = 0L

    /** Takes a unit and offers the head to the stack if it is idle. */
    fun enqueue(
        unit: ByteArray,
        done: CompletableDeferred<Unit>,
    ) {
        queue.addLast(Item(unit, done, clock.nowMs() + config.writeTimeoutMs))
        pump()
    }

    /** The stack completed the write in flight: the unit is done; the next one goes out. */
    fun completed(status: Int) {
        if (!inFlight) return
        inFlight = false
        queue.removeFirst().done.complete(Unit)
        if (status == 0) pump() else failed(GattFailure.StepFailed(GattStep.WRITE, status))
    }

    /** Time passed: the head ran out of time, or its retry is due. */
    fun onTimer(now: Long) {
        if (queue.isEmpty()) return
        if (now >= queue.first().deadline) failed(GattFailure.TimedOut(GattStep.WRITE)) else pump()
    }

    /** When [onTimer] must run next. */
    fun nextWake(): Long {
        val head = queue.firstOrNull() ?: return NEVER
        return if (inFlight || retryAt == 0L) head.deadline else minOf(head.deadline, retryAt)
    }

    /** The connection is gone: every unit completes, with [error] if given, and none is sent. */
    fun abort(error: Throwable?) {
        inFlight = false
        retryAt = 0L
        while (queue.isNotEmpty()) {
            val done = queue.removeFirst().done
            if (error == null) done.complete(Unit) else done.completeExceptionally(error)
        }
    }

    private fun pump() {
        val head = queue.firstOrNull()
        if (head == null || inFlight || clock.nowMs() < retryAt) return
        if (head.unit.size > out.unitSize.value) { // Q104
            failed(GattFailure.UnitTooLarge(head.unit.size, out.unitSize.value))
            return
        }
        when (gatt.writeWithoutResponse(head.unit)) {
            WriteResult.ACCEPTED -> inFlight = true
            WriteResult.REFUSED_NOW -> retryAt = clock.nowMs() + config.writeRetryMs
            WriteResult.FAILED -> failed(GattFailure.StepFailed(GattStep.WRITE, -1))
        }
    }
}

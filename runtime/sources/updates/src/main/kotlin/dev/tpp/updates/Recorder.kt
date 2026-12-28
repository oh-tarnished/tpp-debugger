package dev.tpp.updates

import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.LinkError
import dev.tpp.updates.core.Version
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val LAST_ERRORS = 8

/** Keeps the record of each attempt and gives every change to the sink (tracking.md section 2). */
internal class Recorder(
    private val options: UpdatesOptions,
    private val events: MutableSharedFlow<UpdateEvent>,
) {
    private val mutex = Mutex()
    private val records = LinkedHashMap<Int, AttemptRecord>()

    /** The latest record of [attemptId], or null. */
    fun get(attemptId: Int): AttemptRecord? = records[attemptId]

    /** Takes [record] as the latest of its attempt without giving it to the sink: the application stored it already. */
    fun put(record: AttemptRecord) {
        records[record.attemptId] = record
    }

    /** Every record, oldest first. */
    fun all(): List<AttemptRecord> = records.values.toList()

    /** Changes the record of [attemptId] (a new one when there is none) and gives the result to the sink. */
    suspend fun update(
        attemptId: Int,
        change: (AttemptRecord) -> AttemptRecord,
    ): AttemptRecord =
        mutex.withLock {
            val next = change(records[attemptId] ?: AttemptRecord(options.deviceId, attemptId))
            records[attemptId] = next
            runCatching { options.sink.record(next) }.onFailure {
                if (it is CancellationException) throw it
                events.tryEmit(UpdateEvent.SinkFailed(attemptId, it))
            }
            next
        }

    /**
     * Takes what a read of the status says of the attempt: its state, reason and offset and the version that runs. The
     * sink hears only a change.
     */
    suspend fun observe(
        attemptId: Int,
        now: AttemptStatus,
        running: Version,
    ) {
        val r = records[attemptId]
        val same =
            r != null && r.state == now.state && r.reason == now.reason && r.offset == now.offset &&
                r.seenVersion == running
        if (same) return
        update(attemptId) {
            it.copy(state = now.state, reason = now.reason, offset = now.offset, seenVersion = running)
        }
    }

    /** Sets the time [name] to now; [first] keeps an earlier value. */
    suspend fun time(
        attemptId: Int,
        name: String,
        first: Boolean = false,
    ): AttemptRecord =
        update(attemptId) { r ->
            if (first && name in r.times) r else r.copy(times = r.times + (name to options.clock.nowMs()))
        }

    /** Adds a Link status that a call got to the last 8 of the record. */
    suspend fun linkError(
        attemptId: Int,
        call: String,
        status: String,
    ): AttemptRecord =
        update(attemptId) { r ->
            r.copy(linkErrors = (r.linkErrors + LinkError(call, status, options.clock.nowMs())).takeLast(LAST_ERRORS))
        }
}

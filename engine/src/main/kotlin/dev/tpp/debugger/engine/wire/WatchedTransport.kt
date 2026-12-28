package dev.tpp.debugger.engine.wire

import dev.tpp.link.DownReason
import dev.tpp.link.Transport
import dev.tpp.link.TransportEvent
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.takeWhile

/** Which way something travelled, seen from the phone. */
enum class Way {
    /** From the device. */
    RECEIVED,

    /** To the device. */
    SENT,
}

/** Is told about everything that passes a [WatchedTransport]. The calls come from the coroutines of the link: be quick. */
interface WireWatcher {
    /** The connection is up; a unit holds [unitSize] bytes. */
    fun up(unitSize: Int)

    /** The connection ended; [reason] is what the transport says about it. */
    fun down(reason: String?)

    /** One unit passed, or was [lost] on purpose. */
    fun unit(
        way: Way,
        bytes: ByteArray,
        lost: Boolean,
    )
}

/**
 * A transport of Link that shows every unit to [watcher] and lets [faults] get in the way. Link and the device cannot
 * tell it from the transport inside it, so it works with Bluetooth, UDP and any other one. [explain] puts the reason of
 * an end into words.
 */
class WatchedTransport(
    private val inner: Transport,
    private val watcher: WireWatcher,
    private val faults: Faults,
    private val explain: (DownReason) -> String = { it.toString() },
) : Transport {
    /** What reaches the one collector: an event of the transport, a cut that starts or ends, or the end. */
    private sealed interface Input {
        class Passed(
            val event: TransportEvent,
        ) : Input

        class Cut(
            val cut: Boolean,
        ) : Input

        data object End : Input
    }

    override val facts: TransportFacts = inner.facts

    override val events: Flow<TransportEvent> =
        flow {
            var unitSize = facts.mtu
            var connected = false // the transport inside
            var told = false // what Link was told
            val passed: Flow<Input> =
                flow {
                    inner.events.collect { emit(Input.Passed(it)) }
                    emit(Input.End)
                }
            merge(passed, faults.cuts.map { Input.Cut(it) }).takeWhile { it !is Input.End }.collect { input ->
                val event = (input as? Input.Passed)?.event
                when (event) {
                    is TransportEvent.Up -> {
                        unitSize = event.unitSize
                        connected = true
                    }
                    is TransportEvent.UnitSize -> unitSize = event.size
                    is TransportEvent.Down -> connected = false
                    is TransportEvent.Received -> receive(event, told)?.let { emit(it) }
                    null -> Unit
                }
                val now = connected && !faults.cut
                if (now != told) {
                    told = now
                    if (now) watcher.up(unitSize) else watcher.down(reasonOf(event))
                    emit(if (now) TransportEvent.Up(unitSize) else TransportEvent.Down((event as? TransportEvent.Down)?.reason))
                } else if (now && event is TransportEvent.UnitSize) {
                    emit(event)
                }
            }
        }

    private fun reasonOf(event: TransportEvent?): String? =
        if (event is TransportEvent.Down) event.reason?.let(explain) else "Cut on purpose"

    private suspend fun receive(
        event: TransportEvent.Received,
        told: Boolean,
    ): TransportEvent? {
        if (!told) return null
        if (faults.delayMs > 0) delay(faults.delayMs)
        val lost = faults.loses()
        watcher.unit(Way.RECEIVED, event.bytes, lost)
        return event.takeUnless { lost }
    }

    override suspend fun send(unit: ByteArray) {
        if (faults.cut) return
        if (faults.delayMs > 0) delay(faults.delayMs)
        val lost = faults.loses()
        watcher.unit(Way.SENT, unit, lost)
        if (lost) return
        inner.send(unit)
        if (carriesMessage(unit) && faults.takeTwice()) {
            watcher.unit(Way.SENT, unit, false)
            inner.send(unit)
        }
    }

    override fun close(): Unit = inner.close()

    /** Whether [unit] is a data packet of an application channel (specification of Link, 3.1 and 3.2). */
    private fun carriesMessage(unit: ByteArray): Boolean =
        unit.size > 1 && unit[0].toInt() shr TYPE_SHIFT and TYPE_MASK == TYPE_DATA && unit[1].toInt() and CHANNEL_BITS != 0

    private companion object {
        const val TYPE_SHIFT = 4
        const val TYPE_MASK = 3
        const val TYPE_DATA = 1
        const val CHANNEL_BITS = 0xF0
    }
}

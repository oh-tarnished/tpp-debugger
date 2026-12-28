package dev.tpp.link.core.engine.call

import dev.tpp.link.core.engine.TimerKind
import dev.tpp.link.core.engine.Timers
import dev.tpp.link.core.engine.channel.OneShotTimer
import dev.tpp.link.core.engine.channel.TxMessage

/** Where a call is at the callee (spec 14.5). */
internal enum class ServedState { RESERVED, HANDLING, REPLYING }

/** One entry of the table of served calls: free when [state] is null. Its timer is the callee deadline. */
internal class ServedEntry(
    onDeadline: (ServedEntry) -> Unit,
) {
    var state: ServedState? = null
    var callId = 0

    /** The channel of the REQUEST; the REPLY travels on it. */
    var channel = 0

    /** The REPLY while it is in flight. */
    var reply: TxMessage? = null
    val timer = OneShotTimer(TimerKind.CALL_DEADLINE) { onDeadline(this) }

    /** The counters of the streams of the call (spec 7.7). */
    val stream = StreamState()

    /** True while the entry holds a call. */
    val used: Boolean get() = state != null

    /** Frees the entry and stops its deadline. */
    fun free() {
        state = null
        reply = null
        stream.reset()
        timer.stop()
    }
}

/** The table of served calls (spec 7.4, 13): a fixed number of entries. */
internal class ServedTable(
    size: Int,
    timers: Timers,
    onDeadline: (ServedEntry) -> Unit,
) {
    private val entries = List(size) { ServedEntry(onDeadline).also { timers.add(it.timer) } }

    /** The entry of [callId], or null. */
    fun find(callId: Int): ServedEntry? = entries.firstOrNull { it.used && it.callId == callId }

    /** The entry whose REPLY is [message], or null. */
    fun byReply(message: TxMessage): ServedEntry? = entries.firstOrNull { it.used && it.reply === message }

    /** The entry whose RITEM or GRANT is [message], or null. */
    fun byOut(message: TxMessage): ServedEntry? = entries.firstOrNull { it.used && it.stream.out === message }

    /** The entry that is being handled and holds [callId], or null. */
    fun handling(callId: Int): ServedEntry? = find(callId)?.takeIf { it.state == ServedState.HANDLING }

    /** The entries that hold a call. */
    fun inUse(): List<ServedEntry> = entries.filter { it.used }

    /** A free entry, or null when the table is full. */
    fun free(): ServedEntry? = entries.firstOrNull { !it.used }

    /** A new session: every entry is free. */
    fun reset() = entries.forEach { it.free() }
}

package dev.tpp.link.core.engine.call

import dev.tpp.link.core.engine.TimerKind
import dev.tpp.link.core.engine.Timers
import dev.tpp.link.core.engine.channel.OneShotTimer
import dev.tpp.link.core.engine.channel.TxMessage

private const val MAX_CALL_ID = 65535
private const val DEFAULT_CALLS = 4

/** The size of each of the two call tables (api.md 2: 0 = default 4). */
internal fun callTableSize(maxCalls: Int): Int = if (maxCalls == 0) DEFAULT_CALLS else maxCalls

/** Where a call is at the caller (spec 14.4); REPLIED and CANCELLING are not visible to the application. */
internal enum class CallState { ISSUED, WAITING, REPLIED, CANCELLING }

/** One entry of the table of issued calls: free when [state] is null. Its timer is the call's deadline (spec 7.4). */
internal class IssuedEntry(
    onDeadline: (IssuedEntry) -> Unit,
) {
    var state: CallState? = null
    var callId = 0
    var channel = 0

    /** The REQUEST while its owner may still hear of it, and the CANCEL once it was made. */
    var request: TxMessage? = null
    var cancel: TxMessage? = null

    /** The absolute time of the deadline: the REQUEST carries what is left of it when its first packet is taken. */
    var deadlineAt = 0L
    val timer = OneShotTimer(TimerKind.CALL_DEADLINE) { onDeadline(this) }

    /** The counters of the streams of the call (spec 7.7). */
    val stream = StreamState()

    /** True while the entry holds a call. */
    val used: Boolean get() = state != null

    /** True while the call is open for the application: Issued or Waiting (spec 14.4). */
    val isOpen: Boolean get() = state == CallState.ISSUED || state == CallState.WAITING

    /** Frees the entry and stops its deadline. */
    fun free() {
        state = null
        request = null
        cancel = null
        stream.reset()
        timer.stop()
    }
}

/** The table of issued calls (spec 7.4, 13): a fixed number of entries and the u16 counter of call ids. */
internal class IssuedTable(
    size: Int,
    timers: Timers,
    onDeadline: (IssuedEntry) -> Unit,
) {
    private val entries = List(size) { IssuedEntry(onDeadline).also { timers.add(it.timer) } }
    private var counter = 1

    /** The entry of [callId], or null. */
    fun find(callId: Int): IssuedEntry? = entries.firstOrNull { it.used && it.callId == callId }

    /** The entry of [callId] when the call is open (Issued or Waiting: the application sees it), or null. */
    fun openCall(callId: Int): IssuedEntry? = find(callId)?.takeIf { it.isOpen }

    /** The entry whose REQUEST is [message], or null. */
    fun byRequest(message: TxMessage): IssuedEntry? = entries.firstOrNull { it.used && it.request === message }

    /** The entry whose ITEM, END or RGRANT is [message], or null. */
    fun byOut(message: TxMessage): IssuedEntry? = entries.firstOrNull { it.used && it.stream.out === message }

    /** The entry whose CANCEL is [message], or null. */
    fun byCancel(message: TxMessage): IssuedEntry? = entries.firstOrNull { it.used && it.cancel === message }

    /** A free entry, or null when the table is full. */
    fun free(): IssuedEntry? = entries.firstOrNull { !it.used }

    /** The entries that hold a call. */
    fun inUse(): List<IssuedEntry> = entries.filter { it.used }

    /** The next call id: it counts up from 1, skips 0 and the ids of entries still in use (spec 7.4, Q36). */
    fun nextId(): Int {
        var id = counter
        while (find(id) != null) id = following(id)
        counter = following(id)
        return id
    }

    /** A new session: every entry is free and the counter starts at 1 again. */
    fun reset() {
        entries.forEach { it.free() }
        counter = 1
    }

    private fun following(id: Int): Int = if (id >= MAX_CALL_ID) 1 else id + 1
}

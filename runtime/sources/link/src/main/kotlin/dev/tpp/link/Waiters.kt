package dev.tpp.link

import dev.tpp.link.core.LinkStatus

/**
 * The sends that wait, in the order in which they came (first come, first served), grouped in lanes: one lane per
 * channel and one for the pings (Q233). A send never passes an earlier one of its lane, whatever that one waits for
 * (a slot, a free acknowledgement, the event OPEN); the sends of the other lanes are not held up by it. Two exceptions.
 * A reply passes a call that waits (Q235), because that call may wait for a call entry, which only a reply of the peer
 * frees, and the peer's reply may wait behind a call of the peer in the same way: two links would wait for each other.
 * A send that waits for stream credit (spec 7.7, "Queued sends and credit") holds only the later sends of its own call,
 * its ITEMs and END or its RITEMs and REPLY, not the channel: only a grant frees it, and a grant of the peer may wait
 * for a send of another call of this channel. Owner only.
 */
internal class Waiters {
    private val queue = ArrayList<Operation>()

    /** Adds [op] at the end of its lane. */
    fun add(op: Operation) {
        queue.add(op)
    }

    /** Removes [op]; true when it was queued. The ones behind it in its lane move up. */
    fun remove(op: Operation): Boolean = queue.remove(op)

    /** True when a send of [lane] is queued. */
    fun waiting(lane: Int): Boolean = queue.any { it.lane == lane }

    /**
     * Offers the ops to [attempt] in order; an op for which it returns true leaves the queue. As soon as one op of a
     * lane stays (it was refused for now, or it waits for OPEN) the later ones of that lane are not offered: they wait
     * too, with their call deadlines running. A call that stays holds every later send but the replies. An op that
     * stays for want of stream credit ([Operation.noCredit]) holds the later ops of its own call only.
     */
    fun drain(attempt: (Operation) -> Boolean) {
        if (queue.isEmpty()) return
        val holds = Holds()
        val iterator = queue.iterator()
        while (iterator.hasNext()) {
            val op = iterator.next()
            when {
                holds.blocks(op) -> op.blocked = true
                op.parked -> holds.lane(op)
                attempt(op) -> iterator.remove()
                else -> holds.stays(op)
            }
        }
    }

    /** Removes the ops for which [ended] says true (it is called once for each, in order); true when any went. */
    fun removeIf(ended: (Operation) -> Boolean): Boolean = queue.removeAll(ended)

    /** The event OPEN: the parked ops try again. True when there was one. */
    fun unpark(): Boolean {
        val parked = queue.filter { it.parked }
        parked.forEach { it.parked = false }
        return parked.isNotEmpty()
    }

    /** The earliest call deadline of a queued op, or Long.MAX_VALUE. */
    fun nextExpiry(): Long = queue.minOfOrNull { it.expiresAt } ?: Long.MAX_VALUE

    /** Removes and returns every queued op and leaves the queue empty. */
    fun clear(): List<Operation> = queue.toList().also { queue.clear() }
}

/** What the ops that stayed hold back during one drain: whole lanes, lanes but for replies, calls without credit. */
private class Holds {
    private val lanes = HashSet<Int>()
    private val byCall = HashSet<Int>()
    private val noCredit = HashSet<StreamCall>()

    /** True when an op that stayed holds [op]: its lane, its lane when it is no reply, or its call without credit. */
    fun blocks(op: Operation): Boolean {
        val call = op.streamCall
        return op.lane in lanes || (op.kind != OpKind.REPLY && op.lane in byCall) || (call != null && call in noCredit)
    }

    /** [op] waits for the event OPEN: it holds its whole lane. */
    fun lane(op: Operation) {
        lanes.add(op.lane)
    }

    /** [op] was refused for now: a call holds its lane but for replies, an op without credit holds its call only. */
    fun stays(op: Operation) {
        val call = op.streamCall
        when {
            op.noCredit && call != null -> noCredit.add(call)
            op.kind == OpKind.CALL -> byCall.add(op.lane)
            else -> lanes.add(op.lane)
        }
    }
}

/** The result of a call whose time ran out in the queue. */
internal fun deadlineExceeded(): CallFailed = CallFailed(LinkStatus.DEADLINE_EXCEEDED)

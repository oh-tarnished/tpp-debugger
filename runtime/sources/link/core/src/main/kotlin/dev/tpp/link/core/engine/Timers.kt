package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCore

/** The timers of spec 6.5 in the order of its table: the order of due timers with the same deadline (spec 1). */
internal enum class TimerKind {
    /** The HELLO repeat (spec 8.2). */
    HELLO_REPEAT,

    /** The retransmission timer of a message in flight (spec 6.4). */
    ACK_TIMEOUT,

    /** The resend after BUSY (spec 6.6). */
    BUSY_RESEND,

    /** The reassembly timeout of a slot (spec 6.2). */
    REASSEMBLY,

    /** The setup timeout (spec 8.6). */
    SETUP_TIMEOUT,

    /** The deadline of a call (spec 7.4). */
    CALL_DEADLINE,
}

/**
 * One timer. [deadline] is an absolute time, [LinkCore.NO_DEADLINE] when the timer does not run. [fire] is called once
 * when the deadline is at or before now; it MUST stop the timer or move its deadline (Timers checks this).
 */
internal interface TimerOwner {
    /** Which row of the table of spec 6.5 this timer is. */
    val kind: TimerKind

    /** When the timer fires, or [LinkCore.NO_DEADLINE]. */
    val deadline: Long

    /** The deadline passed: do the work of the timer. [nowMs] is the time of the entry point that runs it. */
    fun fire(nowMs: Long)
}

/** Runs the due timers of every layer in the order of spec 1: by deadline, ties in the order of [TimerKind]. */
internal class Timers {
    private val owners = ArrayList<TimerOwner>()

    /** Registers a timer; the layers do it once, when they are built. */
    fun add(owner: TimerOwner) {
        owners.add(owner)
    }

    /**
     * Runs every timer whose deadline is at or before [nowMs], earliest first. The next one is looked for after each
     * run, so a timer whose owner an earlier one cleared does not run. A timer that neither stopped nor moved its
     * deadline would run for ever: it is left alone for the rest of the call (it runs again in the next one).
     */
    fun runDue(nowMs: Long) {
        val stuck = ArrayList<TimerOwner>()
        var next = nextDue(nowMs, stuck)
        while (next != null) {
            val before = next.deadline
            next.fire(nowMs)
            if (next.deadline == before) stuck.add(next) // Q143: a bug of its owner: no more runs in this call
            next = nextDue(nowMs, stuck)
        }
    }

    /** The earliest deadline of any timer, or [LinkCore.NO_DEADLINE]. */
    fun nextDeadline(): Long = owners.minOfOrNull { it.deadline } ?: LinkCore.NO_DEADLINE

    private fun nextDue(
        nowMs: Long,
        skip: List<TimerOwner>,
    ): TimerOwner? {
        var best: TimerOwner? = null
        for (owner in owners) {
            val due = owner.deadline != LinkCore.NO_DEADLINE && owner.deadline <= nowMs && owner !in skip
            if (due && (best == null || comesBefore(owner, best))) best = owner
        }
        return best
    }

    private fun comesBefore(
        a: TimerOwner,
        b: TimerOwner,
    ): Boolean = a.deadline < b.deadline || (a.deadline == b.deadline && a.kind.ordinal < b.kind.ordinal)
}

/** Time arithmetic on the Long clock (spec 13: a stored time long past counts as long past, never as the future). */
internal object Times {
    /** "No such time yet": the time of an event that has not happened. */
    const val NEVER: Long = -1

    /**
     * [a] + [b], at most [Long.MAX_VALUE] - 1 (Q142): a running timer never has the deadline NO_DEADLINE. A deadline
     * that would pass [Long.MAX_VALUE] - 1 is cut to it, so that it still fires and nothing wraps; the cut is the
     * defined behaviour (api.md 5.2), not an unsupported range.
     */
    fun plus(
        a: Long,
        b: Long,
    ): Long = if (a > Long.MAX_VALUE - 1 - b) Long.MAX_VALUE - 1 else a + b

    /** True when [span] ms or more passed from [since] to [nowMs], or when [since] is [NEVER]. */
    fun elapsed(
        since: Long,
        nowMs: Long,
        span: Long,
    ): Boolean = since == NEVER || nowMs - since >= span
}

package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCore

/** setup_timeout (spec 8.6): from ESTABLISHED until OPEN; stopped by OPEN or by a refused SETUP. */
internal class SetupTimer(
    private val timeoutMs: Long,
    private val onTimeout: () -> Unit,
) : TimerOwner {
    override val kind: TimerKind = TimerKind.SETUP_TIMEOUT

    override var deadline: Long = LinkCore.NO_DEADLINE
        private set

    /** Starts the timer at [nowMs]. */
    fun start(nowMs: Long) {
        deadline = Times.plus(nowMs, timeoutMs)
    }

    /** Stops the timer. */
    fun stop() {
        deadline = LinkCore.NO_DEADLINE
    }

    override fun fire(nowMs: Long) {
        stop()
        onTimeout()
    }
}

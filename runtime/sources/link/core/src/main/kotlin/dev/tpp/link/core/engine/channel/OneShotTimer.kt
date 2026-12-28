package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkCore
import dev.tpp.link.core.engine.TimerKind
import dev.tpp.link.core.engine.TimerOwner
import dev.tpp.link.core.engine.Times

/** A timer that runs [onFire] once, [delay] ms after [start]; [fire] stops it first, [onFire] may start it again. */
internal class OneShotTimer(
    override val kind: TimerKind,
    private val onFire: (Long) -> Unit,
) : TimerOwner {
    override var deadline: Long = LinkCore.NO_DEADLINE
        private set

    /** True while the timer runs. */
    val running: Boolean get() = deadline != LinkCore.NO_DEADLINE

    /** Starts the timer at [nowMs]: it fires [delayMs] later. */
    fun start(
        nowMs: Long,
        delayMs: Long,
    ) {
        deadline = Times.plus(nowMs, delayMs)
    }

    /** Stops the timer. */
    fun stop() {
        deadline = LinkCore.NO_DEADLINE
    }

    override fun fire(nowMs: Long) {
        stop()
        onFire(nowMs)
    }
}

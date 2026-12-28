package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkResult

/**
 * The common start of every entry point (api.md 4, rule 5; spec 1): the time is clamped (Q21: a time earlier than one
 * already given is taken as that one, so time never goes back inside the core), and the due timers run. When the work
 * is done and no callback encloses it, the first exception that a listener threw is thrown (api.md 5.2).
 */
internal class Entries(
    private val services: Services,
) {
    private var lastNow = 0L

    /**
     * An entry point of the transport side or of the session: BAD_STATE inside a callback (Q20); else the due timers
     * run, then the arguments are checked and the work is done. [work] gets the time of the entry.
     */
    fun transport(
        nowMs: Long,
        work: (Long) -> LinkResult,
    ): LinkResult =
        if (services.reporter.inCallback) {
            LinkResult.BAD_STATE
        } else {
            val now = clamp(nowMs)
            services.timers.runDue(now)
            val result = work(now)
            services.reporter.rethrow()
            result
        }

    /** An entry point that a callback may call (publish, call, cancel, reply, ping): no timer runs in a callback. */
    fun <T> application(
        nowMs: Long,
        work: (Long) -> T,
    ): T {
        val now = clamp(nowMs)
        val outer = !services.reporter.inCallback
        if (outer) services.timers.runDue(now)
        val result = work(now)
        if (outer) services.reporter.rethrow()
        return result
    }

    private fun clamp(nowMs: Long): Long {
        lastNow = maxOf(lastNow, nowMs)
        return lastNow
    }
}

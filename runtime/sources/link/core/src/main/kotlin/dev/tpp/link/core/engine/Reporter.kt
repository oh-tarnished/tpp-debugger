package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkEvent
import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkListener
import dev.tpp.link.core.LinkResult

/**
 * The only way into the listener. It knows whether a callback is running, because inside one only publish, call,
 * cancel, reply and ping are allowed (api.md 4, rule 5): every other entry point answers BAD_STATE.
 *
 * Every call into the listener is contained (api.md 5.2: a listener must not throw): an exception is kept, the
 * core goes on as if the listener had returned (a handler counts as a result outside the list, [HANDLER_FAILED]), and
 * the entry point that is running throws the first one when it is complete ([rethrow]); later ones are attached to
 * it as suppressed.
 */
internal class Reporter(
    private val listener: LinkListener,
) {
    private var depth = 0
    private var thrown: Throwable? = null
    private var held: ArrayList<(LinkListener) -> Unit>? = null

    /** True while a callback of the listener runs. */
    val inCallback: Boolean get() = depth > 0

    /** Reports a session or flow event. */
    fun event(
        code: LinkEventCode,
        arg: Int = 0,
        arg2: Int = 0,
    ) {
        callback { it.onEvent(LinkEvent(code, arg, arg2)) }
    }

    /**
     * Runs [block] with the listener as a callback ([inCallback] is true meanwhile); inside [holding] it is kept and
     * runs when that ends. An exception of the listener is kept for [rethrow].
     */
    fun callback(block: (LinkListener) -> Unit) {
        val queue = held
        if (queue != null) queue.add(block) else contained(Unit, block)
    }

    /**
     * Runs [block], a call of onMessage or onRequest, and returns its result; an exception is a result outside the
     * list ([HANDLER_FAILED], answered MALFORMED and counted as HANDLER_BAD_RESULT).
     */
    fun handler(block: (LinkListener) -> LinkResult): LinkResult = contained(HANDLER_FAILED, block)

    /**
     * Runs [work] and reports the callbacks that it asked for only afterwards, in order: the session loss clears every
     * table first and then tells the application (spec 8.7).
     */
    fun holding(work: () -> Unit) {
        val queue = ArrayList<(LinkListener) -> Unit>()
        held = queue
        try {
            work()
        } finally {
            held = null
        }
        queue.forEach { contained(Unit, it) }
    }

    /** At the end of an entry point that no callback encloses: throws the first exception of the listener, if any. */
    fun rethrow() { // Q141
        val first = thrown
        if (first != null && depth == 0) {
            thrown = null
            throw first
        }
    }

    @Suppress("TooGenericExceptionCaught") // Q144: the listener is foreign code, whatever it throws is contained
    private fun <T> contained(
        fallback: T,
        block: (LinkListener) -> T,
    ): T {
        depth++
        try {
            return block(listener)
        } catch (e: Throwable) {
            note(e)
            return fallback
        } finally {
            depth--
        }
    }

    private fun note(failure: Throwable) {
        val first = thrown
        when {
            first == null -> thrown = failure
            first !== failure -> first.addSuppressed(failure)
        }
    }

    private companion object {
        /** What a throwing onMessage or onRequest stands for: a result outside the list of the handler results. */
        val HANDLER_FAILED = LinkResult.BAD_STATE
    }
}

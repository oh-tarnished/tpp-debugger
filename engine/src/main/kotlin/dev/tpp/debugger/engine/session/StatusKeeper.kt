package dev.tpp.debugger.engine.session

import dev.tpp.debugger.engine.log.Tracker
import dev.tpp.link.LinkState
import dev.tpp.link.core.LinkEvent
import dev.tpp.link.core.LinkEventCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Turns the states of the link into the [Status] that a person reads. Its calls may come from any thread. */
internal class StatusKeeper(
    private val tracker: Tracker,
    private val names: Int,
    private val isProtected: Boolean,
    private val clock: () -> Long,
) {
    private val now = MutableStateFlow<Status>(Status.Connecting(0, lostBefore = false))

    /** Why the two sides could not protect the link. It stays while Link tries again, because no try helps by itself. */
    private var refusal: String? = null

    /** The status now. */
    val status: StateFlow<Status> = now

    /** The session stops with [last]. */
    @Synchronized
    fun end(last: Status) {
        now.value = last
    }

    /** The link is in [state] now. */
    @Synchronized
    fun changed(state: LinkState) {
        when (state) {
            is LinkState.Open -> {
                val same = state.schemasEqual && state.namesAgreed == names
                refusal = null
                val how = if (isProtected) "open and protected" else "open"
                tracker.opened(if (same) "The session is $how" else "The session is $how, but the contracts differ")
                now.value = Status.Open(clock(), same)
            }
            LinkState.Incompatible -> now.value = Status.Refused("The device speaks another version of Link")
            is LinkState.Established -> established(state)
            LinkState.Closed, LinkState.Connecting -> now.value = waiting()
        }
    }

    private fun established(state: LinkState.Established) {
        val refused = state.refused
        when {
            !isProtected && tracker.deviceProtects -> refuse(KEY_WANTED)
            refused != null && refusal == null -> now.value = Status.Refused("The device refused the session: ${refused.name}")
            else -> now.value = waiting()
        }
    }

    /** The two sides cannot protect the link, because of [why]. */
    @Synchronized
    fun refuse(why: String) {
        if (now.value is Status.Ended || now.value is Status.Failed) return
        if (refusal != why) tracker.note("Protection", why, bad = true)
        refusal = why
        now.value = Status.Refused(why, aboutKey = true)
    }

    private fun waiting(): Status {
        val before = now.value
        val why = refusal
        return when {
            before is Status.Ended || before is Status.Failed -> before
            why != null -> Status.Refused(why, aboutKey = true)
            before is Status.Connecting -> before
            else -> {
                if (before is Status.Open) tracker.note("Session", "The session was lost", bad = !tracker.onPurpose)
                Status.Connecting(clock(), lostBefore = true)
            }
        }
    }
}

/** Why the link cannot be protected, when [event] says so; [id] is the number of the key of this phone. */
internal fun refusalIn(
    event: LinkEvent,
    id: Int,
): String? =
    when (event.code) {
        LinkEventCode.SECURITY_REFUSED -> refusedKey(event.arg, id)
        LinkEventCode.SECURITY_DIFFERS -> NO_PROTECTION
        else -> null
    }

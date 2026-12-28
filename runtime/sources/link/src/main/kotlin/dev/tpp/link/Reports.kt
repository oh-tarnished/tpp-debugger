package dev.tpp.link

import dev.tpp.link.core.AckStatus
import dev.tpp.link.core.LinkEvent
import dev.tpp.link.core.LinkEventCode

/**
 * What the callbacks of the core leave for the owner. A callback runs inside an entry point of the core and must not
 * call it again, so it only records; the owner acts after the entry point returned. Owner only.
 */
internal class Reports {
    private val events = ArrayList<LinkEvent>()

    private var canSend = false
    private var lost = false
    private var opened = false

    /** INCOMPATIBLE_VERSION was reported in this state HELLO. */
    var incompatible: Boolean = false

    /** The final status of a refused SETUP, while the state is ESTABLISHED. */
    var refused: AckStatus? = null

    /** Keeps [event] for the output and sets the flags that the owner reads. */
    fun record(event: LinkEvent) {
        events.add(event)
        when (event.code) {
            LinkEventCode.CAN_SEND -> canSend = true
            LinkEventCode.SESSION_LOST -> lost = true
            LinkEventCode.OPEN -> opened = true
            LinkEventCode.INCOMPATIBLE_VERSION -> incompatible = true
            LinkEventCode.ESTABLISHED_NOT_OPEN -> refused = AckStatus.fromCode(event.arg)
            else -> Unit
        }
    }

    /** True (once) after CAN_SEND was reported: a queued send may be accepted now. */
    fun takeCanSend(): Boolean = canSend.also { canSend = false }

    /** True (once) after SESSION_LOST was reported: queued sends can no longer be accepted. */
    fun takeLost(): Boolean = lost.also { lost = false }

    /** True (once) after the event OPEN was reported: replies kept as NOT_OPEN can be sent. */
    fun takeOpened(): Boolean = opened.also { opened = false }

    /** True when the owner has something to do about a report. */
    fun hasWork(): Boolean = canSend || lost || opened

    /** Returns the events recorded since the last call, oldest first. */
    fun takeEvents(): List<LinkEvent> = events.toList().also { events.clear() }
}

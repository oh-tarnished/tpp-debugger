package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.platform.AndroidClock
import dev.tpp.link.LinkClock

/** The clock of a Link on Android: [AndroidClock] (SystemClock.elapsedRealtime), monotonic, in milliseconds. */
public object AndroidLinkClock : LinkClock {
    override fun nowMs(): Long = AndroidClock.nowMs()
}

package dev.tpp.android.bluetooth.platform

import android.os.SystemClock
import dev.tpp.android.bluetooth.gatt.GattClock

/** The clock of the GATT client on Android: [SystemClock.elapsedRealtime], monotonic, in ms, also in sleep. */
public object AndroidClock : GattClock {
    override fun nowMs(): Long = SystemClock.elapsedRealtime()
}

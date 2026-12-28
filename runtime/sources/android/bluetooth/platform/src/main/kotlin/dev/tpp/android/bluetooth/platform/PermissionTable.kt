package dev.tpp.android.bluetooth.platform

/** The two permissions of the binding. */
internal enum class Need {
    /** Scanning for a peripheral. */
    SCAN,

    /** Connecting to it, and every call on its connection. */
    CONNECT,
}

/**
 * The Android permission that [Need] means at an API level. From API 31 the Bluetooth permissions are runtime
 * permissions of their own (BLUETOOTH_SCAN, BLUETOOTH_CONNECT); before, a scan needed the location (fine from API 29,
 * coarse before) and a connection the install-time BLUETOOTH. The module's minSdk is 33, so the rows below 31 are
 * the table of the platform, not something that this module runs.
 */
internal object PermissionTable {
    /** The first API level with the Bluetooth permissions of their own. */
    const val NEARBY_DEVICES: Int = 31

    /** The first API level where a scan needs ACCESS_FINE_LOCATION (before it ACCESS_COARSE_LOCATION). */
    const val FINE_LOCATION: Int = 29

    /** The name of the permission for [need] at [apiLevel]. */
    fun nameOf(
        need: Need,
        apiLevel: Int,
    ): String =
        when {
            need == Need.SCAN && apiLevel >= NEARBY_DEVICES -> "android.permission.BLUETOOTH_SCAN"
            need == Need.CONNECT && apiLevel >= NEARBY_DEVICES -> "android.permission.BLUETOOTH_CONNECT"
            need == Need.SCAN && apiLevel >= FINE_LOCATION -> "android.permission.ACCESS_FINE_LOCATION"
            need == Need.SCAN -> "android.permission.ACCESS_COARSE_LOCATION"
            else -> "android.permission.BLUETOOTH"
        }
}

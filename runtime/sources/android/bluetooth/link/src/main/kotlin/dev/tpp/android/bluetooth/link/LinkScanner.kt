package dev.tpp.android.bluetooth.link

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanSettings
import android.content.Context
import dev.tpp.android.bluetooth.platform.GattScanner
import kotlinx.coroutines.flow.Flow

/**
 * A small scanner for peripherals that advertise the service of Link (spec 4.6): [GattScanner] with the UUID of Link.
 * The spec does not say that the service is in the advertisement (Q201); Android's filter also matches the scan
 * response.
 */
public object LinkScanner {
    /**
     * The peripherals that advertise the service of Link, each device once per collection, as they are found. See
     * [GattScanner.scan] for when the flow starts, stops and fails.
     */
    public fun scan(
        context: Context,
        settings: ScanSettings = GattScanner.lowLatency(),
    ): Flow<BluetoothDevice> = GattScanner.scan(context, LinkProfile.SERVICE, settings)
}

package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattProfile

/** The UUIDs of the BLE GATT binding of Link (spec 4.6). */
public object LinkProfile {
    /** The service of Link. */
    public const val SERVICE: String = "E4112112-D52A-4AB3-9147-E635778DED59"

    /** The characteristic "to device": the central writes one packet per write, without response. */
    public const val TO_DEVICE: String = "F3925508-CCE0-4D66-94C5-053AB5B0AA8B"

    /** The characteristic "from device": the peripheral sends one packet per notification. */
    public const val FROM_DEVICE: String = "491670C2-B484-46EC-A10E-B152F4391578"

    /** The profile that a [dev.tpp.android.bluetooth.gatt.GattClient] needs to speak Link. */
    public val PROFILE: GattProfile = GattProfile(SERVICE, TO_DEVICE, FROM_DEVICE)
}

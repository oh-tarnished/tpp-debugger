package dev.tpp.android.bluetooth.platform

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.tpp.android.bluetooth.gatt.Permissions

/**
 * What the user has granted, read from the system each time it is asked (the user may change it at any moment):
 * BLUETOOTH_SCAN and BLUETOOTH_CONNECT, runtime permissions since API 31. These are the checks only; the request
 * (the dialog) belongs to the application, which owns an Activity.
 *
 * @param context any context of the application
 * @param apiLevel the API level that picks the permission names (the table is [PermissionTable]); the device's own
 */
public class AndroidPermissions(
    context: Context,
    private val apiLevel: Int = Build.VERSION.SDK_INT,
) : Permissions {
    private val context: Context = context.applicationContext

    override val scan: Boolean get() = granted(Need.SCAN)

    override val connect: Boolean get() = granted(Need.CONNECT)

    private fun granted(need: Need): Boolean =
        context.checkSelfPermission(PermissionTable.nameOf(need, apiLevel)) == PackageManager.PERMISSION_GRANTED
}

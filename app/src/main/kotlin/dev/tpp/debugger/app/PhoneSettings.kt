package dev.tpp.debugger.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** The permissions of the Bluetooth driver. */
val BLUETOOTH_PERMISSIONS: List<String> = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

/** Android 17 asks before an app may talk to addresses in the same network; older versions do not. */
val NETWORK_PERMISSIONS: List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) listOf(Manifest.permission.ACCESS_LOCAL_NETWORK) else emptyList()

/** Whether the person allowed all of [permissions]. */
fun Context.allows(permissions: List<String>): Boolean = permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Opens the Bluetooth settings of the phone. */
fun Context.openBluetoothSettings(): Unit = startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

/** Opens the settings of this app, where a refused permission can be allowed. */
fun Context.openAppSettings(): Unit =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

/** Puts [text] on the clipboard. */
fun Context.copy(text: String): Unit = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Protobuf Debugger", text))

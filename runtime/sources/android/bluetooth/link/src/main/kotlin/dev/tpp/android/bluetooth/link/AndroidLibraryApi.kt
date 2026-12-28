package dev.tpp.android.bluetooth.link

/**
 * Marks what only the Android library of this member and its tests call: [Bluetooth.connect] with a client that the
 * caller built, which the extension `Bluetooth.connect(context, device, ...)` needs and an application does not. An
 * application has two entries: `Bluetooth.connect(context, device, ...)`, which dials and owns, and [Bluetooth.use],
 * which borrows. A call of what is marked without `@OptIn(AndroidLibraryApi::class)` does not compile.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message =
        "Only the Android library of this member and its tests call this: " +
            "use Bluetooth.connect(context, device, ...) or Bluetooth.use(client, ...).",
)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
public annotation class AndroidLibraryApi

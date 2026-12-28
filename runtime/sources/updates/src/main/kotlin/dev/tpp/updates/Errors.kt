package dev.tpp.updates

/** A failure of the host that is not an answer of the device. */
public sealed class UpdatesException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * The device answered a call with a status that means the request could not be processed (service.md section 3).
 *
 * @property call the name of the call
 * @property status the name of the Link status
 */
public class UpdateCallFailed(
    public val call: String,
    public val status: String,
) : UpdatesException("$call failed with $status")

/** The device did not answer, or did not come back, within the limits of the options. */
public class DeviceUnreachable(
    message: String,
    cause: Throwable? = null,
) : UpdatesException(message, cause)

/** The device has no table of this service: it cannot be updated by Link (service.md section 3, UNIMPLEMENTED). */
public class DeviceCannotUpdate : UpdatesException("the device does not serve the updates service")

/** The image is not the one the manifest describes: its size or its SHA-256 differs. The release is never offered. */
public class ImageMismatch(
    message: String,
) : UpdatesException(message)

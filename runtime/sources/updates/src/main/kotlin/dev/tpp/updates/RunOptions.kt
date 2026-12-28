package dev.tpp.updates

/** Where [UpdatesHost.run] stops, for a caller that leaves the rest to someone else. */
public enum class RunEnd {
    /** The whole course: the end of the attempt (confirmed, rolled back or failed). */
    END,

    /** The image is READY: the host does not apply it. */
    READY,

    /** The new image runs in its trial: the host neither confirms nor reverts and leaves the trial to the caller. */
    TRIAL,

    /** The host reverts the trial (RevertUpdate), so that the attempt ends ROLLED_BACK. */
    REVERT,
}

/**
 * What one run does besides the course itself.
 *
 * @property autoConfirm true: the host confirms the trial when the device lets it; false: it waits for the device to
 * confirm by itself
 * @property until where the run stops
 * @property preferredChunk the hint of the offer: 0, or 16 to 240 and a multiple of 16
 * @property hostChecks false: the offer goes out without the host's own checks of the manifest (the signature
 * included), so that the device decides and its reason is seen; the image is still checked against the manifest
 */
public class RunOptions(
    public val autoConfirm: Boolean = true,
    public val until: RunEnd = RunEnd.END,
    public val preferredChunk: Int = 0,
    public val hostChecks: Boolean = true,
)

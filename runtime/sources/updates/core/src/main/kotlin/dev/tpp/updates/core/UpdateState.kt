package dev.tpp.updates.core

/**
 * The state of an attempt on the device (messages.md section 2, states.md section 1).
 *
 * @property number the value on the wire
 */
public enum class UpdateState(
    public val number: Int,
) {
    /** Never sent. */
    UNSPECIFIED(number = 0),

    /** No active attempt. */
    IDLE(number = 1),

    /** An offer was accepted; no byte received. */
    OFFERED(number = 2),

    /** Receiving the image. */
    DOWNLOADING(number = 3),

    /** All bytes are in the slot; the digest is being checked. */
    VERIFYING(number = 4),

    /** Verified; waiting for apply. */
    READY(number = 5),

    /** The device is marking the slot for one trial boot and restarting. */
    SWITCHING(number = 6),

    /** The new image runs once and is not yet confirmed. */
    TRIAL(number = 7),

    /** Ended well: the new image is permanent. */
    CONFIRMED(number = 8),

    /** Ended: the old image runs again. */
    ROLLED_BACK(number = 9),

    /** Ended before the switch, or the switch did not happen. */
    FAILED(number = 10),

    /** A number that this version does not know; it is read as it is and never written. */
    UNRECOGNISED(number = -1),
    ;

    /** The numbers of UpdateState. */
    public companion object {
        /** The value of [number], or [UNRECOGNISED] when this version has none. */
        public fun of(number: Int): UpdateState = entries.firstOrNull { it.number == number } ?: UNRECOGNISED
    }
}

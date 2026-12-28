package dev.tpp.updates.core

/**
 * Why an offer was refused, an attempt failed or a trial rolled back (messages.md section 2).
 *
 * @property number the value on the wire
 */
public enum class UpdateReason(
    public val number: Int,
) {
    /** No reason. */
    UNSPECIFIED(number = 0),

    /** The application's precheck says not now. */
    BUSY(number = 1),

    /** The application's precheck says the battery is too low. */
    BATTERY_LOW(number = 2),

    /** Another attempt has not ended. */
    ATTEMPT_ACTIVE(number = 3),

    /** The running image is not confirmed. */
    TRIAL_PENDING(number = 4),

    /** Five attempts failed since the last restart. */
    TOO_MANY_FAILURES(number = 5),

    /** Length, magic, layout, a flag bit, or size zero. */
    BAD_MANIFEST(number = 6),

    /** The signature does not verify. */
    BAD_SIGNATURE(number = 7),

    /** The application has no key for the key id. */
    UNKNOWN_KEY(number = 8),

    /** product_id differs. */
    WRONG_PRODUCT(number = 9),

    /** hw_mask lacks this board's hardware revision. */
    WRONG_HARDWARE(number = 10),

    /** audience is not zero and not this device's. */
    WRONG_AUDIENCE(number = 11),

    /** target is not 0. */
    UNSUPPORTED_TARGET(number = 12),

    /** The image exceeds the slot. */
    TOO_LARGE(number = 13),

    /** The version is lower than the running version. */
    DOWNGRADE(number = 14),

    /** security_version is below the floor. */
    SECURITY_VERSION_LOW(number = 15),

    /** The running version is below min_current_version. */
    MIN_VERSION(number = 16),

    /** digest_alg or sig_alg is not supported. */
    UNSUPPORTED_ALG(number = 17),

    /** The platform cannot boot a slot once on trial. */
    UNSUPPORTED_PLATFORM(number = 18),

    /** The same version and the same image, or none to compare. */
    SAME_IMAGE(number = 19),

    /** CancelUpdate. */
    CANCELLED(number = 20),

    /** The digest read back from the slot differs. */
    DIGEST_MISMATCH(number = 21),

    /** The signature failed again at apply. */
    SIGNATURE_RECHECK(number = 22),

    /** A write, read or erase of the slot failed. */
    SLOT_ERROR(number = 23),

    /** The platform's own image check refused the slot. */
    PLATFORM_REJECTED(number = 24),

    /** The journal failed or is damaged. */
    STORE_ERROR(number = 25),

    /** The boot interface refused to mark the slot. */
    BOOT_ERROR(number = 26),

    /** A reset before the confirm. */
    TRIAL_RESET(number = 30),

    /** The health hook said no. */
    HEALTH_FAILED(number = 31),

    /** No confirm within the trial timeout. */
    CONFIRM_TIMEOUT(number = 32),

    /** RevertUpdate. */
    HOST_ROLLBACK(number = 33),

    /** The journal says SWITCHING and no trial was seen. */
    NOT_SWITCHED(number = 34),

    /** The image that booted is not the offered one. */
    VERSION_MISMATCH(number = 35),

    /** A number that this version does not know; it is read as it is and never written. */
    UNRECOGNISED(number = -1),
    ;

    /** The numbers of UpdateReason. */
    public companion object {
        /** The value of [number], or [UNRECOGNISED] when this version has none. */
        public fun of(number: Int): UpdateReason = entries.firstOrNull { it.number == number } ?: UNRECOGNISED
    }
}

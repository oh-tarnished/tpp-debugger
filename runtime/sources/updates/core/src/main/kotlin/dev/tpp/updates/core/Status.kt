package dev.tpp.updates.core

/** The capability bits of [DeviceInfo.capabilities] (messages.md section 1). */
public object Capabilities {
    /** Bit 0: the device resumes an upload at an offset. */
    public const val RESUME: Int = 1

    /** Bit 1: the platform can boot a slot once on trial. */
    public const val TRIAL_BOOT: Int = 1 shl 1

    /** Bit 2: the platform can roll back in a trial. */
    public const val ROLLBACK_IN_TRIAL: Int = 1 shl 2

    /** Bit 3: signature algorithm 1 (Ed25519). */
    public const val SIG_ED25519: Int = 1 shl 3

    /** Bit 4: signature algorithm 2 (ECDSA P-256). */
    public const val SIG_ECDSA_P256: Int = 1 shl 4

    /** Bit 5: the host's confirm is a mode of this device. */
    public const val CONFIRM_HOST: Int = 1 shl 5

    /** Bit 6: the device confirms itself. */
    public const val CONFIRM_SELF: Int = 1 shl 6
}

/**
 * The facts a device reports in InspectUpdateStatus (messages.md section 1).
 *
 * @property productId 16 bytes
 * @property hwRev hardware revision, 0 to 31
 * @property runningVersion the version of the running image
 * @property securityFloor the lowest security_version the device accepts
 * @property runningConfirmed false in a trial boot
 * @property capabilities the bit set of [Capabilities]
 * @property maxChunk the largest chunk the device takes now, 16 to 240, a multiple of 16
 * @property slotCapacity the largest image the target slot holds
 * @property eraseSize the erase unit of the target slot
 */
public data class DeviceInfo(
    public val productId: ByteArray,
    public val hwRev: Int,
    public val runningVersion: Version,
    public val securityFloor: Long,
    public val runningConfirmed: Boolean,
    public val capabilities: Int,
    public val maxChunk: Int,
    public val slotCapacity: Long,
    public val eraseSize: Long,
) {
    /** True when the bit [capability] of [Capabilities] is set. */
    public fun has(capability: Int): Boolean = capabilities and capability != 0

    override fun equals(other: Any?): Boolean =
        other is DeviceInfo && toString() == other.toString() && productId.contentEquals(other.productId)

    override fun hashCode(): Int = productId.contentHashCode()
}

/**
 * The state of one attempt as the device reports it (messages.md section 1).
 *
 * @property attemptId the id the updater chose
 * @property state the state of the attempt
 * @property reason UNSPECIFIED unless the state is ROLLED_BACK or FAILED, or a refusal is reported
 * @property offset bytes of the image the device holds
 * @property size the image size of the manifest
 * @property previousVersion the version that ran when the attempt began
 * @property targetVersion the offered version
 * @property imageDigest the SHA-256 of the image, from the manifest; 32 bytes, or empty
 * @property securityVersion from the manifest
 * @property resetReason for ROLLED_BACK: why the boot that found the rollback happened
 */
public data class AttemptStatus(
    public val attemptId: Int,
    public val state: UpdateState,
    public val reason: UpdateReason = UpdateReason.UNSPECIFIED,
    public val offset: Long = 0,
    public val size: Long = 0,
    public val previousVersion: Version = Version.ZERO,
    public val targetVersion: Version = Version.ZERO,
    public val imageDigest: ByteArray = ByteArray(0),
    public val securityVersion: Long = 0,
    public val resetReason: Int = 0,
) {
    /** True for CONFIRMED, ROLLED_BACK and FAILED. */
    public val ended: Boolean
        get() = state == UpdateState.CONFIRMED || state == UpdateState.ROLLED_BACK || state == UpdateState.FAILED

    override fun equals(other: Any?): Boolean =
        other is AttemptStatus && toString() == other.toString() && imageDigest.contentEquals(other.imageDigest)

    override fun hashCode(): Int = attemptId * 31 + state.hashCode()
}

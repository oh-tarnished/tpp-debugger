package dev.tpp.updates.core

private const val FAILURE_LIMIT = 5
private const val HW_REVISIONS = 32
private const val ALG_ED25519 = 1
private const val ALG_ECDSA_P256 = 2

/** What the application's precheck hook says at an offer (service.md section 6). */
public enum class Precheck {
    /** Go ahead. */
    OK,

    /** Not now. */
    BUSY,

    /** The battery is too low. */
    BATTERY_LOW,
}

/**
 * What a device knows when an offer arrives, for [ManifestChecks.device]; the keys of `manifest.vec` are these.
 *
 * @property product the device's product_id, 16 bytes
 * @property hwRev the hardware revision of this board
 * @property audience the device's audience id, 16 bytes, all zero for none
 * @property slotCapacity the largest image the slot holds
 * @property running the running version
 * @property floor the security floor
 * @property lastDigest the image digest of the last confirmed attempt, or null
 * @property lastVersion the target version of that attempt, or null; the digest counts only when this is the running
 * version
 * @property sigAlgs the signature algorithms of the device's crypto
 * @property trialBoot true when the platform can boot a slot once on trial
 * @property attemptActive true when an attempt has not ended
 * @property confirmed true when the running image is confirmed
 * @property failures failed attempts since the last restart; the limit is 5
 * @property precheck what the precheck hook says
 */
public data class DeviceFacts(
    public val product: ByteArray,
    public val hwRev: Int,
    public val audience: ByteArray,
    public val slotCapacity: Long,
    public val running: Version,
    public val floor: Long,
    public val lastDigest: ByteArray?,
    public val lastVersion: Version?,
    public val sigAlgs: Set<Int>,
    public val trialBoot: Boolean,
    public val attemptActive: Boolean,
    public val confirmed: Boolean,
    public val failures: Int,
    public val precheck: Precheck,
)

/**
 * The checks of manifest.md section 3, in the order of the document. The first that fails gives the reason; null
 * means accepted.
 */
public object ManifestChecks {
    /**
     * Everything a device does at an offer, steps 1 to 7, for tests and vectors. [verifier] is asked at step 6 only,
     * after the cheap steps.
     * A body that is not 108 bytes is BAD_MANIFEST at step 2.
     */
    public fun device(
        signed: SignedManifest,
        facts: DeviceFacts,
        verifier: SignatureVerifier,
    ): UpdateReason? {
        val m = if (signed.body.size == Manifest.BODY_SIZE) Manifest.decode(signed.body) else null
        return sequenceOf<() -> UpdateReason?>(
            { attemptAllowed(facts) },
            { if (m == null) UpdateReason.BAD_MANIFEST else m.structure() },
            { m?.let { algorithms(it, facts.sigAlgs, facts.trialBoot) } },
            { m?.let { identity(it, facts.product, facts.hwRev, facts.audience) } },
            { m?.let { if (it.imageSize > facts.slotCapacity) UpdateReason.TOO_LARGE else null } },
            { signature(signed, m, verifier) },
            { m?.let { versions(it, facts) } },
        ).firstNotNullOfOrNull { it() }
    }

    /**
     * What a host can judge before it offers, from what [DeviceInfo] says: steps 2 and 3 (structure, algorithms by
     * capability bit, target,
     * trial boot), 4 (product and hardware revision; the audience is the device's own), 5 and 7 without SAME_IMAGE,
     * which needs the digest of the
     * device's last confirmed attempt. The key table, the precheck and the counters are the device's: it decides
     * again at the offer.
     * With [verifier] the host also checks the signature, and UNKNOWN_KEY then means the host's own table has no key.
     */
    public fun host(
        signed: SignedManifest,
        info: DeviceInfo,
        verifier: SignatureVerifier? = null,
    ): UpdateReason? {
        if (signed.body.size != Manifest.BODY_SIZE) return UpdateReason.BAD_MANIFEST
        val m = Manifest.decode(signed.body)
        val algs =
            setOfNotNull(
                ALG_ED25519.takeIf { info.has(Capabilities.SIG_ED25519) },
                ALG_ECDSA_P256.takeIf { info.has(Capabilities.SIG_ECDSA_P256) },
            )
        return m.structure()
            ?: algorithms(m, algs, info.has(Capabilities.TRIAL_BOOT))
            ?: identity(m, info.productId, info.hwRev, null)
            ?: (if (m.imageSize > info.slotCapacity) UpdateReason.TOO_LARGE else null)
            ?: verifier?.let { signature(signed, m, it) }
            ?: versionsOnly(m, info.runningVersion, info.securityFloor)
    }

    private fun attemptAllowed(f: DeviceFacts): UpdateReason? =
        when {
            f.attemptActive -> UpdateReason.ATTEMPT_ACTIVE
            !f.confirmed -> UpdateReason.TRIAL_PENDING
            f.failures >= FAILURE_LIMIT -> UpdateReason.TOO_MANY_FAILURES
            f.precheck == Precheck.BUSY -> UpdateReason.BUSY
            f.precheck == Precheck.BATTERY_LOW -> UpdateReason.BATTERY_LOW
            else -> null
        }

    private fun algorithms(
        m: Manifest,
        sigAlgs: Set<Int>,
        trialBoot: Boolean,
    ): UpdateReason? =
        when {
            m.digestAlg != 1 || m.sigAlg !in sigAlgs -> UpdateReason.UNSUPPORTED_ALG
            m.target != 0 -> UpdateReason.UNSUPPORTED_TARGET
            !trialBoot -> UpdateReason.UNSUPPORTED_PLATFORM
            else -> null
        }

    private fun identity(
        m: Manifest,
        product: ByteArray,
        hwRev: Int,
        audience: ByteArray?,
    ): UpdateReason? =
        when {
            !m.productId.contentEquals(product) -> {
                UpdateReason.WRONG_PRODUCT
            }

            hwRev !in 0 until HW_REVISIONS || (m.hwMask shr hwRev) and 1L == 0L -> {
                UpdateReason.WRONG_HARDWARE
            }

            audience != null && m.audience.any { it != 0.toByte() } && !m.audience.contentEquals(audience) -> {
                UpdateReason.WRONG_AUDIENCE
            }

            else -> {
                null
            }
        }

    private fun signature(
        signed: SignedManifest,
        m: Manifest?,
        verifier: SignatureVerifier,
    ): UpdateReason? =
        when (verifier.verify(m?.sigAlg ?: 0, signed.keyId, signed.body, signed.signature)) {
            VerifyResult.VALID -> null
            VerifyResult.INVALID -> UpdateReason.BAD_SIGNATURE
            VerifyResult.UNKNOWN_KEY -> UpdateReason.UNKNOWN_KEY
            VerifyResult.UNSUPPORTED_ALGORITHM -> UpdateReason.UNSUPPORTED_ALG
        }

    private fun versions(
        m: Manifest,
        f: DeviceFacts,
    ): UpdateReason? {
        val repair = f.lastVersion == f.running && f.lastDigest?.contentEquals(m.imageDigest) == false
        return when {
            m.version < f.running -> UpdateReason.DOWNGRADE
            m.version == f.running && !repair -> UpdateReason.SAME_IMAGE
            else -> versionsOnly(m, f.running, f.floor, skipOrder = true)
        }
    }

    private fun versionsOnly(
        m: Manifest,
        running: Version,
        floor: Long,
        skipOrder: Boolean = false,
    ): UpdateReason? =
        when {
            !skipOrder && m.version < running -> UpdateReason.DOWNGRADE
            m.securityVersion < floor -> UpdateReason.SECURITY_VERSION_LOW
            running < m.minCurrentVersion -> UpdateReason.MIN_VERSION
            else -> null
        }
}

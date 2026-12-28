package dev.tpp.updates.core

/**
 * One stage of a rollout: from [openAtS] on, devices with a bucket below [percentBp] are in.
 *
 * @property openAtS UTC seconds; strictly rising from stage to stage
 * @property percentBp 0 to 10000 basis points of the devices; not falling from stage to stage
 */
public data class RolloutStage(
    public val openAtS: Long,
    public val percentBp: Int,
)

/**
 * A pause or stop rule: met when at least [minSample] attempts ended and the failed ones are more than [maxFailureBp]
 * basis points of them.
 *
 * @property minSample 1 to 4294967295
 * @property maxFailureBp 0 to 10000; 10000 is a rule that is never met
 */
public data class RolloutRule(
    public val minSample: Long,
    public val maxFailureBp: Int,
)

/**
 * The device as the updater knows it (rollout.md section 2). Facts from the device only ever withhold an offer.
 *
 * @property id the application's name for the device, 1 to 64 bytes of UTF-8; the bucket key, so it must not change
 * @property productId 16 bytes, as the device reported them
 * @property hwRev 0 to 31
 * @property runningVersion as reported
 * @property securityFloor as reported
 * @property audienceId 16 bytes, zeros when none
 * @property groups up to 8 names of 1 to 32 bytes, from the updater's own registry
 * @property failures attempts of this device for this release that failed or rolled back
 * @property lastFailureS UTC seconds of the last of them
 */
public data class RolloutDevice(
    public val id: String,
    public val productId: ByteArray,
    public val hwRev: Int,
    public val runningVersion: Version,
    public val securityFloor: Long,
    public val audienceId: ByteArray,
    public val groups: List<String> = emptyList(),
    public val failures: Long = 0,
    public val lastFailureS: Long = 0,
)

/**
 * The release as the signed body says it (rollout.md section 2).
 *
 * @property id the catalog name, 1 to 32 bytes
 * @property version the version of the image
 * @property securityVersion 0 to 4294967295
 * @property minCurrentVersion zero for none
 * @property hwMask 0 to 4294967295
 * @property productId 16 bytes
 * @property audience 16 bytes, zeros for any device
 * @property withdrawn true when the publisher took it back
 */
public data class RolloutRelease(
    public val id: String,
    public val version: Version,
    public val securityVersion: Long,
    public val minCurrentVersion: Version,
    public val hwMask: Long,
    public val productId: ByteArray,
    public val audience: ByteArray,
    public val withdrawn: Boolean = false,
)

/**
 * The operator's policy (rollout.md section 2).
 *
 * @property salt 0 to 32 bytes; empty means the release id
 * @property testGroups up to 8 names; devices in them are offered the release whatever the stages say
 * @property onlyGroups up to 8 names; when not empty, only devices in one of them are offered it
 * @property denyGroups up to 8 names; devices in them are never offered it
 * @property stages up to 8, none means only the test groups
 * @property paused the operator's pause
 * @property maxAttempts 1 to 10 failed attempts per device
 * @property retryBackoffS 0 to 2592000 seconds after each failure
 * @property pauseRule met: pause, and it flips back when the numbers improve
 * @property stopRule met: advise a stop
 */
public data class RolloutPolicy(
    public val salt: String = "",
    public val testGroups: List<String> = emptyList(),
    public val onlyGroups: List<String> = emptyList(),
    public val denyGroups: List<String> = emptyList(),
    public val stages: List<RolloutStage> = emptyList(),
    public val paused: Boolean = false,
    public val maxAttempts: Int = 3,
    public val retryBackoffS: Long = 0,
    public val pauseRule: RolloutRule = RolloutRule(minSample = 20, maxFailureBp = 500),
    public val stopRule: RolloutRule = RolloutRule(minSample = 20, maxFailureBp = 2000),
)

/**
 * Attempts of this release across the fleet, from the caller's own records.
 *
 * @property ended attempts that ended
 * @property failed how many of them failed or rolled back; at most [ended]
 */
public data class FleetCounts(
    public val ended: Long = 0,
    public val failed: Long = 0,
)

/**
 * Everything [Rollout.decide] reads.
 *
 * @property device the device
 * @property release the release
 * @property policy the policy
 * @property fleet the numbers of the fleet
 * @property nowS UTC seconds
 */
public data class RolloutInput(
    public val device: RolloutDevice,
    public val release: RolloutRelease,
    public val policy: RolloutPolicy,
    public val fleet: FleetCounts,
    public val nowS: Long,
)

/**
 * The answer (rollout.md section 3).
 *
 * @property offer true when the release is offered to the device now
 * @property reason the rule that decided
 * @property bucket 0 to 9999, always computed
 * @property nextEvalS the time at which the answer can change by itself (rows 9, 14 and 16), else 0
 * @property suggestStop true when the stop rule is met by the fleet numbers, unless a limit was broken
 */
public data class RolloutDecision(
    public val offer: Boolean,
    public val reason: RolloutReason,
    public val bucket: Int,
    public val nextEvalS: Long = 0,
    public val suggestStop: Boolean = false,
)

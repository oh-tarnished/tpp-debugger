package dev.tpp.updates.core

import dev.tpp.updates.core.RolloutReason.HOLD_ALREADY_CURRENT
import dev.tpp.updates.core.RolloutReason.HOLD_ATTEMPTS_EXHAUSTED
import dev.tpp.updates.core.RolloutReason.HOLD_BACKOFF
import dev.tpp.updates.core.RolloutReason.HOLD_DENIED_GROUP
import dev.tpp.updates.core.RolloutReason.HOLD_INVALID_POLICY
import dev.tpp.updates.core.RolloutReason.HOLD_NEEDS_INTERMEDIATE
import dev.tpp.updates.core.RolloutReason.HOLD_NOT_APPLICABLE
import dev.tpp.updates.core.RolloutReason.HOLD_NOT_IN_AUDIENCE
import dev.tpp.updates.core.RolloutReason.HOLD_NOT_IN_STAGE
import dev.tpp.updates.core.RolloutReason.HOLD_NOT_OPEN
import dev.tpp.updates.core.RolloutReason.HOLD_PAUSED
import dev.tpp.updates.core.RolloutReason.HOLD_PAUSED_BY_FAILURE_RATE
import dev.tpp.updates.core.RolloutReason.HOLD_STOPPED_BY_FAILURE_RATE
import dev.tpp.updates.core.RolloutReason.HOLD_WITHDRAWN
import dev.tpp.updates.core.RolloutReason.OFFER_IN_STAGE
import dev.tpp.updates.core.RolloutReason.OFFER_TEST_GROUP

private const val BUCKETS = 10000UL
private const val HASH_BYTES = 8
private const val BYTE_BITS = 8
private const val BYTE_MASK = 0xFFUL
private const val FULL = 10000L

/**
 * The rollout policy of rollout.md: one pure function from the facts, the release, the policy, the fleet numbers
 * and the time to "offer now or not, and why". It reads no clock, no file and no state, and has no hash of its own.
 */
public object Rollout {
    /**
     * The bucket of a device: the first 8 bytes of SHA-256(salt, a zero byte, device id) as a big endian unsigned
     * number, modulo 10000 (rollout.md section 5). A device is in a stage when its bucket is below the percentage.
     */
    public fun bucket(
        salt: ByteArray,
        deviceId: ByteArray,
        sha256: Sha256,
    ): Int {
        val h = sha256.hash()
        h.update(salt, 0, salt.size)
        h.update(ByteArray(1), 0, 1)
        h.update(deviceId, 0, deviceId.size)
        val digest = h.finish()
        var n = 0UL
        for (i in 0 until HASH_BYTES) n = (n shl BYTE_BITS) or (digest[i].toULong() and BYTE_MASK)
        return (n % BUCKETS).toInt()
    }

    /** Decides by the rules of rollout.md section 4, in order; the first that matches decides. */
    public fun decide(
        input: RolloutInput,
        sha256: Sha256,
    ): RolloutDecision {
        val salt = input.policy.salt.ifEmpty { input.release.id }
        val bucket = bucket(salt.encodeToByteArray(), input.device.id.encodeToByteArray(), sha256)
        if (!withinLimits(input)) return RolloutDecision(false, HOLD_INVALID_POLICY, bucket)
        val stop = met(input.fleet, input.policy.stopRule)
        val hold = { reason: RolloutReason, next: Long -> RolloutDecision(false, reason, bucket, next, stop) }
        return firstHold(input)?.let { hold(it, 0) }
            ?: backoff(input)?.let { hold(HOLD_BACKOFF, it) }
            ?: late(input, stop)?.let { hold(it, 0) }
            ?: stage(input, bucket, stop)
    }

    private fun met(
        fleet: FleetCounts,
        rule: RolloutRule,
    ): Boolean = fleet.ended >= rule.minSample && fleet.failed * FULL > rule.maxFailureBp * fleet.ended

    private fun firstHold(i: RolloutInput): RolloutReason? {
        val (d, r, p) = Triple(i.device, i.release, i.policy)
        val foreign = !d.productId.contentEquals(r.productId) || (r.hwMask shr d.hwRev) and 1L == 0L
        val audience = r.audience.any { it != 0.toByte() } && !r.audience.contentEquals(d.audienceId)
        return when {
            r.withdrawn -> HOLD_WITHDRAWN
            foreign || audience || d.securityFloor > r.securityVersion -> HOLD_NOT_APPLICABLE
            d.runningVersion >= r.version -> HOLD_ALREADY_CURRENT
            d.runningVersion < r.minCurrentVersion -> HOLD_NEEDS_INTERMEDIATE
            d.groups.any { it in p.denyGroups } -> HOLD_DENIED_GROUP
            p.onlyGroups.isNotEmpty() && d.groups.none { it in p.onlyGroups } -> HOLD_NOT_IN_AUDIENCE
            d.failures >= p.maxAttempts -> HOLD_ATTEMPTS_EXHAUSTED
            else -> null
        }
    }

    /** The time the wait after the last failure ends, when it has not ended (row 9). */
    private fun backoff(i: RolloutInput): Long? {
        val end = i.device.lastFailureS + i.policy.retryBackoffS
        return end.takeIf { i.device.failures >= 1 && i.nowS < end }
    }

    private fun late(
        i: RolloutInput,
        stop: Boolean,
    ): RolloutReason? =
        when {
            i.policy.paused -> HOLD_PAUSED
            stop -> HOLD_STOPPED_BY_FAILURE_RATE
            met(i.fleet, i.policy.pauseRule) -> HOLD_PAUSED_BY_FAILURE_RATE
            else -> null
        }

    private fun stage(
        i: RolloutInput,
        bucket: Int,
        stop: Boolean,
    ): RolloutDecision {
        val stages = i.policy.stages
        val open = stages.takeWhile { it.openAtS <= i.nowS }
        val next = stages.getOrNull(open.size)?.openAtS ?: 0

        fun answer(
            offer: Boolean,
            reason: RolloutReason,
            at: Long,
        ) = RolloutDecision(offer, reason, bucket, at, stop)
        return when {
            i.device.groups.any { it in i.policy.testGroups } -> answer(true, OFFER_TEST_GROUP, 0)
            open.isEmpty() -> answer(false, HOLD_NOT_OPEN, next)
            open.last().percentBp > bucket -> answer(true, OFFER_IN_STAGE, 0)
            else -> answer(false, HOLD_NOT_IN_STAGE, next)
        }
    }
}

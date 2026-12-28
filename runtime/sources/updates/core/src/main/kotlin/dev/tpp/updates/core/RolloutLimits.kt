package dev.tpp.updates.core

private const val ID_BYTES = 16
private const val DEVICE_ID_MAX = 64
private const val NAME_MAX = 32
private const val GROUPS_MAX = 8
private const val STAGES_MAX = 8
private const val HW_REVS = 32
private const val U32 = 0xFFFFFFFFL
private const val BP_MAX = 10000
private const val ATTEMPTS_MAX = 10
private const val BACKOFF_MAX = 2_592_000L

private fun bytes(text: String): Int = text.encodeToByteArray().size

private fun names(list: List<String>): Boolean = list.size <= GROUPS_MAX && list.all { bytes(it) in 1..NAME_MAX }

private fun stagesOk(stages: List<RolloutStage>): Boolean =
    stages.size <= STAGES_MAX &&
        stages.all { it.openAtS >= 0 && it.percentBp in 0..BP_MAX } &&
        stages.zipWithNext().all { (a, b) -> a.openAtS < b.openAtS && a.percentBp <= b.percentBp }

private fun ruleOk(r: RolloutRule): Boolean = r.minSample in 1..U32 && r.maxFailureBp in 0..BP_MAX

private fun deviceOk(d: RolloutDevice): Boolean =
    bytes(d.id) in 1..DEVICE_ID_MAX &&
        d.productId.size == ID_BYTES &&
        d.audienceId.size == ID_BYTES &&
        d.hwRev in 0 until HW_REVS &&
        d.securityFloor in 0..U32 &&
        names(d.groups) &&
        d.failures in 0..U32 &&
        d.lastFailureS >= 0

private fun releaseOk(r: RolloutRelease): Boolean =
    bytes(r.id) in 1..NAME_MAX &&
        r.productId.size == ID_BYTES &&
        r.audience.size == ID_BYTES &&
        r.securityVersion in 0..U32 &&
        r.hwMask in 0..U32

private fun policyOk(p: RolloutPolicy): Boolean =
    bytes(p.salt) <= NAME_MAX &&
        names(p.testGroups) &&
        names(p.onlyGroups) &&
        names(p.denyGroups) &&
        stagesOk(p.stages) &&
        p.maxAttempts in 1..ATTEMPTS_MAX &&
        p.retryBackoffS in 0..BACKOFF_MAX &&
        ruleOk(p.pauseRule) &&
        ruleOk(p.stopRule)

/**
 * True when every limit of rollout.md section 2 holds for [input]: the device, the release, the policy, the fleet and
 * the time.
 */
internal fun withinLimits(input: RolloutInput): Boolean =
    deviceOk(input.device) &&
        releaseOk(input.release) &&
        policyOk(input.policy) &&
        input.fleet.ended in 0..U32 &&
        input.fleet.failed in 0..input.fleet.ended &&
        input.nowS >= 0

package dev.tpp.updates.core

/** The rule of rollout.md section 4 that decided; the names are those of the vector file. */
public enum class RolloutReason {
    /** A limit of an input is broken or the stages do not rise. */
    HOLD_INVALID_POLICY,

    /** The publisher took the release back. */
    HOLD_WITHDRAWN,

    /** Another product or hardware, a release for other devices, or a floor above the release. */
    HOLD_NOT_APPLICABLE,

    /** The device runs this version or a newer one. */
    HOLD_ALREADY_CURRENT,

    /** The running version is below min_current_version. */
    HOLD_NEEDS_INTERMEDIATE,

    /** The device is in a deny group. */
    HOLD_DENIED_GROUP,

    /** Only groups are named and the device is in none. */
    HOLD_NOT_IN_AUDIENCE,

    /** The device failed max_attempts times. */
    HOLD_ATTEMPTS_EXHAUSTED,

    /** The wait after the last failure has not ended. */
    HOLD_BACKOFF,

    /** The operator paused the release. */
    HOLD_PAUSED,

    /** The stop rule is met. */
    HOLD_STOPPED_BY_FAILURE_RATE,

    /** The pause rule is met. */
    HOLD_PAUSED_BY_FAILURE_RATE,

    /** The device is in a test group. */
    OFFER_TEST_GROUP,

    /** No stage is open yet, or there is no stage. */
    HOLD_NOT_OPEN,

    /** The bucket is below the percentage of the last open stage. */
    OFFER_IN_STAGE,

    /** The bucket is not below the percentage of the last open stage. */
    HOLD_NOT_IN_STAGE,
}

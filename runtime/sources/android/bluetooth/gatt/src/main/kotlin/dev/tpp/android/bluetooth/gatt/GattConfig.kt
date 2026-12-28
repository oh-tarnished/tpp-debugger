package dev.tpp.android.bluetooth.gatt

internal const val MIN_UNIT: Int = 20
internal const val ATT_OVERHEAD: Int = 3
internal const val MAX_ATT_MTU: Int = 517
internal const val NEVER: Long = Long.MAX_VALUE

/**
 * The settings of [GattClient]. Times are milliseconds of the clock that the transport is given.
 *
 * @property maxUnit the largest unit size that is ever published (20..514); the MTU asked for is this plus 3
 * @property connectTimeoutMs the limit of the connection step
 * @property discoverTimeoutMs the limit of the discovery step
 * @property mtuTimeoutMs the limit of the MTU step; running out of it is not a failure: the unit size stays
 * @property subscribeTimeoutMs the limit of the CCCD write
 * @property writeTimeoutMs the limit of one unit, from the moment it is handed over until the stack completed it
 * @property writeRetryMs the wait before a write that the stack refused is tried again
 * @property backoffBaseMs the first wait before a new attempt; it doubles up to [backoffCapMs]
 * @property backoffCapMs the longest wait, jitter included
 * @property seed the seed of the jitter, so that tests repeat
 * @property requireScan the scan permission is needed too (the device is not known yet)
 */
public data class GattConfig(
    public val maxUnit: Int = 244,
    public val connectTimeoutMs: Long = 15_000,
    public val discoverTimeoutMs: Long = 10_000,
    public val mtuTimeoutMs: Long = 5_000,
    public val subscribeTimeoutMs: Long = 5_000,
    public val writeTimeoutMs: Long = 10_000,
    public val writeRetryMs: Long = 20,
    public val backoffBaseMs: Long = 500,
    public val backoffCapMs: Long = 30_000,
    public val seed: Long = 1,
    public val requireScan: Boolean = false,
) {
    init {
        require(maxUnit in MIN_UNIT..MAX_ATT_MTU - ATT_OVERHEAD) { "maxUnit $maxUnit is not 20..514" }
        val times = listOf(connectTimeoutMs, discoverTimeoutMs, mtuTimeoutMs, subscribeTimeoutMs, writeTimeoutMs)
        require(times.all { it > 0 } && writeRetryMs > 0) { "a timeout is not positive" }
        require(backoffBaseMs > 0 && backoffCapMs >= backoffBaseMs) { "the backoff needs 0 < base <= cap" }
    }

    /** The unit size for an ATT MTU: ATT_MTU - 3, at least 20, at most [maxUnit] (spec 4.6; the cap is Q103). */
    public fun unitFor(attMtu: Int): Int = (attMtu - ATT_OVERHEAD).coerceIn(MIN_UNIT, maxUnit)

    internal fun timeoutOf(state: GattState): Long =
        when (state) {
            GattState.CONNECTING -> connectTimeoutMs
            GattState.DISCOVERING -> discoverTimeoutMs
            GattState.MTU_EXCHANGE -> mtuTimeoutMs
            else -> subscribeTimeoutMs
        }
}
